package com.autodiag.wican.wican

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BleDiscoveredDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val advertisesHidService: Boolean
)

sealed interface BleScanState {
    data object Idle : BleScanState
    data object Scanning : BleScanState
    data object Complete : BleScanState
    data class Error(val message: String) : BleScanState
}

/**
 * BLE discovery only. It never connects, bonds, reads GATT characteristics,
 * sends HID reports, or triggers vehicle actions.
 */
class AndroidBleHidScanner(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(BluetoothManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val mutableDevices = MutableStateFlow<List<BleDiscoveredDevice>>(emptyList())
    private val mutableState = MutableStateFlow<BleScanState>(BleScanState.Idle)
    val devices: StateFlow<List<BleDiscoveredDevice>> = mutableDevices.asStateFlow()
    val state: StateFlow<BleScanState> = mutableState.asStateFlow()

    private val stopRunnable = Runnable { stop(markComplete = true) }
    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord
            val device = BleDiscoveredDevice(
                address = result.device.address,
                name = record?.deviceName ?: runCatching { result.device.name }.getOrNull(),
                rssi = result.rssi,
                advertisesHidService = record?.serviceUuids?.any {
                    it.uuid.toString().equals(HID_SERVICE_UUID, ignoreCase = true)
                } == true
            )
            mutableDevices.value = (mutableDevices.value.filterNot { it.address == device.address } + device)
                .sortedWith(compareByDescending<BleDiscoveredDevice> { it.advertisesHidService }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            handler.removeCallbacks(stopRunnable)
            mutableState.value = BleScanState.Error("BLE scan selhal (kód $errorCode)")
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        stop(markComplete = false)
        val adapter = bluetoothManager?.adapter
        if (adapter == null) {
            mutableState.value = BleScanState.Error("Bluetooth není na tomto zařízení dostupný")
            return
        }
        if (!adapter.isEnabled) {
            mutableState.value = BleScanState.Error("Zapněte Bluetooth v nastavení Androidu")
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            mutableState.value = BleScanState.Error("BLE scanner není dostupný")
            return
        }
        mutableDevices.value = emptyList()
        try {
            scanner.startScan(callback)
            mutableState.value = BleScanState.Scanning
            handler.postDelayed(stopRunnable, SCAN_DURATION_MS)
        } catch (_: SecurityException) {
            mutableState.value = BleScanState.Error("Chybí oprávnění Bluetooth")
        } catch (error: RuntimeException) {
            mutableState.value = BleScanState.Error(error.message ?: "BLE scan nelze spustit")
        }
    }

    @SuppressLint("MissingPermission")
    fun stop(markComplete: Boolean = false) {
        handler.removeCallbacks(stopRunnable)
        runCatching { bluetoothManager?.adapter?.bluetoothLeScanner?.stopScan(callback) }
        if (mutableState.value == BleScanState.Scanning) {
            mutableState.value = if (markComplete) BleScanState.Complete else BleScanState.Idle
        }
    }

    companion object {
        const val HID_SERVICE_UUID = "00001812-0000-1000-8000-00805f9b34fb"
        private const val SCAN_DURATION_MS = 12_000L
    }
}
