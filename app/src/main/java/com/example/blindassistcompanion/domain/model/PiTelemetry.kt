package com.example.blindassistcompanion.domain.model

data class PiTelemetry(
    val batteryPercent: Int,
    val batteryVoltage: Float,
    val estimatedRuntimeMinutes: Int,
    val cpuTemperature: Float,
    val uptimeSeconds: Long,
    val cameraStatus: ComponentStatus,
    val tofStatus: ComponentStatus,
    val earbudStatus: ComponentStatus,
    val aiEngineStatus: ComponentStatus,
    val faceRecognitionStatus: ComponentStatus,
    val inferenceFps: Float,
    val firmwareVersion: String,
    val lastAlert: String?
)

enum class ComponentStatus {
    ACTIVE,
    ERROR,
    OFF
}
