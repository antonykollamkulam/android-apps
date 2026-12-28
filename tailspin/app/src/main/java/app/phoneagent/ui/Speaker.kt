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
    private val lock = Any()
    @Volatile
    private var ready = false
    @Volatile
    private var pending: String? = null
    @Volatile
    private var tts: TextToSpeech? = null

    init {
        val engine = TextToSpeech(context.applicationContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            val next = synchronized(lock) {
                ready = ok
                val queued = pending
                pending = null
                queued
            }
            val instance = tts
            if (ok && instance != null) {
                instance.language = Locale.US
                instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onStarted(SystemClock.uptimeMillis())
                    }

                    override fun onDone(utteranceId: String?) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = Unit
                })
                if (next != null) speakNow(instance, next)
            }
        }
        tts = engine
        val deferred = synchronized(lock) {
            if (ready) {
                val queued = pending
                pending = null
                queued
            } else {
                null
            }
        }
        if (deferred != null) speakNow(engine, deferred)
    }

    fun say(text: String) {
        if (!enabled()) return
        val spoken = text.trim().replace(Regex("\\s+"), " ")
        if (spoken.isEmpty()) return
        val instance = tts
        val isReady = synchronized(lock) {
            if (!ready || instance == null) {
                pending = spoken.take(280)
                false
            } else {
                true
            }
        }
        if (isReady && instance != null) speakNow(instance, spoken)
    }

    private fun speakNow(instance: TextToSpeech, text: String) {
        instance.speak(text.take(280), TextToSpeech.QUEUE_FLUSH, null, "phone-agent")
    }
}
