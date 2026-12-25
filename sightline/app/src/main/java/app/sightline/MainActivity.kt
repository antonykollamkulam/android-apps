package app.sightline

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
        handleIncomingIntent(intent)

        setContent {
            val state by vm.state.collectAsState()
            SightlineTheme(displayMode = state.settings.displayMode) {
                Box(Modifier.fillMaxSize()) {
                    when (state.route) {
                        Route.Camera -> {
                            CameraScreen(
                                state = state,
                                vm = vm,
                                onLaunchVoiceSearch = ::launchVoiceSearch,
                                onPickPhotoForId = { photoPickerLauncher.launch("image/*") },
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
                        Route.Settings -> SettingsPage(state, vm)
                    }

                    // Proactive In-App Auto-Update Banner (appears on launch when a newer GitHub release exists!)
                    if (state.route == Route.Camera && state.updateState is UpdateState.Available) {
                        val rel = (state.updateState as UpdateState.Available).release
                        UpdateAvailableBanner(
                            version = rel.versionName,
                            onInstall = { vm.downloadAndInstallUpdate(rel) },
                            onDismiss = vm::dismissUpdateBanner,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        )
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
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updateDisplayRotation()
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        refreshPermissions()
        vm.startSensors()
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
private fun UpdateAvailableBanner(
    version: String,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceSolid)
            .border(1.5.dp, palette.success, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Sightline v$version is ready!",
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Update",
            color = Color.Black,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(palette.success)
                .clickable { onInstall() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Later",
            color = palette.textTertiary,
            fontSize = 12.sp,
            modifier = Modifier.clickable { onDismiss() },
        )
    }
}
