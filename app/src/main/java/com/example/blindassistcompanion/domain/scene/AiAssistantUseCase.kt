package com.example.blindassistcompanion.domain.scene

import com.example.blindassistcompanion.domain.repository.GenerativeAiRepository
import com.example.blindassistcompanion.domain.repository.PiCameraClient
import com.example.blindassistcompanion.domain.repository.TtsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

class AiAssistantUseCase @Inject constructor(
    private val piCameraClient: PiCameraClient,
    private val generativeAiRepository: GenerativeAiRepository,
    private val ttsRepository: TtsRepository
) {
    operator fun invoke(): Flow<SceneDescriptionState> = flow {
        emit(SceneDescriptionState.ConnectingToCamera)
        
        // 1. Download the audio file from the Pi
        val audioResult = piCameraClient.downloadAudio()
        if (audioResult.isFailure) {
            val errorMsg = audioResult.exceptionOrNull()?.message ?: "Unknown error"
            emit(SceneDescriptionState.Error("Failed to fetch audio: $errorMsg"))
            ttsRepository.speak("Failed to fetch audio from Raspberry Pi.")
            return@flow
        }
        val audioBytes = audioResult.getOrThrow()

        // 2. Fetch latest image
        emit(SceneDescriptionState.FetchingImage)
        val imageResult = piCameraClient.fetchLatestSnapshot()
        if (imageResult.isFailure) {
            val errorMsg = imageResult.exceptionOrNull()?.message ?: "Unknown error"
            emit(SceneDescriptionState.Error("Failed to fetch image: $errorMsg"))
            ttsRepository.speak("Failed to fetch image from Raspberry Pi.")
            return@flow
        }
        val imageBytes = imageResult.getOrThrow()

        // 3. Analyze with Gemini
        emit(SceneDescriptionState.AnalyzingScene)
        val descriptionResult = generativeAiRepository.askAssistant(imageBytes, audioBytes)
        
        if (descriptionResult.isFailure) {
            val errorMsg = descriptionResult.exceptionOrNull()?.message ?: "Unknown error"
            emit(SceneDescriptionState.Error("AI Assistant error: $errorMsg"))
            ttsRepository.speak("AI Assistant encountered an error.")
            return@flow
        }

        // 4. Speak result
        val description = descriptionResult.getOrThrow()
        emit(SceneDescriptionState.Speaking)
        ttsRepository.speak(description)
        
        emit(SceneDescriptionState.Success(description))
    }
}
