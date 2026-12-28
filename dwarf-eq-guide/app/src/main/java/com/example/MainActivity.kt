package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.ui.DwarfAppNavigation
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var nightVision by rememberSaveable { mutableStateOf(false) }
            MyApplicationTheme(nightVision = nightVision) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DwarfAppNavigation(
                        nightVision = nightVision,
                        onToggleNightVision = { nightVision = !nightVision }
                    )
                }
            }
        }
    }
}
