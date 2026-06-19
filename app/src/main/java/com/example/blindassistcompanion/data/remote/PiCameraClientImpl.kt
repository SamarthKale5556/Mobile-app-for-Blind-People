package com.example.blindassistcompanion.data.remote

import com.example.blindassistcompanion.domain.repository.PiCameraClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

class PiCameraClientImpl @Inject constructor() : PiCameraClient {
    
    // MVP uses HTTP for Pi SoftAP IP
    private val piCameraUrl = "http://192.168.4.1/api/v1/camera/snapshot"

    override suspend fun fetchLatestSnapshot(): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val url = URL(piCameraUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000

            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val inputStream = connection.inputStream
                val buffer = ByteArrayOutputStream()
                var nRead: Int
                val data = ByteArray(16384)
                while (inputStream.read(data, 0, data.size).also { nRead = it } != -1) {
                    buffer.write(data, 0, nRead)
                }
                buffer.flush()
                Result.success(buffer.toByteArray())
            } else {
                Result.failure(Exception("Failed to fetch image: HTTP ${connection.responseCode}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
