package com.example.blindassistcompanion.domain.model

sealed class PiNetworkState {
    object Disconnected : PiNetworkState()
    object BleConnected : PiNetworkState()
    object WifiConnecting : PiNetworkState()
    data class WifiConnected(val ip: String, val port: Int) : PiNetworkState()
    data class Ready(val baseUrl: String) : PiNetworkState()
    data class Error(val message: String) : PiNetworkState()
}
