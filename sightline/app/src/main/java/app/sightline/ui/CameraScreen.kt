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
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FilterCenterFocus
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import app.sightline.core.geo.formatMeters
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.occlusionPhrase
import app.sightline.core.geo.projectDirection
import app.sightline.core.geo.projectEnu
import app.sightline.core.geo.turnGuidance
import app.sightline.core.search.PlaceKind
import app.sightline.ui.components.CompassTape
import app.sightline.ui.components.ViewshedMiniRadar
import app.sightline.ui.theme.LocalSightlinePalette
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class PlacedLabel(
    val landmark: VisibleLandmark,
    val anchorX: Float,
    val anchorY: Float,
    val boxLeft: Float,
    val boxTop: Float,
    val boxWidth: Float,
    val boxHeight: Float,
)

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
    var toolsExpanded by remember { mutableStateOf(false) }

    val latestState by rememberUpdatedState(state)
    val latestToolsExpanded by rememberUpdatedState(toolsExpanded)

    BackHandler(enabled = toolsExpanded) {
        toolsExpanded = false
    }

    // Compute live projection for active target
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
    // Any virtual teleport OR virtual altitude lift (> 5m, e.g. Lift Over Ridge) switches into the
    // immersive 3D PeakFinder mountain world so you actually see over the hills instead of your room!
    val isTeleportWorld = (state.observer.isTeleported || state.observer.altitudeBoostM > 5.0) && !state.flight.active && !state.demoMode
    val purePanorama = isTeleportWorld || state.settings.panoramaBlend >= 0.98f || (!state.showCamera && !state.demoMode)

    LaunchedEffect(purePanorama, state.showCamera, state.demoMode) {
        vm.onLiveCameraActiveChanged(!purePanorama && state.showCamera && !state.demoMode)
    }

    // Precompute combined mid-range ridge array outside Canvas draw loop (zero per-frame allocation)
    val midBand = remember(state.panorama) {
        val pano = state.panorama ?: return@remember null
        FloatArray(pano.azimuthCount) { i ->
            val b2 = pano.bandElevationsDeg[2][i]
            val b3 = pano.bandElevationsDeg[3][i]
            when {
                b2.isNaN() -> b3
                b3.isNaN() -> b2
                else -> maxOf(b2, b3)
            }
        }
    }

    // Consistent density-scaled geometry for Target Callout (shared by both label reservation and 2I rendering!)
    val calloutWidthPx = with(density) { 196.dp.toPx() }
    val calloutHeightPx = with(density) { 58.dp.toPx() }
    val calloutMarginPx = with(density) { 12.dp.toPx() }
    val calloutYOffsetPx = with(density) { 74.dp.toPx() }
    val targetCalloutPos = if (target != null && targetHit != null && targetHit.onScreen) {
        val tx = (targetHit.x - calloutWidthPx / 2f).coerceIn(
            calloutMarginPx,
            (state.viewportW - calloutWidthPx - calloutMarginPx).coerceAtLeast(calloutMarginPx),
        )
        val ty = (targetHit.y - calloutYOffsetPx).coerceIn(
            state.viewportH * 0.14f,
            (state.viewportH * 0.68f - calloutHeightPx).coerceAtLeast(state.viewportH * 0.14f),
        )
        Offset(tx, ty)
    } else null

    // Compute strict non-overlapping PeakFinder labels accounting for Android fontScale & target callout!
    val placedLabels = remember(
        state.visibleLandmarks,
        state.pose,
        state.viewportW,
        state.viewportH,
        state.settings.showAllPeakLabels,
        state.telescopeMode,
        state.target?.place?.id,
        targetCalloutPos,
        isTeleportWorld,
    ) {
        if (!state.settings.showAllPeakLabels || state.viewportW < 100f) return@remember emptyList()
        val maxLabels = when {
            state.telescopeMode -> 10
            isTeleportWorld -> 8
            else -> 6
        }
        val out = ArrayList<PlacedLabel>(maxLabels)
        val rects = ArrayList<Rect>(maxLabels + 2)
        val fs = density.fontScale.coerceIn(1.0f, 1.6f)
        val labelW = with(density) { (118.dp * fs).toPx() }
        val labelH = with(density) { (46.dp * fs).toPx() }
        val pad = with(density) { 10.dp.toPx() }
        val leftSafe = with(density) { 12.dp.toPx() }
        val rightSafe = state.viewportW - with(density) { 78.dp.toPx() }
        val topSafe = with(density) {
            (when {
                isLandscape && (isTeleportWorld || state.flight.active) -> 136.dp
                isLandscape -> 114.dp
                isTeleportWorld || state.flight.active -> 184.dp
                else -> 150.dp
            }).toPx()
        }
        val bottomSafe = state.viewportH - with(density) {
            (when {
                isLandscape -> 88.dp
                target != null -> 290.dp
                else -> 135.dp
            }).toPx()
        }

        // Pre-reserve the active Target Callout box so NO background peak label ever overlaps it!
        if (targetCalloutPos != null) {
            rects += Rect(
                targetCalloutPos.x - pad,
                targetCalloutPos.y - pad,
                targetCalloutPos.x + calloutWidthPx + pad,
                targetCalloutPos.y + calloutHeightPx + pad,
            )
        }

        for (lm in state.visibleLandmarks) {
            if (out.size >= maxLabels) break
            if (lm.place.id == state.target?.place?.id) continue
            if (!lm.isVisible && !lm.place.isHome && !lm.place.isFavorite) continue

            val hit = projectDirection(lm.bearingDeg, lm.apparentElevationDeg, state.pose.basis, state.viewportW, state.viewportH, lm.distanceM)
            if (!hit.onScreen || hit.depthM <= 0.4) continue
            if (hit.x < leftSafe || hit.x > rightSafe) continue
            if (hit.y < topSafe || hit.y > bottomSafe) continue

            val left = (hit.x - labelW / 2f).coerceIn(leftSafe, (rightSafe - labelW).coerceAtLeast(leftSafe))
            var top = (hit.y - labelH - with(density) { 22.dp.toPx() }).coerceAtLeast(topSafe)
            var paddedRect = Rect(left - pad, top - pad, left + labelW + pad, top + labelH + pad)

            var tries = 0
            while (rects.any { it.overlaps(paddedRect) } && tries < 3) {
                top -= (labelH + pad)
                paddedRect = Rect(left - pad, top - pad, left + labelW + pad, top + labelH + pad)
                tries++
            }
            if (top < topSafe || rects.any { it.overlaps(paddedRect) }) continue

            rects += paddedRect
            out += PlacedLabel(lm, hit.x, hit.y, left, top, labelW, labelH)
        }
        out
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { sz -> vm.setViewport(sz.width.toFloat(), sz.height.toFloat()) }
    ) {
        // 1. BACKGROUND: Full 3D PeakFinder World when Teleported/Elevated, otherwise Live CameraX or Demo Backdrop!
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

        // 2. PEAKFINDER PANORAMA + SUN/MOON ARCS + 3D SIGHTLINE + GESTURE SURFACE
        Box(modifier = Modifier.fillMaxSize()) {
            // Pointer gesture listener is attached ONLY to the background Canvas (sibling BELOW clickable peak tags)
            // so tapping a peak label selects it cleanly without double-firing Tap-to-Inspect!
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
                                    if (moved > 10f && (cur.horizonAlignMode || cur.touchPanMode)) {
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
                            if (!wasMultiTouch && moved < 16f) {
                                if (latestToolsExpanded) {
                                    toolsExpanded = false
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

                // Dynamic atmospheric sky for Teleport / PeakFinder Panorama mode (adapts to real Sun elevation!)
                if (blend > 0.02f) {
                    val sunElev = state.celestial?.sunNow?.elevationDeg ?: 25.0
                    val (skyTopCol, skyMidCol, skyBotCol) = when {
                        palette.isLightContrast -> Triple(palette.skyTop, Color(0xFFF3F8FD), palette.skyBottom)
                        state.settings.displayMode == app.sightline.data.DisplayMode.NIGHT_RED ->
                            Triple(palette.skyTop, Color(0xFF140303), palette.skyBottom)
                        sunElev < -4.0 -> // Starry alpine night sky
                            Triple(Color(0xFF040914), Color(0xFF0B1628), Color(0xFF16253A))
                        sunElev < 12.0 -> // Golden hour / sunrise / sunset glow!
                            Triple(Color(0xFF142442), Color(0xFF455470), Color(0xFFC47A53))
                        else -> // Crisp alpine daylight sky
                            Triple(Color(0xFF153A66), Color(0xFF3E78AD), Color(0xFF9AC2DF))
                    }
                    drawRect(
                        Brush.verticalGradient(
                            0f to skyTopCol.copy(alpha = blend),
                            0.48f to skyMidCol.copy(alpha = blend),
                            1f to skyBotCol.copy(alpha = blend),
                        )
                    )
                    // Subtle procedural starfield when exploring at night!
                    if (sunElev < -3.0 && blend > 0.7f && !palette.isLightContrast) {
                        for (s in 0 until 45) {
                            val sx = ((s * 97 + 13) % 100) / 100f * w
                            val sy = ((s * 53 + 7) % 48) / 100f * h
                            val r = if (s % 5 == 0) 2.2f else 1.2f
                            drawCircle(Color.White.copy(alpha = 0.65f * blend), r, Offset(sx, sy))
                        }
                    }
                }

                // 2A. HIGH-CONTRAST 3-TIER RIDGE LINES (CAMERA) OR SCULPTURAL 5-LAYER 3D MOUNTAINS (TELEPORT / PANORAMA)
                // Suppressed during Flight Mode so ground-level departure ridges never overlay the 35,000 ft window view!
                val pano = state.panorama
                if (pano != null && pano.hasTerrain && !state.flight.active && (state.settings.showRidgeWireframe || blend > 0.1f || state.horizonAlignMode)) {
                    val n = pano.azimuthCount
                    val centerIdx = (((state.pose.headingDeg / pano.stepDeg).roundToInt()) % n + n) % n
                    val halfSteps = ((state.horizontalFovDeg * 0.72) / pano.stepDeg).roundToInt().coerceAtMost(n / 2)

                    if (blend <= 0.12f) {
                        // LIVE CAMERA MODE: 3 crystal-clear, shadow-haloed ridge tiers walked monotonically left-to-right
                        // across North (0°/360°) with zero wrap seam!
                        val haloCol = Color.Black.copy(alpha = 0.58f)

                        fun drawHaloedTier(
                            elevs: FloatArray,
                            strokeColor: Color,
                            strokeWidth: Float,
                            haloWidth: Float,
                            suppressIfNearA: FloatArray? = null,
                            suppressIfNearB: FloatArray? = null,
                            minGapDeg: Float = 0.25f,
                        ) {
                            val path = Path()
                            var started = false
                            var prevX = 0f
                            for (step in -halfSteps..halfSteps) {
                                val i = ((centerIdx + step) % n + n) % n
                                val az = i * pano.stepDeg
                                val el = elevs[i]
                                if (el.isNaN()) { started = false; continue }
                                if (suppressIfNearA != null) {
                                    val refA = suppressIfNearA[i]
                                    if (!refA.isNaN() && abs(el - refA) < minGapDeg) {
                                        started = false; continue
                                    }
                                }
                                if (suppressIfNearB != null) {
                                    val refB = suppressIfNearB[i]
                                    if (!refB.isNaN() && abs(el - refB) < minGapDeg) {
                                        started = false; continue
                                    }
                                }
                                val hit = projectDirection(az, el.toDouble(), state.pose.basis, w, h)
                                if (hit.depthM <= 0.4) { started = false; continue }
                                if (!started || abs(hit.x - prevX) > w * 0.18f) {
                                    path.moveTo(hit.x, hit.y)
                                    started = true
                                } else {
                                    path.lineTo(hit.x, hit.y)
                                }
                                prevX = hit.x
                            }
                            drawPath(path, haloCol, style = Stroke(haloWidth, cap = StrokeCap.Round))
                            drawPath(path, strokeColor, style = Stroke(strokeWidth, cap = StrokeCap.Round))
                        }

                        // Tier 1: Outer Mountain Skyline (bright cyan-white, boldest & unmistakable!)
                        drawHaloedTier(
                            elevs = pano.horizonDeg,
                            strokeColor = if (state.horizonAlignMode) palette.sunGold else Color(0xFFE8F7FF),
                            strokeWidth = if (state.horizonAlignMode) 3.4f else 2.6f,
                            haloWidth = if (state.horizonAlignMode) 6.0f else 5.0f,
                        )

                        // Tier 2: Mid-Range Ridges (1.8 - 18 km, crisp sky blue)
                        if (midBand != null) {
                            drawHaloedTier(
                                elevs = midBand,
                                strokeColor = if (state.horizonAlignMode) palette.sunGold.copy(alpha = 0.8f) else Color(0xFF7DD3FC),
                                strokeWidth = 2.1f,
                                haloWidth = 4.2f,
                                suppressIfNearA = pano.horizonDeg,
                                minGapDeg = 0.30f,
                            )
                        }

                        // Tier 3: Small Foreground Hills right in front (60 m - 1.8 km, bright emerald-mint!)
                        drawHaloedTier(
                            elevs = pano.bandElevationsDeg[4],
                            strokeColor = if (state.horizonAlignMode) palette.sunGold.copy(alpha = 0.7f) else Color(0xFF6EE7B7),
                            strokeWidth = 2.0f,
                            haloWidth = 4.0f,
                            suppressIfNearA = pano.horizonDeg,
                            suppressIfNearB = midBand,
                            minGapDeg = 0.25f,
                        )
                    } else {
                        // IMMERSIVE 3D TELEPORT / PEAKFINDER PANORAMA WORLD:
                        // Sculptural 5-layer depth-shaded mountain ranges with clean subpath closure across North & NaN gaps!
                        val fillAlpha = (blend * 0.96f).coerceIn(0f, 1f)
                        val strokeAlpha = if (state.horizonAlignMode) 1.0f else (0.72f + blend * 0.28f).coerceIn(0.6f, 1f)
                        val sunElev = state.celestial?.sunNow?.elevationDeg ?: 25.0
                        val daytimeWorld = !palette.isLightContrast &&
                            state.settings.displayMode != app.sightline.data.DisplayMode.NIGHT_RED &&
                            sunElev >= 8.0

                        val bandTops = if (daytimeWorld) listOf(
                            Color(0xFF6B8FB3),
                            Color(0xFF4F7499),
                            Color(0xFF365978),
                            Color(0xFF234254),
                            Color(0xFF162D38),
                        ) else palette.ridgeFills

                        val bandBottoms = if (daytimeWorld) listOf(
                            Color(0xFF91B1CE),
                            Color(0xFF7194B5),
                            Color(0xFF4F7594),
                            Color(0xFF32566B),
                            Color(0xFF0E1D24),
                        ) else palette.ridgeFills.map { it.copy(alpha = 0.82f) }

                        val bandCrests = if (daytimeWorld) listOf(
                            Color(0xFFD6E9FA),
                            Color(0xFFC2E0F7),
                            Color(0xFFAAD3F2),
                            Color(0xFF8EC7EB),
                            Color(0xFF86EFAC),
                        ) else palette.ridgeStrokes

                        for (b in pano.bandElevationsDeg.indices) {
                            val band = pano.bandElevationsDeg[b]
                            val ridgePath = Path()
                            val fillPath = Path()
                            var segmentOpen = false
                            var hasAny = false
                            var segStartX = 0f
                            var segLastX = 0f
                            var minY = h

                            fun closeCurrentSegment() {
                                if (segmentOpen) {
                                    fillPath.lineTo(segLastX, h)
                                    fillPath.lineTo(segStartX, h)
                                    fillPath.close()
                                    segmentOpen = false
                                }
                            }

                            for (step in -halfSteps..halfSteps) {
                                val i = ((centerIdx + step) % n + n) % n
                                val az = i * pano.stepDeg
                                val el = band[i]
                                if (el.isNaN()) { closeCurrentSegment(); continue }
                                val hit = projectDirection(az, el.toDouble(), state.pose.basis, w, h)
                                if (hit.depthM <= 0.4) { closeCurrentSegment(); continue }
                                if (hit.y < minY) minY = hit.y
                                if (!segmentOpen || abs(hit.x - segLastX) > w * 0.22f) {
                                    closeCurrentSegment()
                                    ridgePath.moveTo(hit.x, hit.y)
                                    fillPath.moveTo(hit.x, h)
                                    fillPath.lineTo(hit.x, hit.y)
                                    segStartX = hit.x
                                    segmentOpen = true
                                    hasAny = true
                                } else {
                                    ridgePath.lineTo(hit.x, hit.y)
                                    fillPath.lineTo(hit.x, hit.y)
                                }
                                segLastX = hit.x
                            }
                            closeCurrentSegment()

                            if (hasAny) {
                                if (fillAlpha > 0.03f) {
                                    drawPath(
                                        fillPath,
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                bandTops[b].copy(alpha = fillAlpha),
                                                bandBottoms[b].copy(alpha = fillAlpha),
                                            ),
                                            startY = minY.coerceIn(0f, h - 10f),
                                            endY = h,
                                        )
                                    )
                                }
                                val strokeCol = if (state.horizonAlignMode) palette.sunGold else bandCrests[b]
                                drawPath(ridgePath, strokeCol.copy(alpha = strokeAlpha), style = Stroke(if (b == 4) 2.2f else 1.8f))
                            }
                        }
                    }
                }

                // 2B. 0° HORIZON LEVEL OR 400 km EARTH-CURVATURE FLIGHT HORIZON DIP LINE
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
                            if (state.flight.active) palette.accentBright.copy(alpha = 0.6f) else palette.textSecondary.copy(alpha = 0.45f),
                            style = Stroke(if (state.flight.active) 2.2f else 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
                        )
                    }
                }

                // 2C. LIVE 3D SUN & MOON ORBITAL ARCS
                val celestial = state.celestial
                if (celestial != null && state.settings.showSunMoonArcs) {
                    // Sun 24h arc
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
                        palette.sunGold.copy(alpha = 0.65f),
                        style = Stroke(2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
                    )

                    // Moon 24h arc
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
                        palette.moonSilver.copy(alpha = 0.50f),
                        style = Stroke(2.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
                    )

                    // Current Sun disc
                    if (celestial.sunNow.elevationDeg > -4.0) {
                        val sHit = projectDirection(celestial.sunNow.azimuthDeg, celestial.sunNow.elevationDeg, state.pose.basis, w, h)
                        if (sHit.onScreen) {
                            drawCircle(palette.sunGold.copy(alpha = 0.25f), 28f, Offset(sHit.x, sHit.y))
                            drawCircle(palette.sunGold, 13f, Offset(sHit.x, sHit.y))
                            drawCircle(Color.White, 7f, Offset(sHit.x, sHit.y))
                        }
                    }

                    // Current Moon disc
                    if (celestial.moonNow.elevationDeg > -4.0) {
                        val mHit = projectDirection(celestial.moonNow.azimuthDeg, celestial.moonNow.elevationDeg, state.pose.basis, w, h)
                        if (mHit.onScreen) {
                            drawCircle(palette.moonSilver.copy(alpha = 0.22f), 22f, Offset(mHit.x, mHit.y))
                            drawCircle(palette.moonSilver, 10f, Offset(mHit.x, mHit.y))
                        }
                    }
                }

                // 2D. LEADER STEMS FOR SIMULTANEOUS PEAKFINDER LABELS
                for (pl in placedLabels) {
                    val stemColor = if (pl.landmark.place.isHome) palette.success else palette.accentBright.copy(alpha = 0.8f)
                    drawLine(
                        color = stemColor,
                        start = Offset(pl.anchorX, pl.anchorY),
                        end = Offset(pl.boxLeft + pl.boxWidth / 2f, pl.boxTop + pl.boxHeight),
                        strokeWidth = 1.8f,
                    )
                    drawCircle(stemColor, 4.5f, Offset(pl.anchorX, pl.anchorY))
                    drawCircle(Color.White, 2f, Offset(pl.anchorX, pl.anchorY))
                }

                // 2E. TRUE 3D PERSPECTIVE TARGET SIGHTLINE
                if (target != null && targetHit != null && targetHit.onScreen && targetHit.depthM > 0.4) {
                    val topClear = h * 0.13f
                    for (sample in target.sightline3D) {
                        val pt = projectEnu(sample.enu, state.pose.basis, w, h)
                        if (!pt.onScreen || pt.y < topClear) continue
                        val radius = (6.5f - (sample.distanceM / (target.los?.distanceM ?: 20_000.0)).toFloat() * 2f).coerceIn(3.5f, 6.8f)
                        if (sample.isHidden) {
                            drawCircle(Color(0x661C2434), radius, Offset(pt.x, pt.y))
                            drawCircle(palette.warning, radius, Offset(pt.x, pt.y), style = Stroke(1.8f))
                        } else {
                            drawCircle(palette.accent, radius, Offset(pt.x, pt.y))
                            drawCircle(Color.White.copy(alpha = 0.9f), radius, Offset(pt.x, pt.y), style = Stroke(1.2f))
                        }
                    }

                    // Target Lock Reticle
                    val c = Offset(targetHit.x, targetHit.y)
                    val ringCol = if (target.los?.isHidden == true) palette.warning else palette.accentBright
                    drawCircle(ringCol.copy(alpha = 0.22f), 28f, c)
                    drawCircle(ringCol, 22f, c, style = Stroke(2.2f))
                    drawCircle(palette.accent, 6.5f, c)
                    drawCircle(Color.White, 6.5f, c, style = Stroke(2f))
                }

                // 2F. DIGITAL TELESCOPE / BINOCULAR RETICLE
                if (state.telescopeMode) {
                    val c = Offset(w / 2f, h / 2f)
                    val r = minOf(w, h) * 0.24f
                    drawCircle(palette.accentBright.copy(alpha = 0.75f), r, c, style = Stroke(2f))
                    drawLine(palette.accentBright.copy(alpha = 0.7f), Offset(c.x - r - 18f, c.y), Offset(c.x - 16f, c.y), 1.8f)
                    drawLine(palette.accentBright.copy(alpha = 0.7f), Offset(c.x + 16f, c.y), Offset(c.x + r + 18f, c.y), 1.8f)
                    drawLine(palette.accentBright.copy(alpha = 0.7f), Offset(c.x, c.y - r - 18f), Offset(c.x, c.y - 16f), 1.8f)
                    drawLine(palette.accentBright.copy(alpha = 0.7f), Offset(c.x, c.y + 16f), Offset(c.x, c.y + r + 18f), 1.8f)
                    drawCircle(palette.accentBright, 3f, c)
                }

                // 2G. Subtle top/bottom vignette for HUD legibility when camera is active
                if (blend < 0.8f) {
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.42f),
                            0.18f to Color.Transparent,
                            0.68f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.52f),
                        )
                    )
                }
            }

            // 2H. CLICKABLE SIMULTANEOUS PEAKFINDER MICRO-TAGS (sleek & non-overlapping!)
            for (pl in placedLabels) {
                val lm = pl.landmark
                val badgeAccent = when {
                    lm.place.isHome -> palette.success
                    lm.place.kind == PlaceKind.PEAK -> palette.accentBright
                    else -> palette.textSecondary
                }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(pl.boxLeft.roundToInt(), pl.boxTop.roundToInt()) }
                        .widthIn(min = 78.dp, max = 114.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surfaceSolid.copy(alpha = 0.84f))
                        .border(0.8.dp, badgeAccent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .clickable { vm.selectTarget(lm.place) }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Column {
                        Text(
                            text = lm.place.name,
                            color = palette.textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 12.sp,
                        )
                        Text(
                            text = buildString {
                                append(formatDistance(lm.distanceM, state.settings.useImperial))
                                lm.place.elevationM?.let { append(" · ${formatMeters(it, state.settings.useImperial)}") }
                            },
                            color = badgeAccent,
                            fontSize = 9.sp,
                            maxLines = 1,
                            lineHeight = 11.sp,
                        )
                    }
                }
            }

            // 2I. FLOATING ON-SCREEN TARGET CALLOUT TAG
            if (target != null && targetCalloutPos != null && targetGeo != null) {
                val hidden = target.los?.isHidden == true
                Row(
                    modifier = Modifier
                        .offset { IntOffset(targetCalloutPos.x.roundToInt(), targetCalloutPos.y.roundToInt()) }
                        .widthIn(max = 196.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceGlass)
                        .border(1.2.dp, if (hidden) palette.warning else palette.accent, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (target.place.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                        contentDescription = null,
                        tint = if (target.place.isHome) palette.success else palette.accentBright,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text(
                            text = target.place.name,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (hidden) "Behind ridge" else "In view",
                                color = if (hidden) palette.warning else palette.success,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = " · ${formatDistance(targetGeo.distanceM, state.settings.useImperial)}",
                                color = palette.textSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // 3. TOP COCKPIT HUD: Compass Tape + Status Pills + 1-Tap "Find Home"
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            CompassTape(
                headingDeg = state.pose.headingDeg,
                accuracyDeg = state.pose.accuracyDeg,
                level = state.pose.level,
                magneticInterference = state.pose.magneticInterference,
                gyroHold = state.gyroHold,
                targetBearingDeg = targetGeo?.bearingDeg,
                homeBearingDeg = homeBearing,
                sunAzimuthDeg = state.celestial?.sunNow?.takeIf { it.elevationDeg > -3.0 }?.azimuthDeg,
                moonAzimuthDeg = state.celestial?.moonNow?.takeIf { it.elevationDeg > -3.0 }?.azimuthDeg,
                onClickStatus = { vm.openSheet(Sheet.Calibration) },
                compact = isLandscape,
                useMagneticNorth = state.settings.useMagneticNorth,
                declinationDeg = state.observer.declinationDeg,
            )

            Spacer(Modifier.height(if (isLandscape) 4.dp else 7.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Single unified GPS + Elevation pill (replaces 2 separate chips for a much cleaner HUD!)
                val gpsPrefix = when {
                    state.observer.isTeleported -> state.observer.teleportName ?: "Virtual"
                    state.observer.gpsAccuracyM != null -> "GPS ±${state.observer.gpsAccuracyM.roundToInt()}m"
                    else -> "GPS"
                }
                val altText = if (state.observer.altitudeBoostM > 1.0) {
                    "${formatMeters(state.observer.effectiveEyeM, state.settings.useImperial)} (+${state.observer.altitudeBoostM.roundToInt()}m)"
                } else {
                    formatMeters(state.observer.groundM, state.settings.useImperial)
                }
                StatusPill(
                    text = "$gpsPrefix · $altText",
                    dotColor = if (state.observer.isTeleported) palette.warning else if (state.observer.hasRealGpsFix) palette.success else palette.warning,
                    onClick = { vm.openSheet(Sheet.SensorHealth) },
                )

                Spacer(Modifier.weight(1f))

                // 1-TAP "FIND HOME" BUTTON!
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (state.target?.place?.isHome == true) palette.success else palette.surfaceChip)
                        .border(1.dp, palette.success.copy(alpha = 0.7f), RoundedCornerShape(50))
                        .clickable { vm.aimAtHome() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Home,
                        contentDescription = "Find Home",
                        tint = if (state.target?.place?.isHome == true) Color.Black else palette.success,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Home",
                        color = if (state.target?.place?.isHome == true) Color.Black else palette.textPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Airplane Window Mode compact telemetry strip (OR Interactive 3D Teleport Summit Bar!)
            if (state.flight.active) {
                val f = state.flight
                val fp = f.pose
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceSolid)
                        .border(1.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .clickable { vm.openFlightSetup() }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Flight, null, tint = palette.accentBright, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            val altFt = fp?.let { (it.altitudeM * 3.28084).roundToInt() } ?: f.cruiseAltitudeFt
                            val spd = fp?.groundSpeedKmh?.roundToInt() ?: 850
                            val cab = f.cabinAltitudeFt?.let { " · Cab ${it}ft" } ?: ""
                            Text(
                                "${f.origin.iata}→${f.destination.iata} · ${altFt}ft · ${spd}km/h$cab",
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Lock",
                                color = palette.accentBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.accent.copy(alpha = 0.2f))
                                    .clickable { vm.lockWindowSeatGyro() }
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                            Text(
                                if (f.nightFlightAntiGlare) "Day" else "Night",
                                color = if (f.nightFlightAntiGlare) palette.danger else palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surfaceChip)
                                    .clickable { vm.toggleNightFlightMode() }
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    f.passingHomeAlert?.let { h ->
                        val timing = if (h.passedAlready) "passed" else "in ${h.etaMinutes} min"
                        Text(
                            "Home (${h.place.name}): ${(h.closestDistanceM / 1000.0).roundToInt()} km on ${h.windowSide.label} · $timing",
                            color = palette.success,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else if (state.observer.isTeleported || state.observer.altitudeBoostM > 1.0) {
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceSolid.copy(alpha = 0.92f))
                        .border(1.2.dp, palette.warning.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Terrain, null, tint = palette.warning, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.observer.isTeleported) "3D View: ${state.observer.teleportName ?: "Virtual"}"
                            else "Elevated +${state.observer.altitudeBoostM.roundToInt()}m",
                            color = palette.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "+100m",
                            color = palette.success,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.success.copy(alpha = 0.18f))
                                .clickable { vm.setAltitudeBoost(state.observer.altitudeBoostM + 100.0) }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                        if (state.observer.altitudeBoostM > 1.0) {
                            Text(
                                if (state.observer.altitudeBoostM >= 100.0) "-100m" else "0m",
                                color = palette.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surfaceChip)
                                    .clickable { vm.setAltitudeBoost((state.observer.altitudeBoostM - 100.0).coerceAtLeast(0.0)) }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                        if (!state.demoMode) {
                            Text(
                                if (state.touchPanMode) "Gyro" else "Drag",
                                color = palette.accentBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.accent.copy(alpha = 0.2f))
                                    .clickable { vm.toggleTouchPanMode() }
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                        Text(
                            "Live",
                            color = Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.warning)
                                .clickable { vm.returnToGpsLocation() }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // Live offline pack download progress pill on CameraScreen
            if (state.offlineDownload.active) {
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceSolid.copy(alpha = 0.9f))
                        .border(1.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.CloudDownload, null, tint = palette.accentBright, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = state.offlineDownload.label,
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Non-blocking Permission recovery pill when Camera or Location was denied
            if ((!state.hasCameraPermission || !state.hasLocationPermission) && !state.demoMode) {
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.warning.copy(alpha = 0.22f))
                        .border(1.dp, palette.warning, RoundedCornerShape(12.dp))
                        .clickable { onRequestPermissions() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Security, null, tint = palette.warning, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    val what = when {
                        !state.hasCameraPermission && !state.hasLocationPermission -> "Grant Camera & Location"
                        !state.hasCameraPermission -> "Grant Camera for live AR"
                        else -> "Grant Location for GPS"
                    }
                    Text(what, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Magnetic interference live alert!
            if (state.pose.magneticInterference && !state.gyroHold && !state.touchPanMode) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.danger.copy(alpha = 0.25f))
                        .border(1.dp, palette.danger, RoundedCornerShape(12.dp))
                        .clickable { vm.setGyroHold(true) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Magnetic interference (${state.pose.magneticFieldUt?.roundToInt()} µT) · Tap to lock with Gyro",
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // 4. LEFT MINI VIEWSHED RADAR (auto-hides during off-screen turn card, flight HUD, or open drawer so UI never collides)
        val offscreenGuiding = target != null && targetHit != null && !targetHit.onScreen
        val hasExtraTopStrip = state.observer.isTeleported ||
            state.observer.altitudeBoostM > 1.0 ||
            state.offlineDownload.active ||
            ((!state.hasCameraPermission || !state.hasLocationPermission) && !state.demoMode) ||
            (state.pose.magneticInterference && !state.gyroHold && !state.touchPanMode)

        if (state.settings.showViewshedRadar && !state.horizonAlignMode && state.sheet == Sheet.None && !offscreenGuiding && !toolsExpanded && !state.flight.active) {
            ViewshedMiniRadar(
                headingDeg = state.pose.headingDeg,
                fovDeg = state.horizontalFovDeg,
                panorama = state.panorama,
                landmarks = state.visibleLandmarks,
                targetBearingDeg = targetGeo?.bearingDeg,
                onClick = { vm.navigate(Route.Map) },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(
                        start = 12.dp,
                        top = when {
                            isLandscape && hasExtraTopStrip -> 124.dp
                            isLandscape -> 94.dp
                            hasExtraTopStrip -> 168.dp
                            else -> 128.dp
                        },
                    ),
            )
        }

        // 5. RIGHT FLOATING QUICK-DOCK (Minimalist 3-button primary rail + side-by-side scrollable Tools Drawer!)
        if (!state.horizonAlignMode && state.sheet == Sheet.None) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedVisibility(visible = toolsExpanded) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = if (isLandscape) 216.dp else 440.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(palette.surfaceSolid)
                            .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        LabeledToolRow(Icons.Outlined.Flight, if (state.flight.active) "Flight Controls" else "Airplane Mode", active = state.flight.active) {
                            toolsExpanded = false; vm.openFlightSetup()
                        }
                        LabeledToolRow(Icons.Outlined.Terrain, "Visible Peaks") {
                            toolsExpanded = false; vm.openSheet(Sheet.VisiblePeaks)
                        }
                        LabeledToolRow(Icons.Outlined.WbSunny, "Sun & Moon", active = state.timeOffsetMinutes != 0 || state.dateOffsetDays != 0) {
                            toolsExpanded = false; vm.openSheet(Sheet.SunMoon)
                        }
                        LabeledToolRow(Icons.Outlined.Explore, "Calibrate", active = state.gyroHold) {
                            toolsExpanded = false; vm.openSheet(Sheet.Calibration)
                        }
                        LabeledToolRow(Icons.Outlined.TouchApp, if (state.touchPanMode) "Live Compass" else "Touch Pan", active = state.touchPanMode) {
                            toolsExpanded = false; vm.toggleTouchPanMode()
                        }
                        LabeledToolRow(Icons.Outlined.CameraAlt, "AR Snapshot") {
                            toolsExpanded = false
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
                        }
                        LabeledToolRow(Icons.Outlined.PhotoLibrary, "Photo Peak ID") {
                            toolsExpanded = false; onPickPhotoForId()
                        }
                        LabeledToolRow(Icons.Outlined.Settings, "Settings") {
                            toolsExpanded = false; vm.navigate(Route.Settings)
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Always-clean 3-icon primary rail
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.surfaceGlass)
                            .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DockButton(Icons.Outlined.Layers, "Panorama & Fly", active = state.settings.panoramaBlend > 0.5f || state.observer.altitudeBoostM > 1.0) {
                            toolsExpanded = false; vm.openSheet(Sheet.LayersAndFly)
                        }
                        DockButton(Icons.Outlined.FilterCenterFocus, "Telescope", active = state.telescopeMode) {
                            toolsExpanded = false; vm.toggleTelescopeMode()
                        }
                        DockButton(
                            icon = if (toolsExpanded) Icons.Outlined.Close else Icons.Outlined.MoreHoriz,
                            label = "Tools",
                            active = toolsExpanded,
                        ) {
                            toolsExpanded = !toolsExpanded
                        }
                    }

                    // Zoom badge button (cycles 1x -> 2x -> 4x -> minZoom)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.surfaceChip)
                            .border(1.dp, palette.border, RoundedCornerShape(50))
                            .clickable {
                                val next = when {
                                    state.zoomRatio < 0.9 -> 1.0
                                    state.zoomRatio < 1.8 -> minOf(2.0, state.maxZoom)
                                    state.zoomRatio < 3.5 -> minOf(4.0, state.maxZoom)
                                    else -> state.minZoom
                                }
                                vm.setZoom(next)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = if (state.zoomRatio < 1.0) String.format("%.1fx", state.zoomRatio) else "${state.zoomRatio.roundToInt()}x",
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // 6. DRAG-TO-ALIGN SKYLINE CALIBRATION BAR
        if (state.horizonAlignMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.surfaceSolid)
                    .border(1.5.dp, palette.sunGold, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("DRAG-TO-ALIGN SKYLINE LOCK", color = palette.sunGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Slide the golden mountain outlines onto the real peaks.\nShift: ${String.format("%+.1f°", state.pendingAlignHeadingDelta)} heading · ${String.format("%+.1f°", state.pendingAlignPitchDelta)} pitch",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = vm::cancelHorizonAlign, modifier = Modifier.weight(1f)) {
                        Text("Cancel", color = palette.textPrimary)
                    }
                    Button(
                        onClick = vm::commitHorizonAlign,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    ) {
                        Text("Lock Alignment", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 7. OFF-SCREEN TURN / TILT GUIDANCE CARD & EDGE DOCK ARROW (never shown when standing right on target < 25 m!)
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

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(50))
                        .background(palette.surfaceGlass)
                        .border(1.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Navigation,
                        contentDescription = null,
                        tint = palette.accentBright,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = arrowRotation },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = primaryPrompt,
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "· ${target.place.name} · ${formatDistance(targetGeo.distanceM, state.settings.useImperial)}",
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 270.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.surfaceGlass)
                        .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Navigation,
                            contentDescription = null,
                            tint = palette.accentBright,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { rotationZ = arrowRotation },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = primaryPrompt,
                        color = palette.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "to face ${target.place.name} · ${formatDistance(targetGeo.distanceM, state.settings.useImperial)} ${formatBearing(targetGeo.bearingDeg)}",
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                    )
                }
            }

            // Screen edge dock arrow (portrait only, clear of compass, right rail, and bottom dock!)
            if (!isLandscape) {
                val edgeAlign = when (anchor.edge) {
                    ScreenEdge.LEFT -> Alignment.CenterStart
                    ScreenEdge.RIGHT -> Alignment.CenterEnd
                    ScreenEdge.TOP -> Alignment.TopCenter
                    ScreenEdge.BOTTOM -> Alignment.BottomCenter
                }
                val edgeGlyph = when (anchor.edge) {
                    ScreenEdge.LEFT -> "<<"
                    ScreenEdge.RIGHT -> ">>"
                    ScreenEdge.TOP -> "^^"
                    ScreenEdge.BOTTOM -> "vv"
                }
                val edgeSub = if (verticalOnly) {
                    val pitchDiff = ((targetApparentElev ?: 0.0) - state.pose.pitchDeg).roundToInt()
                    "${abs(pitchDiff)}°"
                } else {
                    "${guidance.magnitude}°"
                }
                Column(
                    modifier = Modifier
                        .align(edgeAlign)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(
                            start = 8.dp,
                            end = if (anchor.edge == ScreenEdge.RIGHT) 64.dp else 8.dp,
                            top = if (anchor.edge == ScreenEdge.TOP) 136.dp else 6.dp,
                            bottom = if (anchor.edge == ScreenEdge.BOTTOM) 148.dp else 6.dp,
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceGlass)
                        .border(1.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 9.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (target.place.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                        contentDescription = null,
                        tint = palette.accentBright,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = edgeGlyph,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = edgeSub,
                        color = palette.accentBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 8. BOTTOM TARGET CARD + SEARCH BAR DOCK
        if (!state.horizonAlignMode && state.sheet == Sheet.None) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Active Target Detail Card (when on screen) OR compact guiding bar (when off screen)
                if (target != null && targetGeo != null) {
                    val onScreen = targetHit?.onScreen == true
                    val isFav = state.pins.any {
                        it.isFavorite && (
                            "pin-${it.id}" == target.place.id ||
                                inverseGeodesic(LatLon(it.latitude, it.longitude), LatLon(target.place.latitude, target.place.longitude)).distanceM < 80.0
                            )
                    }
                    if (onScreen && isLandscape) {
                        // Sleek single-row Landscape Target Card (preserves full camera view + Search/Map access!)
                        val los = target.los
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.surfaceGlass)
                                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (target.place.isHome) palette.success else palette.accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (target.place.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    target.place.name,
                                    color = palette.textPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${formatDistance(targetGeo.distanceM, state.settings.useImperial)} · ${formatBearing(targetGeo.bearingDeg)} · ${formatMeters(target.elevationM, state.settings.useImperial)}",
                                    color = palette.textSecondary,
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
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.warning.copy(alpha = 0.22f))
                                        .clickable { vm.liftOverBlockingRidge() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                "Fly",
                                color = palette.success,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.success.copy(alpha = 0.16f))
                                    .clickable { vm.teleportTo(target.place.name, target.place.latitude, target.place.longitude) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            CircleIconBtn(if (isFav) Icons.Outlined.Star else Icons.Outlined.StarBorder, "Favorite") { vm.toggleTargetFavorite() }
                            Spacer(Modifier.width(5.dp))
                            CircleIconBtn(Icons.Outlined.Search, "Search") { vm.openSheet(Sheet.Search) }
                            Spacer(Modifier.width(5.dp))
                            CircleIconBtn(Icons.Outlined.Map, "Viewshed Map") { vm.navigate(Route.Map) }
                            Spacer(Modifier.width(5.dp))
                            CircleIconBtn(Icons.Outlined.Close, "Clear target") { vm.clearTarget() }
                        }
                    } else if (onScreen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(palette.surfaceGlass)
                                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                                .padding(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (target.place.isHome) palette.success else palette.accent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (target.place.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(target.place.name, color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(target.place.subtitle, color = palette.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(palette.surfaceChip)
                                        .clickable { vm.toggleTargetFavorite() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                        contentDescription = "Favorite",
                                        tint = if (isFav) palette.sunGold else palette.textSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(palette.surfaceChip)
                                        .clickable { vm.clearTarget() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Outlined.Close, "Clear target", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                MetricCol("DISTANCE", formatDistance(targetGeo.distanceM, state.settings.useImperial))
                                MetricCol("BEARING", formatBearing(targetGeo.bearingDeg))
                                MetricCol("ELEVATION", formatMeters(target.elevationM, state.settings.useImperial))
                            }

                            val los = target.los
                            if (los != null) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (los.isHidden) palette.warning.copy(alpha = 0.16f) else palette.success.copy(alpha = 0.14f))
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = occlusionPhrase(los, state.settings.useImperial),
                                        color = palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (los.isHidden) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Lift Over",
                                            color = palette.warning,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(palette.warning.copy(alpha = 0.22f))
                                                .clickable { vm.liftOverBlockingRidge() }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Directions in Google Maps",
                                    color = palette.accentBright,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${target.place.latitude},${target.place.longitude}")
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { vm.showBanner("No maps or browser app installed") }
                                    },
                                )
                                Text(
                                    text = "Fly Here",
                                    color = palette.success,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        vm.teleportTo(target.place.name, target.place.latitude, target.place.longitude)
                                    },
                                )
                            }
                        }
                    } else {
                        // Compact off-screen guiding footer bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(palette.surfaceGlass)
                                .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (target.place.isHome) palette.success else palette.accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (target.place.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(target.place.name, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (targetGeo.distanceM < 25.0) "You're right here!"
                                    else "Guiding · ${formatBearing(targetGeo.bearingDeg)} · ${formatDistance(targetGeo.distanceM, state.settings.useImperial)}",
                                    color = palette.textSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isLandscape) {
                                CircleIconBtn(Icons.Outlined.Search, "Search") { vm.openSheet(Sheet.Search) }
                                Spacer(Modifier.width(6.dp))
                                CircleIconBtn(Icons.Outlined.Map, "Viewshed Map") { vm.navigate(Route.Map) }
                                Spacer(Modifier.width(6.dp))
                            }
                            Icon(
                                Icons.Outlined.Close,
                                "Clear",
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { vm.clearTarget() }
                                    .padding(4.dp),
                            )
                        }
                    }
                }

                // Bottom Search Bar + Voice + Favorites + Map (hidden in landscape while target card is showing to prevent double-stacking!)
                if (!isLandscape || target == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(palette.surfaceGlass)
                            .border(1.dp, palette.border, RoundedCornerShape(28.dp))
                            .clickable { vm.openSheet(Sheet.Search) }
                            .padding(horizontal = 14.dp, vertical = if (isLandscape) 8.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Search, null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Search places, peaks...",
                            color = palette.textSecondary,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        CircleIconBtn(Icons.Outlined.Mic, "Voice search", onLaunchVoiceSearch)
                        Spacer(Modifier.width(6.dp))
                        CircleIconBtn(Icons.Outlined.Map, "Viewshed Map") { vm.navigate(Route.Map) }
                        Spacer(Modifier.width(6.dp))
                        CircleIconBtn(Icons.Outlined.Star, "Pins & Peak Bagger") { vm.navigate(Route.Favorites) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    icon: ImageVector? = null,
    dotColor: Color? = null,
    onClick: () -> Unit,
) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(palette.surfaceChip)
            .border(1.dp, palette.border, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dotColor != null && icon == null) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        if (icon != null) {
            Icon(icon, null, tint = dotColor ?: palette.textSecondary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val palette = LocalSightlinePalette.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) palette.accent else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.White else palette.textPrimary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun LabeledToolRow(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) palette.accentBright else palette.textPrimary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = label,
            color = if (active) palette.accentBright else palette.textPrimary,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun CircleIconBtn(icon: ImageVector, contentDesc: String, onClick: () -> Unit) {
    val palette = LocalSightlinePalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(palette.surfaceChip)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDesc, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun MetricCol(label: String, value: String) {
    val palette = LocalSightlinePalette.current
    Column {
        Text(label, color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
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
        Box(Modifier.fillMaxSize().background(Color(0xFF13202B)))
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
