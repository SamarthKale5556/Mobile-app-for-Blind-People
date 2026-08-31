package com.example.blindassistcompanion.data.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.util.Log
import com.example.blindassistcompanion.domain.model.ComponentStatus
import com.example.blindassistcompanion.domain.model.ConnectionState
import com.example.blindassistcompanion.domain.model.DeviceCommand
import com.example.blindassistcompanion.domain.model.PiTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

import dagger.hilt.android.qualifiers.ApplicationContext

@Singleton
@SuppressLint("MissingPermission")
class BleConnectionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bluetoothAdapter: BluetoothAdapter?
) {
    private var bluetoothGatt: BluetoothGatt? = null

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _telemetry = MutableStateFlow<PiTelemetry?>(null)
    val telemetry: StateFlow<PiTelemetry?> = _telemetry.asStateFlow()

    private val _networkState = MutableStateFlow<com.example.blindassistcompanion.domain.model.PiNetworkState>(com.example.blindassistcompanion.domain.model.PiNetworkState.Disconnected)
    val networkState: StateFlow<com.example.blindassistcompanion.domain.model.PiNetworkState> = _networkState.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO)

    private val descriptorWriteQueue = java.util.LinkedList<BluetoothGattDescriptor>()
    private var isWritingDescriptor = false

    fun connect(macAddress: String) {
        if (bluetoothAdapter == null) {
            _connectionState.value = ConnectionState.Error("Bluetooth not available")
            return
        }
        if (_connectionState.value == ConnectionState.Connected || _connectionState.value == ConnectionState.Connecting) {
            Log.d("BleConnectionManager", "[BLE] Already connected or connecting, ignoring connect call")
            return
        }

        val device = bluetoothAdapter.getRemoteDevice(macAddress)
        _connectionState.value = ConnectionState.Connecting
        Log.d("BleConnectionManager", "[BLE] Connecting to GATT on ${device.address}")
        bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        _connectionState.value = ConnectionState.Disconnected
        synchronized(descriptorWriteQueue) {
            descriptorWriteQueue.clear()
            isWritingDescriptor = false
        }
    }

    suspend fun writeCommand(command: DeviceCommand): Result<Unit> {
        val gatt = bluetoothGatt ?: return Result.failure(Exception("GATT is null"))
        val service = gatt.getService(GattServiceDefinitions.BLIND_ASSIST_SERVICE_UUID)
            ?: return Result.failure(Exception("Service not found"))
        val characteristic = service.getCharacteristic(GattServiceDefinitions.COMMAND_CHARACTERISTIC_UUID)
            ?: return Result.failure(Exception("Command characteristic not found"))

        val payload = encodeCommand(command)
        
        // Use writeType for fast execution (Write Without Response)
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        
        // For API 33+, use gatt.writeCharacteristic(characteristic, payload, writeType)
        // For older APIs, use characteristic.value = payload; gatt.writeCharacteristic(characteristic)
        characteristic.value = payload
        val success = gatt.writeCharacteristic(characteristic)
        
        return if (success) Result.success(Unit) else Result.failure(Exception("Failed to write command"))
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            Log.d("BleConnectionManager", "[BLE] onConnectionStateChange status: $status, newState: $newState")
            if (status == BluetoothGatt.GATT_SUCCESS) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        Log.d("BleConnectionManager", "[BLE] GATT connected")
                        _connectionState.value = ConnectionState.Connected
                        _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.BleConnected
                        Log.d("BleConnectionManager", "[BLE] Discovering services...")
                        gatt.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        Log.d("BleConnectionManager", "[BLE] Android disconnected")
                        _connectionState.value = ConnectionState.Disconnected
                        _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.Disconnected
                        synchronized(descriptorWriteQueue) {
                            descriptorWriteQueue.clear()
                            isWritingDescriptor = false
                        }
                        gatt.close()
                    }
                }
            } else {
                Log.e("BleConnectionManager", "[BLE] GATT Error: $status")
                _connectionState.value = ConnectionState.Disconnected
                _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.Disconnected
                synchronized(descriptorWriteQueue) {
                    descriptorWriteQueue.clear()
                    isWritingDescriptor = false
                }
                gatt.close()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            Log.d("BleConnectionManager", "[BLE] onServicesDiscovered status: $status")
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.d("BleConnectionManager", "[BLE] Services discovered")
                enableNotifications(gatt, GattServiceDefinitions.TELEMETRY_CHARACTERISTIC_UUID)
                enableNotifications(gatt, GattServiceDefinitions.EMERGENCY_CHARACTERISTIC_UUID)
                enableNotifications(gatt, GattServiceDefinitions.NETWORK_INFO_CHARACTERISTIC_UUID)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            val uuid = descriptor.characteristic.uuid
            Log.d("BleConnectionManager", "[BLE] onDescriptorWrite status: $status for $uuid")
            if (status == BluetoothGatt.GATT_SUCCESS) {
                if (uuid == GattServiceDefinitions.TELEMETRY_CHARACTERISTIC_UUID) {
                    Log.d("BleConnectionManager", "[BLE] Telemetry notification enabled")
                } else if (uuid == GattServiceDefinitions.NETWORK_INFO_CHARACTERISTIC_UUID) {
                    Log.d("BleConnectionManager", "[BLE] Network info notification enabled")
                }
            }
            writeNextDescriptor(gatt)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            when (characteristic.uuid) {
                GattServiceDefinitions.TELEMETRY_CHARACTERISTIC_UUID -> {
                    parseTelemetry(characteristic.value)
                }
                GattServiceDefinitions.EMERGENCY_CHARACTERISTIC_UUID -> {
                    // Handle high priority emergency alerts
                }
                GattServiceDefinitions.NETWORK_INFO_CHARACTERISTIC_UUID -> {
                    parseNetworkInfo(characteristic.value)
                }
            }
        }
    }

    private fun enableNotifications(gatt: BluetoothGatt, characteristicUuid: java.util.UUID) {
        val service = gatt.getService(GattServiceDefinitions.BLIND_ASSIST_SERVICE_UUID) ?: return
        val characteristic = service.getCharacteristic(characteristicUuid) ?: return
        
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(GattServiceDefinitions.CCCD_UUID) ?: return
        
        synchronized(descriptorWriteQueue) {
            descriptorWriteQueue.add(descriptor)
            if (!isWritingDescriptor) {
                writeNextDescriptor(gatt)
            }
        }
    }

    private fun writeNextDescriptor(gatt: BluetoothGatt) {
        val nextDescriptor = synchronized(descriptorWriteQueue) {
            if (descriptorWriteQueue.isEmpty()) {
                isWritingDescriptor = false
                null
            } else {
                isWritingDescriptor = true
                descriptorWriteQueue.poll()
            }
        }
        
        if (nextDescriptor != null) {
            nextDescriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val success = gatt.writeDescriptor(nextDescriptor)
            Log.d("BleConnectionManager", "[BLE] Writing descriptor for ${nextDescriptor.characteristic.uuid}, success: $success")
            if (!success) {
                writeNextDescriptor(gatt)
            }
        }
    }

    private fun parseNetworkInfo(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        Log.d("BleConnectionManager", "[BLE] Network state received")
        try {
            val stateByte = bytes[0].toInt()
            if (stateByte == 0) {
                _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.BleConnected
            } else if (stateByte == 1) {
                _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.WifiConnecting
            } else if (stateByte == 2) {
                if (bytes.size >= 4) {
                    val buffer = ByteBuffer.wrap(bytes, 1, bytes.size - 1).order(ByteOrder.LITTLE_ENDIAN)
                    val port = buffer.short.toInt() and 0xFFFF
                    val ipBytes = ByteArray(bytes.size - 3)
                    System.arraycopy(bytes, 3, ipBytes, 0, ipBytes.size)
                    val ip = String(ipBytes, Charsets.UTF_8).trim()
                    if (ip.isNotEmpty() && ip != "127.0.0.1") {
                        Log.d("BleConnectionManager", "[BLE] IP received: $ip")
                        _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.WifiConnected(ip, port)
                    } else {
                        _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.BleConnected
                    }
                } else {
                    _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.BleConnected
                }
            } else {
                _networkState.value = com.example.blindassistcompanion.domain.model.PiNetworkState.BleConnected
            }
        } catch (e: Exception) {
            Log.e("BleConnectionManager", "Failed to parse NetworkInfo", e)
        }
    }

    private fun parseTelemetry(bytes: ByteArray) {
        if (bytes.size < 16) return // Minimum payload size
        
        try {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val parsed = PiTelemetry(
                batteryPercent = buffer.get().toInt(),
                batteryVoltage = buffer.get().toFloat() / 10f, // Example encoding
                estimatedRuntimeMinutes = buffer.short.toInt(),
                cpuTemperature = buffer.get().toFloat() / 2f,
                uptimeSeconds = buffer.int.toLong(),
                cameraStatus = ComponentStatus.values()[buffer.get().toInt()],
                tofStatus = ComponentStatus.values()[buffer.get().toInt()],
                earbudStatus = ComponentStatus.values()[buffer.get().toInt()],
                aiEngineStatus = ComponentStatus.values()[buffer.get().toInt()],
                faceRecognitionStatus = ComponentStatus.values()[buffer.get().toInt()],
                inferenceFps = buffer.get().toFloat(),
                firmwareVersion = "1.0.0", // Mock parsing
                lastAlert = null
            )
            _telemetry.value = parsed
        } catch (e: Exception) {
            Log.e("BleConnectionManager", "Corrupted telemetry payload", e)
        }
    }

    private fun encodeCommand(command: DeviceCommand): ByteArray {
        return when (command) {
            DeviceCommand.StartWifi -> byteArrayOf(0x01)
            DeviceCommand.StopWifi -> byteArrayOf(0x02)
            DeviceCommand.StartSceneDescription -> byteArrayOf(0x03)
            DeviceCommand.StartFaceEnrollment -> byteArrayOf(0x04)
            DeviceCommand.RebootDevice -> byteArrayOf(0x05)
            DeviceCommand.ShutdownDevice -> byteArrayOf(0x06)
            DeviceCommand.TriggerSOS -> byteArrayOf(0x07)
            is DeviceCommand.ProvisionWifi -> {
                val prefix = byteArrayOf(0x08)
                val ssidBytes = command.ssid.toByteArray(Charsets.UTF_8)
                val pwdBytes = (command.password ?: "").toByteArray(Charsets.UTF_8)
                prefix + ssidBytes + byteArrayOf(0x00) + pwdBytes
            }
        }
    }
}
