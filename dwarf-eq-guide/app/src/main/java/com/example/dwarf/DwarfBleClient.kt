package com.example.dwarf

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID

data class DwarfBleDiscovery(
    val deviceName: String,
    val address: String,
    val wifiSsid: String = "",
    val wifiModeLabel: String = "",
    val ipAddress: String = ""
)

/**
 * Real Bluetooth LE discovery + GATT config query for Dwarf 3.
 * Queries ReqGetconfig (cmd=1) on characteristic 00009999-... to read the telescope's
 * active Wi-Fi SSID and IP address (AP or STA) automatically.
 */
object DwarfBleClient {

    private val CHAR_UUID = UUID.fromString(DwarfProtocol.BLE_CHARACTERISTIC_UUID)
    private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val SERVICE_UUIDS = DwarfProtocol.BLE_SERVICE_UUIDS.map { UUID.fromString(it) }.toSet()

    @SuppressLint("MissingPermission")
    suspend fun discoverAndReadConfig(
        context: Context,
        blePassword: String = DwarfProtocol.DEFAULT_BLE_PASSWORD
    ): Result<DwarfBleDiscovery> {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: return Result.failure(IllegalStateException("Bluetooth is not available on this device."))
        val adapter = btManager.adapter
            ?: return Result.failure(IllegalStateException("Bluetooth adapter not found."))
        if (!adapter.isEnabled) {
            return Result.failure(IllegalStateException("Turn on Bluetooth to discover your Dwarf 3."))
        }
        val scanner = adapter.bluetoothLeScanner
            ?: return Result.failure(IllegalStateException("Bluetooth LE scanner unavailable."))

        val foundDevice = CompletableDeferred<Pair<BluetoothDevice, String>>()
        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val dev = result?.device ?: return
                val name = dev.name ?: result.scanRecord?.deviceName ?: ""
                val uuids = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
                val isDwarf = name.contains("DWARF", ignoreCase = true) || uuids.any { it in SERVICE_UUIDS }
                if (isDwarf && !foundDevice.isCompleted) {
                    foundDevice.complete(dev to (name.ifBlank { "DWARF 3" }))
                }
            }
        }

        val pair = try {
            scanner.startScan(scanCallback)
            withTimeoutOrNull(6_000L) { foundDevice.await() }
        } catch (e: Exception) {
            return Result.failure(IllegalStateException("BLE scan failed: ${e.message}"))
        } finally {
            runCatching { scanner.stopScan(scanCallback) }
        } ?: return Result.failure(IllegalStateException("No Dwarf 3 BLE beacon found nearby. Make sure Dwarf 3 is powered on."))

        val (device, devName) = pair
        // Try reading Wi-Fi IP/SSID via GATT ReqGetconfig; if GATT times out, still return discovered device
        val config = queryConfigViaGatt(context, device, blePassword)
        return Result.success(
            DwarfBleDiscovery(
                deviceName = devName,
                address = device.address ?: "",
                wifiSsid = config?.ssid.orEmpty(),
                wifiModeLabel = config?.modeLabel.orEmpty(),
                ipAddress = config?.ip.orEmpty()
            )
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun queryConfigViaGatt(
        context: Context,
        device: BluetoothDevice,
        blePassword: String
    ): DwarfProtocol.BleConfigResult? {
        val resultDeferred = CompletableDeferred<DwarfProtocol.BleConfigResult?>()
        val rxBuf = ByteArrayOutputStream()
        var gattRef: BluetoothGatt? = null

        val gattCallback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.requestMtu(247)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED && !resultDeferred.isCompleted) {
                    resultDeferred.complete(null)
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                val char = gatt.services
                    .asSequence()
                    .flatMap { it.characteristics.asSequence() }
                    .firstOrNull { it.uuid == CHAR_UUID }
                if (char == null) {
                    if (!resultDeferred.isCompleted) resultDeferred.complete(null)
                    return
                }
                gatt.setCharacteristicNotification(char, true)
                val cccd = char.getDescriptor(CCCD_UUID)
                if (cccd != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                } else {
                    writeGetConfig(gatt, char, blePassword)
                }
            }

            override fun onDescriptorWrite(
                gatt: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int
            ) {
                val char = descriptor.characteristic ?: return
                writeGetConfig(gatt, char, blePassword)
            }

            @Deprecated("Required for API < 33")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                handleChunk(value)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                handleChunk(value)
            }

            private fun handleChunk(chunk: ByteArray) {
                rxBuf.write(chunk)
                val parsed = DwarfProtocol.parseBleGetConfigFrame(rxBuf.toByteArray())
                if (parsed != null && !resultDeferred.isCompleted) {
                    resultDeferred.complete(parsed)
                }
            }
        }

        return try {
            gattRef = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            withTimeoutOrNull(7_000L) { resultDeferred.await() }
        } catch (_: Exception) {
            null
        } finally {
            delay(100)
            runCatching { gattRef?.disconnect() }
            runCatching { gattRef?.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeGetConfig(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        blePassword: String
    ) {
        val frame = DwarfProtocol.buildBleGetConfigFrame(blePassword = blePassword)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            char.value = frame
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }
    }
}
