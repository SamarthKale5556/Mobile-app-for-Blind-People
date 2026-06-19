package com.example.blindassistcompanion.data.remote

import com.example.blindassistcompanion.domain.repository.PiCameraClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

class PiCameraClientImpl @Inject constructor() : PiCameraClient {
    
    // Replace this IP with the actual IP address of the Raspberry Pi on your phone's hotspot
    // You can find this using an app like Fing, or by running `hostname -I` on the Pi.
    private val piCameraUrl = "http://10.178.164.7:5000/api/v1/camera/snapshot"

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
