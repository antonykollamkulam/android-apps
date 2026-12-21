package app.sightline.ui

import android.graphics.BitmapFactory
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterCenterFocus
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import android.hardware.camera2.CameraCharacteristics
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.apparentElevationDeg
import app.sightline.core.geo.cardinal
import app.sightline.core.geo.edgeAnchor
import app.sightline.core.geo.formatBearing
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatMeters
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.occlusionPhrase
import app.sightline.core.geo.projectEnu
import app.sightline.core.geo.sightlineEnu
import app.sightline.core.geo.turnGuidance
import app.sightline.core.geo.wrap360
import app.sightline.core.search.IndexedPlace
import app.sightline.ui.components.CompassBar
import app.sightline.ui.theme.Blue
import app.sightline.ui.theme.BlueBright
import app.sightline.ui.theme.Green
import app.sightline.ui.theme.Inter
import app.sightline.ui.theme.Orange
import app.sightline.ui.theme.Secondary
import app.sightline.ui.theme.Tertiary
import app.sightline.ui.theme.frost
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlin.math.atan
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

@Composable
fun Viewfinder(state: UiState, haze: HazeState, onFov: (Double) -> Unit, onZoomRange: (Double, Double) -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(state.backdrop) { loadBackdrop(context, state.backdrop) }
    Box(Modifier.fillMaxSize().hazeSource(haze)) {
        if (state.showCamera && !state.demo) {
            LivePreview(state.zoomRatio.toFloat(), onFov, onZoomRange)
        } else if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val z = state.zoomRatio.toFloat().coerceIn(1f, 8f)
                    scaleX = z
                    scaleY = z
                },
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(Modifier.fillMaxSize().background(Color(0xFF1A2420)))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(0.42f),
                    0.18f to Color.Transparent,
                    0.62f to Color.Transparent,
                    1f to Color.Black.copy(0.5f),
                ),
            ),
        )
    }
}

private fun loadBackdrop(context: android.content.Context, name: String): ImageBitmap? =
    runCatching {
        context.assets.open("backdrop/$name").use { BitmapFactory.decodeStream(it).asImageBitmap() }
    }.getOrNull()

@Composable
private fun LivePreview(zoomRatio: Float, onFov: (Double) -> Unit, onZoomRange: (Double, Double) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val control = remember { mutableStateOf<androidx.camera.core.CameraControl?>(null) }
    LaunchedEffect(zoomRatio, control.value) {
        control.value?.setZoomRatio(zoomRatio.coerceAtLeast(1f))
    }
    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { view ->
            if (view.tag == "bound") return@AndroidView
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build()
                    preview.surfaceProvider = view.surfaceProvider
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                    view.tag = "bound"
                    control.value = camera.cameraControl
                    val zoom = camera.cameraInfo.zoomState.value
                    if (zoom != null) onZoomRange(zoom.minZoomRatio.toDouble(), zoom.maxZoomRatio.toDouble())
                    onFov(readHorizontalFov(context, camera, view.width, view.height))
                    camera.cameraControl.setZoomRatio(zoomRatio.coerceAtLeast(1f))
                }
            }, ContextCompat.getMainExecutor(context))
        },
    )
}

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
private fun readHorizontalFov(context: android.content.Context, camera: androidx.camera.core.Camera, viewW: Int, viewH: Int): Double {
    return runCatching {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val manager = context.getSystemService(android.hardware.camera2.CameraManager::class.java)
        val chars = manager.getCameraCharacteristics(info.cameraId)
        val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return 35.0
        val size = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return 35.0
        val sensorShort = min(size.width, size.height).toDouble()
        val sensorLong = maxOf(size.width, size.height).toDouble()
        var hfov = 2.0 * Math.atan((sensorShort / 2.0) / focal)