package app.dwarf3scheduler

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.dwarf3scheduler.ui.SchedulerViewModel
import app.dwarf3scheduler.ui.screens.DeviceSchedulesScreen
import app.dwarf3scheduler.ui.screens.PlannerScreen
import app.dwarf3scheduler.ui.screens.SetupScreen
import app.dwarf3scheduler.ui.theme.DeepSpaceBlue
import app.dwarf3scheduler.ui.theme.Dwarf3SchedulerTheme
import app.dwarf3scheduler.ui.theme.ElevatedNavy
import app.dwarf3scheduler.ui.theme.ErrorRed
import app.dwarf3scheduler.ui.theme.MidnightBlue
import app.dwarf3scheduler.ui.theme.StarCyan
import app.dwarf3scheduler.ui.theme.StarWhite
import app.dwarf3scheduler.ui.theme.StarWhiteMuted
import app.dwarf3scheduler.ui.theme.WarningAmber

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Dwarf3SchedulerTheme {
                Dwarf3SchedulerApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dwarf3SchedulerApp(vm: SchedulerViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        containerColor = DeepSpaceBlue,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Dwarf 3 Scheduler", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (state.settings.simulatorMode) {
                            Surface(color = WarningAmber, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    "SIM",
                                    color = DeepSpaceBlue,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MidnightBlue,
                    titleContentColor = StarWhite
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MidnightBlue) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = DeepSpaceBlue,
                    selectedTextColor = StarCyan,
                    indicatorColor = StarCyan,
                    unselectedIconColor = StarWhiteMuted,
                    unselectedTextColor = StarWhiteMuted
                )
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Plan") },
                    label = { Text("Plan", maxLines = 1) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.ListAlt, contentDescription = "Dwarf") },
                    label = { Text("Dwarf", maxLines = 1) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Setup") },
                    label = { Text("Setup", maxLines = 1) },
                    colors = navColors
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            state.statusBanner?.let { msg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (state.statusIsError) ErrorRed.copy(alpha = 0.2f) else ElevatedNavy)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        msg,
                        color = if (state.statusIsError) ErrorRed else StarCyan,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.clearBanner() }) {
                        Text("OK", color = StarWhite, maxLines = 1)
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                when (selectedTab) {
                    0 -> PlannerScreen(state, vm)
                    1 -> DeviceSchedulesScreen(state, vm)
                    else -> SetupScreen(state, vm)
                }
            }
        }
    }
}
