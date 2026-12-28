package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.astro.AstronomyEngine
import com.example.dwarf.ConnectionPhase
import com.example.dwarf.DwarfBleClient
import com.example.dwarf.DwarfBleDiscovery
import com.example.dwarf.DwarfLiveState
import com.example.dwarf.DwarfProtocol
import com.example.ui.ObserverLocation
import com.example.ui.theme.SuccessGreen
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ConnectScreen(
    observerLocation: ObserverLocation?,
    locationBusy: Boolean,
    bleDiscovery: DwarfBleDiscovery?,
    dwarfState: DwarfLiveState,
    onRefreshGps: () -> Unit,
    onOpenManualLocation: () -> Unit,
    onBleDiscovered: (DwarfBleDiscovery) -> Unit,
    onConnectWs: (String) -> Unit,
    onDisconnectWs: () -> Unit,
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

    val hasAnyLocationPerm = locationPermState.permissions.any { it.status.isGranted }

    LaunchedEffect(hasAnyLocationPerm) {
        if (hasAnyLocationPerm && observerLocation == null) {
            onRefreshGps()
        }
    }

    var isScanningBle by remember { mutableStateOf(false) }
    var bleStatus by remember { mutableStateOf<String?>(null) }
    var hostInput by remember { mutableStateOf(dwarfState.host) }

    LaunchedEffect(bleDiscovery?.ipAddress) {
        val discoveredIp = bleDiscovery?.ipAddress
        if (!discoveredIp.isNullOrBlank()) {
            hostInput = discoveredIp
        }
    }

    val polar = remember(observerLocation?.latitude) {
        observerLocation?.let { AstronomyEngine.polarTargetForLatitude(it.latitude) }
    }
    val isConnected = dwarfState.phase == ConnectionPhase.CONNECTED
    val isConnecting = dwarfState.phase == ConnectionPhase.CONNECTING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Dwarf 3 Setup",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Connect directly to your Dwarf 3 over Wi-Fi/BLE for live EQ plate solving and DSO GoTo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        // Card 1: Real Dwarf 3 Wi-Fi WebSocket Connection + BLE IP Discovery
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
                            imageVector = if (isConnected) Icons.Default.CheckCircle else Icons.Default.Wifi,
                            contentDescription = "Dwarf 3 Connection",
                            tint = if (isConnected) SuccessGreen else MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isConnected) "Connected to Dwarf 3" else "Connect to Dwarf 3",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = dwarfState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (dwarfState.phase == ConnectionPhase.ERROR) MaterialTheme.colorScheme.error
                            else if (isConnected) SuccessGreen
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isConnected) {
                    val details = buildList {
                        dwarfState.batteryPercent?.let { add("Battery: $it%") }
                        when (dwarfState.bodyMode) {
                            DwarfProtocol.BodyMode.EQ_MODE -> add("Mount: EQ Mode")
                            DwarfProtocol.BodyMode.AZI_MODE -> add("Mount: Alt-Az Mode")
                            else -> {}
                        }
                        add("WS: ${dwarfState.host}:9900")
                    }.joinToString("  •  ")
                    Text(
                        text = details,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = { Text("Dwarf 3 IP (AP default: 192.168.88.1)") },
                    singleLine = true,
                    enabled = !isConnected && !isConnecting,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Tip: Connect your phone to Dwarf 3 Wi-Fi (DWARF_XXXXXX) for 192.168.88.1, or tap BLE Scan if Dwarf 3 is on your home Wi-Fi (STA mode).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                bleStatus?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (!blePermState.allPermissionsGranted) {
                                blePermState.launchMultiplePermissionRequest()
                            } else if (!isScanningBle) {
                                isScanningBle = true
                                bleStatus = "Scanning BLE & querying Dwarf 3 Wi-Fi config..."
                                scope.launch {
                                    val res = DwarfBleClient.discoverAndReadConfig(context)
                                    isScanningBle = false
                                    res.onSuccess { info ->
                                        onBleDiscovered(info)
                                        bleStatus = buildString {
                                            append("Found ${info.deviceName}")
                                            if (info.wifiSsid.isNotBlank()) append(" • Wi-Fi: ${info.wifiSsid} (${info.wifiModeLabel})")
                                            if (info.ipAddress.isNotBlank()) append(" • IP: ${info.ipAddress}")
                                            else append(" • Use 192.168.88.1 on Dwarf Wi-Fi")
                                        }
                                    }.onFailure { err ->
                                        bleStatus = err.message
                                    }
                                }
                            }
                        },
                        enabled = !isScanningBle,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        if (isScanningBle) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("BLE Scan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (isConnected || isConnecting) {
                        OutlinedButton(
                            onClick = onDisconnectWs,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text("Disconnect", maxLines = 1)
                        }
                    } else {
                        Button(
                            onClick = { onConnectWs(hostInput) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text("Connect Wi-Fi", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Card 2: Observer Site & Target Wedge Angle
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
                        tint = if (observerLocation != null) SuccessGreen else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Observer Site & Wedge Angle",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (observerLocation != null && polar != null) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Lat %.4f°, Lon %.4f° (%s)",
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
                    polar.lowLatitudeHint?.let { hint ->
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                } else {
                    Text(
                        text = if (locationBusy) "Acquiring GPS fix..."
                        else "Location not set yet. Tap Use GPS or Set Manually — required for accurate wedge tilt and Dwarf 3 EQ plate solving.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!hasAnyLocationPerm) {
                        Button(
                            onClick = { locationPermState.launchMultiplePermissionRequest() },
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text("Use GPS", maxLines = 1)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRefreshGps,
                            enabled = !locationBusy,
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text(if (locationBusy) "Updating..." else "Refresh GPS", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenManualLocation,
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text("Set Manually", maxLines = 1)
                    }
                }
            }
        }

        // Primary CTA
        Button(
            onClick = onStartAlignment,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("connect_button")
        ) {
            Icon(Icons.Default.Explore, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isConnected) "Go to Live Dwarf 3 EQ Alignment" else "Start EQ Alignment Guide",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ManualLocationDialog(
    initialLat: Double?,
    initialLon: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double) -> Unit
) {
    var latText by remember {
        mutableStateOf(initialLat?.let { String.format(Locale.US, "%.4f", it) } ?: "")
    }
    var lonText by remember {
        mutableStateOf(initialLon?.let { String.format(Locale.US, "%.4f", it) } ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Observer Coordinates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter your observing site latitude and longitude (decimal degrees).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it; error = null },
                    label = { Text("Latitude (e.g. 9.5000, N positive)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = lonText,
                    onValueChange = { lonText = it; error = null },
                    label = { Text("Longitude (e.g. 76.8000, E positive)") },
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

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun LocationRequiredCard(
    reason: String,
    locationBusy: Boolean,
    onRefreshGps: () -> Unit,
    onOpenManualLocation: () -> Unit
) {
    val locationPermState = rememberMultiplePermissionsState(
        listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )
    val hasAnyLocationPerm = locationPermState.permissions.any { it.status.isGranted }

    LaunchedEffect(hasAnyLocationPerm) {
        if (hasAnyLocationPerm) onRefreshGps()
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = "Location Required",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = "Your Location Is Required",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (locationBusy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Acquiring GPS fix...", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (hasAnyLocationPerm) onRefreshGps()
                        else locationPermState.launchMultiplePermissionRequest()
                    },
                    enabled = !locationBusy,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text(if (hasAnyLocationPerm) "Get GPS Fix" else "Use GPS", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenManualLocation,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Set Manually", maxLines = 1)
                }
            }
        }
    }
}
