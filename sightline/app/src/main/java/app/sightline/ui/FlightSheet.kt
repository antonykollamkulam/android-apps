package app.sightline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WbSunny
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sightline.core.flight.WindowSide
import app.sightline.core.flight.WorldAviationCatalog
import app.sightline.ui.theme.LocalSightlinePalette
import kotlin.math.roundToInt

/**
 * Airplane Window Mode Sheet:
 * - Offline airport picker (IATA / City)
 * - Pre-flight Left vs. Right Window Seat & Sun Glare Advisor
 * - Pre-flight Offline Corridor Pack downloader (100% Airplane Mode ready!)
 * - Fuselage-proof 3D Window Gyro Lock & Anti-Reflection Night-Flight toggle
 * - Live GPS vs. Flight Progress dead-reckoning scrubber + upcoming passing landmarks!
 */
@Composable
fun FlightSheetContent(state: UiState, vm: SightlineViewModel) {
    val palette = LocalSightlinePalette.current
    val f = state.flight
    val pose = f.pose
    val advice = f.seatAdvice

    var pickingOrigin by remember { mutableStateOf(false) }
    var pickingDest by remember { mutableStateOf(false) }
    var airportQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Handle + Header
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .width(38.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.textTertiary.copy(alpha = 0.5f))
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).background(palette.accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Flight, null, tint = palette.accentBright, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Airplane Window Mode", color = palette.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("400 km high-altitude AR · Works 100% in Airplane Mode", color = palette.textSecondary, fontSize = 11.5.sp)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceChip)
                    .clickable { vm.closeSheet() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Close, "Close", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
            }
        }

        // 1. ORIGIN -> DESTINATION PICKER ROW
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceChip)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { pickingOrigin = true; pickingDest = false; airportQuery = "" }
                    .padding(6.dp)
            ) {
                Text("FROM", color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(f.origin.iata, color = palette.accentBright, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(f.origin.city, color = palette.textSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = 0.18f))
                    .clickable { vm.swapFlightAirports() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.SwapHoriz, "Swap airports", tint = palette.accentBright)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { pickingDest = true; pickingOrigin = false; airportQuery = "" }
                    .padding(6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text("TO", color = palette.textTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(f.destination.iata, color = palette.success, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(f.destination.city, color = palette.textSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Inline Airport Search Picker when tapping From or To
        if (pickingOrigin || pickingDest) {
            val matches = remember(airportQuery) { WorldAviationCatalog.searchAirports(airportQuery) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceChip)
                    .border(1.dp, palette.accent, RoundedCornerShape(16.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    if (pickingOrigin) "Pick Departure Airport" else "Pick Arrival Airport",
                    color = palette.accentBright,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedTextField(
                    value = airportQuery,
                    onValueChange = { airportQuery = it },
                    placeholder = { Text("Search COK, DXB, BLR, DEL, LHR, Kochi...", color = palette.textTertiary, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val blockedIata = if (pickingOrigin) f.destination.iata else f.origin.iata
                matches.filter { it.iata != blockedIata }.take(6).forEach { apt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (pickingOrigin) vm.setFlightOrigin(apt) else vm.setFlightDestination(apt)
                                pickingOrigin = false
                                pickingDest = false
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${apt.iata} · ${apt.city}", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text("${apt.name}, ${apt.country}", color = palette.textSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2. PRE-FLIGHT WINDOW SEAT & SUN GLARE ADVISOR!
        if (advice != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.success.copy(alpha = 0.12f))
                    .border(1.dp, palette.success.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WbSunny, null, tint = palette.sunGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("SEAT & SUN ADVISOR", color = palette.success, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Text(advice.headline, color = palette.textPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                Text(advice.details, color = palette.textSecondary, fontSize = 12.sp)
                // Departure time chips so user can check tomorrow morning / evening sun glare!
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Now", 3 to "+3h", 6 to "+6h", 12 to "+12h", 18 to "+18h").forEach { (hrs, lbl) ->
                        val sel = f.departureOffsetHours == hrs
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) palette.accent else palette.surfaceChip)
                                .clickable { vm.setFlightDepartureOffsetHours(hrs) }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(lbl, color = if (sel) Color.White else palette.textSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (advice.leftLandmarks.isNotEmpty() || advice.rightLandmarks.isNotEmpty()) {
                    Text(
                        "Left (A): ${advice.leftLandmarks.take(3).joinToString(", ").ifBlank { "Open sky/sea" }}",
                        color = palette.textTertiary,
                        fontSize = 11.sp,
                    )
                    Text(
                        "Right (F): ${advice.rightLandmarks.take(3).joinToString(", ").ifBlank { "Open sky/sea" }}",
                        color = palette.textTertiary,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        // 3. WINDOW SIDE SELECTOR (LEFT A vs RIGHT F)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WindowSide.entries.forEach { side ->
                val selected = f.windowSide == side
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) palette.accent else palette.surfaceChip)
                        .border(1.dp, if (selected) palette.accentBright else palette.border, RoundedCornerShape(14.dp))
                        .clickable { vm.setFlightWindowSide(side) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(side.label, color = if (selected) Color.White else palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    Text(side.seatHint, color = if (selected) Color.White.copy(alpha = 0.85f) else palette.textTertiary, fontSize = 11.sp)
                }
            }
        }

        // 4. FLIGHT PROGRESS SCRUBBER, ALTITUDE & LIVE GPS TOGGLE
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceChip)
                .padding(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use Live Window GPS", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (f.usingLiveGpsNow) "Airborne GPS locked!" else "Hold near window or drag progress below",
                        color = if (f.usingLiveGpsNow) palette.success else palette.textTertiary,
                        fontSize = 11.sp,
                    )
                }
                Switch(checked = f.useLiveGps, onCheckedChange = vm::setFlightUseLiveGps)
            }

            Spacer(Modifier.height(6.dp))
            Text(
                "Flight Progress: ${(f.progressFraction * 100).roundToInt()}% · Horizon ${pose?.let { (it.horizonRangeM / 1000.0).roundToInt() } ?: 368} km",
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
            Slider(
                value = f.progressFraction.toFloat(),
                onValueChange = { vm.setFlightProgress(it.toDouble()) },
                valueRange = 0f..1f,
            )

            Text(
                "Cruise Altitude: ${f.cruiseAltitudeFt} ft (${(f.cruiseAltitudeFt * 0.3048).roundToInt()} m)" +
                    (f.cabinAltitudeFt?.let { " · Cabin Baro: $it ft" } ?: ""),
                color = palette.textSecondary,
                fontSize = 12.sp,
            )
            Slider(
                value = f.cruiseAltitudeFt.toFloat(),
                onValueChange = { vm.setFlightCruiseAltitudeFt((it / 1000f).roundToInt() * 1000) },
                valueRange = 10_000f..42_000f,
            )
        }

        // 5. UPCOMING PASSING LANDMARKS & HOME COUNTDOWN
        if (f.passingHomeAlert != null || f.upcomingAlerts.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceChip)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("PASSING YOUR WINDOW", color = palette.accentBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                f.passingHomeAlert?.let { h ->
                    val status = if (h.passedAlready) "Passed" else "in ${h.etaMinutes} min"
                    Text(
                        "HOME · ${h.place.name}: ${(h.closestDistanceM / 1000.0).roundToInt()} km on ${h.windowSide.label} ($status)",
                        color = palette.success,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                f.upcomingAlerts.take(4).forEach { al ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(al.place.name, color = palette.textPrimary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(
                            "${(al.closestDistanceM / 1000.0).roundToInt()} km · ${if (al.windowSide == WindowSide.LEFT) "L" else "R"} · ${al.etaMinutes}m",
                            color = palette.textSecondary,
                            fontSize = 11.5.sp,
                        )
                    }
                }
            }
        }

        // 6. PRE-FLIGHT OFFLINE CORRIDOR CACHE + NIGHT ANTI-GLARE + WINDOW GYRO LOCK
        if (state.offlineDownload.active) {
            Text(state.offlineDownload.label, color = palette.accentBright, fontSize = 12.sp)
            LinearProgressIndicator(
                progress = { if (state.offlineDownload.total > 0) state.offlineDownload.done.toFloat() / state.offlineDownload.total else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedButton(
                onClick = vm::downloadFlightCorridorOffline,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(17.dp), tint = palette.accentBright)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (f.corridorTilesCached > 0) "Offline Corridor Ready (${f.corridorTilesCached} tiles) · Refresh"
                    else "Pre-Download Offline Flight Corridor",
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                )
            }
        }

        val compactPad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::toggleNightFlightMode, modifier = Modifier.weight(1f), contentPadding = compactPad) {
                Icon(Icons.Outlined.Nightlight, null, modifier = Modifier.size(15.dp), tint = if (f.nightFlightAntiGlare) palette.danger else palette.textSecondary)
                Spacer(Modifier.width(4.dp))
                Text(if (f.nightFlightAntiGlare) "Night HUD: ON" else "Night Anti-Glare", color = palette.textPrimary, fontSize = 11.5.sp, maxLines = 1)
            }
            OutlinedButton(onClick = { vm.lockWindowSeatGyro() }, modifier = Modifier.weight(1f), contentPadding = compactPad) {
                Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(15.dp), tint = palette.accentBright)
                Spacer(Modifier.width(4.dp))
                Text("Window Gyro Lock", color = palette.textPrimary, fontSize = 11.5.sp, maxLines = 1)
            }
        }

        // 7. LAUNCH / EXIT FLIGHT MODE
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (f.active) {
                OutlinedButton(onClick = { vm.exitFlightMode(); vm.closeSheet() }, modifier = Modifier.weight(1f), contentPadding = compactPad) {
                    Text("Exit Flight Mode", color = palette.danger, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Button(
                onClick = vm::startFlightMode,
                modifier = Modifier.weight(1.3f),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                contentPadding = compactPad,
            ) {
                Icon(Icons.Outlined.Flight, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text(if (f.active) "Return to Window View" else "Start Window-Seat View", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
