package com.example.blindassistcompanion.data.network

import com.example.blindassistcompanion.domain.model.DeviceCommand
import com.example.blindassistcompanion.domain.model.PiNetworkState
import com.example.blindassistcompanion.domain.repository.BleRepository
import com.example.blindassistcompanion.domain.repository.NetworkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

import kotlinx.coroutines.flow.first
import android.util.Log

@Singleton
class NetworkRepositoryImpl @Inject constructor(
    private val bleRepository: BleRepository
) : NetworkRepository {

    private val _networkState = MutableStateFlow<PiNetworkState>(PiNetworkState.Disconnected)
    override val networkState: StateFlow<PiNetworkState> = _networkState.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO)

    init {
        // 1. Auto BLE Scan & Connect Loop
        scope.launch {
            while (true) {
                val connState = bleRepository.connectionState.value
                if (connState is com.example.blindassistcompanion.domain.model.ConnectionState.Disconnected ||
                    connState is com.example.blindassistcompanion.domain.model.ConnectionState.Error ||
                    connState is com.example.blindassistcompanion.domain.model.ConnectionState.Reconnecting) {
                    try {
                        Log.d("BlindAssist", "[BLE] Scan started")
                        val device = bleRepository.startScan().first()
                        Log.d("BlindAssist", "[BLE] Device discovered: ${device.name} (${device.address})")
                        Log.d("BlindAssist", "[BLE] Matching Blind Assist service found")
                        Log.d("BlindAssist", "[BLE] Connecting")
                        bleRepository.connect(device.address)
                    } catch (e: Exception) {
                        Log.e("BlindAssist", "[BLE] Scan or connection failed: ${e.message}")
                    }
                }
                delay(5000)
            }
        }

        // 2. Observe BleRepository networkState updates
        scope.launch {
            bleRepository.networkState.collect { rawState ->
                when (rawState) {
                    is PiNetworkState.Disconnected -> {
                        _networkState.value = PiNetworkState.Disconnected
                    }
                    is PiNetworkState.BleConnected -> {
                        _networkState.value = PiNetworkState.BleConnected
                    }
                    is PiNetworkState.WifiConnecting -> {
                        _networkState.value = PiNetworkState.WifiConnecting
                    }
                    is PiNetworkState.WifiConnected -> {
                        _networkState.value = rawState
                        verifyNetworkState()
                    }
                    is PiNetworkState.Ready -> {
                        _networkState.value = rawState
                    }
                    is PiNetworkState.Error -> {
                        _networkState.value = rawState
                    }
                }
            }
        }
    }

    override suspend fun verifyNetworkState() {
        val currentState = _networkState.value
        if (currentState is PiNetworkState.WifiConnected) {
            val ip = currentState.ip
            val port = currentState.port
            val baseUrl = "http://$ip:$port"
            
            withContext(Dispatchers.IO) {
                try {
                    Log.d("BlindAssist", "[BLE] HTTP health check started")
                    val url = URL("$baseUrl/api/v1/status")
                    val connection = url.openConnection() as HttpURLConnection
                    connection.requestMethod = "GET"
                    connection.connectTimeout = 3000
                    connection.readTimeout = 3000
                    
                    val responseCode = connection.responseCode
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        Log.d("BlindAssist", "[BLE] HTTP health check success")
                        Log.d("BlindAssist", "[NETWORK] State -> Ready")
                        _networkState.value = PiNetworkState.Ready(baseUrl)
                    } else {
                        Log.e("BlindAssist", "HTTP verification failed: $responseCode")
                        _networkState.value = PiNetworkState.Error("HTTP verification failed: $responseCode")
                    }
                } catch (e: Exception) {
                    Log.e("BlindAssist", "Connection check failed: ${e.message}")
                    _networkState.value = PiNetworkState.Error("Connection check failed: ${e.message}")
                }
            }
        }
    }

    override suspend fun provisionWifi(ssid: String, password: String?): Result<Unit> {
        _networkState.value = PiNetworkState.WifiConnecting
        val result = bleRepository.writeCommand(DeviceCommand.ProvisionWifi(ssid, password))
        return if (result.isSuccess) {
            Result.success(Unit)
        } else {
            _networkState.value = PiNetworkState.Error("Failed to write Wi-Fi provisioning credentials")
            Result.failure(result.exceptionOrNull() ?: Exception("Unknown BLE write error"))
        }
    }

    override suspend fun setManualIp(ip: String, port: Int) {
        Log.d("BlindAssist", "[NETWORK] Manually setting IP: $ip, Port: $port")
        _networkState.value = PiNetworkState.WifiConnected(ip, port)
        verifyNetworkState()
    }
}
