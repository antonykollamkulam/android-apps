package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.location.Location
import androidx.annotation.RequiresPermission
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

data class CelestialObject(
    val name: String,
    val type: String,
    val constellation: String,
    val visualMagnitude: Double,
    val optimalLatitude: Double // Simple mock for determining visibility
)

val CelestialDatabase = listOf(
    CelestialObject("Orion Nebula (M42)", "Nebula", "Orion", 4.0, 5.0),
    CelestialObject("Andromeda Galaxy (M31)", "Galaxy", "Andromeda", 3.4, 40.0),
    CelestialObject("Pleiades (M45)", "Star Cluster", "Taurus", 1.6, 24.0),
    CelestialObject("Ring Nebula (M57)", "Planetary Nebula", "Lyra", 8.8, 33.0),
    CelestialObject("Dumbbell Nebula (M27)", "Planetary Nebula", "Vulpecula", 7.5, 22.0),
    CelestialObject("Omega Centauri", "Globular Cluster", "Centaurus", 3.9, -47.0),
    CelestialObject("Tarantula Nebula", "Nebula", "Dorado", 8.0, -69.0),
    CelestialObject("Lagoon Nebula (M8)", "Nebula", "Sagittarius", 6.0, -24.0)
)

@Composable
fun TrackingScreen() {
    val context = LocalContext.current
    var userLocation by remember { mutableStateOf<Location?>(null) }
    var suggestedObjects by remember { mutableStateOf(emptyList<CelestialObject>()) }
    var isTracking by remember { mutableStateOf<CelestialObject?>(null) }
    
    // Fetch Location
    LaunchedEffect(Unit) {
        try {
            val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
            // Warning suppression as we already checked on Connect screen
            @SuppressWarnings("MissingPermission")
            val location = fusedLocationClient.lastLocation.await()
            userLocation = location
            
            if (location != null) {
                // Filter objects based on user's latitude (simple mock visibility)
                val lat = location.latitude
                suggestedObjects = CelestialDatabase
                    .sortedBy { abs(it.optimalLatitude - lat) }
                    .take(5)
            } else {
                // Fallback
                suggestedObjects = CelestialDatabase.take(5)
            }
        } catch (e: Exception) {
            suggestedObjects = CelestialDatabase.take(5)
        }
    }

    Scaffold(
        topBar = {
            @OptIn(ExperimentalMaterial3Api::class)
            TopAppBar(
                title = { Text("Observation Deck") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            FirmwareUpdateBanner()
            Spacer(modifier = Modifier.height(16.dp))
            LocationStatusCard(userLocation)
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "Tonight's Best Targets",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            if (suggestedObjects.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(suggestedObjects) { obj ->
                        CelestialObjectCard(
                            celestialObject = obj,
                            isTracking = isTracking == obj,
                            onTrackClick = { isTracking = obj }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FirmwareUpdateBanner() {
    var showBanner by remember { mutableStateOf(true) }
    var isUpdating by remember { mutableStateOf(false) }

    AnimatedVisibility(visible = showBanner) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdateAlt,
                    contentDescription = "Firmware Update",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isUpdating) "Updating Firmware..." else "Low-Latency Update Available",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "V1.4 - Improved EQ tracking precision.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
                if (!isUpdating) {
                    TextButton(onClick = { 
                        isUpdating = true 
                    }) {
                        Text("Update", color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp
                    )
                    LaunchedEffect(Unit) {
                        delay(2000)
                        showBanner = false
                    }
                }
            }
        }
    }
}

@Composable
fun LocationStatusCard(location: Location?) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.GpsFixed,
                contentDescription = "GPS",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                Text(
                    text = if (location != null) 
                        "Lat: ${String.format("%.2f", location.latitude)}°  Lon: ${String.format("%.2f", location.longitude)}°" 
                    else "Acquiring GPS...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Local Time: $time | Tracking active",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CelestialObjectCard(
    celestialObject: CelestialObject,
    isTracking: Boolean,
    onTrackClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isTracking) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onTrackClick() }
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = celestialObject.type,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = celestialObject.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isTracking) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${celestialObject.type} • ${celestialObject.constellation}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isTracking) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Mag: ${celestialObject.visualMagnitude}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            
            if (isTracking) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = "Tracking",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}
