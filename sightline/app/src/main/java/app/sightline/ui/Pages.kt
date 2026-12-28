package app.sightline.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sightline.BuildConfig
import app.sightline.core.geo.CameraPose
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.basisFromPose
import app.sightline.core.geo.directGeodesic
import app.sightline.core.geo.formatBearing
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatLatLon
import app.sightline.core.geo.formatMeters
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.projectDirection
import app.sightline.core.geo.signedDeltaDegrees
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import app.sightline.net.UpdateState
import app.sightline.ui.theme.LocalSightlinePalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
private fun PageTopBar(title: String, subtitle: String? = null, onBack: () -> Unit) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(palette.surfaceChip)
                .clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = palette.textPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = palette.textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = palette.textSecondary, fontSize = 12.sp)
        }
    }
}

// =========================================================================
// 1. FAVORITES, HOME PIN & PEAK BAGGER SUMMIT LOG + GPX BACKUP/RESTORE
// =========================================================================
@Composable
fun FavoritesAndSummitLogPage(
    state: UiState,
    vm: SightlineViewModel,
    onImportGpx: () -> Unit,
) {
    val palette = LocalSightlinePalette.current
    val context = LocalContext.current
    val visitedCount = state.pins.count { it.visited }
    val highestVisitedM = state.pins.filter { it.visited }.mapNotNull { it.elevationM }.maxOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.surfaceSolid)
            .navigationBarsPadding()
    ) {
        PageTopBar("Pins & Peak Bagger", "${state.pins.size} saved pins · $visitedCount summits logged") {
            vm.navigate(Route.Camera)
        }

        // Peak Bagger Stats Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceChip)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("HOME PIN", color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(
                    state.homePin?.name ?: "Not set",
                    color = palette.success,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SUMMITS", color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("$visitedCount", color = palette.accentBright, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("HIGHEST", color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(highestVisitedM?.let { formatMeters(it, state.settings.useImperial) } ?: "—", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(10.dp))

        // GPX Backup / Restore buttons
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { vm.exportAndSharePinsGpx(context) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp), tint = palette.accentBright)
                Spacer(Modifier.width(6.dp))
                Text("Export GPX", color = palette.textPrimary, fontSize = 12.sp, maxLines = 1)
            }
            OutlinedButton(onClick = onImportGpx, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.UploadFile, null, modifier = Modifier.size(16.dp), tint = palette.success)
                Spacer(Modifier.width(6.dp))
                Text("Import GPX", color = palette.textPrimary, fontSize = 12.sp, maxLines = 1)
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.pins, key = { it.id }) { pin ->
                val geo = inverseGeodesic(state.observer.latLon, LatLon(pin.latitude, pin.longitude))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceChip)
                        .border(1.dp, if (pin.isHome) palette.success.copy(alpha = 0.6f) else palette.border, RoundedCornerShape(16.dp))
                        .clickable { vm.selectPin(pin) }
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (pin.isHome) Icons.Outlined.Home else Icons.Outlined.Terrain,
                            contentDescription = null,
                            tint = if (pin.isHome) palette.success else palette.accentBright,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pin.name, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${formatDistance(geo.distanceM, state.settings.useImperial)} · ${formatBearing(geo.bearingDeg)}" +
                                    (pin.elevationM?.let { " · ${formatMeters(it, state.settings.useImperial)}" } ?: ""),
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Outlined.CheckCircle,
                            "Summit visited",
                            tint = if (pin.visited) palette.success else palette.textTertiary.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp).clickable { vm.togglePinVisited(pin) },
                        )
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            Icons.Outlined.Delete,
                            "Delete",
                            tint = palette.danger.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp).clickable { vm.deletePin(pin) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!pin.isHome) {
                            Text(
                                "Set as Home",
                                color = palette.success,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { vm.setPinAsHome(pin) },
                            )
                        }
                        Text(
                            "Fly Here",
                            color = palette.accentBright,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { vm.teleportTo(pin.name, pin.latitude, pin.longitude) },
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 2. INTERACTIVE 360° VIEWSHED & RADAR MAP PAGE (Tap to Target / Teleport / Pin)
// =========================================================================
@Composable
fun ViewshedMapPage(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val density = LocalDensity.current
    var rangeKm by remember { mutableDoubleStateOf(30.0) }
    var tappedPoint by remember { mutableStateOf<LatLon?>(null) }
    var snappedLandmark by remember { mutableStateOf<VisibleLandmark?>(null) }
    val snapRadiusPx = with(density) { 18.dp.toPx() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.surfaceSolid)
            .navigationBarsPadding()
    ) {
        PageTopBar("360° Viewshed Radar Map", "Tap any peak dot or spot to aim, pin, or fly there") {
            vm.navigate(Route.Camera)
        }

        // Range selector chips
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(10.0, 30.0, 60.0, 100.0).forEach { r ->
                val sel = rangeKm == r
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) palette.accent else palette.surfaceChip)
                        .clickable { rangeKm = r }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${r.toInt()} km", color = if (sel) Color.White else palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Interactive Radar Canvas (North-up)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(14.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0A131C))
                .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                .pointerInput(rangeKm, state.observer, state.visibleLandmarks) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val maxR = minOf(cx, cy) * 0.86f
                        // First check if user tapped near a known landmark dot on the radar!
                        var bestLm: VisibleLandmark? = null
                        var bestPxDist = snapRadiusPx
                        for (lm in state.visibleLandmarks) {
                            if (lm.distanceM > rangeKm * 1000.0) continue
                            val az = Math.toRadians(lm.bearingDeg - 90.0)
                            val frac = (lm.distanceM / (rangeKm * 1000.0)).toFloat()
                            val px = cx + (cos(az) * maxR * frac).toFloat()
                            val py = cy + (sin(az) * maxR * frac).toFloat()
                            val d = hypot(offset.x - px, offset.y - py)
                            if (d < bestPxDist) {
                                bestPxDist = d
                                bestLm = lm
                            }
                        }
                        if (bestLm != null) {
                            snappedLandmark = bestLm
                            tappedPoint = LatLon(bestLm.place.latitude, bestLm.place.longitude)
                        } else {
                            snappedLandmark = null
                            val dx = offset.x - cx
                            val dy = -(offset.y - cy) // North is up!
                            val distFrac = (hypot(dx, dy) / maxR).coerceIn(0f, 1.0f)
                            val bearing = ((atan2(dx.toDouble(), dy.toDouble()) * 180.0 / PI) + 360.0) % 360.0
                            val distM = distFrac * rangeKm * 1000.0
                            tappedPoint = directGeodesic(state.observer.latLon, bearing, distM)
                        }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val maxR = minOf(c.x, c.y) * 0.86f
                val radarGridCol = Color.White.copy(alpha = 0.22f)

                // Range rings (always high-contrast on dark #0A131C radar, even in Sunlight theme!)
                for (f in listOf(0.25f, 0.5f, 0.75f, 1.0f)) {
                    drawCircle(radarGridCol, maxR * f, c, style = Stroke(1.2f))
                }
                // N/E/S/W crosshairs
                drawLine(radarGridCol, Offset(c.x, c.y - maxR), Offset(c.x, c.y + maxR), 1f)
                drawLine(radarGridCol, Offset(c.x - maxR, c.y), Offset(c.x + maxR, c.y), 1f)

                // 360° Viewshed polygon (green = horizon visibility range)
                val pano = state.panorama
                if (pano != null && pano.hasTerrain) {
                    val poly = Path()
                    var started = false
                    for (i in 0 until pano.azimuthCount step 4) {
                        val az = Math.toRadians(i * pano.stepDeg - 90.0)
                        val frac = (pano.horizonDistanceM[i] / (rangeKm * 1000.0)).coerceIn(0.05, 1.0)
                        val px = c.x + (cos(az) * maxR * frac).toFloat()
                        val py = c.y + (sin(az) * maxR * frac).toFloat()
                        if (!started) { poly.moveTo(px, py); started = true } else poly.lineTo(px, py)
                    }
                    poly.close()
                    drawPath(poly, palette.success.copy(alpha = 0.16f))
                    drawPath(poly, palette.success.copy(alpha = 0.65f), style = Stroke(2f))
                }

                // Live camera FOV wedge (North-up)
                val half = (state.horizontalFovDeg / 2.0).coerceIn(8.0, 60.0)
                val a1 = Math.toRadians(state.pose.headingDeg - half - 90.0)
                val a2 = Math.toRadians(state.pose.headingDeg + half - 90.0)
                val wedge = Path().apply {
                    moveTo(c.x, c.y)
                    lineTo(c.x + (cos(a1) * maxR).toFloat(), c.y + (sin(a1) * maxR).toFloat())
                    lineTo(c.x + (cos(a2) * maxR).toFloat(), c.y + (sin(a2) * maxR).toFloat())
                    close()
                }
                drawPath(wedge, palette.accent.copy(alpha = 0.28f))

                // Landmarks & Home pin
                state.visibleLandmarks.forEach { lm ->
                    if (lm.distanceM > rangeKm * 1000.0) return@forEach
                    val az = Math.toRadians(lm.bearingDeg - 90.0)
                    val frac = (lm.distanceM / (rangeKm * 1000.0)).toFloat()
                    val px = c.x + (cos(az) * maxR * frac).toFloat()
                    val py = c.y + (sin(az) * maxR * frac).toFloat()
                    val col = when {
                        lm.place.isHome -> palette.success
                        lm.place.id == state.target?.place?.id -> palette.warning
                        lm.isVisible -> palette.accentBright
                        else -> Color.White.copy(alpha = 0.35f)
                    }
                    drawCircle(col, if (lm.place.isHome) 7f else 4.5f, Offset(px, py))
                }

                // Tapped point marker
                tappedPoint?.let { tp ->
                    val g = inverseGeodesic(state.observer.latLon, tp)
                    val az = Math.toRadians(g.bearingDeg - 90.0)
                    val frac = (g.distanceM / (rangeKm * 1000.0)).coerceAtMost(1.0).toFloat()
                    val px = c.x + (cos(az) * maxR * frac).toFloat()
                    val py = c.y + (sin(az) * maxR * frac).toFloat()
                    drawLine(palette.danger, c, Offset(px, py), 2f)
                    drawCircle(palette.danger, 9f, Offset(px, py))
                    drawCircle(Color.White, 4f, Offset(px, py))
                }

                // Observer center
                drawCircle(Color.White, 6f, c)
                drawCircle(palette.accent, 3.5f, c)
            }

            // Cardinal labels on dark radar
            Text("N", color = palette.danger, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
            Text("S", color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
            Text("E", color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp))
            Text("W", color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp))
        }

        // Action bar for tapped radar spot
        val tp = tappedPoint
        if (tp != null) {
            val g = inverseGeodesic(state.observer.latLon, tp)
            val snapped = snappedLandmark
            val labelTitle = snapped?.place?.name ?: "Tapped Point"
            val coordsText = formatLatLon(tp.latitude, tp.longitude, 4)
            val compactPad = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceChip)
                    .padding(12.dp)
            ) {
                Text(
                    "$labelTitle · ${formatDistance(g.distanceM, state.settings.useImperial)} · ${formatBearing(g.bearingDeg)}",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            vm.selectTarget(
                                snapped?.place ?: IndexedPlace(
                                    id = "map-${System.currentTimeMillis()}",
                                    name = "Map Pin",
                                    subtitle = coordsText,
                                    latitude = tp.latitude,
                                    longitude = tp.longitude,
                                    kind = PlaceKind.PIN,
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = compactPad,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    ) { Text("Aim Here", color = Color.White, fontSize = 12.sp, maxLines = 1) }

                    OutlinedButton(
                        onClick = { vm.teleportTo(snapped?.place?.name ?: "Map Viewpoint", tp.latitude, tp.longitude) },
                        modifier = Modifier.weight(1f),
                        contentPadding = compactPad,
                    ) { Text("Fly Here", color = palette.success, fontSize = 12.sp, maxLines = 1) }

                    OutlinedButton(
                        onClick = {
                            vm.savePin(
                                name = snapped?.place?.name ?: "Map Pin",
                                subtitle = snapped?.place?.subtitle ?: coordsText,
                                lat = tp.latitude,
                                lon = tp.longitude,
                                elevationM = snapped?.place?.elevationM,
                                kind = snapped?.place?.kind ?: PlaceKind.PIN,
                                selectAfter = true,
                            )
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = compactPad,
                    ) { Text("Save Pin", color = palette.textPrimary, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
    }
}

// =========================================================================
// 3. POST-HIKE PHOTO PEAK IDENTIFIER STUDIO
// =========================================================================
@Composable
fun PhotoPeakIdPage(
    state: UiState,
    vm: SightlineViewModel,
    onPickPhoto: () -> Unit,
) {
    val palette = LocalSightlinePalette.current
    val context = LocalContext.current
    val p = state.photoId
    val latestFovDeg by rememberUpdatedState(p.fovDeg)
    val basis = remember(p.headingDeg, p.pitchDeg, p.fovDeg) {
        basisFromPose(CameraPose(p.headingDeg, p.pitchDeg, 0.0, p.fovDeg))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.surfaceSolid)
            .navigationBarsPadding()
    ) {
        PageTopBar("Photo Peak Identifier", p.infoMessage) { vm.navigate(Route.Camera) }

        var boxW by remember { mutableStateOf(0f) }
        var boxH by remember { mutableStateOf(0f) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val degPerPx = latestFovDeg / size.width.coerceAtLeast(320)
                        vm.adjustPhotoIdPose(-drag.x * degPerPx, drag.y * degPerPx)
                    }
                }
        ) {
            if (p.bitmap != null) {
                Image(
                    bitmap = p.bitmap.asImageBitmap(),
                    contentDescription = "Selected photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Button(onClick = onPickPhoto, colors = ButtonDefaults.buttonColors(containerColor = palette.accent)) {
                        Icon(Icons.Outlined.PhotoLibrary, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pick Photo from Gallery")
                    }
                }
            }

            // Interactive PeakFinder wireframe & peak markers over the photo (monotonic across North 0°/360°!)
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (boxW != w || boxH != h) {
                    boxW = w
                    boxH = h
                }
                val pano = p.panorama
                if (pano != null && pano.hasTerrain) {
                    val n = pano.azimuthCount
                    val centerIdx = (((p.headingDeg / pano.stepDeg).roundToInt()) % n + n) % n
                    val halfSteps = ((p.fovDeg * 0.72) / pano.stepDeg).roundToInt().coerceAtMost(n / 2)
                    val layers = pano.visibleLayersDeg
                    val totalL = layers.size.coerceAtLeast(1)
                    for (l in layers.indices) {
                        val band = layers[l]
                        val path = Path()
                        var started = false
                        var prevX = 0f
                        for (step in -halfSteps..halfSteps) {
                            val i = ((centerIdx + step) % n + n) % n
                            val az = i * pano.stepDeg
                            val el = band[i]
                            if (el.isNaN()) { started = false; continue }
                            val hit = projectDirection(az, el.toDouble(), basis, w, h)
                            if (hit.depthM <= 0.4) { started = false; continue }
                            if (!started || abs(hit.x - prevX) > w * 0.20f) {
                                path.moveTo(hit.x, hit.y)
                                started = true
                            } else {
                                path.lineTo(hit.x, hit.y)
                            }
                            prevX = hit.x
                        }
                        val t = l.toFloat() / (totalL - 1).coerceAtLeast(1)
                        val alpha = (0.90f - t * 0.55f).coerceIn(0.30f, 0.90f)
                        if (started) drawPath(path, palette.sunGold.copy(alpha = alpha), style = Stroke((2.2f - t * 1.1f).coerceIn(1.0f, 2.2f)))
                    }
                }
                p.landmarks.filter { it.isVisible }.take(20).forEach { lm ->
                    val hit = projectDirection(lm.bearingDeg, lm.apparentElevationDeg, basis, w, h)
                    if (hit.onScreen) {
                        drawCircle(palette.accentBright, 6f, Offset(hit.x, hit.y))
                        drawCircle(Color.White, 2.5f, Offset(hit.x, hit.y))
                    }
                }
            }

            // Live peak name pills on top of the photo preview so the user sees peak names BEFORE exporting!
            if (boxW > 100f && boxH > 100f) {
                val photoTags = remember(p.landmarks, basis, boxW, boxH) {
                    val placed = ArrayList<Pair<VisibleLandmark, Offset>>(8)
                    for (lm in p.landmarks) {
                        if (placed.size >= 8) break
                        if (!lm.isVisible) continue
                        val hit = projectDirection(lm.bearingDeg, lm.apparentElevationDeg, basis, boxW, boxH)
                        if (!hit.onScreen) continue
                        if (placed.any { (_, pt) -> abs(pt.x - hit.x) < 160f && abs(pt.y - hit.y) < 56f }) continue
                        placed += lm to Offset(hit.x, hit.y)
                    }
                    placed
                }
                for ((lm, pt) in photoTags) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (pt.x - 60f).coerceIn(8f, (boxW - 140f).coerceAtLeast(8f)).roundToInt(),
                                    (pt.y - 44f).coerceIn(8f, (boxH - 44f).coerceAtLeast(8f)).roundToInt(),
                                )
                            }
                            .widthIn(max = 128.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xCC0D141F))
                            .border(0.8.dp, palette.sunGold.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = lm.place.name,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                "Heading: ${formatBearing(p.headingDeg)} · Pitch: ${p.pitchDeg.roundToInt()}° · Lens FOV: ${p.fovDeg.roundToInt()}°",
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Slider(
                value = p.fovDeg.toFloat(),
                onValueChange = { vm.adjustPhotoIdPose(0.0, 0.0, fovDeg = it.toDouble()) },
                valueRange = 20f..100f,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f)) {
                    Text("Change Photo", color = palette.textPrimary, maxLines = 1)
                }
                Button(
                    onClick = {
                        val bmp = p.bitmap ?: return@Button
                        val aspect = bmp.width.toDouble() / bmp.height.coerceAtLeast(1).toDouble()
                        val (outW, outH) = if (aspect >= 1.0) {
                            1920 to (1920.0 / aspect).roundToInt().coerceIn(720, 1920)
                        } else {
                            (1920.0 * aspect).roundToInt().coerceIn(720, 1920) to 1920
                        }
                        vm.exportAndShareSnapshot(
                            context = context,
                            background = bmp,
                            width = outW,
                            height = outH,
                            basis = basis,
                            headingDeg = p.headingDeg,
                            observerLat = p.latitude,
                            observerLon = p.longitude,
                            observerAltM = p.elevationM,
                            panorama = p.panorama,
                            landmarks = p.landmarks,
                            targetTitle = "Labeled Photo",
                            chooserTitle = "Share Labeled Mountain Photo",
                        )
                    },
                    enabled = p.bitmap != null,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                ) {
                    Text("Export Photo", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

// =========================================================================
// 4. SETTINGS, IN-APP AUTO-UPDATER & WORLDWIDE OFFLINE PACKS PAGE
// =========================================================================
@Composable
fun SettingsPage(
    state: UiState,
    vm: SightlineViewModel,
    onRequestPermissions: () -> Unit,
) {
    val palette = LocalSightlinePalette.current
    val s = state.settings
    var apiKeyDraft by remember(s.googlePlacesApiKey) { mutableStateOf(s.googlePlacesApiKey) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.surfaceSolid)
            .navigationBarsPadding()
            .imePadding()
    ) {
        PageTopBar("Settings", "Sightline v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})") {
            vm.navigate(Route.Camera)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // --- PERMISSIONS CARD (shown whenever Camera or Location was denied) ---
            if (!state.hasCameraPermission || !state.hasLocationPermission) {
                SectionCard("PERMISSIONS REQUIRED") {
                    val missing = buildList {
                        if (!state.hasCameraPermission) add("Camera (for live AR viewfinder)")
                        if (!state.hasLocationPermission) add("Location (for GPS position & bearing)")
                    }.joinToString(" and ")
                    Text("Missing: $missing.", color = palette.warning, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRequestPermissions,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.warning),
                    ) {
                        Icon(Icons.Outlined.Security, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Grant Permissions", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // --- IN-APP AUTO-UPDATER CARD ---
            SectionCard("APP AUTO-UPDATER (GITHUB RELEASES)") {
                Text(
                    "Installed: v${BuildConfig.VERSION_NAME} · Repo: ${BuildConfig.GITHUB_REPO}",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                when (val u = state.updateState) {
                    UpdateState.Idle -> {
                        Button(
                            onClick = { vm.checkForAppUpdate(silentIfUpToDate = false) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        ) {
                            Icon(Icons.Outlined.SystemUpdate, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Check for Updates", color = Color.White)
                        }
                    }
                    UpdateState.Checking -> {
                        Text("Checking GitHub Releases...", color = palette.accentBright, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is UpdateState.UpToDate -> {
                        Text("You're up to date on Sightline v${u.currentVersion}!", color = palette.success, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { vm.checkForAppUpdate(silentIfUpToDate = false) }) {
                            Text("Check Again", color = palette.textPrimary)
                        }
                    }
                    is UpdateState.Available -> {
                        Text("New version available: v${u.release.versionName}", color = palette.success, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        if (u.release.releaseNotes.isNotBlank()) {
                            Text(u.release.releaseNotes.take(240), color = palette.textSecondary, fontSize = 11.5.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { vm.downloadAndInstallUpdate(u.release) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.success),
                        ) {
                            Text("Download & Install v${u.release.versionName}", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                    is UpdateState.Downloading -> {
                        Text("Downloading v${u.release.versionName}... ${(u.progressFraction * 100).roundToInt()}%", color = palette.accentBright, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { u.progressFraction }, modifier = Modifier.fillMaxWidth())
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text("v${u.release.versionName} downloaded & verified!", color = palette.success, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = vm::installDownloadedUpdate,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.success),
                        ) {
                            Text("Install Update Now", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                    is UpdateState.Error -> {
                        Text(u.message, color = palette.danger, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { vm.checkForAppUpdate(silentIfUpToDate = false) }) {
                            Text("Retry", color = palette.textPrimary)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                SettingSwitch("Auto-check on app launch", s.autoCheckUpdates) { v -> vm.updateSettings { it.copy(autoCheckUpdates = v) } }
            }

            // --- WORLDWIDE OFFLINE TERRAIN & PEAKS ---
            SectionCard("OFFLINE TERRAIN & WORLDWIDE PACKS") {
                Text(
                    "Bundled: Central Kerala (30 m & 90 m SRTM + ${state.catalogCount} places).\nCached worldwide regions: ${state.offlineRegions.size}.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                if (state.offlineDownload.active) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.offlineDownload.label, color = palette.accentBright, fontSize = 12.sp)
                    LinearProgressIndicator(
                        progress = {
                            if (state.offlineDownload.total > 0) state.offlineDownload.done.toFloat() / state.offlineDownload.total else 0f
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.downloadOfflinePackForLocation(radiusTiles = 2) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    ) {
                        Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download 50 km Offline Pack Here", color = Color.White)
                    }
                }
                if (state.offlineRegions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    state.offlineRegions.forEach { reg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceSolid.copy(alpha = 0.6f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(reg.name, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val mb = reg.sizeBytes / (1024.0 * 1024.0)
                                Text(
                                    "${reg.tileCount} tiles · ${reg.placeCount} places · ${String.format("%.1f MB", mb)}",
                                    color = palette.textTertiary,
                                    fontSize = 11.sp,
                                )
                            }
                            Icon(
                                Icons.Outlined.Flight,
                                "Fly to region",
                                tint = palette.accentBright,
                                modifier = Modifier.size(20.dp).clickable { vm.teleportTo(reg.name, reg.centerLat, reg.centerLon) },
                            )
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                Icons.Outlined.Delete,
                                "Remove region",
                                tint = palette.danger.copy(alpha = 0.85f),
                                modifier = Modifier.size(19.dp).clickable { vm.deleteOfflineRegion(reg) },
                            )
                        }
                    }
                }
                SettingSwitch("Auto-cache terrain when traveling outside Kerala", s.autoFetchGlobalDem) { v ->
                    vm.updateSettings { it.copy(autoFetchGlobalDem = v) }
                }
            }

            // --- UNITS & NAVIGATION ---
            SectionCard("UNITS & GUIDANCE") {
                SettingSwitch("Use Imperial units (ft / mi)", s.useImperial) { v -> vm.updateSettings { it.copy(useImperial = v) } }
                SettingSwitch("Show Magnetic North (instead of True North)", s.useMagneticNorth) { v -> vm.updateSettings { it.copy(useMagneticNorth = v) } }
                SettingSwitch("Progressive Haptic Target Lock", s.hapticsEnabled) { v -> vm.updateSettings { it.copy(hapticsEnabled = v) } }
            }

            // --- GOOGLE PLACES (OPTIONAL) ---
            SectionCard("GOOGLE PLACES (OPTIONAL)") {
                Text(
                    if (s.googlePlacesApiKey.isBlank()) "No key set. Offline pack & OpenStreetMap Nominatim search work free without a key."
                    else "Google Places autocomplete enabled.",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    placeholder = { Text("Paste Google Places API key", color = palette.textTertiary) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val trimmed = apiKeyDraft.trim()
                        apiKeyDraft = trimmed
                        vm.updateSettings { it.copy(googlePlacesApiKey = trimmed) }
                        vm.showBanner(if (trimmed.isEmpty()) "API key cleared" else "API key saved")
                    }) {
                        Text("Save Key")
                    }
                    OutlinedButton(onClick = { apiKeyDraft = ""; vm.updateSettings { it.copy(googlePlacesApiKey = "") }; vm.showBanner("API key cleared") }) {
                        Text("Clear", color = palette.textPrimary)
                    }
                }
            }

            // --- DEMO SCENES (INDOOR PREVIEW) ---
            SectionCard("INDOOR DEMO VIEWPOINTS") {
                Text("Preview Sightline's Illikkal Kallu -> Pezhathamavu AR sightline indoors:", color = palette.textSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                val compactPad = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { vm.applyDemoScene("main") }, modifier = Modifier.weight(1f), contentPadding = compactPad) { Text("Illikkal", fontSize = 11.sp, maxLines = 1) }
                    OutlinedButton(onClick = { vm.applyDemoScene("offscreen") }, modifier = Modifier.weight(1f), contentPadding = compactPad) { Text("Turn Guide", fontSize = 11.sp, maxLines = 1) }
                    OutlinedButton(onClick = { vm.applyDemoScene("live") }, modifier = Modifier.weight(1f), contentPadding = compactPad) { Text("Live GPS", fontSize = 11.sp, maxLines = 1) }
                }
            }

            // --- ACCURACY & CREDITS ---
            SectionCard("ACCURACY & CREDITS") {
                Text(
                    "Phone compasses can drift 5-10° near metal. Use Drag-to-Align Skyline Lock or Sun/Moon alignment for <1° precision. Terrain uses bundled SRTM 30 m/90 m and AWS Terrarium DEM with Earth curvature, atmospheric refraction (k=0.13), and EGM96 geoid correction.\n\nData credits: NASA SRTM, AWS Terrain Tiles (Mapzen), OpenStreetMap contributors (ODbL), Nominatim, Wikimedia Commons.",
                    color = palette.textSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    val palette = LocalSightlinePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surfaceChip)
            .border(1.dp, palette.border, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Text(title, color = palette.accentBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
