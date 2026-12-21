package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import java.security.MessageDigest
import java.util.Locale

/** Voice clip keys: sha1 of the normalised sentence, first 16 hex chars. Must match tools/make_voice.py. */
object VoiceKey {
    fun normalise(text: String) = text.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
    fun of(text: String): String = MessageDigest.getInstance("SHA-1").digest(normalise(text).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }.take(16)
}

/**
 * Speaks a line: the bundled natural voice clip (Piper, pre-rendered) when one exists, otherwise Android TTS.
 * Speech requested before TTS finishes initialising is queued and spoken once it is ready.
 */
class Voice(private val context: Context, enabled: Boolean) : TextToSpeech.OnInitListener {
    private val clips: Set<String> = runCatching { context.assets.list("voice")?.filter { it.endsWith(".webm") }?.map { it.removeSuffix(".webm") }?.toSet() }.getOrNull() ?: emptySet()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pending: String? = null
    private var player: MediaPlayer? = null
    var enabled: Boolean = enabled
        set(v) { field = v; if (!v) stop() }
    var lastSpoken: String? = null; private set

    val clipCount get() = clips.size
    fun hasClip(text: String) = VoiceKey.of(text) in clips

    /** Called (once per failure) when the device voice could not start, so the app can tell the child on screen (G-21). */
    var onProblem: (() -> Unit)? = null
    private var ttsFailedAt = 0L
    /** A clock seam for tests. */
    internal var now: () -> Long = { System.currentTimeMillis() }

    private fun ensureTts() {
        if (tts == null) {
            // A failed start is retried after 30 s instead of being remembered for good (G-21).
            if (ttsFailedAt != 0L && now() - ttsFailedAt < RETRY_MS) return
            tts = runCatching { TextToSpeech(context.applicationContext, this) }.getOrNull()
            if (tts == null) failTts()
        }
    }

    private fun failTts() {
        ttsFailedAt = now(); ttsReady = false
        runCatching { tts?.shutdown() }; tts = null
        pending = null
        runCatching { onProblem?.invoke() }
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status == TextToSpeech.SUCCESS) {
            ttsFailedAt = 0L
            runCatching { t.language = Locale.US; t.setSpeechRate(0.92f); t.setPitch(1.08f) }
            ttsReady = true
            pending?.let { pending = null; speakTts(it) }
        } else failTts()
    }

    /** [force] speaks even when Voice is switched off: used for a read-aloud button the child pressed on purpose (A-11). */
    fun say(text: String, force: Boolean = false) {
        lastSpoken = text
        if ((!enabled && !force) || text.isBlank()) return
        stop()
        val key = VoiceKey.of(text)
        if (key in clips) {
            var mp: MediaPlayer? = null
            try {
                mp = MediaPlayer()
                context.assets.openFd("voice/$key.webm").use { fd ->
                    mp.apply {
                        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                        setOnCompletionListener { it.release(); if (player === it) player = null }
                        setOnPreparedListener { if (player === it) it.start() }
                        // A clip that fails to play frees its player and the line is spoken by the device voice instead (A-12).
                        setOnErrorListener { m, _, _ -> runCatching { m.release() }; if (player === m) { player = null; speakTts(text) }; true }
                        player = this
                        prepareAsync()
                    }
                }
                return
            } catch (_: Exception) { runCatching { mp?.release() }; player = null }
        }
        speakTts(text)
    }

    /** Speaks with the device's text-to-speech only, never a recorded clip (new commentary lines). */
    fun sayDevice(text: String) {
        lastSpoken = text
        if (!enabled || text.isBlank()) return
        stop()
        speakTts(text)
    }

    private fun speakTts(text: String) {
        ensureTts()
        if (!ttsReady) { pending = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "line")
    }

    fun repeat() { lastSpoken?.let { say(it) } }

    fun stop() {
        pending = null
        player?.let { runCatching { it.stop() }; it.release() }; player = null
        if (ttsReady) tts?.stop()
    }

    fun release() { stop(); tts?.shutdown(); tts = null; ttsReady = false }

    companion object { const val RETRY_MS = 30_000L }
}

/** Short friendly sound effects (no negative sounds). */
class Sfx(context: Context, var enabled: Boolean) {
    enum class Kind(val file: String) { MOVE("move"), CAPTURE("capture"), STAR("star"), SUCCESS("success"), TAP("tap"), OOPS("boop") }
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = HashMap<Kind, Int>()
    init {
        for (k in Kind.values()) runCatching { context.assets.openFd("sfx/${k.file}.ogg").use { ids[k] = pool.load(it, 1) } }
    }
    fun play(k: Kind) { if (enabled) ids[k]?.let { pool.play(it, 0.8f, 0.8f, 1, 0, 1f) } }
    fun release() = pool.release()
}
