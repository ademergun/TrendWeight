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
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

@SuppressLint("MissingPermission")
class ScaleBleManager(private val context: Context) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter = bluetoothManager?.adapter
    private val bleScanner = bluetoothAdapter?.bluetoothLeScanner

    private var bluetoothGatt: BluetoothGatt? = null

    private val _connectionState = MutableStateFlow("Disconnected")
    val connectionState: StateFlow<String> = _connectionState

    private val _weightGrams = MutableStateFlow(0f)
    val weightGrams: StateFlow<Float> = _weightGrams

    private val _rawHex = MutableStateFlow("-")
    val rawHex: StateFlow<String> = _rawHex

    private val CLIENT_CHARACTERISTIC_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Serialize descriptor writes — calling multiple writeDescriptor() simultaneously causes failures
    private val descriptorWriteQueue = ConcurrentLinkedQueue<Pair<BluetoothGatt, BluetoothGattDescriptor>>()
    private var isWritingDescriptor = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val deviceName = device.name ?: result.scanRecord?.deviceName
            if (deviceName != null && (deviceName.contains("Scale", ignoreCase = true) || deviceName.contains("BIA", ignoreCase = true))) {
                stopScan()
                connectToDevice(device)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e("BLE", "Scan failed: $errorCode")
            _connectionState.value = "Scan Failed ($errorCode)"
        }
    }

    private val scanTimeoutHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val scanTimeoutMs = 20_000L

    fun startScan() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            _connectionState.value = "Enable Bluetooth first"
            return
        }
        if (bleScanner == null) {
            _connectionState.value = "Scanner unavailable"
            return
        }
        _connectionState.value = "Scanning..."
        bleScanner.startScan(scanCallback)

        // Auto-stop after 20 seconds if no scale found
        scanTimeoutHandler.removeCallbacksAndMessages(null)
        scanTimeoutHandler.postDelayed({
            if (_connectionState.value == "Scanning...") {
                stopScan()
                _connectionState.value = "No scale found — tap to retry"
            }
        }, scanTimeoutMs)
    }

    private fun stopScan() {
        scanTimeoutHandler.removeCallbacksAndMessages(null)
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
                            enqueueDescriptorWrite(gatt, characteristic)
                        }
                    }
                }
                processNextDescriptorWrite()
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            isWritingDescriptor = false
            processNextDescriptorWrite()
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            handleRawData(value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            handleRawData(characteristic.value)
        }
    }

    private fun enqueueDescriptorWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG) ?: return
        descriptorWriteQueue.add(Pair(gatt, descriptor))
    }

    private fun processNextDescriptorWrite() {
        if (isWritingDescriptor) return
        val next = descriptorWriteQueue.poll() ?: return
        isWritingDescriptor = true
        val (gatt, descriptor) = next
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(descriptor)
        }
    }

    private fun handleRawData(value: ByteArray) {
        val hexString = value.joinToString("") { "%02x".format(it) }
        _rawHex.value = hexString

        if (value.size >= 6 && (value[0].toInt() and 0xFF) == 0xAC) {
            val wHigh = value[4].toInt() and 0xFF
            val wLow = value[5].toInt() and 0xFF
            val weightRaw = (wHigh shl 8) or wLow
            val weightKg = weightRaw / 338.2f
            _weightGrams.value = weightKg * 1000f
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
