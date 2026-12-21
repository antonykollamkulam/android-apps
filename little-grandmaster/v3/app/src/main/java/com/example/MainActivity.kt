package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import com.example.ui.AppState
import com.example.ui.ChessSparksApp
import com.example.ui.KidTheme

class MainActivity : ComponentActivity() {
    private var state: AppState? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val s = (lastNonConfigurationInstanceCompat()!!).also { state = it }
        setContent { KidTheme { Box(Modifier.fillMaxSize().safeDrawingPadding()) { ChessSparksApp(s) } } }
    }
    private fun lastNonConfigurationInstanceCompat(): AppState? = (application as? ChessApp)?.state
    /** First touch of this launch unlocks audio: no sound can play before the person interacts. */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) state?.audioUnlocked = true
        return super.dispatchTouchEvent(ev)
    }
    override fun onPause() { super.onPause(); state?.save(); state?.voice?.stop() }
    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) { state?.engines?.shutdown(); state?.voice?.release(); (application as? ChessApp)?.state = null }
    }
}
