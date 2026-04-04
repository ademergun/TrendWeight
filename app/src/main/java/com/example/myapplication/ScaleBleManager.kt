package com.example.myapplication

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

@SuppressLint("MissingPermission")
class ScaleBleManager(private val context: Context) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter = bluetoothManager.adapter
    private val bleScanner = bluetoothAdapter?.bluetoothLeScanner

    private var bluetoothGatt: BluetoothGatt? = null

    private val _connectionState = MutableStateFlow("Disconnected")
    val connectionState: StateFlow<String> = _connectionState

    private val _weightData = MutableStateFlow("0.0 kg")
    val weightData: StateFlow<String> = _weightData

    private val _isLbs = MutableStateFlow(false)
    val isLbs: StateFlow<Boolean> = _isLbs

    private val _bodyMetrics = MutableStateFlow(BodyMetrics())
    val bodyMetrics: StateFlow<BodyMetrics> = _bodyMetrics

    private val _rawHex = MutableStateFlow("-")
    val rawHex: StateFlow<String> = _rawHex

    private var lastWeightKg = 0.0f

    private val CLIENT_CHARACTERISTIC_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    data class BodyMetrics(
        val fatPercentage: String = "--",
        val muscleMass: String = "--",
        val impedance: Int = 0
    )

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val deviceName = device.name ?: result.scanRecord?.deviceName
            if (deviceName != null && (deviceName.contains("Scale", ignoreCase = true) || deviceName.contains("BIA", ignoreCase = true))) {
                stopScan()
                connectToDevice(device)
            }
        }
    }

    fun startScan() {
        if (bleScanner == null) return
        _connectionState.value = "Scanning..."
        bleScanner.startScan(scanCallback)
    }

    private fun stopScan() {
        bleScanner?.stopScan(scanCallback)
    }

    private fun connectToDevice(device: BluetoothDevice) {
        _connectionState.value = "Connecting..."
        bluetoothGatt = device.connectGatt(context, false, gattCallback)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _connectionState.value = "Connected"
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _connectionState.value = "Disconnected"
                bluetoothGatt = null
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                for (service in gatt.services) {
                    for (characteristic in service.characteristics) {
                        if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 ||
                            characteristic.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) {
                            enableNotifications(gatt, characteristic)
                        }
                    }
                }
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            handleRawData(value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            handleRawData(characteristic.value)
        }
    }

    fun toggleUnit() {
        _isLbs.value = !_isLbs.value
        updateDisplayWeight()
    }

    private fun handleRawData(value: ByteArray) {
        val hexString = value.joinToString("") { "%02x".format(it) }
        _rawHex.value = hexString

        if (value.size >= 8 && (value[0].toInt() and 0xFF) == 0xAC) {
            val wHigh = value[4].toInt() and 0xFF
            val wLow = value[5].toInt() and 0xFF
            val weightRaw = (wHigh shl 8) or wLow

            // DETECT UNIT FROM SCALE: Byte 2 or 3 often indicates the unit mode
            // If raw weight is significantly higher (like your 64484), it's in lbs mode.
            if (weightRaw > 40000) { 
                // Divisor for LBS mode to get KG (64484 / 129.7kg = ~497.1)
                lastWeightKg = weightRaw / 497.1f
            } else {
                // Divisor for KG mode (31654 / 97.2kg = 325.65)
                lastWeightKg = weightRaw / 325.65f
            }

            val iHigh = value[6].toInt() and 0xFF
            val iLow = value[7].toInt() and 0xFF
            val impedance = (iHigh shl 8) or iLow

            Log.d("BLE_DATA", "RawWeight: $weightRaw | Result: $lastWeightKg kg | Impedance: $impedance")

            if (lastWeightKg > 5.0) {
                updateDisplayWeight()

                if (impedance > 100) {
                    val fat = calculateFat(lastWeightKg, impedance, 178, 43, true)
                    _bodyMetrics.value = BodyMetrics(
                        fatPercentage = "%.1f%%".format(fat),
                        muscleMass = formatWeight(lastWeightKg * (1 - fat / 100) * 0.75f),
                        impedance = impedance
                    )
                }
            }
        }
    }

    private fun updateDisplayWeight() {
        _weightData.value = formatWeight(lastWeightKg)
    }

    private fun formatWeight(kg: Float): String {
        return if (_isLbs.value) {
            "%.1f lbs".format(kg * 2.20462f)
        } else {
            "%.1f kg".format(kg)
        }
    }

    private fun calculateFat(weight: Float, impedance: Int, height: Int, age: Int, isMale: Boolean): Float {
        val bmi = weight / ((height / 100f) * (height / 100f))
        val sex = if (isMale) 1 else 0
        val fat = (1.20 * bmi) + (0.23 * age) - (10.8 * sex) - 5.4
        return fat.toFloat().coerceIn(5f, 50f)
    }

    private fun enableNotifications(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG)
        if (descriptor != null) {
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            gatt.writeDescriptor(descriptor)
        }
    }

    fun disconnect() {
        stopScan()
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        _connectionState.value = "Disconnected"
    }
}
