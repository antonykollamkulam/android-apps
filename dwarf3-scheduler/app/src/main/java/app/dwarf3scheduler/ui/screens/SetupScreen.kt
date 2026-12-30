package app.dwarf3scheduler.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dwarf3scheduler.ui.SchedulerViewModel
import app.dwarf3scheduler.ui.UiState
import app.dwarf3scheduler.ui.theme.BorderNavy
import app.dwarf3scheduler.ui.theme.DeepSpaceBlue
import app.dwarf3scheduler.ui.theme.ElevatedNavy
import app.dwarf3scheduler.ui.theme.ErrorRed
import app.dwarf3scheduler.ui.theme.MidnightBlue
import app.dwarf3scheduler.ui.theme.StarCyan
import app.dwarf3scheduler.ui.theme.StarWhite
import app.dwarf3scheduler.ui.theme.StarWhiteMuted
import app.dwarf3scheduler.ui.theme.SuccessGreen
import app.dwarf3scheduler.ui.theme.WarningAmber

@Composable
fun SetupScreen(state: UiState, vm: SchedulerViewModel) {
    val s = state.settings
    var ipText by remember { mutableStateOf(s.dwarfIp) }
    var wsPortText by remember { mutableStateOf(s.wsPort.toString()) }
    var httpPortText by remember { mutableStateOf(s.httpPort.toString()) }
    var latText by remember { mutableStateOf(s.latitude.toString()) }
    var lonText by remember { mutableStateOf(s.longitude.toString()) }
    var cityText by remember { mutableStateOf(s.cityName) }
    var tzText by remember { mutableStateOf(s.timezone) }

    LaunchedEffect(s.dwarfIp) { if (ipText != s.dwarfIp) ipText = s.dwarfIp }

    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            vm.scanBleForIp()
        }
    }

    fun launchBleScan() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        blePermLauncher.launch(perms)
    }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = StarCyan,
        unfocusedBorderColor = BorderNavy,
        focusedLabelColor = StarCyan,
        unfocusedLabelColor = StarWhiteMuted,
        focusedTextColor = StarWhite,
        unfocusedTextColor = StarWhite,
        cursorColor = StarCyan,
        focusedContainerColor = DeepSpaceBlue,
        unfocusedContainerColor = DeepSpaceBlue
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Dwarf 3 Connection", style = MaterialTheme.typography.headlineSmall)

        Card(
            colors = CardDefaults.cardColors(containerColor = MidnightBlue),
            border = BorderStroke(1.dp, BorderNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Simulator Mode", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Test protobuf schedules offline without a telescope",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = s.simulatorMode,
                        onCheckedChange = { enabled -> vm.updateSettings { it.copy(simulatorMode = enabled) } },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = DeepSpaceBlue,
                            checkedTrackColor = WarningAmber,
                            uncheckedThumbColor = StarWhiteMuted,
                            uncheckedTrackColor = ElevatedNavy
                        )
                    )
                }

                OutlinedTextField(
                    value = ipText,
                    onValueChange = { v ->
                        ipText = v
                        vm.updateSettings { it.copy(dwarfIp = v.trim()) }
                    },
                    label = { Text("Dwarf 3 Wi-Fi IP") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = wsPortText,
                        onValueChange = { v ->
                            wsPortText = v
                            v.toIntOrNull()?.let { p -> vm.updateSettings { it.copy(wsPort = p) } }
                        },
                        label = { Text("WS Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = tfColors,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = httpPortText,
                        onValueChange = { v ->
                            httpPortText = v
                            v.toIntOrNull()?.let { p -> vm.updateSettings { it.copy(httpPort = p) } }
                        },
                        label = { Text("HTTP Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = tfColors,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = { vm.testConnection() },
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = StarCyan, contentColor = DeepSpaceBlue),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = DeepSpaceBlue, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Wifi, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Test Connection", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = { launchBleScan() },
                    enabled = !state.isBleScanning,
                    border = BorderStroke(1.dp, StarCyan),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    if (state.isBleScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = StarCyan, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = StarCyan)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Scan BLE for IP", color = StarCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                state.deviceInfo?.let { info ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = if (info.connected) SuccessGreen else ErrorRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (info.connected) "${info.deviceName}${if (info.simulator) " (Simulator)" else ""}" else "Not Connected",
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (info.connected) SuccessGreen else ErrorRed
                                )
                            }
                            if (info.connected) {
                                Text("IP: ${info.ip}  •  Model ID: ${info.deviceId}", style = MaterialTheme.typography.bodyMedium)
                                if (info.macAddress.isNotBlank()) {
                                    Text("MAC: ${info.macAddress}", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (info.wifiSsid.isNotBlank()) {
                                    Text("Wi-Fi: ${info.wifiSsid}", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else if (!info.error.isNullOrBlank()) {
                                Text(info.error, style = MaterialTheme.typography.bodyMedium, color = ErrorRed)
                            }
                        }
                    }
                }
            }
        }

        // Location Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MidnightBlue),
            border = BorderStroke(1.dp, BorderNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = StarCyan)
                    Spacer(Modifier.width(6.dp))
                    Text("Observing Location", style = MaterialTheme.typography.titleMedium)
                }

                OutlinedTextField(
                    value = cityText,
                    onValueChange = { v ->
                        cityText = v
                        vm.updateSettings { it.copy(cityName = v) }
                    },
                    label = { Text("Site / City Name") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { v ->
                            latText = v
                            v.toDoubleOrNull()?.let { d -> vm.updateSettings { it.copy(latitude = d) } }
                        },
                        label = { Text("Latitude") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = tfColors,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { v ->
                            lonText = v
                            v.toDoubleOrNull()?.let { d -> vm.updateSettings { it.copy(longitude = d) } }
                        },
                        label = { Text("Longitude") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = tfColors,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = tzText,
                    onValueChange = { v ->
                        tzText = v
                        vm.updateSettings { it.copy(timezone = v.trim()) }
                    },
                    label = { Text("Timezone (IANA)") },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
