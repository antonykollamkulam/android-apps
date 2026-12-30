package app.dwarf3scheduler.net

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import app.dwarf3scheduler.core.ProtoWire
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID

data class BleDiscoveryResult(
    val ok: Boolean,
    val deviceName: String = "",
    val ip: String = "",
    val ssid: String = "",
    val error: String? = null
)

/**
 * Discovers a nearby DWARF 3 over Bluetooth LE and queries its Wi-Fi IP via ResGetconfig (cmd = 1),
 * reusing the verified BLE framing from Dwarf EQ Guide.
 */
class DwarfBleScanner(private val context: Context) {
    private val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val charUuid = UUID.fromString(ProtoWire.BLE_CHARACTERISTIC_UUID)
    private val serviceUuids = ProtoWire.BLE_SERVICE_UUIDS.map { UUID.fromString(it) }

    @SuppressLint("MissingPermission")
    suspend fun discoverDwarfIp(timeoutMs: Long = 12_000L): BleDiscoveryResult = withContext(Dispatchers.IO) {
        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: return@withContext BleDiscoveryResult(ok = false, error = "Bluetooth not available on this device.")
        val adapter: BluetoothAdapter = btMgr.adapter
            ?: return@withContext BleDiscoveryResult(ok = false, error = "Bluetooth adapter not found.")
        if (!adapter.isEnabled) {
            return@withContext BleDiscoveryResult(ok = false, error = "Turn on Bluetooth to scan for your DWARF 3.")
        }
        val scanner = adapter.bluetoothLeScanner
            ?: return@withContext BleDiscoveryResult(ok = false, error = "BLE scanner unavailable.")

        val foundDevice = CompletableDeferred<Pair<BluetoothDevice, String>>()
        val scanCb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.device.name ?: result.scanRecord?.deviceName ?: ""
                val svcUuids = result.scanRecord?.serviceUuids.orEmpty().map { it.uuid }
                val matchesName = name.contains("DWARF", ignoreCase = true)
                val matchesUuid = svcUuids.any { it in serviceUuids }
                if (matchesName || matchesUuid) {
                    if (!foundDevice.isCompleted) {
                        foundDevice.complete(result.device to name.ifBlank { "DWARF 3" })
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                if (!foundDevice.isCompleted) {
                    foundDevice.completeExceptionally(IllegalStateException("BLE scan failed (code $errorCode)"))
                }
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val devicePair: Pair<BluetoothDevice, String>? = try {
            scanner.startScan(null, settings, scanCb)
            withTimeoutOrNull(timeoutMs / 2) { foundDevice.await() }
        } catch (e: Exception) {
            return@withContext BleDiscoveryResult(ok = false, error = "BLE scan error: ${e.message}")
        } finally {
            try { scanner.stopScan(scanCb) } catch (_: Exception) {}
        }

        if (devicePair == null) {
            return@withContext BleDiscoveryResult(
                ok = false,
                error = "No DWARF 3 found over BLE. Make sure it is powered on and nearby, or enter the IP directly."
            )
        }

        val (device, devName) = devicePair
        queryWifiConfigOverGatt(device, devName, timeoutMs / 2)
    }

    @SuppressLint("MissingPermission")
    private suspend fun queryWifiConfigOverGatt(
        device: BluetoothDevice,
        deviceName: String,
        timeoutMs: Long
    ): BleDiscoveryResult {
        val resultDeferred = CompletableDeferred<BleDiscoveryResult>()
        val rxBuf = ByteArrayOutputStream()
        var gattRef: BluetoothGatt? = null

        val gattCb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED && !resultDeferred.isCompleted) {
                    resultDeferred.complete(
                        BleDiscoveryResult(ok = false, deviceName = deviceName, error = "BLE disconnected before reading IP.")
                    )
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    resultDeferred.complete(BleDiscoveryResult(ok = false, deviceName = deviceName, error = "BLE service discovery failed."))
                    return
                }
                val ch = serviceUuids.firstNotNullOfOrNull { su -> gatt.getService(su)?.getCharacteristic(charUuid) }
                    ?: gatt.services.firstNotNullOfOrNull { it.getCharacteristic(charUuid) }
                if (ch == null) {
                    resultDeferred.complete(BleDiscoveryResult(ok = false, deviceName = deviceName, error = "DWARF BLE characteristic not found."))
                    return
                }
                gatt.setCharacteristicNotification(ch, true)
                val desc = ch.getDescriptor(cccdUuid)
                if (desc != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(desc)
                    }
                } else {
                    writeGetConfig(gatt, ch)
                }
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                writeGetConfig(gatt, descriptor.characteristic)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                handleIncomingBytes(value)
            }

            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                characteristic.value?.let { handleIncomingBytes(it) }
            }

            private fun handleIncomingBytes(chunk: ByteArray) {
                synchronized(rxBuf) {
                    rxBuf.write(chunk)
                    val parsed = ProtoWire.parseBleGetConfigFrame(rxBuf.toByteArray())
                    if (parsed != null && !resultDeferred.isCompleted) {
                        if (parsed.ip.isNotBlank()) {
                            resultDeferred.complete(
                                BleDiscoveryResult(
                                    ok = true,
                                    deviceName = deviceName,
                                    ip = parsed.ip,
                                    ssid = parsed.ssid
                                )
                            )
                        } else {
                            resultDeferred.complete(
                                BleDiscoveryResult(
                                    ok = false,
                                    deviceName = deviceName,
                                    ssid = parsed.ssid,
                                    error = "DWARF 3 found via BLE, but it reported no Wi-Fi IP yet (connect it to Wi-Fi in DwarfLab)."
                                )
                            )
                        }
                    }
                }
            }

            private fun writeGetConfig(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic) {
                val frame = ProtoWire.buildBleGetConfigFrame()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(ch, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                } else {
                    @Suppress("DEPRECATION")
                    ch.value = frame
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(ch)
                }
            }
        }

        return try {
            gattRef = device.connectGatt(context, false, gattCb, BluetoothDevice.TRANSPORT_LE)
            withTimeoutOrNull(timeoutMs) { resultDeferred.await() }
                ?: BleDiscoveryResult(ok = false, deviceName = deviceName, error = "Timed out reading Wi-Fi IP from $deviceName over BLE.")
        } catch (e: Exception) {
            BleDiscoveryResult(ok = false, deviceName = deviceName, error = "BLE GATT error: ${e.message}")
        } finally {
            try { gattRef?.close() } catch (_: Exception) {}
        }
    }
}
