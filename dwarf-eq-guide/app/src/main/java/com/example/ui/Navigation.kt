package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.BuildConfig
import com.example.astro.CelestialObject
import com.example.dwarf.ConnectionPhase
import com.example.dwarf.DwarfBleDiscovery
import com.example.dwarf.DwarfProtocol
import com.example.dwarf.DwarfWsClient
import com.example.net.AppUpdater
import com.example.net.UpdateState
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.EQAlignmentScreen
import com.example.ui.screens.ManualLocationDialog
import com.example.ui.screens.TrackingScreen
import com.example.ui.theme.SuccessGreen
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

sealed class Screen(val route: String, val label: String) {
    data object Connect : Screen("connect", "Setup")
    data object EQAlignment : Screen("eq_alignment", "EQ Align")
    data object Tracking : Screen("tracking", "Targets")
}

data class ObserverLocation(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double = 0.0,
    val isManual: Boolean = false
)

private const val PREFS_NAME = "dwarf_eq_prefs"
private const val KEY_LAT = "observer_lat"
private const val KEY_LON = "observer_lon"
private const val KEY_ALT = "observer_alt"
private const val KEY_MANUAL = "observer_manual"

private fun loadSavedLocation(context: Context): ObserverLocation? {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (!prefs.contains(KEY_LAT) || !prefs.contains(KEY_LON)) return null
    val lat = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAT, 0L))
    val lon = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LON, 0L))
    val alt = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_ALT, 0L))
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    return ObserverLocation(
        latitude = lat,
        longitude = lon,
        altitudeMeters = alt,
        isManual = prefs.getBoolean(KEY_MANUAL, false)
    )
}

private fun saveLocation(context: Context, loc: ObserverLocation) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(loc.latitude))
        .putLong(KEY_LON, java.lang.Double.doubleToRawLongBits(loc.longitude))
        .putLong(KEY_ALT, java.lang.Double.doubleToRawLongBits(loc.altitudeMeters))
        .putBoolean(KEY_MANUAL, loc.isManual)
        .apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DwarfAppNavigation(
    nightVision: Boolean = false,
    onToggleNightVision: () -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember(context) { AppUpdater(context.applicationContext) }
    val dwarfWs = remember { DwarfWsClient() }
    val dwarfState by dwarfWs.state.collectAsState()

    DisposableEffect(dwarfWs) {
        onDispose { dwarfWs.disconnect(silent = true) }
    }

    var observerLocation by remember { mutableStateOf(loadSavedLocation(context)) }
    var locationBusy by remember { mutableStateOf(false) }
    var bleDiscovery by remember { mutableStateOf<DwarfBleDiscovery?>(null) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showManualLocationDialog by remember { mutableStateOf(false) }

    fun setObserverLocation(loc: ObserverLocation) {
        observerLocation = loc
        saveLocation(context, loc)
    }

    fun refreshGpsLocation() {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        scope.launch {
            locationBusy = true
            val loc = fetchBestLocation(context)
            if (loc != null) {
                setObserverLocation(
                    ObserverLocation(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        altitudeMeters = loc.altitude,
                        isManual = false
                    )
                )
            }
            locationBusy = false
        }
    }

    LaunchedEffect(Unit) {
        refreshGpsLocation()
        updateState = updater.checkForUpdate()
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Connect.route
    val tabs = listOf(Screen.Connect, Screen.EQAlignment, Screen.Tracking)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Dwarf EQ Guide",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val sub = when (dwarfState.phase) {
                            ConnectionPhase.CONNECTED -> buildString {
                                append("Dwarf 3 Connected")
                                dwarfState.batteryPercent?.let { append(" • $it%") }
                                when (dwarfState.bodyMode) {
                                    DwarfProtocol.BodyMode.EQ_MODE -> append(" • EQ")
                                    DwarfProtocol.BodyMode.AZI_MODE -> append(" • Alt-Az")
                                    else -> {}
                                }
                            }
                            ConnectionPhase.CONNECTING -> "Connecting to Dwarf 3..."
                            else -> "v${BuildConfig.VERSION_NAME} • Offline"
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (dwarfState.phase == ConnectionPhase.CONNECTED) SuccessGreen
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onToggleNightVision) {
                        Icon(
                            imageVector = if (nightVision) Icons.Default.VisibilityOff else Icons.Default.DarkMode,
                            contentDescription = "Toggle Night Vision Red Mode",
                            tint = if (nightVision) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BadgedBox(
                        badge = {
                            if (updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall) {
                                Badge()
                            }
                        }
                    ) {
                        IconButton(
                            onClick = {
                                showUpdateDialog = true
                                if (updateState is UpdateState.Idle || updateState is UpdateState.Error || updateState is UpdateState.UpToDate) {
                                    scope.launch {
                                        updateState = UpdateState.Checking
                                        updateState = updater.checkForUpdate()
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdateAlt,
                                contentDescription = "Check for App Updates",
                                tint = if (updateState is UpdateState.Available) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { screen ->
                    val selected = currentRoute == screen.route
                    val icon = when (screen) {
                        Screen.Connect -> Icons.Default.SettingsInputAntenna
                        Screen.EQAlignment -> Icons.Default.Explore
                        Screen.Tracking -> Icons.Default.AutoAwesome
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = { Icon(icon, contentDescription = screen.label) },
                        label = { Text(screen.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Connect.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Connect.route) {
                ConnectScreen(
                    observerLocation = observerLocation,
                    locationBusy = locationBusy,
                    bleDiscovery = bleDiscovery,
                    dwarfState = dwarfState,
                    onRefreshGps = { refreshGpsLocation() },
                    onOpenManualLocation = { showManualLocationDialog = true },
                    onBleDiscovered = { discovery -> bleDiscovery = discovery },
                    onConnectWs = { host -> dwarfWs.connect(host) },
                    onDisconnectWs = { dwarfWs.disconnect() },
                    onStartAlignment = {
                        navController.navigate(Screen.EQAlignment.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(Screen.EQAlignment.route) {
                EQAlignmentScreen(
                    observerLocation = observerLocation,
                    locationBusy = locationBusy,
                    dwarfState = dwarfState,
                    onRefreshGps = { refreshGpsLocation() },
                    onOpenManualLocation = { showManualLocationDialog = true },
                    onStartEqSolve = {
                        val loc = observerLocation ?: return@EQAlignmentScreen
                        scope.launch { dwarfWs.startEqSolving(latDeg = loc.latitude, lonDeg = loc.longitude) }
                    },
                    onStopEqSolve = {
                        scope.launch { dwarfWs.stopEqSolving() }
                    },
                    onGoToConnect = {
                        navController.navigate(Screen.Connect.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onAlignmentComplete = {
                        navController.navigate(Screen.Tracking.route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(Screen.Tracking.route) {
                TrackingScreen(
                    observerLocation = observerLocation,
                    locationBusy = locationBusy,
                    dwarfState = dwarfState,
                    updateState = updateState,
                    onRefreshGps = { refreshGpsLocation() },
                    onOpenManualLocation = { showManualLocationDialog = true },
                    onGotoTarget = { target: CelestialObject ->
                        val loc = observerLocation ?: return@TrackingScreen
                        scope.launch {
                            dwarfWs.startOneClickGotoDso(
                                targetName = target.name,
                                raHours = target.raHours,
                                decDeg = target.decDeg,
                                latDeg = loc.latitude,
                                lonDeg = loc.longitude
                            )
                        }
                    },
                    onStopGoto = {
                        scope.launch { dwarfWs.stopGoto() }
                    },
                    onOpenUpdateDialog = { showUpdateDialog = true }
                )
            }
        }
    }

    if (showManualLocationDialog) {
        ManualLocationDialog(
            initialLat = observerLocation?.latitude,
            initialLon = observerLocation?.longitude,
            onDismiss = { showManualLocationDialog = false },
            onConfirm = { lat, lon ->
                setObserverLocation(ObserverLocation(lat, lon, 0.0, isManual = true))
                showManualLocationDialog = false
            }
        )
    }

    if (showUpdateDialog) {
        AppUpdateDialog(
            state = updateState,
            onDismiss = { showUpdateDialog = false },
            onCheckAgain = {
                scope.launch {
                    updateState = UpdateState.Checking
                    updateState = updater.checkForUpdate()
                }
            },
            onDownload = { release ->
                scope.launch {
                    updateState = UpdateState.Downloading(release, 0f, 0L, release.apkSizeBytes)
                    updateState = updater.downloadRelease(release) { progress ->
                        updateState = progress
                    }
                }
            },
            onInstall = { apkFile ->
                val launched = updater.launchInstaller(apkFile)
                if (!launched) {
                    updateState = UpdateState.Error(
                        "Enable 'Allow from this source' in Android Settings, then tap Install again."
                    )
                }
            }
        )
    }
}

@Composable
fun AppUpdateDialog(
    state: UpdateState,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
    onDownload: (com.example.net.ReleaseInfo) -> Unit,
    onInstall: (java.io.File) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Installed version: v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                when (state) {
                    is UpdateState.Idle, is UpdateState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Checking GitHub Releases...")
                        }
                    }
                    is UpdateState.UpToDate -> {
                        Text("You're up to date on v${state.currentVersion}.")
                    }
                    is UpdateState.Available -> {
                        Text(
                            text = "New version v${state.release.versionName} is available!",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (state.release.apkSizeBytes > 0L) {
                            val mb = state.release.apkSizeBytes / (1024.0 * 1024.0)
                            Text(
                                text = String.format(Locale.US, "Download size: %.1f MB", mb),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (state.release.releaseNotes.isNotBlank()) {
                            Text(
                                text = state.release.releaseNotes.take(400),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is UpdateState.Downloading -> {
                        Text("Downloading v${state.release.versionName}...")
                        LinearProgressIndicator(
                            progress = { state.progressFraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        val pct = (state.progressFraction * 100).toInt()
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text(
                            text = "v${state.release.versionName} downloaded and verified.",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Tap Install to launch the Android installer.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is UpdateState.Error -> {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Available -> {
                    Button(onClick = { onDownload(state.release) }) {
                        Text("Download Update")
                    }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstall(state.apkFile) }) {
                        Text("Install")
                    }
                }
                is UpdateState.UpToDate, is UpdateState.Error, is UpdateState.Idle -> {
                    TextButton(onClick = onCheckAgain) {
                        Text("Check Now")
                    }
                }
                else -> {}
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@SuppressLint("MissingPermission")
private suspend fun fetchBestLocation(context: Context): Location? {
    val fused = LocationServices.getFusedLocationProviderClient(context)
    val last = runCatching { fused.lastLocation.await() }.getOrNull()
    if (last != null) return last

    val cts = CancellationTokenSource()
    val current = runCatching {
        fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token).await()
    }.getOrNull()
    if (current != null) return current

    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    for (p in providers) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        if (loc != null) return loc
    }
    return null
}
