package app.sightline.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Camera
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FilterCenterFocus
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.ScreenEdge
import app.sightline.core.geo.apparentElevationDeg
import app.sightline.core.geo.computeDisplayedHorizontalFovDeg
import app.sightline.core.geo.edgeAnchor
import app.sightline.core.geo.formatBearing
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatLatLon
import app.sightline.core.geo.formatMeters
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.occlusionPhrase
import app.sightline.core.geo.projectDirection
import app.sightline.core.geo.projectEnu
import app.sightline.core.geo.turnGuidance
import app.sightline.core.geo.wrap360
import app.sightline.core.search.PlaceKind
import app.sightline.data.DisplayMode
import app.sightline.ui.components.CircularCompassDial
import app.sightline.ui.theme.LocalSightlinePalette
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.tan

private data class AngledPeakLabel(
    val landmark: VisibleLandmark,
    val anchorX: Float,
    val anchorY: Float,
    val stemTopY: Float,
)

private val HUD_CIRCLE_BG = Color(0xC814161A)
private val HUD_PILL_BG = Color(0xCC121418)
private val HUD_CYAN = Color(0xFF0EA5E9)

@Composable
fun CameraScreen(
    state: UiState,
    vm: SightlineViewModel,
    onLaunchVoiceSearch: () -> Unit,
    onPickPhotoForId: () -> Unit,
    onRequestPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalSightlinePalette.current
    val density = LocalDensity.current
    val previewRef = remember { mutableStateOf<PreviewView?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var isDraggingAlign by remember { mutableStateOf(false) }

    val latestState by rememberUpdatedState(state)
    val latestMenuExpanded by rememberUpdatedState(menuExpanded)

    BackHandler(enabled = menuExpanded) {
        menuExpanded = false
    }

    // Active target projection
    val target = state.target
    val targetGeo = remember(target, state.observer) {
        target?.let { inverseGeodesic(state.observer.latLon, LatLon(it.place.latitude, it.place.longitude)) }
    }
    val targetApparentElev = remember(target, targetGeo, state.observer) {
        if (target != null && targetGeo != null) {
            apparentElevationDeg(state.observer.effectiveEyeM, target.elevationM, targetGeo.distanceM)
        } else null
    }
    val targetHit = if (targetGeo != null && targetApparentElev != null) {
        projectDirection(targetGeo.bearingDeg, targetApparentElev, state.pose.basis, state.viewportW, state.viewportH, targetGeo.distanceM)
    } else null

    val homeBearing = remember(state.homePin, state.observer) {
        state.homePin?.let { inverseGeodesic(state.observer.latLon, LatLon(it.latitude, it.longitude)).bearingDeg }
    }

    val isLandscape = state.viewportW > state.viewportH
    val isTeleportWorld = (state.observer.isTeleported || state.observer.altitudeBoostM > 5.0) && !state.flight.active && !state.demoMode
    val purePanorama = isTeleportWorld || state.settings.panoramaBlend >= 0.98f || (!state.showCamera && !state.demoMode)

    LaunchedEffect(purePanorama, state.showCamera, state.demoMode) {
        vm.onLiveCameraActiveChanged(!purePanorama && state.showCamera && !state.demoMode)
    }

    // Build GPU ImageBitmap ONCE per PanoramaData for silky 60 FPS 3D hillshaded mountain relief!
    val reliefBitmap = remember(state.panorama) {
        val pano = state.panorama
        if (pano != null && pano.hasRelief) {
            runCatching {
                Bitmap.createBitmap(
                    pano.reliefPixels,
                    pano.reliefWidth,
                    pano.reliefHeight,
                    Bitmap.Config.ARGB_8888,
                ).asImageBitmap()
            }.getOrNull()
        } else null
    }

    // PeakFinder-style 45°-angled peak label layout: ultra-clean, high capacity, zero collision!
    val placedLabels = remember(
        state.visibleLandmarks,
        state.pose,
        state.viewportW,
        state.viewportH,
        state.settings.showAllPeakLabels,
        state.telescopeMode,
        state.target?.place?.id,
        purePanorama,
        isLandscape,
    ) {
        if (!state.settings.showAllPeakLabels || state.viewportW < 100f) return@remember emptyList()
        val maxLabels = when {
            state.telescopeMode -> 14
            isLandscape -> 11
            else -> 8
        }
        val minSpacingX = with(density) { (if (isLandscape) 64.dp else 54.dp).toPx() }
        val leftSafe = with(density) { (if (isLandscape) 96.dp else 22.dp).toPx() }
        val rightSafe = state.viewportW - with(density) { (if (isLandscape) 92.dp else 72.dp).toPx() }
        val topSafe = with(density) { (if (isLandscape) 86.dp else 118.dp).toPx() }
        val bottomSafe = state.viewportH - with(density) { (if (isLandscape) 78.dp else 140.dp).toPx() }
        val defaultStemLen = with(density) { (if (purePanorama) 76.dp else 24.dp).toPx() }

        val out = ArrayList<AngledPeakLabel>(maxLabels)
        for (lm in state.visibleLandmarks) {
            if (out.size >= maxLabels) break
            if (!lm.isVisible && !lm.place.isHome && !lm.place.isFavorite) continue
            val hit = projectDirection(lm.bearingDeg, lm.apparentElevationDeg, state.pose.basis, state.viewportW, state.viewportH, lm.distanceM)
            if (!hit.onScreen || hit.depthM <= 0.4) continue
            if (hit.x < leftSafe || hit.x > rightSafe) continue
            if (hit.y < topSafe || hit.y > bottomSafe) continue

            // Because all pills angle cleanly at -45°, spacing them horizontally guarantees zero overlap!
            if (out.any { abs(it.anchorX - hit.x) < minSpacingX }) continue

            val stemTopY = if (purePanorama) {
                // Neat aligned gallery row floating gracefully above the skyline (like PeakFinder 3D mode!)
                val galleryY = (state.viewportH * if (isLandscape) 0.34f else 0.30f).coerceAtLeast(topSafe)
                minOf(hit.y - with(density) { 26.dp.toPx() }, galleryY).coerceAtLeast(topSafe)
            } else {
                // Hugs cleanly just above the live camera ridgeline!
                (hit.y - defaultStemLen).coerceAtLeast(topSafe)
            }
            out += AngledPeakLabel(lm, hit.x, hit.y, stemTopY)
        }
        out
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF191A1D))
            .onSizeChanged { sz -> vm.setViewport(sz.width.toFloat(), sz.height.toFloat()) }
    ) {
        // 1. LIVE CAMERA OR DEMO BACKDROP (only when not in Pure 3D Relief Panorama mode)
        if (!purePanorama) {
            if (state.showCamera && !state.demoMode) {
                LiveCameraPreview(
                    zoomRatio = state.zoomRatio.toFloat(),
                    viewportW = state.viewportW,
                    viewportH = state.viewportH,
                    onFovMeasured = vm::onCameraFovMeasured,
                    onZoomRange = vm::setZoomRange,
                    onPreviewView = { previewRef.value = it },
                )
            } else {
                DemoBackdropImage(state.backdropAsset, state.zoomRatio.toFloat())
            }
        }

        // 2. 3D HILLSHADED RELIEF + 14-LAYER OCCLUDED RIDGELINES + CELESTIAL + 3D SIGHTLINE + GESTURE SURFACE
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val downPos = down.position
                            var moved = 0f
                            var wasMultiTouch = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val active = event.changes.filter { it.pressed }
                                if (active.isEmpty()) break
                                if (active.size >= 2) {
                                    wasMultiTouch = true
                                    val zoom = event.calculateZoom()
                                    if (abs(zoom - 1f) > 0.005f) {
                                        vm.pinchZoomBy(zoom.toDouble())
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (!wasMultiTouch) {
                                    val pan = event.calculatePan()
                                    moved += hypot(pan.x, pan.y)
                                    val cur = latestState
                                    if (moved > 8f && (cur.horizonAlignMode || cur.touchPanMode)) {
                                        if (cur.horizonAlignMode) isDraggingAlign = true
                                        val degPerPx = cur.horizontalFovDeg / cur.viewportW.coerceAtLeast(320f)
                                        val dHeading = -pan.x * degPerPx
                                        val dPitch = pan.y * degPerPx
                                        if (cur.horizonAlignMode) {
                                            vm.nudgeHorizonAlign(dHeading, dPitch)
                                        } else {
                                            vm.panManually(dHeading, dPitch)
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                            isDraggingAlign = false
                            if (!wasMultiTouch && moved < 16f) {
                                if (latestMenuExpanded) {
                                    menuExpanded = false
                                } else {
                                    val cur = latestState
                                    if (!cur.horizonAlignMode && cur.sheet == Sheet.None) {
                                        vm.inspectAtScreenPoint(downPos.x, downPos.y)
                                    }
                                }
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val blend = if (purePanorama) 1f else state.settings.panoramaBlend
                val isNightRed = state.settings.displayMode == DisplayMode.NIGHT_RED

                // 2A. SKY BACKGROUND FOR 3D RELIEF PANORAMA MODE (PeakFinder velvety charcoal monochrome!)
                if (blend > 0.02f) {
                    val (skyTop, skyBot) = when {
                        palette.isLightContrast -> Color(0xFFE7EFF8) to Color(0xFFF6F9FC)
                        isNightRed -> Color(0xFF0A0202) to Color(0xFF1A0505)
                        else -> Color(0xFF191B1F) to Color(0xFF23262C) // Iconic PeakFinder dark studio sky
                    }
                    drawRect(
                        Brush.verticalGradient(
                            0f to skyTop.copy(alpha = blend),
                            1f to skyBot.copy(alpha = blend),
                        )
                    )
                }

                // 2B. TRUE 3D RAY-MARCHED HILLSHADED MOUNTAIN RELIEF + 14-LAYER SMOOTH OCCLUDED RIDGELINES!
                val pano = state.panorama
                if (pano != null && pano.hasTerrain && !state.flight.active && (state.settings.showRidgeWireframe || blend > 0.05f || state.horizonAlignMode)) {
                    // STEP 1: Draw the true 3D hillshaded terrain relief texture whenever blend > 0.05f!
                    // Gives sculpted 3D sunlit mountain faces, dark ravines, atmospheric haze & crisp white rims!
                    if (blend > 0.05f && reliefBitmap != null) {
                        val hfov = state.pose.basis.horizontalFovDeg.coerceIn(5.0, 140.0)
                        val vfov = Math.toDegrees(2.0 * atan(tan(Math.toRadians(hfov / 2.0)) * (h / w.coerceAtLeast(1f))))
                        val pxPerDegX = w / hfov.toFloat()
                        val pxPerDegY = h / vfov.toFloat()

                        // Extra horizontal overscan so phone roll never reveals a blank corner
                        val overscanDeg = (hfov * 0.68).coerceAtMost(175.0)
                        val spanDeg = overscanDeg * 2.0
                        val azStart = wrap360(state.pose.headingDeg - overscanDeg)
                        val dstLeftTotal = (w / 2f) - (overscanDeg.toFloat() * pxPerDegX)
                        val dstTop = (h / 2f) - (pano.reliefMaxElevDeg - state.pose.pitchDeg.toFloat()) * pxPerDegY
                        val dstBottom = (h / 2f) - (pano.reliefMinElevDeg - state.pose.pitchDeg.toFloat()) * pxPerDegY
                        val dstH = (dstBottom - dstTop).roundToInt().coerceAtLeast(1)

                        withTransform({
                            rotate(degrees = state.pose.rollDeg.toFloat(), pivot = Offset(w / 2f, h / 2f))
                        }) {
                            // Seamless dark charcoal ground apron below -28° if user tilts straight down
                            if (dstBottom < h + 200f) {
                                val groundCol = if (isNightRed) Color(0xFF100303) else Color(0xFF131417)
                                drawRect(
                                    color = groundCol.copy(alpha = blend),
                                    topLeft = Offset(-w * 0.4f, dstBottom - 2f),
                                    size = androidx.compose.ui.geometry.Size(w * 1.8f, (h - dstBottom + 360f).coerceAtLeast(10f)),
                                )
                            }

                            val rw = pano.reliefWidth
                            val rh = pano.reliefHeight
                            val reliefAlpha = blend.coerceIn(0f, 1f)
                            val azEnd = azStart + spanDeg

                            if (azEnd <= 360.0) {
                                val srcX = ((azStart / 360.0) * rw).roundToInt().coerceIn(0, rw - 1)
                                val srcW = ((spanDeg / 360.0) * rw).roundToInt().coerceIn(1, rw - srcX)
                                val dstW = (spanDeg.toFloat() * pxPerDegX).roundToInt().coerceAtLeast(1)
                                drawImage(
                                    image = reliefBitmap,
                                    srcOffset = IntOffset(srcX, 0),
                                    srcSize = IntSize(srcW, rh),
                                    dstOffset = IntOffset(dstLeftTotal.roundToInt(), dstTop.roundToInt()),
                                    dstSize = IntSize(dstW, dstH),
                                    alpha = reliefAlpha,
                                )
                            } else {
                                // Seamlessly split across North (0° / 360°) with zero visible seam!
                                val deg1 = 360.0 - azStart
                                val deg2 = azEnd - 360.0
                                val srcX1 = ((azStart / 360.0) * rw).roundToInt().coerceIn(0, rw - 1)
                                val srcW1 = (rw - srcX1).coerceAtLeast(1)
                                val dstW1 = (deg1.toFloat() * pxPerDegX).roundToInt().coerceAtLeast(1)
                                drawImage(
                                    image = reliefBitmap,
                                    srcOffset = IntOffset(srcX1, 0),
                                    srcSize = IntSize(srcW1, rh),
                                    dstOffset = IntOffset(dstLeftTotal.roundToInt(), dstTop.roundToInt()),
                                    dstSize = IntSize(dstW1, dstH),
                                    alpha = reliefAlpha,
                                )
                                val srcW2 = ((deg2 / 360.0) * rw).roundToInt().coerceIn(1, rw)
                                val dstW2 = (deg2.toFloat() * pxPerDegX).roundToInt().coerceAtLeast(1)
                                drawImage(
                                    image = reliefBitmap,
                                    srcOffset = IntOffset(0, 0),
                                    srcSize = IntSize(srcW2, rh),
                                    dstOffset = IntOffset((dstLeftTotal + dstW1).roundToInt(), dstTop.roundToInt()),
                                    dstSize = IntSize(dstW2, dstH),
                                    alpha = reliefAlpha,
                                )
                            }
                        }
                    }

                    // STEP 2: Draw silky Bezier-smoothed 14-layer occluded vector ridgelines!
                    // - On Live Camera (blend < 0.45): razor-sharp dual-contrast PeakFinder ink lines
                    //   (subtle pale contrast edge + crisp dark charcoal core) stepping smoothly from
                    //   near hills all the way up to the bold outer mountain skyline!
                    // - On 3D Relief Panorama (blend >= 0.45): razor-sharp luminous white-silver vector
                    //   rim accents over the 3D shaded relief so peaks stay vector-crisp even at 4x zoom!
                    val n = pano.azimuthCount
                    val centerIdx = (((state.pose.headingDeg / pano.stepDeg).roundToInt()) % n + n) % n
                    val halfSteps = ((state.horizontalFovDeg * 0.70) / pano.stepDeg).roundToInt().coerceAtMost(n / 2)
                    val layers = pano.visibleLayersDeg
                    val totalLayers = layers.size.coerceAtLeast(1)
                    val cameraInkMode = blend < 0.45f && !isNightRed

                    fun drawSmoothRidgeLayer(
                        elevs: FloatArray,
                        depthFrac: Float, // 0f = farthest skyline, 1f = nearest foreground hill
                        isMainSkyline: Boolean = false,
                    ) {
                        val path = Path()
                        var segCount = 0
                        var prevX = 0f
                        var prevY = 0f

                        for (step in -halfSteps..halfSteps) {
                            val i = ((centerIdx + step) % n + n) % n
                            val el = elevs[i]
                            if (el.isNaN()) {
                                if (segCount >= 2) path.lineTo(prevX, prevY)
                                segCount = 0
                                continue
                            }
                            val az = i * pano.stepDeg
                            val hit = projectDirection(az, el.toDouble(), state.pose.basis, w, h)
                            if (hit.depthM <= 0.4) {
                                if (segCount >= 2) path.lineTo(prevX, prevY)
                                segCount = 0
                                continue
                            }
                            if (segCount == 0 || abs(hit.x - prevX) > w * 0.14f) {
                                if (segCount >= 2) path.lineTo(prevX, prevY)
                                path.moveTo(hit.x, hit.y)
                                segCount = 1
                            } else if (segCount == 1) {
                                path.lineTo(hit.x, hit.y)
                                segCount = 2
                            } else {
                                // Smooth quadratic Bezier midpoint curve -> organic Swiss topographic ink!
                                val midX = (prevX + hit.x) * 0.5f
                                val midY = (prevY + hit.y) * 0.5f
                                path.quadraticTo(prevX, prevY, midX, midY)
                                segCount++
                            }
                            prevX = hit.x
                            prevY = hit.y
                        }
                        if (segCount >= 2) path.lineTo(prevX, prevY)

                        val alpha = if (isMainSkyline) 0.96f else (0.86f - depthFrac * 0.58f).coerceIn(0.24f, 0.90f)
                        val strokePx = if (isMainSkyline) {
                            (if (state.horizonAlignMode) 1.8.dp else 1.35.dp).toPx()
                        } else {
                            ((1.15f - depthFrac * 0.55f).coerceIn(0.55f, 1.15f)).dp.toPx()
                        }
                        val style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

                        if (state.horizonAlignMode) {
                            drawPath(path, Color.Black.copy(alpha = alpha * 0.45f), style = Stroke(strokePx + 1.4.dp.toPx(), cap = StrokeCap.Round))
                            drawPath(path, palette.sunGold.copy(alpha = alpha), style = style)
                        } else if (cameraInkMode) {
                            // Dual-contrast PeakFinder camera ink: razor-thin bright whisper halo + crisp dark charcoal line!
                            // Reads effortlessly on bright blue sky, hazy valleys, AND dark walls/trees!
                            val haloAlpha = (alpha * 0.42f).coerceIn(0.12f, 0.42f)
                            drawPath(
                                path,
                                Color.White.copy(alpha = haloAlpha),
                                style = Stroke(width = strokePx + 1.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                            drawPath(
                                path,
                                Color(0xFF101318).copy(alpha = alpha),
                                style = style,
                            )
                        } else {
                            // Pure 3D Relief Panorama / Night Red: luminous white-silver crisp vector crest rims
                            val crestCol = when {
                                isNightRed -> palette.danger
                                palette.isLightContrast -> Color(0xFF102235)
                                else -> Color(0xFFF3F6FA)
                            }
                            drawPath(path, crestCol.copy(alpha = if (isMainSkyline) 0.94f else alpha * 0.72f), style = style)
                        }
                    }

                    // Render all 14 occluded depth shells back-to-front (far -> near)
                    for (l in layers.indices) {
                        val depthFrac = l.toFloat() / (totalLayers - 1).coerceAtLeast(1).toFloat()
                        drawSmoothRidgeLayer(layers[l], depthFrac = depthFrac, isMainSkyline = false)
                    }
                    // Final crisp outer skyline pass so the main mountain silhouette is always unbroken & razor sharp!
                    drawSmoothRidgeLayer(pano.horizonDeg, depthFrac = 0f, isMainSkyline = true)
                }

                // 2C. 0° HORIZON LEVEL OR 400 km FLIGHT HORIZON DIP LINE
                if (state.settings.showRangeRings || state.telescopeMode || state.flight.active) {
                    val elevLineDeg = if (state.flight.active) (state.flight.pose?.horizonDipDeg ?: -3.3) else 0.0
                    val horizonPath = Path()
                    var started = false
                    val horizHalf = (state.horizontalFovDeg * 0.65).roundToInt().coerceIn(25, 85)
                    for (step in -horizHalf..horizHalf step 3) {
                        val az = state.pose.headingDeg + step
                        val hit = projectDirection(az, elevLineDeg, state.pose.basis, w, h)
                        if (hit.depthM > 0.4) {
                            if (!started) { horizonPath.moveTo(hit.x, hit.y); started = true }
                            else horizonPath.lineTo(hit.x, hit.y)
                        }
                    }
                    if (started) {
                        drawPath(
                            horizonPath,
                            if (state.flight.active) HUD_CYAN.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.35f),
                            style = Stroke(if (state.flight.active) 2.0f else 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))),
                        )
                    }
                }

                // 2D. LIVE 3D SUN & MOON ORBITAL ARCS
                val celestial = state.celestial
                if (celestial != null && state.settings.showSunMoonArcs) {
                    val sunPath = Path()
                    var sunStarted = false
                    for (pt in celestial.sunArc) {
                        if (pt.elevationDeg < -3.0) { sunStarted = false; continue }
                        val hit = projectDirection(pt.azimuthDeg, pt.elevationDeg, state.pose.basis, w, h)
                        if (hit.depthM > 0.4 && hit.x in -150f..(w + 150f) && hit.y in -150f..(h + 150f)) {
                            if (!sunStarted) { sunPath.moveTo(hit.x, hit.y); sunStarted = true }
                            else sunPath.lineTo(hit.x, hit.y)
                        } else {
                            sunStarted = false
                        }
                    }
                    drawPath(
                        sunPath,
                        palette.sunGold.copy(alpha = 0.62f),
                        style = Stroke(2.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    )

                    val moonPath = Path()
                    var moonStarted = false
                    for (pt in celestial.moonArc) {
                        if (pt.elevationDeg < -3.0) { moonStarted = false; continue }
                        val hit = projectDirection(pt.azimuthDeg, pt.elevationDeg, state.pose.basis, w, h)
                        if (hit.depthM > 0.4 && hit.x in -150f..(w + 150f) && hit.y in -150f..(h + 150f)) {
                            if (!moonStarted) { moonPath.moveTo(hit.x, hit.y); moonStarted = true }
                            else moonPath.lineTo(hit.x, hit.y)
                        } else {
                            moonStarted = false
                        }
                    }
                    drawPath(
                        moonPath,
                        palette.moonSilver.copy(alpha = 0.45f),
                        style = Stroke(1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
                    )

                    if (celestial.sunNow.elevationDeg > -4.0) {
                        val sHit = projectDirection(celestial.sunNow.azimuthDeg, celestial.sunNow.elevationDeg, state.pose.basis, w, h)
                        if (sHit.onScreen) {
                            drawCircle(palette.sunGold.copy(alpha = 0.25f), 26f, Offset(sHit.x, sHit.y))
                            drawCircle(palette.sunGold, 11f, Offset(sHit.x, sHit.y))
                            drawCircle(Color.White, 6f, Offset(sHit.x, sHit.y))
                        }
                    }
                    if (celestial.moonNow.elevationDeg > -4.0) {
                        val mHit = projectDirection(celestial.moonNow.azimuthDeg, celestial.moonNow.elevationDeg, state.pose.basis, w, h)
                        if (mHit.onScreen) {
                            drawCircle(palette.moonSilver.copy(alpha = 0.22f), 20f, Offset(mHit.x, mHit.y))
                            drawCircle(palette.moonSilver, 9f, Offset(mHit.x, mHit.y))
                        }
                    }
                }

                // 2E. RAZOR-THIN VERTICAL HAIRLINE LEADER STEMS FOR 45° PEAK PILLS
                for (pl in placedLabels) {
                    val isHome = pl.landmark.place.isHome
                    val isSelected = pl.landmark.place.id == state.target?.place?.id
                    val stemCol = when {
                        isHome -> palette.success
                        isSelected -> HUD_CYAN
                        else -> Color.White.copy(alpha = if (purePanorama) 0.72f else 0.85f)
                    }
                    // Subtle dark shadow behind vertical stem in camera mode for readability
                    if (!purePanorama) {
                        drawLine(
                            color = Color.Black.copy(alpha = 0.35f),
                            start = Offset(pl.anchorX, pl.anchorY),
                            end = Offset(pl.anchorX, pl.stemTopY),
                            strokeWidth = 2.0.dp.toPx(),
                        )
                    }
                    drawLine(
                        color = stemCol,
                        start = Offset(pl.anchorX, pl.anchorY),
                        end = Offset(pl.anchorX, pl.stemTopY),
                        strokeWidth = 1.0.dp.toPx(),
                    )
                    drawCircle(stemCol, 2.2.dp.toPx(), Offset(pl.anchorX, pl.anchorY))
                }

                // 2F. TRUE 3D PERSPECTIVE TARGET SIGHTLINE & RETICLE
                if (target != null && targetHit != null && targetHit.onScreen && targetHit.depthM > 0.4) {
                    val topClear = h * 0.12f
                    for (sample in target.sightline3D) {
                        val pt = projectEnu(sample.enu, state.pose.basis, w, h)
                        if (!pt.onScreen || pt.y < topClear) continue
                        val radius = (6.0f - (sample.distanceM / (target.los?.distanceM ?: 20_000.0)).toFloat() * 1.8f).coerceIn(3.2f, 6.2f)
                        if (sample.isHidden) {
                            drawCircle(Color(0x661C2434), radius, Offset(pt.x, pt.y))
                            drawCircle(palette.warning, radius, Offset(pt.x, pt.y), style = Stroke(1.6f))
                        } else {
                            drawCircle(HUD_CYAN, radius, Offset(pt.x, pt.y))
                            drawCircle(Color.White.copy(alpha = 0.9f), radius, Offset(pt.x, pt.y), style = Stroke(1.1f))
                        }
                    }

                    val c = Offset(targetHit.x, targetHit.y)
                    val ringCol = if (target.los?.isHidden == true) palette.warning else HUD_CYAN
                    drawCircle(ringCol.copy(alpha = 0.22f), 24f, c)
                    drawCircle(ringCol, 18f, c, style = Stroke(2.0f))
                    drawCircle(Color.White, 4.5f, c)
                }

                // 2G. DIGITAL TELESCOPE RETICLE
                if (state.telescopeMode) {
                    val c = Offset(w / 2f, h / 2f)
                    val r = minOf(w, h) * 0.24f
                    drawCircle(HUD_CYAN.copy(alpha = 0.7f), r, c, style = Stroke(1.6f))
                    drawLine(HUD_CYAN.copy(alpha = 0.65f), Offset(c.x - r - 16f, c.y), Offset(c.x - 14f, c.y), 1.4f)
                    drawLine(HUD_CYAN.copy(alpha = 0.65f), Offset(c.x + 14f, c.y), Offset(c.x + r + 16f, c.y), 1.4f)
                    drawLine(HUD_CYAN.copy(alpha = 0.65f), Offset(c.x, c.y - r - 16f), Offset(c.x, c.y - 14f), 1.4f)
                    drawLine(HUD_CYAN.copy(alpha = 0.65f), Offset(c.x, c.y + 14f), Offset(c.x, c.y + r + 16f), 1.4f)
                    drawCircle(HUD_CYAN, 2.5f, c)
                }
            }

            // 2H. PEAKFINDER-STYLE 45°-ANGLED SLIM PEAK PILLS (ultra-clean, clickable!)
            val pillHalfH = with(density) { 12.dp.toPx() }
            val pillNudgeX = with(density) { 6.dp.toPx() }
            for (pl in placedLabels) {
                val lm = pl.landmark
                val isHome = lm.place.isHome
                val isSelected = lm.place.id == state.target?.place?.id
                val borderCol = when {
                    isHome -> palette.success.copy(alpha = 0.85f)
                    isSelected -> HUD_CYAN
                    else -> Color.White.copy(alpha = 0.14f)
                }
                Row(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (pl.anchorX - pillNudgeX).roundToInt(),
                                (pl.stemTopY - pillHalfH).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            rotationZ = -45f
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) Color(0xE60B283A) else HUD_PILL_BG)
                        .border(0.8.dp, borderCol, RoundedCornerShape(50))
                        .clickable { vm.selectTarget(lm.place) }
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isHome) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(palette.success)
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = lm.place.name,
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 132.dp),
                    )
                    lm.place.elevationM?.let { elev ->
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = formatMeters(elev, state.settings.useImperial).replace(" ", ""),
                            color = Color(0xFFB8C0CC),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 3. TOP-LEFT CORNER: SLEEK 2-CIRCLE BAR (☰ Menu + 📷 Instant Live Camera ↔ 3D Relief Toggle!)
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = 12.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FloatingCircleBtn(
                    icon = if (menuExpanded) Icons.Outlined.Close else Icons.Outlined.Menu,
                    contentDesc = "Menu",
                    active = menuExpanded,
                    onClick = { menuExpanded = !menuExpanded },
                )
                // Iconic PeakFinder Cyan Camera Toggle: switches instantly between Live Camera & 3D Relief Panorama!
                val liveCameraOn = !purePanorama && state.showCamera && !state.demoMode
                FloatingCircleBtn(
                    icon = Icons.Outlined.CameraAlt,
                    contentDesc = if (liveCameraOn) "Switch to 3D Relief Panorama" else "Switch to Live Camera",
                    active = liveCameraOn,
                    activeBg = HUD_CYAN,
                    onClick = {
                        menuExpanded = false
                        if (state.observer.isTeleported || state.observer.altitudeBoostM > 5.0) {
                            vm.returnToGpsLocation()
                        } else {
                            vm.updateSettings { it.copy(panoramaBlend = if (it.panoramaBlend >= 0.5f) 0f else 1f) }
                        }
                    },
                )
            }

            // Expandable minimalist Menu Drawer (cleanly drops below ☰, scrollable in landscape!)
            AnimatedVisibility(visible = menuExpanded) {
                Column(
                    modifier = Modifier
                        .heightIn(max = if (isLandscape) 210.dp else 430.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xEB14161A))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MenuDrawerRow(Icons.Outlined.Flight, if (state.flight.active) "Flight Controls" else "Airplane Mode", active = state.flight.active) {
                        menuExpanded = false; vm.openFlightSetup()
                    }
                    MenuDrawerRow(Icons.Outlined.Terrain, "Visible Peaks") {
                        menuExpanded = false; vm.openSheet(Sheet.VisiblePeaks)
                    }
                    MenuDrawerRow(Icons.Outlined.WbSunny, "Sun & Moon", active = state.timeOffsetMinutes != 0 || state.dateOffsetDays != 0) {
                        menuExpanded = false; vm.openSheet(Sheet.SunMoon)
                    }
                    MenuDrawerRow(Icons.Outlined.Map, "360° Viewshed Map") {
                        menuExpanded = false; vm.navigate(Route.Map)
                    }
                    MenuDrawerRow(Icons.Outlined.Star, "Pins & Peak Bagger") {
                        menuExpanded = false; vm.navigate(Route.Favorites)
                    }
                    MenuDrawerRow(Icons.Outlined.PhotoLibrary, "Photo Peak ID") {
                        menuExpanded = false; onPickPhotoForId()
                    }
                    MenuDrawerRow(Icons.Outlined.Mic, "Voice Search") {
                        menuExpanded = false; onLaunchVoiceSearch()
                    }
                    MenuDrawerRow(Icons.Outlined.FilterCenterFocus, "Telescope 4x", active = state.telescopeMode) {
                        menuExpanded = false; vm.toggleTelescopeMode()
                    }
                    MenuDrawerRow(Icons.Outlined.TouchApp, if (state.touchPanMode) "Live Compass" else "Touch Pan", active = state.touchPanMode) {
                        menuExpanded = false; vm.toggleTouchPanMode()
                    }
                    MenuDrawerRow(Icons.Outlined.Explore, "Compass Calibration", active = state.gyroHold) {
                        menuExpanded = false; vm.openSheet(Sheet.Calibration)
                    }
                    MenuDrawerRow(Icons.Outlined.Settings, "Settings") {
                        menuExpanded = false; vm.navigate(Route.Settings)
                    }
                }
            }

            // Compact contextual pills (ONLY visible when needed — Flight, Teleport, Download, Permissions!)
            if (!menuExpanded) {
                if (state.flight.active) {
                    val f = state.flight
                    val fp = f.pose
                    val altFt = fp?.let { (it.altitudeM * 3.28084).roundToInt() } ?: f.cruiseAltitudeFt
                    val spd = fp?.groundSpeedKmh?.roundToInt() ?: 850
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(HUD_PILL_BG)
                            .border(1.dp, HUD_CYAN.copy(alpha = 0.7f), RoundedCornerShape(50))
                            .clickable { vm.openFlightSetup() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.Flight, null, tint = HUD_CYAN, modifier = Modifier.size(14.dp))
                        Text("${f.origin.iata}→${f.destination.iata} · ${altFt}ft · ${spd}km/h", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Lock",
                            color = HUD_CYAN,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { vm.lockWindowSeatGyro() },
                        )
                    }
                } else if (state.observer.isTeleported || state.observer.altitudeBoostM > 1.0) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(HUD_PILL_BG)
                            .border(1.dp, palette.warning.copy(alpha = 0.75f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (state.observer.isTeleported) "3D: ${state.observer.teleportName ?: "Virtual"}"
                            else "+${state.observer.altitudeBoostM.roundToInt()} m lift",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 150.dp),
                        )
                        if (!state.demoMode) {
                            Text(
                                if (state.touchPanMode) "Gyro" else "Drag",
                                color = HUD_CYAN,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { vm.toggleTouchPanMode() },
                            )
                        }
                        Text(
                            "Live",
                            color = Color.Black,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(palette.warning)
                                .clickable { vm.returnToGpsLocation() }
                                .padding(horizontal = 7.dp, vertical = 1.5.dp),
                        )
                    }
                }

                if (state.offlineDownload.active) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(HUD_PILL_BG)
                            .border(1.dp, HUD_CYAN.copy(alpha = 0.6f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.CloudDownload, null, tint = HUD_CYAN, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(state.offlineDownload.label, color = Color.White, fontSize = 10.5.sp, maxLines = 1)
                    }
                }

                if ((!state.hasCameraPermission || !state.hasLocationPermission) && !state.demoMode) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xD9382204))
                            .border(1.dp, palette.warning, RoundedCornerShape(50))
                            .clickable { onRequestPermissions() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Security, null, tint = palette.warning, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        val what = when {
                            !state.hasCameraPermission && !state.hasLocationPermission -> "Grant Camera & GPS"
                            !state.hasCameraPermission -> "Grant Camera"
                            else -> "Grant GPS"
                        }
                        Text(what, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 4. TOP-RIGHT CORNER: ICONIC CIRCULAR COMPASS DIAL + TINY ZOOM PILL
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(end = 12.dp, top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CircularCompassDial(
                headingDeg = state.pose.headingDeg,
                fovDeg = state.horizontalFovDeg,
                magneticInterference = state.pose.magneticInterference,
                gyroHold = state.gyroHold,
                targetBearingDeg = targetGeo?.bearingDeg,
                homeBearingDeg = homeBearing,
                useMagneticNorth = state.settings.useMagneticNorth,
                declinationDeg = state.observer.declinationDeg,
                onClick = { vm.openSheet(Sheet.Calibration) },
            )
            // Tiny unobtrusive zoom pill (1x -> 2x -> 4x -> minZoom)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(HUD_CIRCLE_BG)
                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .clickable {
                        val next = when {
                            state.zoomRatio < 0.9 -> 1.0
                            state.zoomRatio < 1.8 -> minOf(2.0, state.maxZoom)
                            state.zoomRatio < 3.5 -> minOf(4.0, state.maxZoom)
                            else -> state.minZoom
                        }
                        vm.setZoom(next)
                    }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (state.zoomRatio < 1.0) String.format("%.1fx", state.zoomRatio) else "${state.zoomRatio.roundToInt()}x",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 5. MIDDLE-LEFT: PEAKFINDER-STYLE FLOATING VERTICAL ⌃ / ⌄ ELEVATION LIFT PILL!
        if (!state.horizonAlignMode && state.sheet == Sheet.None && !state.flight.active) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .displayCutoutPadding()
                    .padding(start = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(HUD_CIRCLE_BG)
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(vertical = 4.dp, horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { vm.setAltitudeBoost(state.observer.altitudeBoostM + 100.0) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.KeyboardArrowUp, "Lift +100m", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                if (state.observer.altitudeBoostM > 1.0) {
                    Text(
                        text = "+${state.observer.altitudeBoostM.roundToInt()}m",
                        color = palette.warning,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { vm.setAltitudeBoost((state.observer.altitudeBoostM - 100.0).coerceAtLeast(0.0)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        "Lower -100m",
                        tint = if (state.observer.altitudeBoostM > 1.0) Color.White else Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // 6. MIDDLE-RIGHT: SLEEK APERTURE SHUTTER CIRCLE (1-TAP AR POSTCARD!)
        if (!state.horizonAlignMode && state.sheet == Sheet.None) {
            FloatingCircleBtn(
                icon = Icons.Outlined.Camera,
                contentDesc = "Capture AR Postcard",
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .displayCutoutPadding()
                    .padding(end = 12.dp),
                onClick = {
                    val bg = if (!purePanorama && state.showCamera && !state.demoMode) {
                        runCatching { previewRef.value?.bitmap }.getOrNull()
                    } else null
                    val snapTitle = if (state.flight.active) {
                        val f = state.flight
                        val altFt = f.pose?.let { (it.altitudeM * 3.28084).roundToInt() } ?: f.cruiseAltitudeFt
                        val spd = f.pose?.groundSpeedKmh?.roundToInt() ?: 850
                        "Flight ${f.origin.iata} → ${f.destination.iata} · ${altFt} ft · ${spd} km/h"
                    } else {
                        state.target?.place?.name
                    }
                    vm.exportAndShareSnapshot(
                        context = context,
                        background = bg,
                        width = state.viewportW.roundToInt(),
                        height = state.viewportH.roundToInt(),
                        basis = state.pose.basis,
                        headingDeg = state.pose.headingDeg,
                        observerLat = state.observer.latitude,
                        observerLon = state.observer.longitude,
                        observerAltM = state.observer.effectiveEyeM,
                        panorama = if (state.flight.active) null else state.panorama,
                        landmarks = state.visibleLandmarks,
                        targetTitle = snapTitle,
                    )
                },
            )
        }

        // 7. DIRECT DRAG-TO-ALIGN OVERLAY MODE (Matches PeakFinder Screenshot 2!)
        if (state.horizonAlignMode) {
            // Center translucent hand-drag prompt (auto-hides while actively sliding ridges!)
            AnimatedVisibility(
                visible = !isDraggingAlign,
                modifier = Modifier.align(Alignment.Center),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xD814161A))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.OpenWith, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xD814161A))
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = "Drag anywhere to align mountain lines",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Sleek compact bottom capsule for Lock / Reset / Cancel
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE014161A))
                    .border(1.dp, palette.sunGold.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Cancel",
                    color = Color(0xFFB8C0CC),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { vm.cancelHorizonAlign() }.padding(horizontal = 4.dp, vertical = 2.dp),
                )
                Text(
                    text = "${String.format("%+.1f°", state.pendingAlignHeadingDelta)} · ${String.format("%+.1f°", state.pendingAlignPitchDelta)}",
                    color = palette.sunGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Lock",
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(HUD_CYAN)
                        .clickable { vm.commitHorizonAlign() }
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }
        }

        // 8. OFF-SCREEN TURN / TILT GUIDANCE PILL & EDGE ARROW
        if (target != null && targetHit != null && !targetHit.onScreen && targetGeo != null && targetGeo.distanceM >= 25.0 && !state.horizonAlignMode && state.sheet == Sheet.None) {
            val guidance = turnGuidance(state.pose.headingDeg, targetGeo.bearingDeg)
            val anchor = edgeAnchor(targetHit, state.viewportW, state.viewportH, state.pose.headingDeg, targetGeo.bearingDeg)
            val verticalOnly = anchor.edge == ScreenEdge.TOP || anchor.edge == ScreenEdge.BOTTOM
            val primaryPrompt = when (anchor.edge) {
                ScreenEdge.TOP -> "Tilt up"
                ScreenEdge.BOTTOM -> "Tilt down"
                else -> guidance.sentence
            }
            val arrowRotation = when (anchor.edge) {
                ScreenEdge.TOP -> 0f
                ScreenEdge.BOTTOM -> 180f
                else -> guidance.degrees.toFloat()
            }

            // Sleek centered guidance capsule (clean in both portrait & landscape!)
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xD814161A))
                    .border(1.dp, HUD_CYAN.copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Navigation,
                    contentDescription = null,
                    tint = HUD_CYAN,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = arrowRotation },
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(primaryPrompt, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${target.place.name} · ${formatDistance(targetGeo.distanceM, state.settings.useImperial)} ${formatBearing(targetGeo.bearingDeg)}",
                        color = Color(0xFFB8C0CC),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 9. BOTTOM EDGE: COMPACT TARGET CARD (ONLY WHEN TARGET SELECTED) + PEAKFINDER 4-CORNER BAR!
        if (!state.horizonAlignMode && state.sheet == Sheet.None) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Sleek floating Target Card (only shown when user selects a peak / Home / pin!)
                if (target != null && targetGeo != null) {
                    val isFav = state.pins.any {
                        it.isFavorite && (
                            "pin-${it.id}" == target.place.id ||
                                inverseGeodesic(LatLon(it.latitude, it.longitude), LatLon(target.place.latitude, target.place.longitude)).distanceM < 80.0
                            )
                    }
                    val los = target.los
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xDB14161A))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (target.place.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                                contentDescription = null,
                                tint = if (target.place.isHome) palette.success else HUD_CYAN,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    target.place.name,
                                    color = Color.White,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${formatDistance(targetGeo.distanceM, state.settings.useImperial)} · ${formatBearing(targetGeo.bearingDeg)} · ${formatMeters(target.elevationM, state.settings.useImperial)}",
                                    color = Color(0xFFB8C0CC),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (los?.isHidden == true) {
                                Text(
                                    "Lift Over",
                                    color = palette.warning,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(palette.warning.copy(alpha = 0.2f))
                                        .clickable { vm.liftOverBlockingRidge() }
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                "Fly",
                                color = palette.success,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.success.copy(alpha = 0.16f))
                                    .clickable { vm.teleportTo(target.place.name, target.place.latitude, target.place.longitude) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            TinyCircleIcon(
                                icon = if (isFav) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                contentDesc = "Favorite",
                                tint = if (isFav) palette.sunGold else Color(0xFFB8C0CC),
                                onClick = vm::toggleTargetFavorite,
                            )
                            Spacer(Modifier.width(4.dp))
                            TinyCircleIcon(
                                icon = Icons.Outlined.Close,
                                contentDesc = "Clear target",
                                tint = Color(0xFFB8C0CC),
                                onClick = vm::clearTarget,
                            )
                        }
                        if (!isLandscape && los != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = occlusionPhrase(los, state.settings.useImperial),
                                    color = if (los.isHidden) palette.warning else palette.success,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Directions",
                                    color = HUD_CYAN,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${target.place.latitude},${target.place.longitude}")
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { vm.showBanner("No maps or browser app installed") }
                                    },
                                )
                            }
                        }
                    }
                }

                // PEAKFINDER ULTRA-MINIMAL BOTTOM BAR: [🔍][🏠]   [📍 9.57101°N, 76.77562°E 127m]   [🎛][⌖]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FloatingCircleBtn(
                            icon = Icons.Outlined.Search,
                            contentDesc = "Search places & peaks",
                            sizeDp = 42,
                            onClick = { menuExpanded = false; vm.openSheet(Sheet.Search) },
                        )
                        FloatingCircleBtn(
                            icon = Icons.Outlined.Home,
                            contentDesc = "Find Home",
                            sizeDp = 42,
                            active = state.target?.place?.isHome == true,
                            activeBg = palette.success,
                            tint = if (state.target?.place?.isHome == true) Color.Black else palette.success,
                            onClick = { menuExpanded = false; vm.aimAtHome() },
                        )
                    }

                    // Razor-slim centered coordinates + elevation capsule (matches PeakFinder screenshots!)
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(HUD_PILL_BG)
                            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                            .clickable { vm.openSheet(Sheet.SensorHealth) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = if (state.observer.isTeleported) palette.warning else Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        val elevTxt = formatMeters(state.observer.effectiveEyeM, state.settings.useImperial).replace(" ", "")
                        Text(
                            text = "${formatLatLon(state.observer.latitude, state.observer.longitude, 4)}  $elevTxt",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FloatingCircleBtn(
                            icon = Icons.Outlined.Tune,
                            contentDesc = "Layers, Blend & Display",
                            sizeDp = 42,
                            active = state.settings.panoramaBlend in 0.05f..0.95f,
                            onClick = { menuExpanded = false; vm.openSheet(Sheet.LayersAndFly) },
                        )
                        FloatingCircleBtn(
                            icon = Icons.Outlined.GpsFixed,
                            contentDesc = "Drag to Align Ridges",
                            sizeDp = 42,
                            onClick = { menuExpanded = false; vm.startHorizonAlignCalibration() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingCircleBtn(
    icon: ImageVector,
    contentDesc: String,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44,
    active: Boolean = false,
    activeBg: Color = HUD_CYAN,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (active) activeBg else HUD_CIRCLE_BG)
            .border(0.8.dp, if (active) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (active && activeBg == HUD_CYAN) Color.White else tint,
            modifier = Modifier.size((sizeDp * 0.48f).dp),
        )
    }
}

@Composable
private fun TinyCircleIcon(
    icon: ImageVector,
    contentDesc: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDesc, tint = tint, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun MenuDrawerRow(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) HUD_CYAN.copy(alpha = 0.22f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) HUD_CYAN else Color.White,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = if (active) HUD_CYAN else Color.White,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun DemoBackdropImage(assetName: String, zoomRatio: Float) {
    val context = LocalContext.current
    val bmp = remember(assetName) {
        runCatching { context.assets.open("backdrop/$assetName").use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val z = zoomRatio.coerceIn(1f, 8f)
                    scaleX = z
                    scaleY = z
                },
        )
    } else {
        Box(Modifier.fillMaxSize().background(Color(0xFF191B1F)))
    }
}

/**
 * Hardened CameraX PreviewView:
 * - Guards async provider callback against post-disposal binding races
 * - Non-blocking disposal without calling future.get() on the UI thread
 * - Observes ZoomState LiveData so ultrawide (< 1.0x) and max zoom populate reliably
 * - Recomputes EXACT FILL_CENTER cropped horizontal FOV whenever viewport size or zoom changes
 */
@Composable
private fun LiveCameraPreview(
    zoomRatio: Float,
    viewportW: Float,
    viewportH: Float,
    onFovMeasured: (Double) -> Unit,
    onZoomRange: (Double, Double) -> Unit,
    onPreviewView: (PreviewView?) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var activeProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var sensorFocalMm by remember { mutableStateOf(4.5) }
    var sensorWidthMm by remember { mutableStateOf(6.17) }
    var sensorHeightMm by remember { mutableStateOf(4.55) }

    LaunchedEffect(zoomRatio, boundCamera, viewportW, viewportH, sensorFocalMm, sensorWidthMm, sensorHeightMm) {
        val cam = boundCamera
        if (cam != null) {
            val zState = cam.cameraInfo.zoomState.value
            val minZ = zState?.minZoomRatio ?: 1f
            val maxZ = zState?.maxZoomRatio ?: 8f
            val safeZoom = zoomRatio.coerceIn(minZ, maxZ)
            runCatching { cam.cameraControl.setZoomRatio(safeZoom) }
            val fov = computeDisplayedHorizontalFovDeg(
                focalLengthMm = sensorFocalMm,
                sensorWidthMm = sensorWidthMm,
                sensorHeightMm = sensorHeightMm,
                viewWidthPx = viewportW,
                viewHeightPx = viewportH,
                zoomRatio = safeZoom.toDouble(),
            )
            onFovMeasured(fov)
        }
    }

    DisposableEffect(lifecycleOwner) {
        disposed.set(false)
        onDispose {
            disposed.set(true)
            runCatching { activeProvider?.unbindAll() }
            activeProvider = null
            boundCamera = null
            onPreviewView(null)
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                onPreviewView(this)
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    if (disposed.get()) return@addListener
                    runCatching {
                        val provider = future.get()
                        if (disposed.get()) return@addListener
                        activeProvider = provider
                        val preview = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }
                        provider.unbindAll()
                        val cam = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                        boundCamera = cam
                        cam.cameraInfo.zoomState.observe(lifecycleOwner, Observer { z ->
                            if (z != null && !disposed.get()) {
                                onZoomRange(z.minZoomRatio.toDouble(), z.maxZoomRatio.toDouble())
                            }
                        })
                        readCameraOptics(ctx, cam)?.let { (f, sw, sh) ->
                            sensorFocalMm = f
                            sensorWidthMm = sw
                            sensorHeightMm = sh
                        }
                    }
                }, ContextCompat.getMainExecutor(ctx))
            }
        },
    )
}

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
private fun readCameraOptics(context: android.content.Context, camera: Camera): Triple<Double, Double, Double>? {
    return runCatching {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val mgr = context.getSystemService(CameraManager::class.java) ?: return null
        val chars = mgr.getCameraCharacteristics(info.cameraId)
        val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()?.toDouble() ?: return null
        val size = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
        Triple(focal, size.width.toDouble(), size.height.toDouble())
    }.getOrNull()
}
