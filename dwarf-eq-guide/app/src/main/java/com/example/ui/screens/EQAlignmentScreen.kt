package com.example.ui.screens

import android.Manifest
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun EQAlignmentScreen(onAlignmentComplete: () -> Unit) {
    val cameraPermissionState = rememberPermissionState(permission = Manifest.permission.CAMERA)

    if (cameraPermissionState.status.isGranted) {
        AlignmentContent(onAlignmentComplete)
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = "Camera Permission",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(64.dp).padding(bottom = 16.dp)
            )
            Text(
                text = "Camera Required",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Text(
                text = "We need camera access to display real-time star-field verification for Polar Alignment.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp)
            )
            Button(onClick = { cameraPermissionState.launchPermissionRequest() }) {
                Text("Grant Camera Access")
            }
        }
    }
}

@Composable
fun AlignmentContent(onAlignmentComplete: () -> Unit) {
    var step by remember { mutableStateOf(1) } // 1: Rough Alignment, 2: Plate Solving, 3: Success
    val coroutineScope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        // Camera Preview Background
        CameraPreviewBox()

        // Overlays
        when (step) {
            1 -> {
                RoughAlignmentOverlay()
                AlignmentControls(
                    title = "Rough Alignment",
                    subtitle = "Manually point Dwarf 3 near Polaris using the mount controls.",
                    buttonText = "Start Plate Solving",
                    onAction = { step = 2 }
                )
            }
            2 -> {
                PlateSolvingOverlay()
                AlignmentControls(
                    title = "Automated Polar Alignment",
                    subtitle = "Solving star-field... calculating correction vectors...",
                    buttonText = "Solving...",
                    enabled = false,
                    onAction = {}
                )
                LaunchedEffect(Unit) {
                    delay(3000) // Simulate plate solving
                    step = 3
                }
            }
            3 -> {
                FineAlignmentOverlay(onTargetReached = { step = 4 })
                AlignmentControls(
                    title = "Fine Adjustment",
                    subtitle = "Adjust altitude and azimuth knobs to center the reticle.",
                    buttonText = "Confirm Alignment",
                    onAction = { step = 4 }
                )
            }
            4 -> {
                SuccessOverlay()
                AlignmentControls(
                    title = "Alignment Complete",
                    subtitle = "Polar error is under 0.5 arcminutes. Perfect for long exposure tracking.",
                    buttonText = "Go to Tracking",
                    onAction = onAlignmentComplete
                )
            }
        }
    }
}

@Composable
fun CameraPreviewBox() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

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
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
                } catch (exc: Exception) {
                    // Ignore on emulators without camera
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun RoughAlignmentOverlay() {
    val cyan = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2, size.height / 2)
        val radius = size.width * 0.3f
        
        // Reticle circle
        drawCircle(
            color = cyan.copy(alpha = 0.5f),
            radius = radius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        // Crosshairs
        drawLine(
            color = cyan.copy(alpha = 0.5f),
            start = Offset(center.x, center.y - radius - 40.dp.toPx()),
            end = Offset(center.x, center.y + radius + 40.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = cyan.copy(alpha = 0.5f),
            start = Offset(center.x - radius - 40.dp.toPx(), center.y),
            end = Offset(center.x + radius + 40.dp.toPx(), center.y),
            strokeWidth = 1.dp.toPx()
        )
        // Polaris Target
        drawCircle(
            color = Color.Red.copy(alpha = 0.8f),
            radius = 16.dp.toPx(),
            center = Offset(center.x + 30.dp.toPx(), center.y - 80.dp.toPx()),
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            )
        )
    }
}

@Composable
fun PlateSolvingOverlay() {
    val infiniteTransition = rememberInfiniteTransition()
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )
    val cyan = MaterialTheme.colorScheme.primary

    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2, size.height / 2)
        
        // Scanning lines
        for (i in 0..5) {
            drawLine(
                color = cyan.copy(alpha = 0.3f),
                start = Offset(0f, (size.height / 6) * i + (rotation / 360f) * (size.height / 6)),
                end = Offset(size.width, (size.height / 6) * i + (rotation / 360f) * (size.height / 6)),
                strokeWidth = 2.dp.toPx()
            )
        }
        
        // Target acquiring box
        drawRect(
            color = cyan,
            topLeft = Offset(center.x - 100.dp.toPx(), center.y - 100.dp.toPx()),
            size = androidx.compose.ui.geometry.Size(200.dp.toPx(), 200.dp.toPx()),
            style = Stroke(
                width = 3.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(40f, 20f), rotation)
            )
        )
    }
}

@Composable
fun FineAlignmentOverlay(onTargetReached: () -> Unit) {
    var progress by remember { mutableStateOf(0f) }
    
    LaunchedEffect(Unit) {
        val startTime = System.currentTimeMillis()
        while (progress < 1f) {
            delay(50)
            val elapsed = System.currentTimeMillis() - startTime
            progress = (elapsed / 6000f).coerceIn(0f, 1f)
            if (progress >= 1f) {
                delay(500)
                onTargetReached()
            }
        }
    }

    val cyan = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2, size.height / 2)
        
        val startOffset = Offset(center.x + 150.dp.toPx(), center.y - 200.dp.toPx())
        // Simulate a slight wobbly path for realism
        val wobbleX = (kotlin.math.sin(progress * 20) * 10).dp.toPx()
        val wobbleY = (kotlin.math.cos(progress * 15) * 10).dp.toPx()
        
        val currentX = androidx.compose.ui.util.lerp(startOffset.x, center.x, progress) + (if (progress < 0.95f) wobbleX else 0f)
        val currentY = androidx.compose.ui.util.lerp(startOffset.y, center.y, progress) + (if (progress < 0.95f) wobbleY else 0f)
        val currentPos = Offset(currentX, currentY)
        
        // Error circles
        drawCircle(
            color = cyan.copy(alpha = 0.2f),
            radius = 100.dp.toPx(),
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = cyan.copy(alpha = 0.1f),
            radius = 200.dp.toPx(),
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )

        // Draw Target Reticle (Center)
        drawCircle(
            color = cyan,
            radius = 20.dp.toPx(),
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        drawLine(
            color = cyan,
            start = Offset(center.x, center.y - 30.dp.toPx()),
            end = Offset(center.x, center.y + 30.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = cyan,
            start = Offset(center.x - 30.dp.toPx(), center.y),
            end = Offset(center.x + 30.dp.toPx(), center.y),
            strokeWidth = 2.dp.toPx()
        )
        
        // Draw Current Position Reticle
        val colorToUse = if (progress > 0.95f) Color(0xFF4CAF50) else errorColor
        drawCircle(
            color = colorToUse,
            radius = 16.dp.toPx(),
            center = currentPos,
            style = Stroke(width = 3.dp.toPx())
        )
        
        // Draw Guide Line from Current to Target
        if (progress < 0.95f) {
            drawLine(
                color = colorToUse.copy(alpha = 0.6f),
                start = currentPos,
                end = center,
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(15f, 15f), progress * 20f)
            )
            
            // Alt/Az indicators
            drawLine(
                color = cyan.copy(alpha = 0.4f),
                start = currentPos,
                end = Offset(center.x, currentPos.y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
            )
            drawLine(
                color = cyan.copy(alpha = 0.4f),
                start = Offset(center.x, currentPos.y),
                end = center,
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
            )
        }
    }
}

@Composable
fun SuccessOverlay() {
    val green = Color(0xFF4CAF50)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2, size.height / 2)
        drawCircle(
            color = green.copy(alpha = 0.8f),
            radius = 12.dp.toPx(),
            center = center
        )
        drawCircle(
            color = green.copy(alpha = 0.4f),
            radius = 60.dp.toPx(),
            center = center,
            style = Stroke(width = 4.dp.toPx())
        )
    }
}

@Composable
fun AlignmentControls(
    title: String,
    subtitle: String,
    buttonText: String,
    enabled: Boolean = true,
    onAction: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Card(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 0.dp, bottomEnd = 0.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 24.dp)
                )
                Button(
                    onClick = onAction,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text(buttonText, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
