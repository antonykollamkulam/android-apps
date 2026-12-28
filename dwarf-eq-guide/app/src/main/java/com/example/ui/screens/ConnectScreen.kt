package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.astro.AstronomyEngine
import com.example.ui.ObserverLocation
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ConnectScreen(
    observerLocation: ObserverLocation?,
    locationBusy: Boolean,
    detectedDeviceName: String?,
    onRefreshGps: () -> Unit,
    onSetManualLocation: (Double, Double) -> Unit,
    onDeviceDetected: (String) -> Unit,
    onStartAlignment: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val locationPermissions = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
    val blePermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
    }

    val locationPermState = rememberMultiplePermissionsState(locationPermissions)
    val blePermState = rememberMultiplePermissionsState(blePermissions)

    // Accept EITHER Fine or Coarse location so Android 12+ "Approximate" grant never traps the user
    val hasAnyLocationPerm = locationPermState.permissions.any {
        ContextCompat.checkSelfPermission(context, it.permission) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(hasAnyLocationPerm) {
        if (hasAnyLocationPerm && observerLocation == null) {
            onRefreshGps()
        }
    }

    var isScanningBle by remember { mutableStateOf(false) }
    var bleStatus by remember { mutableStateOf<String?>(null) }
    var showManualDialog by remember { mutableStateOf(false) }

    val effectiveLat = observerLocation?.latitude ?: 28.61
    val polar = remember(effectiveLat) { AstronomyEngine.polarTargetForLatitude(effectiveLat) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Dwarf 3 EQ Setup",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Set your equatorial wedge tilt, find True North/South, and plan tonight's live targets.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        // Card 1: Observer Location & Target Wedge Angle
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = "Location",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Observer Site & Wedge Angle",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (observerLocation != null) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Lat %.3f°, Lon %.3f° (%s)",
                            observerLocation.latitude,
                            observerLocation.longitude,
                            if (observerLocation.isManual) "Manual" else "GPS"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Target Wedge Tilt: %.1f°  •  Point %s (%s)",
                            polar.targetTiltDeg,
                            polar.compassDirection,
                            polar.guideStar
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text(
                        text = if (locationBusy) "Acquiring GPS fix..." else "Grant Location or enter your latitude manually for accurate wedge tilt and live target altitudes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                polar.lowLatitudeHint?.takeIf { observerLocation != null }?.let { hint ->
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!hasAnyLocationPerm) {
                        Button(
                            onClick = { locationPermState.launchMultiplePermissionRequest() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Use GPS")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRefreshGps,
                            enabled = !locationBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (locationBusy) "Updating..." else "Refresh GPS")
                        }
                    }
                    OutlinedButton(
                        onClick = { showManualDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Set Manually")
                    }
                }
            }
        }

        // Card 2: Optional Bluetooth Discovery (real BLE scan, never fakes connection)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (detectedDeviceName != null) Icons.Default.CheckCircle else Icons.Default.BluetoothSearching,
                            contentDescription = "Bluetooth",
                            tint = if (detectedDeviceName != null || isScanningBle) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detectedDeviceName ?: "Nearby Dwarf 3 (Optional)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = bleStatus ?: "Scan Bluetooth LE to verify your Dwarf 3 is powered on nearby, or start guided setup right away.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (!blePermState.allPermissionsGranted) {
                            blePermState.launchMultiplePermissionRequest()
                        } else if (!isScanningBle) {
                            isScanningBle = true
                            bleStatus = "Scanning for nearby Dwarf 3 BLE beacon (5s)..."
                            scope.launch {
                                val found = scanForDwarfBle(context)
                                isScanningBle = false
                                if (found != null) {
                                    onDeviceDetected(found)
                                    bleStatus = "Detected $found via Bluetooth LE. Control slewing/stacking in the official DWARFLAB app."
                                } else {
                                    bleStatus = "No Dwarf 3 BLE beacon heard nearby. You can still align using your phone's compass & inclinometer."
                                }
                            }
                        }
                    },
                    enabled = !isScanningBle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isScanningBle) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Scanning Bluetooth LE...")
                    } else {
                        Text("Scan for Dwarf 3 Beacon")
                    }
                }
            }
        }

        // Primary CTA — never blocked by Bluetooth or camera permissions
        Button(
            onClick = onStartAlignment,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("connect_button")
        ) {
            Icon(Icons.Default.Explore, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Start EQ Alignment Guide", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }

    if (showManualDialog) {
        ManualLocationDialog(
            initialLat = observerLocation?.latitude ?: 10.0,
            initialLon = observerLocation?.longitude ?: 76.3,
            onDismiss = { showManualDialog = false },
            onConfirm = { lat, lon ->
                onSetManualLocation(lat, lon)
                showManualDialog = false
            }
        )
    }
}

@Composable
private fun ManualLocationDialog(
    initialLat: Double,
    initialLon: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double) -> Unit
) {
    var latText by remember { mutableStateOf(String.format(Locale.US, "%.3f", initialLat)) }
    var lonText by remember { mutableStateOf(String.format(Locale.US, "%.3f", initialLon)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Observer Coordinates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it; error = null },
                    label = { Text("Latitude (-90 to +90, N positive)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = lonText,
                    onValueChange = { lonText = it; error = null },
                    label = { Text("Longitude (-180 to +180, E positive)") },
                    singleLine = true
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val lat = latText.trim().toDoubleOrNull()
                val lon = lonText.trim().toDoubleOrNull()
                if (lat == null || lat !in -90.0..90.0 || lon == null || lon !in -180.0..180.0) {
                    error = "Enter valid latitude (-90..90) and longitude (-180..180)."
                } else {
                    onConfirm(lat, lon)
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@SuppressLint("MissingPermission")
private suspend fun scanForDwarfBle(context: Context): String? {
    val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return null
    val adapter = btManager.adapter ?: return null
    if (!adapter.isEnabled) return null
    val scanner = adapter.bluetoothLeScanner ?: return null

    var foundName: String? = null
    val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val name = result?.device?.name ?: result?.scanRecord?.deviceName ?: return
            if (name.contains("DWARF", ignoreCase = true)) {
                foundName = name
            }
        }
    }
    return try {
        scanner.startScan(callback)
        repeat(25) {
            if (foundName != null) return foundName
            delay(200)
        }
        foundName
    } catch (_: Exception) {
        null
    } finally {
        runCatching { scanner.stopScan(callback) }
    }
}
