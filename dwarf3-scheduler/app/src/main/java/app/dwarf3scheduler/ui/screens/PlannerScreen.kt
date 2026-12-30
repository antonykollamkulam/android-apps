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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dwarf3scheduler.core.DwarfTables
import app.dwarf3scheduler.core.PlannedTask
import app.dwarf3scheduler.ui.SchedulerViewModel
import app.dwarf3scheduler.ui.UiState
import app.dwarf3scheduler.ui.theme.BorderNavy
import app.dwarf3scheduler.ui.theme.DeepSpaceBlue
import app.dwarf3scheduler.ui.theme.ElevatedNavy
import app.dwarf3scheduler.ui.theme.ErrorRed
import app.dwarf3scheduler.ui.theme.MidnightBlue
import app.dwarf3scheduler.ui.theme.NebulaPurple
import app.dwarf3scheduler.ui.theme.StarCyan
import app.dwarf3scheduler.ui.theme.StarWhite
import app.dwarf3scheduler.ui.theme.StarWhiteMuted
import app.dwarf3scheduler.ui.theme.WarningAmber
import kotlin.math.roundToInt

@Composable
fun PlannerScreen(state: UiState, vm: SchedulerViewModel) {
    var editingTask by remember { mutableStateOf<PlannedTask?>(null) }
    var showPushConfirm by remember { mutableStateOf(false) }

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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Tonight Sky Summary Bar
        state.nightWindow?.let { nw ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MidnightBlue),
                border = BorderStroke(1.dp, BorderNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${state.settings.cityName}  •  ${nw.nightDate}",
                        style = MaterialTheme.typography.titleMedium,
                        color = StarCyan
                    )
                    Text(
                        "Dark: ${nw.dusk ?: "--"} → ${nw.dawn ?: "--"}  •  Moon: ${nw.moonIllumPct.roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // EQ / Alt-Az Mode Selector + Clear DwarfLab EQ Reminder
        Card(
            colors = CardDefaults.cardColors(containerColor = MidnightBlue),
            border = BorderStroke(1.dp, BorderNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isEq = state.settings.mountMode == "eq"
                    FilterChip(
                        selected = isEq,
                        onClick = { vm.updateSettings { it.copy(mountMode = "eq") } },
                        label = { Text("EQ Mode", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StarCyan,
                            selectedLabelColor = DeepSpaceBlue,
                            labelColor = StarWhite
                        ),
                        modifier = Modifier.weight(1f).height(42.dp)
                    )
                    FilterChip(
                        selected = !isEq,
                        onClick = { vm.updateSettings { it.copy(mountMode = "alt_az") } },
                        label = { Text("Alt-Az Mode", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StarCyan,
                            selectedLabelColor = DeepSpaceBlue,
                            labelColor = StarWhite
                        ),
                        modifier = Modifier.weight(1f).height(42.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = NebulaPurple, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Do EQ polar alignment in the DwarfLab app first, then push your schedule here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StarWhite
                    )
                }
            }
        }

        // Input Box: Paste Table or Natural Language
        Card(
            colors = CardDefaults.cardColors(containerColor = MidnightBlue),
            border = BorderStroke(1.dp, BorderNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Paste Table or Type Target", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { vm.loadExampleTable() }) {
                        Text("Load NGC 2264", color = StarCyan, maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = state.inputText,
                    onValueChange = { vm.setInputText(it) },
                    placeholder = {
                        Text(
                            "19:30-02:00 | NGC 2264 | Duo-Band | 60s | 80 | 360\nor: Shoot Rosette tonight",
                            color = StarWhiteMuted
                        )
                    },
                    minLines = 3,
                    maxLines = 7,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.parseInput() },
                        colors = ButtonDefaults.buttonColors(containerColor = StarCyan, contentColor = DeepSpaceBlue),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Parse Plan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { vm.autoPlanTonight() },
                        border = BorderStroke(1.dp, NebulaPurple),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = NebulaPurple, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Plan", color = NebulaPurple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (state.parseSummary.isNotBlank()) {
                    Text(state.parseSummary, style = MaterialTheme.typography.bodyMedium, color = StarCyan)
                }
            }
        }

        // Unviable requested target warnings
        val unviable = state.requestedReports.filter { !it.viable }
        if (unviable.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ElevatedNavy),
                border = BorderStroke(1.dp, WarningAmber),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (rep in unviable) {
                        Text("${rep.dso.friendlyName} — Not Viable Tonight", fontWeight = FontWeight.Bold, color = WarningAmber)
                        for (iss in rep.issues) {
                            Text("• $iss", style = MaterialTheme.typography.bodyMedium, color = StarWhite)
                        }
                    }
                }
            }
        }

        // Parsed Tasks List
        if (state.tasks.isNotEmpty()) {
            OutlinedTextField(
                value = state.scheduleName,
                onValueChange = { vm.setScheduleName(it) },
                label = { Text("Schedule Name") },
                singleLine = true,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            for (task in state.tasks) {
                TaskCard(
                    task = task,
                    onEdit = { editingTask = task },
                    onRemove = { vm.removeTask(task.id) }
                )
            }

            Button(
                onClick = { showPushConfirm = true },
                enabled = !state.isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = StarCyan, contentColor = DeepSpaceBlue),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.settings.simulatorMode) "Push to Simulator" else "Push to Dwarf 3",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    // Edit Task Dialog
    editingTask?.let { task ->
        EditTaskDialog(
            task = task,
            onDismiss = { editingTask = null },
            onSave = { name, ra, dec, start, end, filter, shutter, gain, frames ->
                vm.updateTask(task.id, name, ra, dec, start, end, filter, shutter, gain, frames)
                editingTask = null
            }
        )
    }

    // Confirmation Dialog before Pushing
    if (showPushConfirm) {
        val totalWarns = state.tasks.sumOf { it.warnings.size }
        val targetDest = if (state.settings.simulatorMode) {
            "Simulator Mode (offline)"
        } else {
            "DWARF 3 at ${state.settings.dwarfIp}:${state.settings.wsPort}"
        }
        AlertDialog(
            onDismissRequest = { showPushConfirm = false },
            containerColor = MidnightBlue,
            title = { Text("Confirm Push to Dwarf 3", color = StarWhite) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Destination: $targetDest", color = StarCyan)
                    Text("Schedule: ${state.scheduleName}", color = StarWhite)
                    for (t in state.tasks) {
                        Text(
                            "• ${t.startTime}–${t.endTime} ${t.name} (${t.filter}, ${t.shutter}s, G${t.gain}, ${t.frames}f)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StarWhite
                        )
                    }
                    if (totalWarns > 0) {
                        Text(
                            "⚠ $totalWarns warning(s) on this plan. Check dusk/dawn and altitude before confirming.",
                            color = WarningAmber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPushConfirm = false
                        vm.pushCurrentPlan(replace = false)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StarCyan, contentColor = DeepSpaceBlue)
                ) {
                    Text("Confirm Push", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPushConfirm = false }) {
                    Text("Cancel", color = StarWhiteMuted, maxLines = 1)
                }
            }
        )
    }

    // Conflict Replace Confirmation Dialog (-16302)
    if (state.pendingReplaceSchedule != null) {
        AlertDialog(
            onDismissRequest = { vm.dismissConflictPrompt() },
            containerColor = MidnightBlue,
            title = { Text("Schedule Conflict (-16302)", color = WarningAmber) },
            text = {
                Text(
                    "Your DWARF 3 already has an overlapping schedule (${state.conflictIds.size} conflict). Replace it with this new plan?",
                    color = StarWhite
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.pushCurrentPlan(replace = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = WarningAmber, contentColor = DeepSpaceBlue)
                ) {
                    Text("Replace", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissConflictPrompt() }) {
                    Text("Keep Existing", color = StarWhiteMuted, maxLines = 1)
                }
            }
        )
    }
}

@Composable
private fun TaskCard(task: PlannedTask, onEdit: () -> Unit, onRemove: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MidnightBlue),
        border = BorderStroke(1.dp, if (task.warnings.isNotEmpty()) WarningAmber else BorderNavy),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(task.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${task.startTime} → ${task.endTime} (${task.durationMin} min)" +
                            (task.maxAltDeg?.let { "  •  Peak ${it.roundToInt()}°" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = StarCyan
                    )
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit task", tint = StarCyan)
                    }
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove task", tint = ErrorRed)
                    }
                }
            }

            if (task.raHms.isNotBlank() && task.decDms.isNotBlank()) {
                Text("RA ${task.raHms}   Dec ${task.decDms}", style = MaterialTheme.typography.bodyMedium)
            }

            Text(
                "${task.filter}  •  ${task.shutter}s (idx ${task.shutterIndex})  •  Gain ${task.gain}  •  ${task.frames} frames",
                style = MaterialTheme.typography.bodyLarge,
                color = StarWhite
            )

            for (w in task.warnings) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(w, style = MaterialTheme.typography.bodyMedium, color = WarningAmber)
                }
            }
        }
    }
}

@Composable
private fun EditTaskDialog(
    task: PlannedTask,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(task.name) }
    var ra by remember { mutableStateOf(task.raHms) }
    var dec by remember { mutableStateOf(task.decDms) }
    var start by remember { mutableStateOf(task.startTime) }
    var end by remember { mutableStateOf(task.endTime) }
    var filter by remember { mutableStateOf(task.filter) }
    var shutter by remember { mutableStateOf(task.shutter) }
    var gain by remember { mutableStateOf(task.gain) }
    var frames by remember { mutableStateOf(task.frames.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightBlue,
        title = { Text("Edit Target", color = StarWhite) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Target") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = start, onValueChange = { start = it }, label = { Text("Start HH:MM") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = end, onValueChange = { end = it }, label = { Text("End HH:MM") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ra, onValueChange = { ra = it }, label = { Text("RA") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dec, onValueChange = { dec = it }, label = { Text("Dec") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (opt in DwarfTables.ALLOWED_FILTERS_D3) {
                        FilterChip(
                            selected = filter == opt.name,
                            onClick = { filter = opt.name },
                            label = { Text(opt.shortName, maxLines = 1) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = shutter, onValueChange = { shutter = it }, label = { Text("Shutter (s)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = gain,
                        onValueChange = { gain = it },
                        label = { Text("Gain") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = frames,
                        onValueChange = { frames = it },
                        label = { Text("Frames") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, ra, dec, start, end, filter, shutter, gain, frames) },
                colors = ButtonDefaults.buttonColors(containerColor = StarCyan, contentColor = DeepSpaceBlue)
            ) {
                Text("Save", maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StarWhiteMuted, maxLines = 1)
            }
        }
    )
}
