package app.dwarf3scheduler.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dwarf3scheduler.core.ProtoWire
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
import app.dwarf3scheduler.ui.theme.WarningAmber

@Composable
fun DeviceSchedulesScreen(state: UiState, vm: SchedulerViewModel) {
    var confirmStopAll by remember { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Schedules on Dwarf 3", style = MaterialTheme.typography.headlineSmall)

        // Prominent Read + Cancel/Stop Controls
        Button(
            onClick = { vm.refreshDeviceSchedules() },
            enabled = !state.isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = StarCyan, contentColor = DeepSpaceBlue),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Read Schedules from Dwarf", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Button(
            onClick = { confirmStopAll = true },
            enabled = !state.isBusy && state.deviceSchedules.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = StarWhite),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.StopCircle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Cancel / Stop Active Schedule", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        if (state.deviceSchedules.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MidnightBlue),
                border = BorderStroke(1.dp, BorderNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("No schedules loaded", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tap 'Read Schedules from Dwarf' to fetch plans stored on your telescope (or Simulator).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            for (sc in state.deviceSchedules) {
                DeviceScheduleCard(
                    schedule = sc,
                    vm = vm,
                    onCancel = { vm.cancelDeviceSchedule(sc.scheduleId) },
                    onDelete = { confirmDeleteId = sc.scheduleId }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (confirmStopAll) {
        AlertDialog(
            onDismissRequest = { confirmStopAll = false },
            containerColor = MidnightBlue,
            title = { Text("Cancel / Stop Schedules?", color = ErrorRed) },
            text = {
                Text(
                    "Send CMD_CANCEL_SHOOTING_SCHEDULE (16101) for all ${state.deviceSchedules.size} loaded schedule(s)?",
                    color = StarWhite
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmStopAll = false
                        vm.cancelAllActiveSchedules()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = StarWhite)
                ) {
                    Text("Stop Now", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStopAll = false }) {
                    Text("Back", color = StarWhiteMuted, maxLines = 1)
                }
            }
        )
    }

    confirmDeleteId?.let { idToDelete ->
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            containerColor = MidnightBlue,
            title = { Text("Delete Schedule?", color = WarningAmber) },
            text = { Text("Remove this schedule from your DWARF 3?", color = StarWhite) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteId = null
                        vm.deleteDeviceSchedule(idToDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = StarWhite)
                ) {
                    Text("Delete", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) {
                    Text("Cancel", color = StarWhiteMuted, maxLines = 1)
                }
            }
        )
    }
}

@Composable
private fun DeviceScheduleCard(
    schedule: ProtoWire.WireSchedule,
    vm: SchedulerViewModel,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MidnightBlue),
        border = BorderStroke(1.dp, BorderNavy),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    schedule.scheduleName.ifBlank { "Unnamed Schedule" },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    schedule.stateLabel,
                    color = StarCyan,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Text(
                "${vm.formatEpochLocal(schedule.startTime)} → ${vm.formatEpochLocal(schedule.endTime)}",
                style = MaterialTheme.typography.bodyMedium,
                color = StarWhite
            )

            for (tk in schedule.shootingTasks) {
                val p = tk.parsedParams()
                val tName = p.optString("name", "Target")
                val filter = p.optString("filterModeName", "")
                val shutter = p.optString("shutterName", "")
                val gain = p.optString("gainName", "")
                val count = p.optInt("count", 0)
                Card(
                    colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tName, fontWeight = FontWeight.SemiBold, color = StarWhite)
                        Text("$filter  •  ${shutter}s  •  Gain $gain  •  $count frames", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onCancel,
                    border = BorderStroke(1.dp, WarningAmber),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.Cancel, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel", color = WarningAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onDelete,
                    border = BorderStroke(1.dp, ErrorRed),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete", color = ErrorRed, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
