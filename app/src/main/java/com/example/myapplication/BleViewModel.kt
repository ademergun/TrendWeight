package com.example.myapplication

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow

class BleViewModel(application: Application) : AndroidViewModel(application) {
    private val bleManager = ScaleBleManager(application)

    val connectionState: StateFlow<String> = bleManager.connectionState
    val weightData: StateFlow<String> = bleManager.weightData
    val bodyMetrics: StateFlow<ScaleBleManager.BodyMetrics> = bleManager.bodyMetrics
    val rawHex: StateFlow<String> = bleManager.rawHex
    val isLbs: StateFlow<Boolean> = bleManager.isLbs

    fun startScanning() {
        bleManager.startScan()
    }

    fun toggleUnit() {
        bleManager.toggleUnit()
    }

    override fun onCleared() {
        super.onCleared()
        bleManager.disconnect()
    }
}
