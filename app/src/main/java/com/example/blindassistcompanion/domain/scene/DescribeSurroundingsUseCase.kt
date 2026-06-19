package com.example.blindassistcompanion.domain.scene

import com.example.blindassistcompanion.domain.model.DeviceCommand
import com.example.blindassistcompanion.domain.repository.BleRepository
import com.example.blindassistcompanion.domain.repository.GenerativeAiRepository
import com.example.blindassistcompanion.domain.repository.HotspotRepository
import com.example.blindassistcompanion.domain.repository.PiCameraClient
import com.example.blindassistcompanion.domain.repository.TtsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

sealed class SceneDescriptionState {
    object Idle : SceneDescriptionState()
    object ConnectingToCamera : SceneDescriptionState()
    object FetchingImage : SceneDescriptionState()
    object AnalyzingScene : SceneDescriptionState()
    object Speaking : SceneDescriptionState()
    data class Success(val description: String) : SceneDescriptionState()
    data class Error(val message: String) : SceneDescriptionState()
}

class DescribeSurroundingsUseCase @Inject constructor(
    private val bleRepository: BleRepository,
    private val hotspotRepository: HotspotRepository,
    private val piCameraClient: PiCameraClient,
    private val generativeAiRepository: GenerativeAiRepository,
    private val ttsRepository: TtsRepository
) {
    operator fun invoke(): Flow<SceneDescriptionState> = flow {
        try {
            // 1. Send START_WIFI command over BLE
            emit(SceneDescriptionState.ConnectingToCamera)
            bleRepository.writeCommand(DeviceCommand.StartWifi)

            // 2. Connect to Pi SoftAP
            hotspotRepository.connectToHotspot("BlindAssist_Pi", "blindassist123")

            // 3. Fetch Image
            emit(SceneDescriptionState.FetchingImage)
            val imageResult = piCameraClient.fetchLatestSnapshot()
            val imageBytes = imageResult.getOrThrow()

            // 4. Send STOP_WIFI command to save battery
            bleRepository.writeCommand(DeviceCommand.StopWifi)
            hotspotRepository.disconnectFromHotspot()

            // 5. Analyze with Gemini
            emit(SceneDescriptionState.AnalyzingScene)
            val descriptionResult = generativeAiRepository.generateSceneDescription(imageBytes)
            val description = descriptionResult.getOrThrow()

            // 6. Speak to User
            emit(SceneDescriptionState.Speaking)
            ttsRepository.speak(description)

            // 7. Complete
            emit(SceneDescriptionState.Success(description))
            
        } catch (e: Exception) {
            // Ensure Hotspot disconnects on failure
            bleRepository.writeCommand(DeviceCommand.StopWifi)
            hotspotRepository.disconnectFromHotspot()
            emit(SceneDescriptionState.Error(e.localizedMessage ?: "Failed to describe surroundings"))
        }
    }
}
