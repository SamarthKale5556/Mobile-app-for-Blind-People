package com.example.blindassistcompanion.data.ai

import android.graphics.BitmapFactory
import com.example.blindassistcompanion.domain.repository.GenerativeAiRepository
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class GeminiGenerativeAiRepositoryImpl @Inject constructor() : GenerativeAiRepository {

    // Hardcoded API key for MVP phase as authorized by user
    private val apiKey = "YOUR_API_KEY_HERE"

    private val generativeModel = GenerativeModel(
        modelName = "gemini-2.5-flash",
        apiKey = apiKey
    )

    override suspend fun generateSceneDescription(imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            
            val prompt = """
                You are an assistive AI for a visually impaired person.
                Describe only the most important information directly in front of the user.

                Rules:
                * Maximum 2 short sentences.
                * Prioritize obstacles, people, vehicles, doors, stairs, crossings, and entrances.
                * Mention left, center, or right when relevant.
                * Mention distance only if obvious.
                * Ignore decorative details.
                * Ignore colors unless important.
                * Do not use conversational phrases.
                * Do not say "I can see".
                * Do not explain what the image contains in detail.
            """.trimIndent()

            val inputContent = content {
                image(bitmap)
                text(prompt)
            }

            val response = generativeModel.generateContent(inputContent)
            val description = response.text ?: "Could not analyze the scene."
            
            Result.success(description.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    override suspend fun askAssistant(imageBytes: ByteArray, audioBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            
            val prompt = """
                You are an assistive AI for a visually impaired person.
                The user has spoken a question or command, which is provided in the audio attachment.
                The current scene in front of the user is provided in the image attachment.
                
                Answer the user's spoken question accurately, concisely, and based ONLY on what you can see in the image and what they asked.
                Speak directly to the user. Keep it brief.
            """.trimIndent()

            val inputContent = content {
                blob("audio/wav", audioBytes)
                image(bitmap)
                text(prompt)
            }

            val response = generativeModel.generateContent(inputContent)
            val description = response.text ?: "I'm sorry, I couldn't process your request."
            
            Result.success(description.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
