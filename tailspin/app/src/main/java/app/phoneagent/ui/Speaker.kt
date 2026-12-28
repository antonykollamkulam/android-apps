package app.phoneagent.ui

import android.content.Context
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Spoken replies stay on the phone. This does not write an audio file and does not upload audio.
 */
class Speaker(
    context: Context,
    private val enabled: () -> Boolean,
    private val onStarted: (Long) -> Unit = {},
) {
    private var ready = false
    private var pending: String? = null
    private lateinit var tts: TextToSpeech

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts.language = Locale.US
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onStarted(SystemClock.uptimeMillis())
                    }

                    override fun onDone(utteranceId: String?) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = Unit
                })
            }
            val next = pending
            pending = null
            if (ready && next != null) speakNow(next)
        }
    }

    fun say(text: String) {
        if (!enabled()) return
        val spoken = text.trim().replace(Regex("\\s+"), " ")
        if (spoken.isEmpty()) return
        if (!ready) {
            pending = spoken.take(280)
            return
        }
        speakNow(spoken)
    }

    private fun speakNow(text: String) {
        tts.speak(text.take(280), TextToSpeech.QUEUE_FLUSH, null, "phone-agent")
    }
}
