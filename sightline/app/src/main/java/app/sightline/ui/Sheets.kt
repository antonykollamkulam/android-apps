package app.sightline.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sightline.core.geo.Ephemeris
import app.sightline.core.geo.formatBearing
import app.sightline.core.geo.formatDistance
import app.sightline.core.geo.formatMeters
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import app.sightline.data.DisplayMode
import app.sightline.ui.components.ElevationProfileChart
import app.sightline.ui.components.Figure8Visualizer
import app.sightline.ui.theme.LocalSightlinePalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.formatLatLon
import app.sightline.core.geo.inverseGeodesic
import kotlin.math.abs

@Composable
fun ActiveSheetOverlay(state: UiState, vm: SightlineViewModel) {
    if (state.sheet == Sheet.None) return
    val palette = LocalSightlinePalette.current
    val dismissInteraction = remember { MutableInteractionSource() }
    val bodyInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = dismissInteraction, indication = null) { vm.closeSheet() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(palette.surfaceSolid)
                .border(1.dp, palette.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clickable(interactionSource = bodyInteraction, indication = null) {}
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            when (state.sheet) {
                Sheet.Search -> SearchSheetContent(state, vm)
                Sheet.Measure -> MeasureSheetContent(state, vm)
                Sheet.VisiblePeaks -> VisiblePeaksSheetContent(state, vm)
                Sheet.SunMoon -> SunMoonSheetContent(state, vm)
                Sheet.Calibration -> CalibrationSheetContent(state, vm)
                Sheet.LayersAndFly -> LayersAndFlySheetContent(state, vm)
                Sheet.SensorHealth -> SensorHealthSheetContent(state, vm)
                Sheet.Flight -> FlightSheetContent(state, vm)
                Sheet.None -> Unit
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, subtitle: String? = null, onClose: () -> Unit) {
    val palette = LocalSightlinePalette.current
    Column {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .width(38.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.textTertiary.copy(alpha = 0.5f))
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = palette.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) {
                    Text(subtitle, color = palette.textSecondary, fontSize = 12.sp)
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceChip)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Close, "Close", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

// =========================================================================
// 1. SEARCH SHEET (Fuzzy Offline + Nominatim + Optional Google + Coords/Links)
// =========================================================================
@Composable
private fun SearchSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    var showSaveDialog by remember { mutableStateOf(false) }
    var saveAsHome by remember { mutableStateOf(false) }
    var pinName by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth().fillMaxHeight(0.84f)) {
        SheetHeader("Find Place, Peak or Home", "Type a name, coordinates, or paste a Google Maps link", vm::closeSheet)
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = vm::onSearchQueryChange,
            placeholder = { Text("Search Pezhathamavu, Illikkal, 9.57,76.77...", color = palette.textTertiary, fontSize = 13.5.sp) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = palette.textSecondary) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    Icon(
                        Icons.Outlined.Close,
                        "Clear",
                        tint = palette.textSecondary,
                        modifier = Modifier.clickable { vm.onSearchQueryChange("") },
                    )
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.border,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))

        // Filter segmented row
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SearchFilter.entries.forEach { f ->
                val selected = state.searchFilter == f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) palette.accent else palette.surfaceChip)
                        .clickable { vm.setSearchFilter(f) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = f.label,
                        color = if (selected) Color.White else palette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (showSaveDialog) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceChip)
                    .padding(12.dp)
            ) {
                Text(
                    text = if (saveAsHome) "Save Current Location as Home" else "Save Current Spot as Pin",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pinName,
                    onValueChange = { pinName = it },
                    placeholder = { Text(if (saveAsHome) "e.g. Pezhathamavu Home" else "e.g. Sunset Rock", color = palette.textTertiary) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showSaveDialog = false }, modifier = Modifier.weight(1f)) {
                        Text("Cancel", color = palette.textPrimary)
                    }
                    Button(
                        onClick = {
                            vm.saveCurrentSpotAsPin(pinName.ifBlank { if (saveAsHome) "Home" else "My Spot" }, makeHome = saveAsHome)
                            showSaveDialog = false
                            vm.closeSheet()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    ) {
                        Text("Save", color = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Optional Google Places section
            if (state.googleResults.isNotEmpty()) {
                item {
                    Text("GOOGLE PLACES", color = palette.accentBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                items(state.googleResults) { g ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceChip)
                            .clickable { vm.selectGoogleSuggestion(g) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.LocationOn, null, tint = palette.accentBright)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.primary, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            if (g.secondary.isNotBlank()) Text(g.secondary, color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Online Nominatim / Coordinate results
            if (state.isSearchingOnline || state.onlineResults.isNotEmpty()) {
                item(key = "online-hdr") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ONLINE / COORDINATES", color = palette.accentBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (state.isSearchingOnline) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                        }
                    }
                }
                items(
                    items = state.onlineResults,
                    key = { p -> "online-${p.id}-${p.latitude}-${p.longitude}" },
                ) { p ->
                    val geo = inverseGeodesic(state.observer.latLon, LatLon(p.latitude, p.longitude))
                    PlaceResultRow(
                        place = p,
                        distanceM = geo.distanceM,
                        bearingDeg = geo.bearingDeg,
                        imperial = state.settings.useImperial,
                        onSelect = { vm.selectTarget(p) },
                        onTeleport = { vm.teleportTo(p.name, p.latitude, p.longitude) },
                    )
                }
            }

            // Offline + Pins results
            item(key = "offline-hdr") {
                Text(
                    text = "OFFLINE PACK & PINS (${state.searchResults.size})",
                    color = palette.textTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(
                items = state.searchResults,
                key = { hit -> "${hit.place.id}_${hit.place.latitude}_${hit.place.longitude}" },
            ) { hit ->
                PlaceResultRow(
                    place = hit.place,
                    distanceM = hit.distanceM,
                    bearingDeg = hit.bearingDeg,
                    imperial = state.settings.useImperial,
                    onSelect = { vm.selectTarget(hit.place) },
                    onTeleport = { vm.teleportTo(hit.place.name, hit.place.latitude, hit.place.longitude) },
                )
            }

            // Quick Actions Footer inside list
            item(key = "quick-actions") {
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceChip)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                ) {
                    QuickActionItem(Icons.Outlined.Home, palette.success, "Set where I'm standing as Home", formatLatLon(state.observer.latitude, state.observer.longitude, 4)) {
                        saveAsHome = true; pinName = ""; showSaveDialog = true
                    }
                    QuickActionItem(Icons.Outlined.MyLocation, palette.accentBright, "Save where I'm standing as Pin", "Keep this viewpoint for later") {
                        saveAsHome = false; pinName = ""; showSaveDialog = true
                    }
                    QuickActionItem(Icons.Outlined.LocationOn, palette.danger, "Drop a pin on the Viewshed Map", "Tap anywhere to target or teleport") {
                        vm.navigate(Route.Map)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PlaceResultRow(
    place: IndexedPlace,
    distanceM: Double?,
    bearingDeg: Double?,
    imperial: Boolean,
    onSelect: () -> Unit,
    onTeleport: () -> Unit,
) {
    val palette = LocalSightlinePalette.current
    val iconCol = when {
        place.isHome -> palette.success
        place.kind == PlaceKind.PEAK -> palette.accentBright
        else -> palette.textSecondary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceChip)
            .clickable { onSelect() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(iconCol.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (place.isHome) Icons.Outlined.Home else if (place.kind == PlaceKind.PEAK) Icons.Outlined.Terrain else Icons.Outlined.LocationOn,
                contentDescription = null,
                tint = iconCol,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(place.name, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = buildString {
                    append(place.subtitle)
                    place.elevationM?.let { append(" · ${formatMeters(it, imperial)}") }
                },
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (distanceM != null && bearingDeg != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(formatDistance(distanceM, imperial), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(formatBearing(bearingDeg), color = palette.textTertiary, fontSize = 11.sp)
            }
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.18f))
                .clickable { onTeleport() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Flight, "Fly here", tint = palette.accentBright, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun QuickActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.textTertiary, fontSize = 11.sp)
        }
    }
}

// =========================================================================
// 2. TAP-TO-INSPECT MEASURE SHEET (FIXED RAYCAST + ELEVATION CROSS-SECTION)
// =========================================================================
@Composable
private fun MeasureSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val context = LocalContext.current
    val m = state.measure ?: return
    val hit = m.hit
    val imp = state.settings.useImperial

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetHeader(m.title, m.subtitle, vm::clearMeasure)
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MeasureStat("DISTANCE", formatDistance(hit.distanceM, imp))
            MeasureStat("ELEVATION", formatMeters(hit.point.elevationM, imp))
            MeasureStat("REL. HEIGHT", formatMeters(hit.heightAboveObserverM, imp, signed = true))
            MeasureStat("SLOPE", "${hit.slopePct}%")
        }

        Spacer(Modifier.height(12.dp))
        ElevationProfileChart(
            profile = hit.profile,
            isHidden = m.isHidden,
            occluderDistanceM = m.occluderDistanceM,
            imperial = imp,
        )

        Spacer(Modifier.height(12.dp))
        val compactPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    vm.savePin(
                        name = m.title,
                        subtitle = m.subtitle,
                        lat = hit.point.latitude,
                        lon = hit.point.longitude,
                        elevationM = hit.point.elevationM,
                        kind = m.snappedPlace?.kind ?: PlaceKind.PIN,
                    )
                    vm.clearMeasure()
                },
                modifier = Modifier.weight(1f),
                contentPadding = compactPadding,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            ) {
                Text("Save Pin", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    vm.selectTarget(
                        m.snappedPlace ?: IndexedPlace(
                            id = "spot-${System.currentTimeMillis()}",
                            name = m.title,
                            subtitle = m.subtitle,
                            latitude = hit.point.latitude,
                            longitude = hit.point.longitude,
                            elevationM = hit.point.elevationM,
                            kind = PlaceKind.PIN,
                        )
                    )
                },
                modifier = Modifier.weight(1f),
                contentPadding = compactPadding,
            ) {
                Text("Set Target", color = palette.textPrimary, fontSize = 12.5.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = { vm.teleportTo(m.title, hit.point.latitude, hit.point.longitude) },
                modifier = Modifier.weight(0.95f),
                contentPadding = compactPadding,
            ) {
                Text("Fly Here", color = palette.success, fontSize = 12.5.sp, maxLines = 1)
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Distance uncertainty ±${formatDistance(hit.distanceUncertaintyM, imp)} · ${state.observer.demSource}",
                color = palette.textTertiary,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Google Maps",
                color = palette.accentBright,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    val uri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${hit.point.latitude},${hit.point.longitude}")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { vm.showBanner("No maps or browser app installed") }
                },
            )
        }
    }
}

@Composable
private fun MeasureStat(label: String, value: String) {
    val palette = LocalSightlinePalette.current
    Column {
        Text(label, color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

// =========================================================================
// 3. VISIBLE AROUND ME DIRECTORY (PeakFinder "Visible Peaks" + Show Me + Fly)
// =========================================================================
@Composable
private fun VisiblePeaksSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    var onlyVisible by remember { mutableStateOf(true) }
    var sortByElev by remember { mutableStateOf(false) }

    val filtered = remember(state.visibleLandmarks, onlyVisible, sortByElev) {
        val base = if (onlyVisible) state.visibleLandmarks.filter { it.isVisible || it.place.isHome } else state.visibleLandmarks
        if (sortByElev) base.sortedByDescending { it.place.elevationM ?: 0.0 } else base.sortedBy { it.distanceM }
    }

    Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f)) {
        SheetHeader("Visible Around You", "${filtered.size} peaks, places & pins around your viewpoint", vm::closeSheet)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToggleChip("Line of Sight Only", onlyVisible) { onlyVisible = !onlyVisible }
            ToggleChip(if (sortByElev) "Sorted: Elevation" else "Sorted: Distance", sortByElev) { sortByElev = !sortByElev }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(
                items = filtered.take(80),
                key = { lm -> "${lm.place.id}_${lm.place.latitude}_${lm.place.longitude}" },
            ) { lm ->
                PlaceResultRow(
                    place = lm.place,
                    distanceM = lm.distanceM,
                    bearingDeg = lm.bearingDeg,
                    imperial = state.settings.useImperial,
                    onSelect = { vm.selectTarget(lm.place) },
                    onTeleport = { vm.teleportTo(lm.place.name, lm.place.latitude, lm.place.longitude) },
                )
            }
        }
    }
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalSightlinePalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) palette.accent else palette.surfaceChip)
            .border(1.dp, if (selected) palette.accentBright else palette.border, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (selected) Color.White else palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

// =========================================================================
// 4. SUN & MOON TIME-TRAVEL SCRUBBER (Ridge-Aware Sunrise/Sunset + Golden Hour)
// =========================================================================
@Composable
private fun SunMoonSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val cel = state.celestial
    val dateFmt = remember { SimpleDateFormat("EEE, dd MMM · h:mm a", Locale.US) }
    val simTimeStr = dateFmt.format(Date(vm.effectiveCelestialMillis()))

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetHeader("Sun, Moon & Time Travel", simTimeStr, vm::closeSheet)
        Spacer(Modifier.height(12.dp))

        if (cel != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CelestialCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.WbSunny,
                    tint = palette.sunGold,
                    title = "Sun",
                    line1 = "${formatBearing(cel.sunNow.azimuthDeg)} · ${cel.sunNow.elevationDeg.roundToInt()}° up",
                    line2 = "Ridge rise: ${Ephemeris.formatTime(cel.ridgeSunriseMillis)}",
                    line3 = "Ridge set: ${Ephemeris.formatTime(cel.ridgeSunsetMillis)}",
                )
                CelestialCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.Nightlight,
                    tint = palette.moonSilver,
                    title = cel.moonNow.phaseName,
                    line1 = "${formatBearing(cel.moonNow.azimuthDeg)} · ${cel.moonNow.elevationDeg.roundToInt()}° up",
                    line2 = "Illumination: ${cel.moonNow.illuminationPercent}%",
                    line3 = "Rise ${Ephemeris.formatTime(cel.moonriseMillis)} · Set ${Ephemeris.formatTime(cel.moonsetMillis)}",
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceChip)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Golden Hr AM: ${Ephemeris.formatTime(cel.goldenHourMorningEndMillis)}", color = palette.sunGold, fontSize = 11.5.sp)
                Text("PM: ${Ephemeris.formatTime(cel.goldenHourEveningStartMillis)}", color = palette.sunGold, fontSize = 11.5.sp)
                Text("Noon: ${cel.solarNoonElevationDeg.roundToInt()}°", color = palette.textSecondary, fontSize = 11.5.sp)
            }
        }

        Spacer(Modifier.height(12.dp))
        val mOff = state.timeOffsetMinutes
        val offsetText = if (mOff == 0) "now" else {
            val sign = if (mOff < 0) "-" else "+"
            val am = abs(mOff)
            "$sign${am / 60}h ${am % 60}m offset"
        }
        Text("Scrub Time of Day ($offsetText)", color = palette.textSecondary, fontSize = 12.sp)
        Slider(
            value = state.timeOffsetMinutes.toFloat(),
            onValueChange = { vm.setCelestialTimeOffset(it.roundToInt(), state.dateOffsetDays) },
            valueRange = -720f..720f,
            colors = SliderDefaults.colors(thumbColor = palette.sunGold, activeTrackColor = palette.sunGold),
        )

        Text("Scrub Day of Year (${if (state.dateOffsetDays >= 0) "+" else ""}${state.dateOffsetDays} days)", color = palette.textSecondary, fontSize = 12.sp)
        Slider(
            value = state.dateOffsetDays.toFloat(),
            onValueChange = { vm.setCelestialTimeOffset(state.timeOffsetMinutes, it.roundToInt()) },
            valueRange = -180f..180f,
            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
        )

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::resetCelestialToNow, modifier = Modifier.weight(1f)) {
                Text("Reset to Now", color = palette.textPrimary)
            }
            Button(
                onClick = vm::alignCompassWithSun,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            ) {
                Text("Lock Compass to Sun", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CelestialCard(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    line1: String,
    line2: String,
    line3: String,
) {
    val palette = LocalSightlinePalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceChip)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Text(line1, color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        Text(line2, color = palette.textSecondary, fontSize = 11.sp)
        Text(line3, color = palette.textSecondary, fontSize = 11.sp)
    }
}

// =========================================================================
// 5. CALIBRATION STUDIO (Figure-8 + Drag-to-Align Skyline + Sun/Moon/Peak + Gyro Hold)
// =========================================================================
@Composable
private fun CalibrationSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val nearestPeak = remember(state.visibleLandmarks) {
        state.visibleLandmarks.firstOrNull { it.place.kind == PlaceKind.PEAK && it.isVisible }
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetHeader("Compass Precision Studio", state.settings.calibrationNote, vm::closeSheet)
        Spacer(Modifier.height(10.dp))

        Figure8Visualizer()
        Text(
            text = "Wave your phone in 3 slow figure-8 loops away from cars, iron railings, and magnetic cases.",
            color = palette.textSecondary,
            fontSize = 12.sp,
        )

        Spacer(Modifier.height(10.dp))
        // Magnetic Field Health Meter
        val magText = state.pose.magneticFieldUt?.let {
            String.format("Magnetic field: %.1f µT (expected ~%.0f µT)", it, state.pose.expectedFieldUt ?: 41.0)
        } ?: "Magnetic sensor reading..."
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (state.pose.magneticInterference) palette.danger.copy(alpha = 0.2f) else palette.surfaceChip)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(magText, color = palette.textPrimary, fontSize = 12.sp)
            Text(
                text = "±${state.pose.accuracyDeg.roundToInt()}°",
                color = if (state.pose.level == AccuracyLevel.High) palette.success else palette.warning,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
        }

        Spacer(Modifier.height(10.dp))
        Text("PRECISION LOCK METHODS (<0.5° ACCURACY)", color = palette.accentBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))

        QuickActionItem(
            Icons.Outlined.Tune,
            palette.sunGold,
            "Drag-to-Align Skyline Lock (Best!)",
            "Slide the DEM mountain wireframe right onto real ridges",
            vm::startHorizonAlignCalibration,
        )
        QuickActionItem(
            Icons.Outlined.WbSunny,
            palette.sunGold,
            "Align with the Sun",
            state.celestial?.sunNow?.let { "Point at Sun (${formatBearing(it.azimuthDeg)}, ${it.elevationDeg.roundToInt()}° up)" } ?: "Lock heading to solar azimuth",
            vm::alignCompassWithSun,
        )
        QuickActionItem(
            Icons.Outlined.Nightlight,
            palette.moonSilver,
            "Align with the Moon",
            state.celestial?.moonNow?.let { "Point at Moon (${formatBearing(it.azimuthDeg)}, ${it.elevationDeg.roundToInt()}° up)" } ?: "Lock heading to lunar azimuth",
            vm::alignCompassWithMoon,
        )
        if (nearestPeak != null) {
            QuickActionItem(
                Icons.Outlined.Terrain,
                palette.accentBright,
                "Align with ${nearestPeak.place.name}",
                "Center ${nearestPeak.place.name} (${formatBearing(nearestPeak.bearingDeg)}) & tap",
            ) { vm.alignCompassWithKnownPeak(nearestPeak.place) }
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::clearCalibration, modifier = Modifier.weight(1f)) {
                Text("Clear Lock", color = palette.textPrimary)
            }
            Button(
                onClick = { vm.setGyroHold(!state.gyroHold) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = if (state.gyroHold) palette.success else palette.accent),
            ) {
                Text(if (state.gyroHold) "Gyro Hold: ON" else "3D Gyro Hold", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// =========================================================================
// 6. LAYERS, PANORAMA BLEND, DISPLAY MODES & FLY-LIKE-A-BIRD SHEET
// =========================================================================
@Composable
private fun LayersAndFlySheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val context = LocalContext.current
    val s = state.settings

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetHeader("Panorama, Layers & Fly Mode", "PeakFinder 3D skyline controls & altitude boost", vm::closeSheet)
        Spacer(Modifier.height(12.dp))

        // Panorama Blend Slider (Camera <-> Pure Offline PeakFinder Drawing)
        Text(
            text = "Camera ↔ Pure Offline Panorama (${(s.panoramaBlend * 100).roundToInt()}%)",
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = s.panoramaBlend,
            onValueChange = { v -> vm.updateSettings { it.copy(panoramaBlend = v) } },
            valueRange = 0f..1f,
        )

        // Fly Like a Bird: Altitude Boost Slider!
        Text(
            text = "Fly Altitude Boost: +${state.observer.altitudeBoostM.roundToInt()} m above ground",
            color = palette.accentBright,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Slider(
            value = state.observer.altitudeBoostM.toFloat().coerceIn(0f, 4000f),
            onValueChange = { v -> vm.setAltitudeBoost(v.toDouble()) },
            valueRange = 0f..4000f,
            colors = SliderDefaults.colors(thumbColor = palette.success, activeTrackColor = palette.success),
        )

        Spacer(Modifier.height(6.dp))
        Text("FIELD DISPLAY MODE", color = palette.textTertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DisplayMode.entries.forEach { mode ->
                val sel = s.displayMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) palette.accent else palette.surfaceChip)
                        .clickable { vm.updateSettings { it.copy(displayMode = mode) } }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(mode.label, color = if (sel) Color.White else palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        LayerSwitchRow("PeakFinder Ridge Wireframe", s.showRidgeWireframe) { v -> vm.updateSettings { it.copy(showRidgeWireframe = v) } }
        LayerSwitchRow("Simultaneous Peak & Place Labels", s.showAllPeakLabels) { v -> vm.updateSettings { it.copy(showAllPeakLabels = v) } }
        LayerSwitchRow("Sun & Moon 3D Orbital Arcs", s.showSunMoonArcs) { v -> vm.updateSettings { it.copy(showSunMoonArcs = v) } }
        LayerSwitchRow("0° Horizon Clinometer Line", s.showRangeRings) { v -> vm.updateSettings { it.copy(showRangeRings = v) } }
        LayerSwitchRow("360° Viewshed Mini-Radar", s.showViewshedRadar) { v -> vm.updateSettings { it.copy(showViewshedRadar = v) } }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { vm.exportAndSharePanoramaSvg(context) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.Share, null, modifier = Modifier.size(16.dp), tint = palette.accentBright)
                Spacer(Modifier.width(6.dp))
                Text("Export 360° SVG", color = palette.textPrimary, fontSize = 12.sp, maxLines = 1)
            }
            if (state.observer.isTeleported || state.observer.altitudeBoostM > 0.0) {
                Button(
                    onClick = {
                        vm.returnToGpsLocation()
                        vm.closeSheet()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.warning),
                ) {
                    Text("Reset to GPS", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LayerSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.textPrimary, fontSize = 13.5.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

// =========================================================================
// 7. SENSOR HEALTH & DEM DIAGNOSTICS SHEET
// =========================================================================
@Composable
private fun SensorHealthSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val obs = state.observer
    val pose = state.pose

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SheetHeader("Sensor & Terrain Health", "Live accuracy diagnostics", vm::closeSheet)
        Spacer(Modifier.height(12.dp))

        DiagRow("Position", formatLatLon(obs.latitude, obs.longitude, 5))
        DiagRow("GPS Accuracy", obs.gpsAccuracyM?.let { "±${it.roundToInt()} m" } ?: "Waiting / Virtual")
        DiagRow("Ground Elevation", "${formatMeters(obs.groundM, state.settings.useImperial)} (${obs.altitudeSource})")
        DiagRow("EGM96 Geoid Offset", String.format("%+.1f m (auto-corrected)", obs.geoidOffsetM))
        DiagRow("Active Terrain DEM", obs.demSource)
        DiagRow("Orientation Sensor", pose.sensorMode.label)
        DiagRow("Magnetic Declination", String.format("%+.2f° E", obs.declinationDeg))
        DiagRow(
            "Magnetic Field",
            pose.magneticFieldUt?.let { String.format("%.1f µT (expected %.0f µT)", it, pose.expectedFieldUt ?: 41.0) } ?: "N/A",
        )
        DiagRow("Displayed Camera FOV", String.format("%.1f° horizontal (%.1fx zoom)", state.horizontalFovDeg, state.zoomRatio))
        DiagRow("Loaded Places & Peaks", "${state.catalogCount} offline + ${state.pins.size} pins")

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                vm.closeSheet()
                vm.downloadOfflinePackForLocation(obs.latitude, obs.longitude, obs.teleportName ?: "Current Area", radiusTiles = 2)
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
        ) {
            Text("Download Worldwide Offline Terrain & Peaks Here", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    val palette = LocalSightlinePalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = palette.textSecondary, fontSize = 12.5.sp)
        Text(value, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
