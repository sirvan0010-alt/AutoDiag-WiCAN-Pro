package com.autodiag.wican.wican

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BleGattCharacteristicInfo(
    val uuid: String,
    val readable: Boolean,
    val writable: Boolean,
    val notifiable: Boolean,
    val indicatable: Boolean
)

data class BleGattServiceInfo(
    val uuid: String,
    val isPrimary: Boolean,
    val characteristics: List<BleGattCharacteristicInfo>
)

sealed interface BleGattState {
    data object Idle : BleGattState
    data object Connecting : BleGattState
    data object DiscoveringServices : BleGattState
    data class Connected(
        val address: String,
        val deviceName: String?,
        val services: List<BleGattServiceInfo>
    ) : BleGattState
    data class Error(val message: String) : BleGattState
}

/**
 * Read-only BLE GATT inspection.
 *
 * It connects and discovers the GATT database, but never pairs explicitly,
 * reads/writes characteristics or descriptors, subscribes to notifications,
 * consumes HID reports, or triggers vehicle actions.
 */
class AndroidBleHidGattClient(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(BluetoothManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow<BleGattState>(BleGattState.Idle)
    val state: StateFlow<BleGattState> = mutableState.asStateFlow()

    private var activeGatt: BluetoothGatt? = null
    private var generation = 0

    private val timeoutRunnable = Runnable {
        if (mutableState.value == BleGattState.Connecting ||
            mutableState.value == BleGattState.DiscoveringServices
        ) {
            closeActiveGatt()
            mutableState.value = BleGattState.Error("BLE spojení nebo načtení služeb vypršelo")
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        disconnect()
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            mutableState.value = BleGattState.Error("Bluetooth není dostupný nebo není zapnutý")
            return
        }

        val token = generation
        try {
            val device = adapter.getRemoteDevice(address)
            mutableState.value = BleGattState.Connecting
            mainHandler.postDelayed(timeoutRunnable, GATT_TIMEOUT_MS)

            val callback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    mainHandler.post {
                        if (token != generation || activeGatt !== gatt) return@post
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            fail(gatt, "BLE spojení selhalo (stav $status)")
                        } else if (newState == BluetoothProfile.STATE_CONNECTED) {
                            mutableState.value = BleGattState.DiscoveringServices
                            val started = try {
                                gatt.discoverServices()
                            } catch (_: SecurityException) {
                                false
                            } catch (_: RuntimeException) {
                                false
                            }
                            if (!started) fail(gatt, "Nelze zahájit zjišťování BLE služeb")
                        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                            mainHandler.removeCallbacks(timeoutRunnable)
                            closeGatt(gatt)
                            activeGatt = null
                            mutableState.value = BleGattState.Error("BLE zařízení odpojilo spojení")
                        }
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    mainHandler.post {
                        if (token != generation || activeGatt !== gatt) return@post
                        mainHandler.removeCallbacks(timeoutRunnable)
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            fail(gatt, "Načtení BLE služeb selhalo (stav $status)")
                            return@post
                        }
                        val services = gatt.services.orEmpty().map { service ->
                            BleGattServiceInfo(
                                uuid = service.uuid.toString(),
                                isPrimary = service.type == BluetoothGattService.SERVICE_TYPE_PRIMARY,
                                characteristics = service.characteristics.orEmpty().map { characteristic ->
                                    val properties = characteristic.properties
                                    BleGattCharacteristicInfo(
                                        uuid = characteristic.uuid.toString(),
                                        readable = properties and BluetoothGattCharacteristic.PROPERTY_READ != 0,
                                        writable = properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                                        notifiable = properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0,
                                        indicatable = properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
                                    )
                                }
                            )
                        }
                        mutableState.value = BleGattState.Connected(
                            address = gatt.device.address,
                            deviceName = runCatching { gatt.device.name }.getOrNull(),
                            services = services
                        )
                    }
                }
            }

            val gatt = device.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (gatt == null) {
                mainHandler.removeCallbacks(timeoutRunnable)
                mutableState.value = BleGattState.Error("Android nevrátil BLE GATT spojení")
            } else {
                activeGatt = gatt
            }
        } catch (_: SecurityException) {
            mainHandler.removeCallbacks(timeoutRunnable)
            mutableState.value = BleGattState.Error("Chybí oprávnění Bluetooth")
        } catch (error: IllegalArgumentException) {
            mainHandler.removeCallbacks(timeoutRunnable)
            mutableState.value = BleGattState.Error("Neplatná BLE adresa: ${error.message ?: "neznámá chyba"}")
        } catch (error: RuntimeException) {
            mainHandler.removeCallbacks(timeoutRunnable)
            mutableState.value = BleGattState.Error(error.message ?: "BLE spojení nelze zahájit")
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        generation++
        mainHandler.removeCallbacks(timeoutRunnable)
        closeActiveGatt()
        mutableState.value = BleGattState.Idle
    }

    @SuppressLint("MissingPermission")
    private fun fail(gatt: BluetoothGatt, message: String) {
        mainHandler.removeCallbacks(timeoutRunnable)
        closeGatt(gatt)
        if (activeGatt === gatt) activeGatt = null
        mutableState.value = BleGattState.Error(message)
    }

    @SuppressLint("MissingPermission")
    private fun closeActiveGatt() {
        activeGatt?.let(::closeGatt)
        activeGatt = null
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt(gatt: BluetoothGatt) {
        runCatching { gatt.disconnect() }
        runCatching { gatt.close() }
    }

    companion object {
        private const val GATT_TIMEOUT_MS = 20_000L
    }
}
