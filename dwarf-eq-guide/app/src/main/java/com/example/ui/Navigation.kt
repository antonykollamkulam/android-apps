package com.example.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.EQAlignmentScreen
import com.example.ui.screens.TrackingScreen

sealed class Screen(val route: String) {
    object Connect : Screen("connect")
    object EQAlignment : Screen("eq_alignment")
    object Tracking : Screen("tracking")
}

@Composable
fun DwarfAppNavigation(
    navController: NavHostController = rememberNavController()
) {
    NavHost(navController = navController, startDestination = Screen.Connect.route) {
        composable(Screen.Connect.route) {
            ConnectScreen(
                onConnectSuccess = {
                    navController.navigate(Screen.EQAlignment.route) {
                        popUpTo(Screen.Connect.route) { inclusive = true }
                    }
                }
            )
        }
        composable(Screen.EQAlignment.route) {
            EQAlignmentScreen(
                onAlignmentComplete = {
                    navController.navigate(Screen.Tracking.route) {
                        popUpTo(Screen.EQAlignment.route) { inclusive = true }
                    }
                }
            )
        }
        composable(Screen.Tracking.route) {
            TrackingScreen()
        }
    }
}
