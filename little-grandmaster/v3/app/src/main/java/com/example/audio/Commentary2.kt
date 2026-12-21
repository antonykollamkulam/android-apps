package com.example.audio

import com.example.ui.AppState

/**
 * v3.2 two-player voice. One utterance per move, so the turn call and the commentary never talk over each other:
 *  - Commentary on: the device voice says the comment, then (if the turn switch is on) whose turn it is.
 *  - Turn only: the recorded "White's turn / Black's turn" clip.
 *  - Both off, or muted: silence (the words may still show on screen).
 * Device text-to-speech only; works offline; nothing is sent anywhere.
 */
object Commentary2 {
    /** What will be spoken for a move, or null for silence. Pure, so tests can check the switches. */
    fun plan(muted: Boolean, commentOn: Boolean, turnOn: Boolean, comment: String, turnLabel: String): Pair<Boolean, String>? = when {
        muted -> null
        commentOn -> true to (if (turnOn) "$comment $turnLabel." else comment)
        turnOn -> false to turnLabel
        else -> null
    }

    fun speakMove(state: AppState, muted: Boolean, commentOn: Boolean, turnOn: Boolean, comment: String, turnLabel: String, recordedTurn: String) {
        val p = plan(muted, commentOn, turnOn, comment, turnLabel)
        if (p == null) { stop(state); return }
        if (p.first) state.sayDevice(p.second) else state.say(recordedTurn)
    }

    fun stop(state: AppState) { state.stopVoice() }
}
