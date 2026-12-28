package com.example.ui.screens

import android.Manifest
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.astro.AstronomyEngine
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
    onAlignmentComplete: () -> Unit
) {
    val context = LocalContext.current
    val cameraPermissionState = rememberPermissionState(permission = Manifest.permission.CAMERA)
    var step by remember { mutableIntStateOf(1) } // 1: Wedge Tilt, 2: True North/South, 3: Camera & Polar Check, 4: Ready
    var showCameraBackground by remember { mutableStateOf(false) }

    val lat = observerLocation?.latitude ?: 28.61
    val lon = observerLocation?.longitude ?: 77.21
    val polar = remember(lat) { AstronomyEngine.polarTargetForLatitude(lat) }

    var sensorReading by remember { mutableStateOf(AlignmentSensorReading()) }
    val sensorManager = remember(context) {
        AlignmentSensorManager(context) { reading -> sensorReading = reading }
    }

    LaunchedEffect(lat, lon, observerLocation?.altitudeMeters) {
        sensorManager.updateLocation(lat, lon, observerLocation?.altitudeMeters ?: 0.0)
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
            PolarReticleOverlay(polar.guideStar)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Step indicator bar
            StepProgressHeader(currentStep = step, onSelectStep = { step = it })

            when (step) {
                1 -> {
                    WedgeTiltCard(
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
                        primaryText = "Next: Polar Check",
                        onPrimary = { step = 3 }
                    )
                }

                3 -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Step 3: Dwarf 3 EQ Polar Calibration",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "1. Mount Dwarf 3 on the wedge with the base tilted to ${String.format(Locale.US, "%.1f°", polar.targetTiltDeg)} and lens facing ${polar.compassDirection}.\n" +
                                    "2. Open the official DWARFLAB app → EQ Alignment → Start Calibration.\n" +
                                    "3. Dwarf 3 takes 3 plate-solved frames and reports exact Altitude (Up/Down) and Azimuth (Left/Right) turn adjustments.\n" +
                                    "4. Adjust your wedge knobs until polar error is under 1° (ideal < 0.5°).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Camera Sky Reticle Overlay",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Switch(
                                    checked = showCameraBackground && cameraPermissionState.status.isGranted,
                                    onCheckedChange = { enable ->
                                        if (enable && !cameraPermissionState.status.isGranted) {
                                            cameraPermissionState.launchPermissionRequest()
                                            showCameraBackground = true
                                        } else {
                                            showCameraBackground = enable
                                        }
                                    }
                                )
                            }
                        }
                    }

                    if (showCameraBackground && cameraPermissionState.status.isGranted) {
                        Spacer(modifier = Modifier.height(180.dp))
                    }

                    StepActionRow(
                        secondaryText = "Back",
                        onSecondary = { step = 2 },
                        primaryText = "Mark EQ Aligned",
                        onPrimary = { step = 4 }
                    )
                }

                4 -> {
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
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Wedge angle %.1f° • %s (%s)\nRecommended EQ settings: 60s exposure, Gain 60, Duo-Band filter for emission nebulae.",
                                    polar.targetTiltDeg,
                                    polar.compassDirection,
                                    polar.guideStar
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    StepActionRow(
                        secondaryText = "Re-check",
                        onSecondary = { step = 1 },
                        primaryText = "Open Tonight's Targets",
                        onPrimary = onAlignmentComplete
                    )
                }
            }
        }
    }
}

@Composable
private fun StepProgressHeader(currentStep: Int, onSelectStep: (Int) -> Unit) {
    val labels = listOf("1. Wedge", "2. North/South", "3. Polar", "4. Ready")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        labels.forEachIndexed { idx, label ->
            val stepNum = idx + 1
            val active = stepNum == currentStep
            val completed = stepNum < currentStep
            FilterChip(
                selected = active || completed,
                onClick = { onSelectStep(stepNum) },
                label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun WedgeTiltCard(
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
                text = "Place the phone flat against the tilted face of your EQ wedge (portrait orientation).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Live inclinometer gauge
            Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                val center = Offset(size.width / 2f, size.height * 0.85f)
                val radius = minOf(size.width * 0.4f, size.height * 0.72f)
                // Base horizon line
                drawLine(
                    color = Color.Gray.copy(alpha = 0.5f),
                    start = Offset(center.x - radius, center.y),
                    end = Offset(center.x + radius, center.y),
                    strokeWidth = 2.dp.toPx()
                )
                // Target angle dashed ray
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
                // Current phone tilt ray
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
                !hasSensor -> "Accelerometer unavailable on this device — use your wedge's printed scale to set ${String.format(Locale.US, "%.1f°", targetTilt)}."
                tiltLocked -> "LOCKED! Wedge angle matches your latitude within ±1.2°."
                tiltError > 0 -> String.format(Locale.US, "Tilt DOWN by %.1f°", abs(tiltError))
                else -> String.format(Locale.US, "Tilt UP by %.1f°", abs(tiltError))
            }
            Text(
                text = guidance,
                style = MaterialTheme.typography.titleSmall,
                color = statusColor,
                fontWeight = FontWeight.Bold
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
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Live compass dial
            Canvas(modifier = Modifier.size(165.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.44f
                drawCircle(
                    color = Color.Gray.copy(alpha = 0.4f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
                // Target marker at top of dial (relative heading = deltaDeg)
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
                // Fixed phone-forward reference tick at 12 o'clock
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
    val context = LocalContext.current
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
private fun PolarReticleOverlay(guideStar: String) {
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
