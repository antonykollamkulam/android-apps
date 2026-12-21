package com.example.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import com.example.chess.Move
import com.example.chess.Position

/**
 * Optional two-player broadcast lines. Default off. Captions always.
 * Audio is a bundled eSpeak clip, not one of the 1,674 lesson voices, and not a person's voice.
 */
object Commentary {
    data class Line(val id: String, val caption: String)

    private val jokes = listOf(
        Line("joke1", "That pawn wants a promotion party."),
        Line("joke2", "The knights are hopping like they heard music."),
        Line("joke3", "Careful. That king looks like he wants a nap."),
    )

    fun onMove(posBefore: Position, move: Move, ply: Int): Line {
        val captured = posBefore.isCapture(move)
        val after = posBefore.play(move)
        val castle = posBefore.isCastle(move)
        return when {
            after.isCheckmate() -> Line("check", "Checkmate. The king is in check and has no legal move.")
            after.inCheck() -> Line("check", "Check. The king is in check.")
            castle -> Line("castle", "The king and the rook both moved. That is castling.")
            move.promo != 0 -> Line("good", "A pawn reached the last rank.")
            captured -> Line("capture", "A piece was captured.")
            ply > 0 && ply % 6 == 0 -> jokes[(ply / 6) % jokes.size]
            ply % 4 == 0 -> Line("quiet", "A quiet move. Both sides still have a game.")
            else -> Line("nice", "The move is on the board.")
        }
    }

    private var current: MediaPlayer? = null

    fun play(state: AppState, line: Line, muted: Boolean) {
        stop()
        if (muted || !state.progress.commentaryOn) {
            Log.i("LGAudio", "commentary SKIP ${line.id} muted=$muted on=${state.progress.commentaryOn}")
            return
        }
        try {
            val afd = state.context.assets.openFd("commentary/${line.id}.wav")
            val mp = MediaPlayer()
            current = mp
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setOnCompletionListener {
                if (current === it) current = null
                it.release()
            }
            mp.prepare(); mp.start()
            Log.i("LGAudio", "commentary START ${line.id} playing=${mp.isPlaying}")
        } catch (e: Exception) {
            Log.i("LGAudio", "commentary FAIL ${line.id} ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    fun stop() {
        val mp = current
        current = null
        runCatching { mp?.stop() }
        runCatching { mp?.release() }
    }
}
