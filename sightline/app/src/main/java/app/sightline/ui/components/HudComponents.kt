package app.sightline.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sightline.core.geo.PanoramaData
import app.sightline.core.geo.ProfilePoint
import app.sightline.core.geo.cardinal
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatMeters
import app.sightline.core.geo.signedDeltaDegrees
import app.sightline.core.geo.wrap360
import app.sightline.ui.AccuracyLevel
import app.sightline.ui.VisibleLandmark
import app.sightline.ui.theme.LocalSightlinePalette
import androidx.compose.ui.geometry.Size
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * PeakFinder-style Ultra-Clean Circular Compass Rose:
 * 46dp frosted dark dial in the top-right corner showing a live cyan camera FOV sector,
 * crisp 4-point compass star, subtle Home/Target rim ticks, and compact heading badge underneath!
 */
@Composable
fun CircularCompassDial(
    headingDeg: Double,
    fovDeg: Double,
    magneticInterference: Boolean,
    gyroHold: Boolean,
    targetBearingDeg: Double?,
    homeBearingDeg: Double?,
    useMagneticNorth: Boolean = false,
    declinationDeg: Double = 0.0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSightlinePalette.current
    val readoutHeading = if (useMagneticNorth) wrap360(headingDeg - declinationDeg) else wrap360(headingDeg)
    val rimColor = when {
        gyroHold -> Color(0xFF0EA5E9)
        magneticInterference -> palette.danger
        else -> Color.White.copy(alpha = 0.16f)
    }

    Column(
        modifier = modifier.clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color(0xC814161A))
                .border(1.2.dp, rimColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val c = Offset(size.width / 2f, size.height / 2f)

                // Cyan camera FOV cone pointing in the current heading (North = top / -90°)
                val sweep = fovDeg.coerceIn(22.0, 95.0).toFloat()
                val startAngle = (headingDeg - 90.0 - sweep / 2.0).toFloat()
                drawArc(
                    color = Color(0xFF0EA5E9).copy(alpha = 0.85f),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                    size = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                )

                // Subtle home bearing emerald dot on outer rim
                homeBearingDeg?.let { az ->
                    val rad = Math.toRadians(az - 90.0)
                    val hx = c.x + (cos(rad) * (r - 4.dp.toPx())).toFloat()
                    val hy = c.y + (sin(rad) * (r - 4.dp.toPx())).toFloat()
                    drawCircle(palette.success, 2.5.dp.toPx(), Offset(hx, hy))
                }

                // Active target bright amber dot on outer rim
                targetBearingDeg?.let { az ->
                    val rad = Math.toRadians(az - 90.0)
                    val tx = c.x + (cos(rad) * (r - 4.dp.toPx())).toFloat()
                    val ty = c.y + (sin(rad) * (r - 4.dp.toPx())).toFloat()
                    drawCircle(palette.warning, 3.dp.toPx(), Offset(tx, ty))
                }

                // Crisp white 4-point compass rose star (North-up)
                val starOuter = r * 0.72f
                val starInner = r * 0.22f
                val star = Path().apply {
                    moveTo(c.x, c.y - starOuter) // N
                    lineTo(c.x + starInner, c.y - starInner)
                    lineTo(c.x + starOuter, c.y) // E
                    lineTo(c.x + starInner, c.y + starInner)
                    lineTo(c.x, c.y + starOuter) // S
                    lineTo(c.x - starInner, c.y + starInner)
                    lineTo(c.x - starOuter, c.y) // W
                    lineTo(c.x - starInner, c.y - starInner)
                    close()
                }
                drawPath(star, Color.White)
                drawCircle(Color(0xFF14161A), 2.5.dp.toPx(), c)
                drawCircle(Color(0xFF0EA5E9), 1.4.dp.toPx(), c)
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xC814161A))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (magneticInterference || gyroHold) {
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (gyroHold) Color(0xFF0EA5E9) else palette.danger)
                )
            }
            Text(
                text = "${readoutHeading.roundToInt() % 360}°${if (useMagneticNorth) "M" else ""}",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 11.sp,
            )
        }
    }
}

/**
 * Redesigned Cockpit Compass Tape:
 * Shows cardinal ticks, target bearing tick, Home tick, Sun/Moon indicators,
 * live heading readout, and magnetic accuracy status pill!
 */
@Composable
fun CompassTape(
    headingDeg: Double,
    accuracyDeg: Double,
    level: AccuracyLevel,
    magneticInterference: Boolean,
    gyroHold: Boolean,
    targetBearingDeg: Double?,
    homeBearingDeg: Double?,
    sunAzimuthDeg: Double?,
    moonAzimuthDeg: Double?,
    onClickStatus: () -> Unit,
    compact: Boolean = false,
    useMagneticNorth: Boolean = false,
    declinationDeg: Double = 0.0,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSightlinePalette.current
    val statusColor = when {
        gyroHold -> palette.accentBright
        magneticInterference || level == AccuracyLevel.Low -> palette.danger
        level == AccuracyLevel.Medium -> palette.warning
        else -> palette.success
    }
    val readoutHeading = if (useMagneticNorth) wrap360(headingDeg - declinationDeg) else wrap360(headingDeg)
    val northTag = if (useMagneticNorth) " M" else ""

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 48.dp else 58.dp)
            .clip(RoundedCornerShape(if (compact) 16.dp else 20.dp))
            .background(palette.surfaceGlass)
            .border(1.dp, palette.border, RoundedCornerShape(if (compact) 16.dp else 20.dp))
            .clickable { onClickStatus() }
            .padding(horizontal = 14.dp, vertical = if (compact) 4.dp else 6.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val midX = w / 2f
            val spanDeg = 110.0 // degrees visible across the tape
            val pxPerDeg = w / spanDeg.toFloat()

            // Center lubber needle (density-scaled dp!)
            drawLine(
                color = palette.accent,
                start = Offset(midX, 0f),
                end = Offset(midX, 11.dp.toPx()),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Draw degree ticks every 5° (strictly True North matching world bearings!)
            val base = (headingDeg / 5.0).roundToInt() * 5
            val edgeMargin = 4.dp.toPx()
            for (step in -60..60 step 5) {
                val deg = wrap360((base + step).toDouble())
                val delta = signedDeltaDegrees(headingDeg, deg)
                val x = midX + (delta * pxPerDeg).toFloat()
                if (x < edgeMargin || x > w - edgeMargin) continue
                val isMajor = deg.roundToInt() % 30 == 0
                val isCardinal = deg.roundToInt() % 90 == 0
                val tickH = when {
                    isCardinal -> 10.dp.toPx()
                    isMajor -> 7.dp.toPx()
                    else -> 4.dp.toPx()
                }
                drawLine(
                    color = if (isCardinal) palette.textPrimary else palette.textTertiary.copy(alpha = 0.65f),
                    start = Offset(x, 0f),
                    end = Offset(x, tickH),
                    strokeWidth = if (isCardinal) 1.6.dp.toPx() else 1.dp.toPx(),
                )
            }

            // Sun marker on tape
            sunAzimuthDeg?.let { az ->
                val d = signedDeltaDegrees(headingDeg, az)
                if (abs(d) <= spanDeg * 0.5) {
                    val x = midX + (d * pxPerDeg).toFloat()
                    drawCircle(palette.sunGold, 3.6.dp.toPx(), Offset(x, 12.dp.toPx()))
                }
            }

            // Moon marker on tape
            moonAzimuthDeg?.let { az ->
                val d = signedDeltaDegrees(headingDeg, az)
                if (abs(d) <= spanDeg * 0.5) {
                    val x = midX + (d * pxPerDeg).toFloat()
                    drawCircle(palette.moonSilver, 3.dp.toPx(), Offset(x, 12.dp.toPx()))
                }
            }

            // Home marker on tape
            homeBearingDeg?.let { az ->
                val d = signedDeltaDegrees(headingDeg, az)
                if (abs(d) <= spanDeg * 0.5) {
                    val x = midX + (d * pxPerDeg).toFloat()
                    drawCircle(palette.success, 3.4.dp.toPx(), Offset(x, 8.dp.toPx()))
                }
            }

            // Active Target triangle marker on tape
            targetBearingDeg?.let { az ->
                val d = signedDeltaDegrees(headingDeg, az)
                val x = (midX + (d * pxPerDeg).toFloat()).coerceIn(6.dp.toPx(), w - 6.dp.toPx())
                val triW = 4.5.dp.toPx()
                val tri = Path().apply {
                    moveTo(x, 12.dp.toPx())
                    lineTo(x - triW, 2.dp.toPx())
                    lineTo(x + triW, 2.dp.toPx())
                    close()
                }
                drawPath(tri, palette.accent)
            }
        }

        // Bottom text row inside tape
        Row(
            modifier = Modifier.fillMaxSize().padding(top = if (compact) 14.dp else 18.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (gyroHold) "GYRO LOCK" else "Facing",
                color = if (gyroHold) palette.accentBright else palette.textTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )

            Text(
                text = "${readoutHeading.roundToInt() % 360}° ${cardinal(readoutHeading)}$northTag",
                color = palette.textPrimary,
                fontSize = if (compact) 15.sp else 17.sp,
                fontWeight = FontWeight.Bold,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = when {
                        magneticInterference -> "Mag!"
                        gyroHold -> "Hold"
                        else -> "±${accuracyDeg.roundToInt()}°"
                    },
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Live 360° Viewshed Mini-Radar:
 * Shows your live camera FOV wedge, horizon range envelope, nearby visible peaks (dots),
 * and a ray to the active target!
 */
@Composable
fun ViewshedMiniRadar(
    headingDeg: Double,
    fovDeg: Double,
    panorama: PanoramaData?,
    landmarks: List<VisibleLandmark>,
    targetBearingDeg: Double?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSightlinePalette.current
    Box(
        modifier = modifier
            .size(86.dp)
            .clip(CircleShape)
            .background(palette.surfaceGlass)
            .border(1.2.dp, palette.border, CircleShape)
            .clickable { onClick() }
    ) {
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)

            // Concentric range circles
            drawCircle(palette.border, r, c, style = Stroke(1.dp.toPx()))
            drawCircle(palette.border, r * 0.55f, c, style = Stroke(0.8.dp.toPx()))

            // 360° horizon visibility envelope (normalized up to 50 km)
            if (panorama != null && panorama.hasTerrain) {
                val poly = Path()
                val step = 6
                var started = false
                for (i in 0 until panorama.azimuthCount step step) {
                    val az = i * panorama.stepDeg
                    // Rotate so current heading is straight UP (-90° in canvas coords)
                    val relRad = Math.toRadians(signedDeltaDegrees(headingDeg, az) - 90.0)
                    val distFrac = (panorama.horizonDistanceM[i] / 45_000f).coerceIn(0.18f, 0.96f)
                    val px = c.x + (cos(relRad) * r * distFrac).toFloat()
                    val py = c.y + (sin(relRad) * r * distFrac).toFloat()
                    if (!started) { poly.moveTo(px, py); started = true } else poly.lineTo(px, py)
                }
                poly.close()
                drawPath(poly, palette.success.copy(alpha = 0.16f))
                drawPath(poly, palette.success.copy(alpha = 0.55f), style = Stroke(1.dp.toPx()))
            }

            // Camera FOV wedge pointing straight UP
            val halfFov = (fovDeg / 2.0).coerceIn(8.0, 65.0)
            val fovPath = Path().apply {
                moveTo(c.x, c.y)
                val a1 = Math.toRadians(-90.0 - halfFov)
                val a2 = Math.toRadians(-90.0 + halfFov)
                lineTo(c.x + (cos(a1) * r).toFloat(), c.y + (sin(a1) * r).toFloat())
                lineTo(c.x + (cos(a2) * r).toFloat(), c.y + (sin(a2) * r).toFloat())
                close()
            }
            drawPath(fovPath, palette.accent.copy(alpha = 0.28f))

            // Surrounding peaks & pins (density-scaled dp radii!)
            landmarks.take(30).forEach { lm ->
                val relRad = Math.toRadians(signedDeltaDegrees(headingDeg, lm.bearingDeg) - 90.0)
                val distFrac = (lm.distanceM / 45_000.0).coerceIn(0.12, 0.94).toFloat()
                val px = c.x + (cos(relRad) * r * distFrac).toFloat()
                val py = c.y + (sin(relRad) * r * distFrac).toFloat()
                val col = when {
                    lm.place.isHome -> palette.success
                    lm.isVisible -> palette.textPrimary.copy(alpha = 0.85f)
                    else -> palette.textTertiary.copy(alpha = 0.4f)
                }
                drawCircle(col, if (lm.place.isHome) 2.6.dp.toPx() else 1.5.dp.toPx(), Offset(px, py))
            }

            // Active target direction ray
            targetBearingDeg?.let { tb ->
                val relRad = Math.toRadians(signedDeltaDegrees(headingDeg, tb) - 90.0)
                val tx = c.x + (cos(relRad) * r * 0.95f).toFloat()
                val ty = c.y + (sin(relRad) * r * 0.95f).toFloat()
                drawLine(palette.accentBright, c, Offset(tx, ty), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(palette.accentBright, 2.8.dp.toPx(), Offset(tx, ty))
            }

            // North indicator on rim
            val nRad = Math.toRadians(signedDeltaDegrees(headingDeg, 0.0) - 90.0)
            drawCircle(
                palette.danger,
                2.2.dp.toPx(),
                Offset(c.x + (cos(nRad) * r * 0.92f).toFloat(), c.y + (sin(nRad) * r * 0.92f).toFloat()),
            )

            // Observer center dot
            drawCircle(Color.White, 2.4.dp.toPx(), c)
        }
    }
}

/**
 * Interactive Elevation Cross-Section Chart showing terrain contour, optical sightline
 * (incorporating Earth curvature & refraction), and blocking ridge marker!
 */
@Composable
fun ElevationProfileChart(
    profile: List<ProfilePoint>,
    isHidden: Boolean,
    occluderDistanceM: Double?,
    imperial: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSightlinePalette.current
    if (profile.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceChip),
            contentAlignment = Alignment.Center,
        ) {
            Text("No terrain profile available", color = palette.textTertiary, fontSize = 12.sp)
        }
        return
    }

    val maxDist = profile.last().distanceM.coerceAtLeast(1.0)
    var minElev = Double.POSITIVE_INFINITY
    var maxElev = Double.NEGATIVE_INFINITY
    for (p in profile) {
        minElev = minOf(minElev, p.apparentTerrainM, p.apparentRayM)
        maxElev = maxOf(maxElev, p.apparentTerrainM, p.apparentRayM)
    }
    val span = (maxElev - minElev).coerceAtLeast(25.0)
    val padMin = minElev - span * 0.12
    val padMax = maxElev + span * 0.15

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceChip)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("TERRAIN PROFILE", color = palette.textTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = if (isHidden) "Blocked by ridge" else "Clear sightline",
                color = if (isHidden) palette.warning else palette.success,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(92.dp)) {
            val w = size.width
            val h = size.height
            fun xFor(d: Double) = ((d / maxDist) * w).toFloat().coerceIn(0f, w)
            fun yFor(e: Double) = (h - ((e - padMin) / (padMax - padMin)) * h).toFloat().coerceIn(2f, h - 2f)

            val terrainFill = Path().apply {
                moveTo(0f, h)
                profile.forEach { p -> lineTo(xFor(p.distanceM), yFor(p.apparentTerrainM)) }
                lineTo(w, h)
                close()
            }
            drawPath(
                terrainFill,
                Brush.verticalGradient(listOf(palette.accent.copy(alpha = 0.35f), palette.accent.copy(alpha = 0.05f))),
            )

            val terrainLine = Path().apply {
                profile.forEachIndexed { idx, p ->
                    val x = xFor(p.distanceM); val y = yFor(p.apparentTerrainM)
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(terrainLine, palette.textSecondary, style = Stroke(2f))

            // Sightline ray
            val startY = yFor(profile.first().apparentRayM)
            val endY = yFor(profile.last().apparentRayM)
            drawLine(
                color = if (isHidden) palette.warning else palette.success,
                start = Offset(0f, startY),
                end = Offset(w, endY),
                strokeWidth = 2.4f,
                pathEffect = if (isHidden) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null,
            )

            // Occluder ridge dot
            if (isHidden && occluderDistanceM != null) {
                val occ = profile.minByOrNull { abs(it.distanceM - occluderDistanceM) }
                if (occ != null) {
                    val ox = xFor(occ.distanceM)
                    val oy = yFor(occ.apparentTerrainM)
                    drawCircle(palette.danger, 5.5f, Offset(ox, oy))
                    drawCircle(Color.White, 2.2f, Offset(ox, oy))
                }
            }

            // Observer & Target endpoint dots
            drawCircle(palette.accentBright, 4.5f, Offset(2f, startY))
            drawCircle(palette.success, 4.5f, Offset(w - 2f, endY))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("You (${formatMeters(profile.first().terrainElevationM, imperial)})", color = palette.textTertiary, fontSize = 10.sp)
            Text(formatDistance(maxDist, imperial), color = palette.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Text("Spot (${formatMeters(profile.last().terrainElevationM, imperial)})", color = palette.textTertiary, fontSize = 10.sp)
        }
    }
}

/** Smooth animated Figure-8 compass calibration visualizer. */
@Composable
fun Figure8Visualizer(modifier: Modifier = Modifier) {
    val palette = LocalSightlinePalette.current
    val transition = rememberInfiniteTransition(label = "fig8")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "fig8Phase",
    )

    Canvas(modifier.fillMaxWidth().height(92.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rx = size.width * 0.34f
        val ry = size.height * 0.38f

        val path = Path()
        for (i in 0..96) {
            val t = (i / 96f) * (2f * PI.toFloat())
            val x = cx + rx * sin(t)
            val y = cy + ry * sin(t) * cos(t) * 1.9f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, palette.accent.copy(alpha = 0.25f), style = Stroke(8f))
        drawPath(path, palette.accent, style = Stroke(3f))

        // Animated phone marker moving along infinity curve
        val px = cx + rx * sin(phase)
        val py = cy + ry * sin(phase) * cos(phase) * 1.9f
        drawCircle(Color.White, 10f, Offset(px, py))
        drawCircle(palette.accent, 6f, Offset(px, py))
    }
}
