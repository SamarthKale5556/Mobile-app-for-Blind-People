import sys
import os
import time
import socket
import subprocess
import threading
from threading import Lock

# We import dbus and GLib which are standard on Raspberry Pi OS (BlueZ D-Bus API)
try:
    import dbus
    import dbus.exceptions
    import dbus.service
    import dbus.mainloop.glib
    import dbus.mainloop.glib as dbus_glib
    from gi.repository import GLib
    DBUS_SUPPORTED = True
except ImportError:
    DBUS_SUPPORTED = False

# UUIDs matching Android Definitions
BLUEZ_SERVICE_NAME = 'org.bluez'
GATT_MANAGER_IFACE = 'org.bluez.GattManager1'
LE_ADVERTISEMENT_IFACE = 'org.bluez.LEAdvertisement1'
LE_ADVERTISING_MANAGER_IFACE = 'org.bluez.LEAdvertisingManager1'

DBUS_OM_IFACE = 'org.freedesktop.DBus.ObjectManager'
DBUS_PROP_IFACE = 'org.freedesktop.DBus.Properties'

GATT_SERVICE_IFACE = 'org.bluez.GattService1'
GATT_CHRC_IFACE = 'org.bluez.GattCharacteristic1'
GATT_DESC_IFACE = 'org.bluez.GattDescriptor1'

SERVICE_UUID = '12345678-1234-5678-1234-56789abcdef0'
TELEMETRY_UUID = '12345678-1234-5678-1234-56789abcdef1'
COMMAND_UUID = '12345678-1234-5678-1234-56789abcdef2'
ALERT_UUID = '12345678-1234-5678-1234-56789abcdef3'
EMERGENCY_UUID = '12345678-1234-5678-1234-56789abcdef4'
NETWORK_INFO_UUID = '12345678-1234-5678-1234-56789abcdef5'

wifi_state = 0  # 0 = Disconnected, 1 = Connecting, 2 = Connected
wifi_ip = "127.0.0.1"
wifi_port = 5000

network_lock = Lock()

def get_ip_address():
    try:
        # Standard Debian command to get local IPs
        if sys.platform.startswith('linux'):
            ips = subprocess.check_output(["hostname", "-I"]).decode("utf-8").strip().split()
            for ip in ips:
                if ip.startswith("127.") or ip.startswith("169.254"):
                    continue
                return ip
        
        # Fallback to socket method
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"

def update_network_info():
    global wifi_state, wifi_ip
    ip = get_ip_address()
    with network_lock:
        if ip != "127.0.0.1":
            wifi_ip = ip
            wifi_state = 2
        else:
            wifi_ip = "127.0.0.1"
            wifi_state = 0

def provision_wifi_network(ssid, password):
    global wifi_state
    with network_lock:
        wifi_state = 1  # Connecting
    print(f"[BLE-WIFI] Provisioning request received. SSID: {ssid}")
    
    # Try NetworkManager (standard on modern Raspberry Pi OS Bookworm)
    try:
        cmd = ["nmcli", "device", "wifi", "connect", ssid]
        if password:
            cmd.extend(["password", password])
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=15)
        if result.returncode == 0:
            print("[BLE-WIFI] Successfully connected via NetworkManager")
            update_network_info()
            return True
    except Exception as e:
        print(f"[BLE-WIFI] nmcli failed: {e}. Trying wpa_supplicant...")

    # Fallback to wpa_supplicant
    try:
        wpa_conf = "/etc/wpa_supplicant/wpa_supplicant.conf"
        if os.path.exists(wpa_conf):
            config_block = f'\nnetwork={{\n    ssid="{ssid}"\n'
            if password:
                config_block += f'    psk="{password}"\n'
            else:
                config_block += '    key_mgmt=NONE\n'
            config_block += '}\n'
            
            with open(wpa_conf, "a") as f:
                f.write(config_block)
            
            subprocess.run(["wpa_cli", "-i", "wlan0", "reconfigure"], check=True)
            time.sleep(5)
            update_network_info()
            return True
    except Exception as e:
        print(f"[BLE-WIFI] wpa_supplicant fallback failed: {e}")

    with network_lock:
        wifi_state = 0
    return False

if DBUS_SUPPORTED:
    class InvalidArgsException(dbus.exceptions.DBusException):
        _dbus_error_name = 'org.bluez.Error.InvalidArguments'

    class NotSupportedException(dbus.exceptions.DBusException):
        _dbus_error_name = 'org.bluez.Error.NotSupported'

    class Advertisement(dbus.service.Object):
        def __init__(self, bus, index):
            self.path = f'/org/bluez/example/advertisement{index}'
            self.bus = bus
            self.ad_type = 'peripheral'
            self.service_uuids = [SERVICE_UUID]
            self.local_name = 'BlindAssistPi'
            self.include_tx_power = True
            dbus.service.Object.__init__(self, bus, self.path)

        def get_properties(self):
            properties = dbus.Dictionary({
                'Type': dbus.String(self.ad_type),
                'ServiceUUIDs': dbus.Array(self.service_uuids, signature='s'),
                'LocalName': dbus.String(self.local_name),
                'IncludeTxPower': dbus.Boolean(self.include_tx_power)
            }, signature='sv')
            return dbus.Dictionary({LE_ADVERTISEMENT_IFACE: properties}, signature='sa{sv}')

        @dbus.service.method(DBUS_PROP_IFACE, in_sig='ss', out_sig='v')
        def Get(self, interface, prop):
            if interface != LE_ADVERTISEMENT_IFACE:
                raise InvalidArgsException()
            properties = self.get_properties()[LE_ADVERTISEMENT_IFACE]
            return properties.get(prop)

        @dbus.service.method(DBUS_PROP_IFACE, in_sig='s', out_sig='a{sv}')
        def GetAll(self, interface):
            if interface != LE_ADVERTISEMENT_IFACE:
                raise InvalidArgsException()
            return self.get_properties()[LE_ADVERTISEMENT_IFACE]

        @dbus.service.method(LE_ADVERTISEMENT_IFACE, in_sig='', out_sig='')
        def Release(self):
            print(f'{self.path}: Released!')

    class Application(dbus.service.Object):
        def __init__(self, bus):
            self.path = '/'
            self.services = []
            dbus.service.Object.__init__(self, bus, self.path)
            self.add_service(BlindAssistService(bus, 0))

        def get_path(self):
            return self.path

        def add_service(self, service):
            self.services.append(service)

        @dbus.service.method(DBUS_OM_IFACE, in_sig='', out_sig='a{oa{sa{sv}}}')
        def GetManagedObjects(self):
            response = dbus.Dictionary({}, signature='oa{sa{sv}}')
            for service in self.services:
                response[dbus.ObjectPath(service.get_path())] = service.get_properties()
                chrcs = service.get_characteristics()
                for chrc in chrcs:
                    response[dbus.ObjectPath(chrc.get_path())] = chrc.get_properties()
            return response

    class BlindAssistService(dbus.service.Object):
        def __init__(self, bus, index):
            self.path = f'/org/bluez/example/service{index}'
            self.bus = bus
            self.uuid = SERVICE_UUID
            self.primary = True
            self.characteristics = []
            dbus.service.Object.__init__(self, bus, self.path)
            
            self.add_characteristic(TelemetryCharacteristic(bus, 0, self))
            self.add_characteristic(CommandCharacteristic(bus, 1, self))
            self.add_characteristic(NetworkInfoCharacteristic(bus, 2, self))

        def get_properties(self):
            properties = dbus.Dictionary({
                'UUID': dbus.String(self.uuid),
                'Primary': dbus.Boolean(self.primary),
                'Characteristics': dbus.Array(
                    [dbus.ObjectPath(chrc.get_path()) for chrc in self.characteristics],
                    signature='o'
                )
            }, signature='sv')
            return dbus.Dictionary({GATT_SERVICE_IFACE: properties}, signature='sa{sv}')

        def get_path(self):
            return self.path

        def get_characteristics(self):
            return self.characteristics

        def add_characteristic(self, characteristic):
            self.characteristics.append(characteristic)

    class Characteristic(dbus.service.Object):
        def __init__(self, bus, index, uuid, flags, service):
            self.path = f'{service.path}/char{index}'
            self.bus = bus
            self.uuid = uuid
            self.flags = flags
            self.service = service
            dbus.service.Object.__init__(self, bus, self.path)

        def get_properties(self):
            properties = dbus.Dictionary({
                'Service': dbus.ObjectPath(self.service.path),
                'UUID': dbus.String(self.uuid),
                'Flags': dbus.Array(self.flags, signature='s')
            }, signature='sv')
            return dbus.Dictionary({GATT_CHRC_IFACE: properties}, signature='sa{sv}')

        def get_path(self):
            return self.path

        @dbus.service.method(DBUS_PROP_IFACE, in_sig='ss', out_sig='v')
        def Get(self, interface, prop):
            if interface != GATT_CHRC_IFACE:
                raise InvalidArgsException()
            return self.get_properties()[GATT_CHRC_IFACE].get(prop)

        @dbus.service.method(DBUS_PROP_IFACE, in_sig='s', out_sig='a{sv}')
        def GetAll(self, interface):
            if interface != GATT_CHRC_IFACE:
                raise InvalidArgsException()
            return self.get_properties()[GATT_CHRC_IFACE]

    class TelemetryCharacteristic(Characteristic):
        def __init__(self, bus, index, service):
            Characteristic.__init__(
                self, bus, index, TELEMETRY_UUID,
                ['read', 'notify'], service
            )
            self.notifying = False

        def get_telemetry_bytes(self):
            # 16-byte dummy telemetry payload
            # battery=100, volt=120(12.0V), uptime=3600, etc.
            payload = bytearray(16)
            payload[0] = 100
            payload[1] = 120
            payload[2] = 0x80
            payload[3] = 0x00
            payload[4] = 90
            payload[5:9] = (3600).to_bytes(4, byteorder='little')
            payload[9] = 1  # ACTIVE camera
            payload[10] = 1 # ACTIVE TOF
            payload[11] = 1 # ACTIVE earbud
            payload[12] = 1 # ACTIVE AI
            payload[13] = 1 # ACTIVE face
            return payload

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='a{sv}', out_sig='ay')
        def ReadValue(self, options):
            return self.get_telemetry_bytes()

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='a{sv}', out_sig='')
        def StartNotify(self, options):
            if self.notifying:
                return
            self.notifying = True
            print("[BLE] Android central connected")
            print("[BLE] Characteristic notification subscribed")
            GLib.timeout_add(1000, self.notify_telemetry)

        def notify_telemetry(self):
            if not self.notifying:
                return False
            self.PropertiesChanged(GATT_CHRC_IFACE, {
                'Value': dbus.Array(self.get_telemetry_bytes(), signature='y')
            }, [])
            return True

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='', out_sig='')
        def StopNotify(self):
            self.notifying = False
            print("[BLE] Android disconnected")

    class CommandCharacteristic(Characteristic):
        def __init__(self, bus, index, service):
            Characteristic.__init__(
                self, bus, index, COMMAND_UUID,
                ['write'], service
            )

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='aya{sv}', out_sig='')
        def WriteValue(self, value, options):
            if len(value) == 0:
                return
            cmd_type = int(value[0])
            if cmd_type == 0x08:  # ProvisionWifi
                payload = bytes(value[1:])
                parts = payload.split(b'\x00', 1)
                ssid = parts[0].decode('utf-8')
                password = parts[1].decode('utf-8') if len(parts) > 1 else None
                threading.Thread(target=provision_wifi_network, args=(ssid, password)).start()

    class NetworkInfoCharacteristic(Characteristic):
        def __init__(self, bus, index, service):
            Characteristic.__init__(
                self, bus, index, NETWORK_INFO_UUID,
                ['read', 'notify'], service
            )
            self.notifying = False

        def get_network_bytes(self):
            update_network_info()
            with network_lock:
                state = wifi_state
                ip = wifi_ip
                port = wifi_port
            payload = bytearray()
            payload.append(state)
            payload.extend(port.to_bytes(2, byteorder='little'))
            payload.extend(ip.encode('utf-8'))
            return payload

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='a{sv}', out_sig='ay')
        def ReadValue(self, options):
            return self.get_network_bytes()

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='a{sv}', out_sig='')
        def StartNotify(self, options):
            if self.notifying:
                return
            self.notifying = True
            print("[BLE] Characteristic notification subscribed")
            GLib.timeout_add(2000, self.notify_network)

        def notify_network(self):
            if not self.notifying:
                return False
            net_bytes = self.get_network_bytes()
            print("[BLE] Network info sent")
            self.PropertiesChanged(GATT_CHRC_IFACE, {
                'Value': dbus.Array(net_bytes, signature='y')
            }, [])
            return True

        @dbus.service.method(GATT_CHRC_IFACE, in_sig='', out_sig='')
        def StopNotify(self):
            self.notifying = False
            print("[BLE] Android disconnected")


def find_adapter(bus):
    try:
        remote_om = dbus.Interface(bus.get_object(BLUEZ_SERVICE_NAME, '/'),
                                   DBUS_OM_IFACE)
        objects = remote_om.GetManagedObjects()
        for path, interfaces in objects.items():
            if GATT_MANAGER_IFACE in interfaces and LE_ADVERTISING_MANAGER_IFACE in interfaces:
                return path
    except Exception as e:
        print(f"[BLE-WARNING] Failed to auto-detect Bluetooth adapter: {e}")
    return '/org/bluez/hci0'

def register_ad(bus, ad):
    adapter_path = find_adapter(bus)
    ad_manager = dbus.Interface(
        bus.get_object(BLUEZ_SERVICE_NAME, adapter_path),
        LE_ADVERTISING_MANAGER_IFACE
    )
    ad_manager.RegisterAdvertisement(
        ad.path, dbus.Dictionary({}, signature='sv'),
        reply_handler=lambda: print("Advertisement registered successfully"),
        error_handler=lambda err: print(f"Failed to register ad: {err}")
    )

def register_app(bus, app):
    adapter_path = find_adapter(bus)
    service_manager = dbus.Interface(
        bus.get_object(BLUEZ_SERVICE_NAME, adapter_path),
        GATT_MANAGER_IFACE
    )
    service_manager.RegisterApplication(
        app.get_path(), dbus.Dictionary({}, signature='sv'),
        reply_handler=lambda: print("GATT Application registered successfully"),
        error_handler=lambda err: print(f"Failed to register GATT: {err}")
    )

def start_ble_peripheral():
    if not DBUS_SUPPORTED:
        print("[BLE-WARNING] dbus/gi python modules are not available. BLE service disabled.")
        return

    dbus_glib.DBusGMainLoop(set_as_default=True)
    bus = dbus.SystemBus()
    
    app = Application(bus)
    ad = Advertisement(bus, 0)
    
    register_ad(bus, ad)
    register_app(bus, app)
    
    loop = GLib.MainLoop()
    print("[BLE] Advertising started")
    print("[BLE] Bluetooth service is running and advertising...")
    loop.run()

if __name__ == '__main__':
    start_ble_peripheral()
