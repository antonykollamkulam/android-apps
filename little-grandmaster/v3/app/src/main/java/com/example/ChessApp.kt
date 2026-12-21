package com.example

import android.app.Application
import com.example.ui.AppState

/** Holds the single AppState so rotation / resizing keeps games and engines alive. */
class ChessApp : Application() {
    var state: AppState? = null
        get() { if (field == null) field = AppState.create(this); return field }
}
