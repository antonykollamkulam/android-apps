package app.sightline

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import app.sightline.data.DisplayMode
import app.sightline.net.UpdateState
import app.sightline.ui.ActiveSheetOverlay
import app.sightline.ui.CameraScreen
import app.sightline.ui.FavoritesAndSummitLogPage
import app.sightline.ui.PhotoPeakIdPage
import app.sightline.ui.Route
import app.sightline.ui.SettingsPage
import app.sightline.ui.Sheet
import app.sightline.ui.SightlineViewModel
import app.sightline.ui.ViewshedMapPage
import app.sightline.ui.theme.LocalSightlinePalette
import app.sightline.ui.theme.SightlineTheme
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val vm: SightlineViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshPermissions() }

    private val voiceSearchLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            vm.openSheet(Sheet.Search)
            vm.onSearchQueryChange(spoken)
        }
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) vm.loadPhotoForPeakId(uri)
    }

    private val gpxPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importPinsFromGpxUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updateDisplayRotation()
        requestNeededPermissions()
        // Only handle launch intent on fresh start (don't replay old links/demos on recreation!)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val state by vm.state.collectAsState()

            // Keep status bar icon contrast readable in Sunlight Contrast vs Dark Glass / Night Red
            LaunchedEffect(state.settings.displayMode, state.route) {
                val lightBars = state.settings.displayMode == DisplayMode.SUNLIGHT && state.route != Route.Camera
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = lightBars
            }

            // System Back button closes sheets -> cancels skyline align -> returns to Camera instead of exiting!
            BackHandler(enabled = state.sheet != Sheet.None || state.horizonAlignMode || state.route != Route.Camera) {
                when {
                    state.sheet != Sheet.None -> vm.closeSheet()
                    state.horizonAlignMode -> vm.cancelHorizonAlign()
                    state.route != Route.Camera -> vm.navigate(Route.Camera)
                }
            }

            SightlineTheme(displayMode = state.settings.displayMode) {
                val palette = LocalSightlinePalette.current
                Box(Modifier.fillMaxSize()) {
                    when (state.route) {
                        Route.Camera -> {
                            CameraScreen(
                                state = state,
                                vm = vm,
                                onLaunchVoiceSearch = ::launchVoiceSearch,
                                onPickPhotoForId = { photoPickerLauncher.launch("image/*") },
                                onRequestPermissions = ::requestOrOpenPermissions,
                            )
                            ActiveSheetOverlay(state, vm)
                        }
                        Route.Favorites -> FavoritesAndSummitLogPage(
                            state = state,
                            vm = vm,
                            onImportGpx = { gpxPickerLauncher.launch(arrayOf("*/*")) },
                        )
                        Route.Map -> ViewshedMapPage(state, vm)
                        Route.PhotoId -> PhotoPeakIdPage(
                            state = state,
                            vm = vm,
                            onPickPhoto = { photoPickerLauncher.launch("image/*") },
                        )
                        Route.Settings -> SettingsPage(
                            state = state,
                            vm = vm,
                            onRequestPermissions = ::requestOrOpenPermissions,
                        )
                    }

                    // Proactive In-App Auto-Update Banner (Available / Downloading / ReadyToInstall)
                    // Positioned cleanly above bottom dock so it NEVER covers CompassTape!
                    if (state.route == Route.Camera && state.sheet == Sheet.None) {
                        when (val u = state.updateState) {
                            is UpdateState.Available -> UpdateStatusBanner(
                                title = "Sightline v${u.release.versionName} is ready!",
                                actionLabel = "Update",
                                progress = null,
                                onAction = { vm.downloadAndInstallUpdate(u.release) },
                                onDismiss = vm::dismissUpdateBanner,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 78.dp),
                            )
                            is UpdateState.Downloading -> UpdateStatusBanner(
                                title = "Downloading v${u.release.versionName}... ${(u.progressFraction * 100).roundToInt()}%",
                                actionLabel = null,
                                progress = u.progressFraction,
                                onAction = {},
                                onDismiss = null,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 78.dp),
                            )
                            is UpdateState.ReadyToInstall -> UpdateStatusBanner(
                                title = "Sightline v${u.release.versionName} ready to install!",
                                actionLabel = "Install",
                                progress = null,
                                onAction = vm::installDownloadedUpdate,
                                onDismiss = vm::dismissUpdateBanner,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 78.dp),
                            )
                            else -> Unit
                        }
                    }

                    // Global Transient Toast Banner (works on Camera, Map, Favorites, Photo ID & Settings!)
                    val isLandscape = state.viewportW > state.viewportH
                    val extraTopBar = state.route == Route.Camera && (
                        state.flight.active || state.observer.isTeleported || state.observer.altitudeBoostM > 1.0
                    )
                    val toastTopPad = when {
                        state.route != Route.Camera -> 68.dp
                        isLandscape && extraTopBar -> 142.dp
                        isLandscape -> 114.dp
                        extraTopBar -> 186.dp
                        else -> 146.dp
                    }
                    AnimatedVisibility(
                        visible = state.bannerMessage != null,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = toastTopPad, start = 20.dp, end = 20.dp),
                    ) {
                        state.bannerMessage?.let { msg ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surfaceSolid)
                                    .border(1.dp, palette.accent, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(msg, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = updateDisplayRotation()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateDisplayRotation()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updateDisplayRotation()
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        refreshPermissions()
        vm.startSensors()
        // If user just granted 'Allow from this source' and returned, resume installing the downloaded APK!
        if (vm.pendingInstallAfterPermission &&
            vm.state.value.updateState is UpdateState.ReadyToInstall &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls())
        ) {
            vm.pendingInstallAfterPermission = false
            vm.installDownloadedUpdate()
        }
    }

    override fun onPause() {
        super.onPause()
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        vm.stopSensors()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!text.isNullOrBlank()) vm.ingestSharedText(text)
            }
            Intent.ACTION_VIEW -> {
                val data = intent.dataString
                if (!data.isNullOrBlank()) vm.ingestSharedText(data)
            }
        }
        val demoScene = intent.getStringExtra("scene")
        if (!demoScene.isNullOrBlank()) vm.applyDemoScene(demoScene)
    }

    private fun requestNeededPermissions() {
        val needed = ArrayList<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.CAMERA
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            needed += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
        refreshPermissions()
    }

    private fun requestOrOpenPermissions() {
        val camDenied = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
        val locDenied = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
        val canPromptCam = camDenied && shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        val canPromptLoc = locDenied && shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
        if (canPromptCam || canPromptLoc) {
            requestNeededPermissions()
        } else {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            runCatching { startActivity(intent) }.onFailure { requestNeededPermissions() }
        }
    }

    private fun refreshPermissions() {
        val cam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val loc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        vm.onPermissionsUpdated(cam, loc)
    }

    private fun updateDisplayRotation() {
        val rot = runCatching {
            @Suppress("DEPRECATION")
            (display?.rotation ?: windowManager.defaultDisplay.rotation)
        }.getOrDefault(Surface.ROTATION_0)
        val deg = when (rot) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        vm.setDisplayRotation(deg)
    }

    private fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a place, peak, or 'Home'")
        }
        runCatching { voiceSearchLauncher.launch(intent) }.onFailure {
            vm.openSheet(Sheet.Search)
            vm.showBanner("Voice recognizer unavailable — type to search")
        }
    }
}

@Composable
private fun UpdateStatusBanner(
    title: String,
    actionLabel: String?,
    progress: Float?,
    onAction: () -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSightlinePalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceSolid)
            .border(1.5.dp, palette.success, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null) {
                Text(
                    actionLabel,
                    color = Color.Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.success)
                        .clickable { onAction() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (onDismiss != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "Later",
                    color = palette.textTertiary,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { onDismiss() },
                )
            }
        }
        if (progress != null) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
    }
}
