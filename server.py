import os
import sys
import time
import cv2
import threading
import queue
import subprocess
from io import BytesIO
from flask import Flask, jsonify, send_file, request
from gpiozero import Button

# Import local AI modules
try:
    from audio.speaker import VoiceAssistant
    from camera.webcam import WebcamStream
    from detection.detector import ObjectDetector
    from utils.fps import FPSCounter
except ImportError as e:
    print(f"[WARNING] AI Modules import failed: {e}. Running in stub/headless mode.")

# Import ToF Sensor modules
try:
    import board
    import busio
    import adafruit_vl53l1x
except ImportError as e:
    print(f"[WARNING] ToF Sensor hardware imports failed: {e}.")

app = Flask(__name__)

# ==========================================
# HARDWARE CONFIGURATION
# ==========================================
BUTTON_PIN = 17

# State Management
events_queue = []
events_lock = threading.Lock()

# App active state (when True, local AI is paused)
is_app_active = False
app_state_lock = threading.Lock()

# Camera frame sharing
latest_frame = None
frame_lock = threading.Lock()

# Push Button Logic
press_count = 0
click_timer = None
is_long_press = False

def evaluate_clicks():
    global press_count, is_app_active
    with events_lock:
        if press_count == 1:
            events_queue.append("SINGLE_CLICK")
            print("[BUTTON] Action: SINGLE_CLICK detected -> Queued for Android")
        elif press_count >= 2:
            events_queue.append("DOUBLE_CLICK")
            print("[BUTTON] Action: DOUBLE_CLICK detected -> Queued for Android")

    # Pause local background AI since Android is taking over
    with app_state_lock:
        is_app_active = True

    press_count = 0

def button_pressed():
    global click_timer
    if click_timer is not None:
        click_timer.cancel()
        click_timer = None

def button_held():
    global is_long_press, press_count, click_timer, is_app_active
    is_long_press = True
    press_count = 0
    if click_timer is not None:
        click_timer.cancel()
        click_timer = None

    with app_state_lock:
        is_app_active = True

    with events_lock:
        events_queue.append("LONG_PRESS")
        print("[BUTTON] Action: LONG_PRESS (3 sec) detected -> Queued for Android")

def button_released():
    global press_count, click_timer, is_long_press
    if is_long_press:
        is_long_press = False
        return
    press_count += 1
    click_timer = threading.Timer(0.4, evaluate_clicks)
    click_timer.start()

try:
    button = Button(BUTTON_PIN, pull_up=False, bounce_time=0.05, hold_time=3.0)
    button.when_pressed = button_pressed
    button.when_held = button_held
    button.when_released = button_released
    print(f"[SYSTEM] Hardware button initialized on GPIO {BUTTON_PIN}")
except Exception as e:
    print(f"[WARNING] Button initialization failed: {e}")

# ==========================================
# ToF SENSOR CONFIGURATION
# ==========================================
has_tof = False
try:
    i2c = busio.I2C(board.SCL, board.SDA)
    vl53 = adafruit_vl53l1x.VL53L1X(i2c)
    vl53.distance_mode = 1
    vl53.timing_budget = 100
    vl53.start_ranging()
    has_tof = True
    print("[SYSTEM] ToF Sensor VL53L1X initialized successfully.")
except Exception as e:
    print(f"[WARNING] ToF Sensor initialization failed: {e}")
    has_tof = False

# ==========================================
# BACKGROUND AI LOOP
# ==========================================
speak_queue = queue.Queue()

def speaker_worker():
    print("[SYSTEM] Starting TTS Worker...")
    try:
        speaker = VoiceAssistant()
    except Exception as e:
        print(f"[WARNING] VoiceAssistant instance could not be initialized: {e}")
        speaker = None

    while True:
        text = speak_queue.get()
        if text is None: break

        if " " in text:
            print(f"[SYSTEM] Speaking dynamic sentence: {text}")
            spoken = False

            # 1. Try high-quality natural human Google TTS first (since Pi is connected to Phone Hotspot)
            try:
                from gtts import gTTS
                temp_file = "/tmp/speak.mp3"
                tts = gTTS(text=text, lang='en')
                tts.save(temp_file)
                subprocess.run(["mpg123", "-q", temp_file], check=True, timeout=20)
                spoken = True
            except Exception:
                pass

            # 2. Try offline SVOX Pico TTS
            if not spoken:
                try:
                    subprocess.run(["pico2wave", "-l=en-US", "-w=/tmp/tts.wav", text], check=True)
                    subprocess.run(["aplay", "-q", "/tmp/tts.wav"], check=True)
                    spoken = True
                except Exception:
                    pass

            # 3. Clean fallback to espeak
            if not spoken:
                try:
                    subprocess.run(["espeak", "-v", "en-us", "-s", "145", "-p", "50", text], stderr=subprocess.DEVNULL)
                except FileNotFoundError:
                    print("[ERROR] No TTS engines installed on the Raspberry Pi!")
        else:
            try:
                print(f"[AI SPEECH] Speaking static word: {text}")
                if speaker:
                    speaker.speak(text)
                else:
                    # Fallback to dynamic TTS path if speaker object is missing
                    from gtts import gTTS
                    temp_file = "/tmp/speak.mp3"
                    tts = gTTS(text=text, lang='en')
                    tts.save(temp_file)
                    subprocess.run(["mpg123", "-q", temp_file])
            except Exception as e:
                print(f"[WARNING] Static TTS failed: {e}")

        speak_queue.task_done()

threading.Thread(target=speaker_worker, daemon=True).start()

def background_ai_loop():
    global latest_frame, is_app_active
    print("[SYSTEM] Starting Background AI Loop...")

    try:
        camera = WebcamStream()
        detector = ObjectDetector()
        fps_counter = FPSCounter()
    except Exception as e:
        print(f"[ERROR] Could not start webcam/detector: {e}")
        return

    last_spoken = {}

    while True:
        ret, frame = camera.read()
        if not ret:
            print("[WARNING] Camera Read Failed")
            time.sleep(0.1)
            continue

        # Rotate frame 90 degrees clockwise to correct for the side-mounted camera (left side)
        frame = cv2.rotate(frame, cv2.ROTATE_90_CLOCKWISE)

        # Update shared frame for Android snapshot
        with frame_lock:
            latest_frame = frame.copy()

        # Check if Android is currently processing a request
        with app_state_lock:
            active = is_app_active

        # If Android is active, we skip detection/speaking so we don't interrupt
        if active:
            time.sleep(0.05)
            continue

        # Perform Detection
        detections = detector.detect(frame)

        # Read ToF Distance (if available)
        tof_distance_cm = None
        if has_tof and vl53.data_ready:
            tof_distance_cm = vl53.distance
            vl53.clear_interrupt()

        now = time.time()

        for detection in detections:
            label = detection["name"]
            distance_str = detection["distance"]

            # If ToF indicates an object is extremely close (e.g., < 100cm = 1 meter)
            if tof_distance_cm is not None and tof_distance_cm < 100:
                if label == "person" and (label not in last_spoken or now - last_spoken[label] > 3):
                    speak_queue.put(f"person ahead, very close, {tof_distance_cm} centimeters")
                    last_spoken[label] = now
                    break # Speak once per frame to avoid overlapping
                elif label in ["car", "bus", "truck", "motorcycle", "bicycle"] and (label not in last_spoken or now - last_spoken[label] > 3):
                    speak_queue.put(f"vehicle ahead, very close, {tof_distance_cm} centimeters")
                    last_spoken[label] = now
                    break

            # Fallback to standard box-size distance
            if distance_str in ["close", "very close"]:
                if label not in last_spoken or now - last_spoken[label] > 3:
                    if label == "person":
                        speak_queue.put("person")
                    elif label in ["car", "bus", "truck", "motorcycle", "bicycle"]:
                        speak_queue.put("vehicle")
                    elif label in ["chair", "bench", "couch", "dining table", "bed"]:
                        speak_queue.put("obstacle")
                    elif label in ["backpack", "suitcase", "handbag", "laptop", "tv"]:
                        speak_queue.put("object")
                    last_spoken[label] = now
                    break # Speak once per frame

        fps_counter.get_fps()

# Start the background loop in a daemon thread
ai_thread = threading.Thread(target=background_ai_loop, daemon=True)
ai_thread.start()

# ==========================================
# FLASK API ENDPOINTS
# ==========================================

@app.route('/api/v1/speaker/speak', methods=['POST'])
def speak_text():
    """Android sends text here to be spoken through the Pi's earbuds."""
    try:
        data = request.get_json()
        if not data or 'text' not in data:
            return jsonify({"error": "Missing 'text' in payload"}), 400

        text_to_speak = data['text']
        print(f"[AUDIO] Android requested speech: {text_to_speak}")
        speak_queue.put(text_to_speak)
        return jsonify({"status": "success", "message": "Text queued for TTS"}), 200
    except Exception as e:
        print(f"[AUDIO ERROR] {e}")
        return jsonify({"error": str(e)}), 500

@app.route('/api/v1/status', methods=['GET'])
def get_status():
    global events_queue
    with events_lock:
        current_events = list(events_queue)
        events_queue.clear()
    return jsonify({
        "batteryPercent": 100,
        "batteryVoltage": 12.0,
        "estimatedRuntimeMinutes": 180,
        "cpuTemperature": 45.0,
        "uptimeSeconds": int(time.time()),
        "cameraStatus": "ACTIVE",
        "tofStatus": "ACTIVE",
        "earbudStatus": "ACTIVE",
        "aiEngineStatus": "ACTIVE",
        "faceRecognitionStatus": "ACTIVE",
        "inferenceFps": 15.0,
        "firmwareVersion": "1.0",
        "lastAlert": None,
        "events": current_events,
        "tofDistanceMm": 0.0
    })

@app.route('/api/v1/camera/snapshot', methods=['GET'])
def take_snapshot():
    global latest_frame
    with frame_lock:
        if latest_frame is None:
            return jsonify({"error": "Camera not ready yet"}), 503
        frame_copy = latest_frame.copy()

    # Encode frame to JPEG directly from memory (Instant!)
    success, encoded_image = cv2.imencode('.jpg', frame_copy)
    if not success:
        return jsonify({"error": "Failed to encode image"}), 500

    # Send image bytes
    return send_file(
        BytesIO(encoded_image.tobytes()),
        mimetype='image/jpeg',
        as_attachment=True,
        download_name='snapshot.jpg'
    )

@app.route('/api/v1/resume', methods=['POST'])
def resume_background_ai():
    """Android calls this when it finishes speaking to resume the local AI."""
    global is_app_active
    with app_state_lock:
        is_app_active = False
    print("[SYSTEM] Android finished. Resuming background AI loop.")
    return jsonify({"status": "resumed"})

@app.route('/api/v1/pause', methods=['POST'])
def pause_background_ai():
    """Android calls this to pause the local AI loop."""
    global is_app_active
    with app_state_lock:
        is_app_active = True
    print("[SYSTEM] Android requested pause. Pausing background AI loop.")
    return jsonify({"status": "paused"})

if __name__ == '__main__':
    print("[SYSTEM] Starting BLE Peripheral Daemon...")
    try:
        subprocess.Popen([sys.executable, "ble_service.py"])
    except Exception as e:
        print(f"[WARNING] Could not start BLE peripheral: {e}")

    print("[SYSTEM] Starting Unified Server on port 5000...")
    # use_reloader=False prevents Flask from starting the background thread twice!
    app.run(host='0.0.0.0', port=5000, debug=False, use_reloader=False)
