package com.example.blindassistcompanion.domain.repository

import com.example.blindassistcompanion.domain.model.PiNetworkState
import kotlinx.coroutines.flow.StateFlow

interface NetworkRepository {
    val networkState: StateFlow<PiNetworkState>
    suspend fun verifyNetworkState()
    suspend fun provisionWifi(ssid: String, password: String?): Result<Unit>
    suspend fun setManualIp(ip: String, port: Int)
}
