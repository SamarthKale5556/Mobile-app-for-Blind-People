package com.example.blindassistcompanion.domain.repository

interface GenerativeAiRepository {
    suspend fun generateSceneDescription(imageBytes: ByteArray): Result<String>
}

interface PiCameraClient {
    suspend fun fetchLatestSnapshot(): Result<ByteArray>
}
