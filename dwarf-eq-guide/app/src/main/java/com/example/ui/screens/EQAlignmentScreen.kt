package com.example.ui.screens

import android.Manifest
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.astro.AstronomyEngine
import com.example.dwarf.ConnectionPhase
import com.example.dwarf.DwarfLiveState
import com.example.sensors.AlignmentSensorManager
import com.example.sensors.AlignmentSensorReading
import com.example.ui.ObserverLocation
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun EQAlignmentScreen(
    observerLocation: ObserverLocation?,
    locationBusy: Boolean,
    dwarfState: DwarfLiveState,
    onRefreshGps: () -> Unit,
    onOpenManualLocation: () -> Unit,
    onStartEqSolve: () -> Unit,
    onStopEqSolve: () -> Unit,
    onGoToConnect: () -> Unit,
    onAlignmentComplete: () -> Unit
) {
    // Stop and ask for location instead of ever falling back to a wrong hardcoded city!
    if (observerLocation == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LocationRequiredCard(
                reason = "EQ wedge tilt equals your exact latitude (|lat|°), and Dwarf 3 polar plate solving requires your real latitude and longitude. Grant GPS or enter your coordinates to begin.",
                locationBusy = locationBusy,
                onRefreshGps = onRefreshGps,
                onOpenManualLocation = onOpenManualLocation
            )
        }
        return
    }

    val context = LocalContext.current
    val cameraPermissionState = rememberPermissionState(permission = Manifest.permission.CAMERA)
    var step by remember { mutableIntStateOf(1) } // 1: Tilt, 2: N/S, 3: Solve, 4: Done
    var showCameraBackground by remember { mutableStateOf(false) }

    val lat = observerLocation.latitude
    val lon = observerLocation.longitude
    val polar = remember(lat) { AstronomyEngine.polarTargetForLatitude(lat) }

    var sensorReading by remember { mutableStateOf(AlignmentSensorReading()) }
    val sensorManager = remember(context) {
        AlignmentSensorManager(context) { reading -> sensorReading = reading }
    }

    LaunchedEffect(lat, lon, observerLocation.altitudeMeters) {
        sensorManager.updateLocation(lat, lon, observerLocation.altitudeMeters)
    }

    DisposableEffect(sensorManager) {
        sensorManager.start()
        onDispose { sensorManager.stop() }
    }

    val tiltError = sensorReading.tiltDeg - polar.targetTiltDeg
    val tiltLocked = sensorReading.hasAccelerometer && abs(tiltError) <= 1.2
    val azDelta = AstronomyEngine.shortestAngleDelta(sensorReading.trueAzimuthDeg, polar.targetAzimuthDeg)
    val azLocked = sensorReading.hasCompass && abs(azDelta) <= 4.0

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (step == 3 && showCameraBackground && cameraPermissionState.status.isGranted) {
            CameraPreviewBox()
            PolarReticleOverlay()
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            StepProgressHeader(currentStep = step, onSelectStep = { step = it })

            when (step) {
                1 -> {
                    WedgeTiltCard(
                        observerLocation = observerLocation,
                        targetTilt = polar.targetTiltDeg,
                        currentTilt = sensorReading.tiltDeg,
                        rollDeg = sensorReading.rollDeg,
                        hasSensor = sensorReading.hasAccelerometer,
                        tiltLocked = tiltLocked,
                        tiltError = tiltError,
                        lowLatHint = polar.lowLatitudeHint
                    )
                    StepActionRow(
                        primaryText = "Next: Point ${if (polar.isNorthernHemisphere) "North" else "South"}",
                        onPrimary = { step = 2 }
                    )
                }

                2 -> {
                    CompassAlignmentCard(
                        poleName = polar.poleName,
                        guideStar = polar.guideStar,
                        targetAz = polar.targetAzimuthDeg,
                        currentAz = sensorReading.trueAzimuthDeg,
                        declinationDeg = sensorReading.declinationDeg,
                        deltaDeg = azDelta,
                        hasCompass = sensorReading.hasCompass,
                        azLocked = azLocked
                    )
                    StepActionRow(
                        secondaryText = "Back",
                        onSecondary = { step = 1 },
                        primaryText = "Next: Live EQ Solve",
                        onPrimary = { step = 3 }
                    )
                }

                3 -> {
                    LiveDwarfEqSolveCard(
                        observerLocation = observerLocation,
                        dwarfState = dwarfState,
                        polar = polar,
                        showCameraBackground = showCameraBackground && cameraPermissionState.status.isGranted,
                        onToggleCamera = { enable ->
                            if (enable && !cameraPermissionState.status.isGranted) {
                                cameraPermissionState.launchPermissionRequest()
                                showCameraBackground = true
                            } else {
                                showCameraBackground = enable
                            }
                        },
                        onStartEqSolve = onStartEqSolve,
                        onStopEqSolve = onStopEqSolve,
                        onGoToConnect = onGoToConnect
                    )

                    if (showCameraBackground && cameraPermissionState.status.isGranted) {
                        Spacer(modifier = Modifier.height(140.dp))
                    }

                    StepActionRow(
                        secondaryText = "Back",
                        onSecondary = { step = 2 },
                        primaryText = "Finish EQ Setup",
                        onPrimary = { step = 4 }
                    )
                }

                4 -> {
                    val eq = dwarfState.lastEqResult?.takeIf { it.isSuccess }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Aligned",
                                tint = SuccessGreen,
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = "EQ Setup Ready!",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            val summary = if (eq != null) {
                                String.format(
                                    Locale.US,
                                    "Dwarf 3 Verified Polar Error:\nAzimuth %.2f° • Altitude %.2f°\nSite: %.4f°, %.4f°\nReady for 60s EQ exposures (Gain 60).",
                                    eq.aziErrDeg, eq.altErrDeg, lat, lon
                                )
                            } else {
                                String.format(
                                    Locale.US,
                                    "Wedge angle %.1f° • %s (%s)\nSite: %.4f°, %.4f°\nConnect Dwarf 3 on Setup anytime to run live plate-solved EQ verification.",
                                    polar.targetTiltDeg, polar.compassDirection, polar.guideStar, lat, lon
                                )
                            }
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    StepActionRow(
                        secondaryText = "Re-Verify",
                        onSecondary = { step = 3 },
                        primaryText = "Open Tonight's Targets",
                        onPrimary = onAlignmentComplete
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveDwarfEqSolveCard(
    observerLocation: ObserverLocation,
    dwarfState: DwarfLiveState,
    polar: com.example.astro.PolarTargetInfo,
    showCameraBackground: Boolean,
    onToggleCamera: (Boolean) -> Unit,
    onStartEqSolve: () -> Unit,
    onStopEqSolve: () -> Unit,
    onGoToConnect: () -> Unit
) {
    val connected = dwarfState.phase == ConnectionPhase.CONNECTED
    val eq = dwarfState.lastEqResult

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Step 3: Live Dwarf 3 EQ Polar Solving",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = String.format(
                    Locale.US,
                    "Site sent to Dwarf 3: Lat %.4f°, Lon %.4f° (%s)",
                    observerLocation.latitude,
                    observerLocation.longitude,
                    if (observerLocation.isManual) "Manual" else "GPS"
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            if (!connected) {
                Text(
                    text = "Not connected to Dwarf 3 Wi-Fi yet. Join your Dwarf 3 Wi-Fi (or STA network) on the Setup tab to run real hardware EQ plate-solving (CMD 11018) and see exact Azimuth/Altitude knob corrections here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onGoToConnect,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connect to Dwarf 3 on Setup")
                }
            } else {
                Text(
                    text = "Point the Dwarf 3 lens toward a clear patch of night sky (away from trees/buildings), then start EQ solving. Dwarf 3 will take star frames and return your exact Azimuth & Altitude error.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (eq != null && eq.isSuccess) {
                    val aziAbs = abs(eq.aziErrDeg)
                    val altAbs = abs(eq.altErrDeg)
                    val aligned = aziAbs <= 0.5 && altAbs <= 0.5
                    val reticleColor = when {
                        aligned -> SuccessGreen
                        aziAbs <= 2.0 && altAbs <= 2.0 -> WarningAmber
                        else -> MaterialTheme.colorScheme.error
                    }

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        PolarErrorReticleCanvas(
                            aziErrDeg = eq.aziErrDeg,
                            altErrDeg = eq.altErrDeg,
                            pointColor = reticleColor
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MetricColumn(
                            "Azimuth Error",
                            String.format(Locale.US, "%+.2f°", eq.aziErrDeg),
                            if (aziAbs <= 0.5) SuccessGreen else WarningAmber
                        )
                        MetricColumn(
                            "Altitude Error",
                            String.format(Locale.US, "%+.2f°", eq.altErrDeg),
                            if (altAbs <= 0.5) SuccessGreen else WarningAmber
                        )
                    }

                    val aziInstr = when {
                        aziAbs <= 0.5 -> "Azimuth: LOCKED ✓ (≤ 0.5°)"
                        eq.aziErrDeg > 0 -> String.format(Locale.US, "Azimuth: Rotate wedge RIGHT (CW) by %.2f°", aziAbs)
                        else -> String.format(Locale.US, "Azimuth: Rotate wedge LEFT (CCW) by %.2f°", aziAbs)
                    }
                    val altInstr = when {
                        altAbs <= 0.5 -> "Altitude: LOCKED ✓ (≤ 0.5°)"
                        eq.altErrDeg > 0 -> String.format(Locale.US, "Altitude: Tilt wedge UP by %.2f°", altAbs)
                        else -> String.format(Locale.US, "Altitude: Tilt wedge DOWN by %.2f°", altAbs)
                    }

                    Text(
                        text = "$aziInstr\n$altInstr",
                        style = MaterialTheme.typography.titleSmall,
                        color = reticleColor,
                        fontWeight = FontWeight.Bold
                    )
                }

                dwarfState.eqStatusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (eq != null && !eq.isSuccess) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary
                    )
                }

                if (dwarfState.eqSolvingRunning) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Solving star field on Dwarf 3...",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = onStopEqSolve) {
                            Text("Stop")
                        }
                    }
                } else {
                    Button(
                        onClick = onStartEqSolve,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (eq != null && eq.isSuccess) "Re-Verify EQ Polar Alignment" else "Start Dwarf 3 EQ Solve",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Phone Camera Reticle Overlay (${polar.guideStar})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(checked = showCameraBackground, onCheckedChange = onToggleCamera)
            }
        }
    }
}

@Composable
private fun PolarErrorReticleCanvas(
    aziErrDeg: Double,
    altErrDeg: Double,
    pointColor: Color
) {
    val cyan = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.size(160.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension * 0.44f
        drawCircle(cyan.copy(alpha = 0.25f), maxR, center, style = Stroke(1.5.dp.toPx()))
        drawCircle(cyan.copy(alpha = 0.4f), maxR * 0.4f, center, style = Stroke(1.5.dp.toPx()))
        drawCircle(SuccessGreen.copy(alpha = 0.65f), maxR * 0.14f, center, style = Stroke(2.dp.toPx()))
        drawLine(cyan.copy(alpha = 0.35f), Offset(center.x - maxR, center.y), Offset(center.x + maxR, center.y), 1.dp.toPx())
        drawLine(cyan.copy(alpha = 0.35f), Offset(center.x, center.y - maxR), Offset(center.x, center.y + maxR), 1.dp.toPx())

        val scale = maxR / 5.0
        val dx = (aziErrDeg.coerceIn(-5.0, 5.0) * scale).toFloat()
        val dy = (-altErrDeg.coerceIn(-5.0, 5.0) * scale).toFloat()
        val pt = Offset(center.x + dx, center.y + dy)
        drawLine(
            color = pointColor.copy(alpha = 0.7f),
            start = center,
            end = pt,
            strokeWidth = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
        )
        drawCircle(color = pointColor, radius = 7.dp.toPx(), center = pt)
    }
}

/** Compact custom step bar so all 4 step titles fit cleanly on one line without clipping. */
@Composable
private fun StepProgressHeader(currentStep: Int, onSelectStep: (Int) -> Unit) {
    val labels = listOf("1 Tilt", "2 N/S", "3 Solve", "4 Done")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        labels.forEachIndexed { idx, label ->
            val stepNum = idx + 1
            val active = stepNum == currentStep
            val completed = stepNum < currentStep
            val bg = when {
                active -> MaterialTheme.colorScheme.primaryContainer
                completed -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surface
            }
            val fg = when {
                active -> MaterialTheme.colorScheme.primary
                completed -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val border = if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            else BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = bg,
                border = border,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clickable { onSelectStep(stepNum) }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun WedgeTiltCard(
    observerLocation: ObserverLocation,
    targetTilt: Double,
    currentTilt: Double,
    rollDeg: Double,
    hasSensor: Boolean,
    tiltLocked: Boolean,
    tiltError: Double,
    lowLatHint: String?
) {
    val statusColor = when {
        !hasSensor -> MaterialTheme.colorScheme.onSurfaceVariant
        tiltLocked -> SuccessGreen
        abs(tiltError) <= 4.0 -> WarningAmber
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Step 1: Set EQ Wedge Angle",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = String.format(
                    Locale.US,
                    "Based on your site (Lat %.3f°, %s). Place the phone flat against the tilted face of your EQ wedge.",
                    observerLocation.latitude,
                    if (observerLocation.isManual) "Manual" else "GPS"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Canvas(modifier = Modifier.fillMaxWidth().height(155.dp)) {
                val center = Offset(size.width / 2f, size.height * 0.85f)
                val radius = minOf(size.width * 0.4f, size.height * 0.72f)
                drawLine(
                    color = Color.Gray.copy(alpha = 0.5f),
                    start = Offset(center.x - radius, center.y),
                    end = Offset(center.x + radius, center.y),
                    strokeWidth = 2.dp.toPx()
                )
                val tRad = Math.toRadians(targetTilt)
                drawLine(
                    color = Color(0xFF64FFDA),
                    start = center,
                    end = Offset(
                        (center.x + radius * cos(tRad)).toFloat(),
                        (center.y - radius * sin(tRad)).toFloat()
                    ),
                    strokeWidth = 3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                )
                val cRad = Math.toRadians(currentTilt)
                drawLine(
                    color = statusColor,
                    start = center,
                    end = Offset(
                        (center.x + radius * cos(cRad)).toFloat(),
                        (center.y - radius * sin(cRad)).toFloat()
                    ),
                    strokeWidth = 4.dp.toPx()
                )
                drawCircle(color = statusColor, radius = 6.dp.toPx(), center = center)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MetricColumn("Target Tilt", String.format(Locale.US, "%.1f°", targetTilt), MaterialTheme.colorScheme.primary)
                MetricColumn(
                    "Phone Tilt",
                    if (hasSensor) String.format(Locale.US, "%.1f°", currentTilt) else "No sensor",
                    statusColor
                )
                MetricColumn(
                    "Side Level",
                    if (hasSensor) String.format(Locale.US, "%+.1f°", rollDeg) else "--",
                    if (abs(rollDeg) <= 1.5) SuccessGreen else WarningAmber
                )
            }

            val guidance = when {
                !hasSensor -> "Accelerometer unavailable — set your wedge scale to ${String.format(Locale.US, "%.1f°", targetTilt)}."
                tiltLocked -> "LOCKED! Wedge angle matches your latitude within ±1.2°."
                tiltError > 0 -> String.format(Locale.US, "Tilt DOWN by %.1f°", abs(tiltError))
                else -> String.format(Locale.US, "Tilt UP by %.1f°", abs(tiltError))
            }
            Text(
                text = guidance,
                style = MaterialTheme.typography.titleSmall,
                color = statusColor,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            lowLatHint?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
private fun CompassAlignmentCard(
    poleName: String,
    guideStar: String,
    targetAz: Double,
    currentAz: Double,
    declinationDeg: Float,
    deltaDeg: Double,
    hasCompass: Boolean,
    azLocked: Boolean
) {
    val statusColor = when {
        !hasCompass -> MaterialTheme.colorScheme.onSurfaceVariant
        azLocked -> SuccessGreen
        abs(deltaDeg) <= 12.0 -> WarningAmber
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Step 2: Point Toward $poleName",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Hold phone flat, away from metal tripod legs, pointing along the wedge axis toward $guideStar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Canvas(modifier = Modifier.size(160.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.44f
                drawCircle(
                    color = Color.Gray.copy(alpha = 0.4f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
                val relRad = Math.toRadians(deltaDeg - 90.0)
                drawLine(
                    color = statusColor,
                    start = center,
                    end = Offset(
                        (center.x + r * 0.85f * cos(relRad)).toFloat(),
                        (center.y + r * 0.85f * sin(relRad)).toFloat()
                    ),
                    strokeWidth = 4.dp.toPx()
                )
                drawLine(
                    color = Color(0xFF64FFDA),
                    start = Offset(center.x, center.y - r - 8.dp.toPx()),
                    end = Offset(center.x, center.y - r + 10.dp.toPx()),
                    strokeWidth = 3.dp.toPx()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MetricColumn("Target", String.format(Locale.US, "%.0f° True", targetAz), MaterialTheme.colorScheme.primary)
                MetricColumn(
                    "Heading",
                    if (hasCompass) String.format(Locale.US, "%.0f° %s", currentAz, AstronomyEngine.formatCardinal(currentAz)) else "No compass",
                    statusColor
                )
                MetricColumn("Declination", String.format(Locale.US, "%+.1f°", declinationDeg), MaterialTheme.colorScheme.onSurfaceVariant)
            }

            val guidance = when {
                !hasCompass -> "Magnetometer unavailable — point your wedge axis toward ${if (targetAz == 0.0) "True North (Polaris)" else "True South"}."
                azLocked -> "ALIGNED! Within ±4° of True ${if (targetAz == 0.0) "North" else "South"}."
                deltaDeg > 0 -> String.format(Locale.US, "Turn RIGHT (CW) by %.0f°", abs(deltaDeg))
                else -> String.format(Locale.US, "Turn LEFT (CCW) by %.0f°", abs(deltaDeg))
            }
            Text(
                text = guidance,
                style = MaterialTheme.typography.titleSmall,
                color = statusColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = valueColor, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StepActionRow(
    primaryText: String,
    onPrimary: () -> Unit,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (secondaryText != null && onSecondary != null) {
            OutlinedButton(
                onClick = onSecondary,
                modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Text(secondaryText)
            }
        }
        Button(
            onClick = onPrimary,
            modifier = Modifier.weight(2f).height(50.dp)
        ) {
            Text(primaryText, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun CameraPreviewBox() {
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { cameraProvider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                runCatching {
                    val provider = cameraProviderFuture.get()
                    cameraProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun PolarReticleOverlay() {
    val cyan = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.25f
        drawCircle(color = cyan.copy(alpha = 0.6f), radius = radius, center = center, style = Stroke(2.dp.toPx()))
        drawCircle(color = cyan.copy(alpha = 0.35f), radius = radius * 0.4f, center = center, style = Stroke(1.5.dp.toPx()))
        drawLine(cyan.copy(alpha = 0.55f), Offset(center.x, center.y - radius - 24.dp.toPx()), Offset(center.x, center.y + radius + 24.dp.toPx()), 1.dp.toPx())
        drawLine(cyan.copy(alpha = 0.55f), Offset(center.x - radius - 24.dp.toPx(), center.y), Offset(center.x + radius + 24.dp.toPx(), center.y), 1.dp.toPx())
    }
}
