package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.astro.AstronomyEngine
import com.example.astro.CelestialObject
import com.example.astro.RankedTarget
import com.example.astro.TargetCategory
import com.example.astro.VisibilityBand
import com.example.dwarf.ConnectionPhase
import com.example.dwarf.DwarfLiveState
import com.example.net.UpdateState
import com.example.ui.ObserverLocation
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrackingScreen(
    observerLocation: ObserverLocation?,
    locationBusy: Boolean,
    dwarfState: DwarfLiveState,
    updateState: UpdateState,
    onRefreshGps: () -> Unit,
    onOpenManualLocation: () -> Unit,
    onGotoTarget: (CelestialObject) -> Unit,
    onStopGoto: () -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    if (observerLocation == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AppUpdateBanner(updateState = updateState, onAction = onOpenUpdateDialog)
            Spacer(modifier = Modifier.height(12.dp))
            LocationRequiredCard(
                reason = "Live target altitudes, Local Sidereal Time, and Dwarf 3 GoTo require your real observing latitude and longitude.",
                locationBusy = locationBusy,
                onRefreshGps = onRefreshGps,
                onOpenManualLocation = onOpenManualLocation
            )
        }
        return
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedCategory by remember { mutableStateOf<TargetCategory?>(null) }
    var onlyVisibleNow by remember { mutableStateOf(true) }
    var selectedTargetId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val lat = observerLocation.latitude
    val lon = observerLocation.longitude
    val lst = remember(lon, nowMillis) { AstronomyEngine.localSiderealTimeHours(lon, nowMillis) }
    val allRanked = remember(lat, lon, nowMillis) {
        AstronomyEngine.rankTargetsForNow(lat, lon, nowMillis)
    }
    val filteredTargets = remember(allRanked, selectedCategory, onlyVisibleNow) {
        allRanked.filter { item ->
            val catOk = selectedCategory == null || item.target.category == selectedCategory
            val visOk = !onlyVisibleNow || item.position.altitudeDeg >= 0.0
            catOk && visOk
        }
    }

    val dwarfConnected = dwarfState.phase == ConnectionPhase.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        AppUpdateBanner(updateState = updateState, onAction = onOpenUpdateDialog)

        AnimatedVisibility(visible = dwarfState.gotoRunning || !dwarfState.gotoStatusMessage.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dwarfState.gotoRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = dwarfState.gotoStatusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    if (dwarfState.gotoRunning) {
                        TextButton(onClick = onStopGoto) {
                            Text("Stop")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        SiteClockCard(
            observerLocation = observerLocation,
            locationBusy = locationBusy,
            nowMillis = nowMillis,
            lstHours = lst,
            onRefreshGps = onRefreshGps
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = onlyVisibleNow,
                onClick = { onlyVisibleNow = !onlyVisibleNow },
                label = { Text("Above Horizon") },
                leadingIcon = if (onlyVisibleNow) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null
            )
            FilterChip(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                label = { Text("All") }
            )
            TargetCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                    label = { Text(cat.label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Live Targets (${filteredTargets.size})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        if (filteredTargets.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No matching catalog targets are above the horizon right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { onlyVisibleNow = false; selectedCategory = null }) {
                        Text("Show All Catalog Targets")
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredTargets, key = { it.target.id }) { item ->
                    CelestialObjectCard(
                        ranked = item,
                        isSelected = selectedTargetId == item.target.id,
                        dwarfConnected = dwarfConnected,
                        gotoRunning = dwarfState.gotoRunning,
                        onSelectClick = {
                            selectedTargetId = if (selectedTargetId == item.target.id) null else item.target.id
                        },
                        onGotoClick = { onGotoTarget(item.target) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppUpdateBanner(updateState: UpdateState, onAction: () -> Unit) {
    val visible = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall
    AnimatedVisibility(visible = visible) {
        val versionText = when (updateState) {
            is UpdateState.Available -> "v${updateState.release.versionName} available"
            is UpdateState.ReadyToInstall -> "v${updateState.release.versionName} ready to install"
            else -> ""
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdateAlt,
                    contentDescription = "App Update",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dwarf EQ Guide Update",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = versionText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                TextButton(onClick = onAction) {
                    Text(
                        text = if (updateState is UpdateState.ReadyToInstall) "Install" else "Update",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SiteClockCard(
    observerLocation: ObserverLocation,
    locationBusy: Boolean,
    nowMillis: Long,
    lstHours: Double,
    onRefreshGps: () -> Unit
) {
    val localTime = remember(nowMillis) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMillis))
    }
    val lstFormatted = remember(lstHours) { AstronomyEngine.formatLst(lstHours) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.GpsFixed,
                contentDescription = "GPS",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Lat %.4f°  Lon %.4f°%s",
                        observerLocation.latitude,
                        observerLocation.longitude,
                        if (observerLocation.isManual) " (Manual)" else " (GPS)"
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Local: $localTime  •  LST: $lstFormatted",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefreshGps, enabled = !locationBusy) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh GPS",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CelestialObjectCard(
    ranked: RankedTarget,
    isSelected: Boolean,
    dwarfConnected: Boolean,
    gotoRunning: Boolean,
    onSelectClick: () -> Unit,
    onGotoClick: () -> Unit
) {
    val obj = ranked.target
    val pos = ranked.position
    val badgeColor: Color = when (pos.visibility) {
        VisibilityBand.OPTIMAL -> SuccessGreen
        VisibilityBand.VISIBLE -> MaterialTheme.colorScheme.primary
        VisibilityBand.LOW -> WarningAmber
        VisibilityBand.BELOW_HORIZON -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onSelectClick() }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = String.format(Locale.US, "%+.0f°", pos.altitudeDeg),
                        style = MaterialTheme.typography.labelLarge,
                        color = badgeColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${obj.name} (${obj.catalog})",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${obj.category.label} • ${obj.constellation} • Mag ${String.format(Locale.US, "%.1f", obj.visualMagnitude)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = String.format(
                        Locale.US,
                        "Az %.0f° %s",
                        pos.azimuthDeg,
                        AstronomyEngine.formatCardinal(pos.azimuthDeg)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Filter: ${obj.recommendedFilter}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = pos.visibility.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor
                )
            }

            if (isSelected) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                Text(
                    text = "Dwarf 3 EQ Recipe: ${obj.eqExposureGuide}  •  Size: ${obj.angularSizeArcmin}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (dwarfConnected && pos.altitudeDeg > 0.0) {
                    Button(
                        onClick = onGotoClick,
                        enabled = !gotoRunning,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Slew & GoTo ${obj.catalog} on Dwarf 3")
                    }
                }
            }
        }
    }
}
