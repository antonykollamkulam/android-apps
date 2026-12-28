package app.phoneagent.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.phoneagent.R
import app.phoneagent.a11y.AgentAccessibilityService
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.agent.CommandParser
import app.phoneagent.agent.EarlySpeech
import app.phoneagent.agent.SpeechAddress
import app.phoneagent.remote.RemoteForegroundService
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {
    private val runtime by lazy { AgentRuntime.from(this) }
    private lateinit var statusView: TextView
    private lateinit var resultView: TextView
    private lateinit var requestView: TextInputEditText
    private var recognizer: SpeechRecognizer? = null
    private var earlyStarted: String? = null
    private var speechEndedAt = 0L
    private var triedOnline = false

    private val onResult: (String) -> Unit = { text ->
        runOnUiThread { resultView.text = text }
    }
    private val onRunning: (Boolean) -> Unit = {
        runOnUiThread { refreshStatus() }
    }

    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listenWithPartials(offline = true) else listenWithIntent()
    }
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (said.isNullOrBlank()) {
            resultView.text = "No speech was heard. Type the request instead."
        } else {
            val at = SystemClock.uptimeMillis()
            val text = acceptSpeech(said, at)
            if (text != null) runtime.submit(text, "Voice", at)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        statusView = findViewById(R.id.status)
        resultView = findViewById(R.id.result)
        requestView = findViewById(R.id.request)
        val version = findViewById<TextView>(R.id.version)
        val info = packageManager.getPackageInfo(packageName, 0)
        version.text = "Version ${info.versionName}"

        findViewById<MaterialButton>(R.id.run).setOnClickListener {
            val text = SpeechAddress.typed(requestView.text?.toString().orEmpty())
            if (text.isBlank()) resultView.text = CommandParser.HELP
            else runtime.submit(text, "On the phone", SystemClock.uptimeMillis())
        }
        findViewById<MaterialButton>(R.id.speak).setOnClickListener { speak() }
        findViewById<MaterialButton>(R.id.stop).setOnClickListener { runtime.requestStop() }
        findViewById<MaterialButton>(R.id.allowlist).setOnClickListener {
            startActivity(Intent(this, AllowlistActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.features).setOnClickListener {
            startActivity(Intent(this, PhoneFeaturesActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.model).setOnClickListener {
            startActivity(Intent(this, ModelActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.clear_marks).setOnClickListener { runtime.clearMarks() }
        findViewById<MaterialButton>(R.id.remote).setOnClickListener {
            startActivity(Intent(this, RemoteActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.setup).setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
        }

        val dry = findViewById<MaterialSwitch>(R.id.dry_run)
        dry.isChecked = runtime.settings.dryRun
        dry.setOnCheckedChangeListener { _, on -> runtime.settings.dryRun = on }
        val spoken = findViewById<MaterialSwitch>(R.id.speak_replies)
        spoken.isChecked = runtime.settings.speakReplies
        spoken.setOnCheckedChangeListener { _, on -> runtime.settings.speakReplies = on }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (intent?.action == ACTION_ASK) speak()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_ASK) speak()
    }

    override fun onStart() {
        super.onStart()
        resultView.text = runtime.lastText
        runtime.listenResult(onResult)
        runtime.listenRunning(onRunning)
        refreshStatus()
    }

    override fun onStop() {
        runtime.unlistenResult(onResult)
        runtime.unlistenRunning(onRunning)
        super.onStop()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    private fun speak() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            resultView.text = "Speech recognition is not available on this phone. Type the request instead."
            return
        }
        triedOnline = false
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
        if (mic == PackageManager.PERMISSION_GRANTED) listenWithPartials(offline = true) else microphone.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** Partial results can start a safe command before the person stops talking. */
    private fun listenWithPartials(offline: Boolean) {
        recognizer?.destroy()
        val next = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = next
        earlyStarted = null
        speechEndedAt = 0L
        next.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                speechEndedAt = SystemClock.uptimeMillis()
            }

            override fun onError(error: Int) {
                if (!triedOnline) {
                    triedOnline = true
                    listenWithPartials(offline = false)
                    return
                }
                if (earlyStarted == null) {
                    resultView.text = "No speech was heard. Type the request instead."
                }
                earlyStarted = null
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val heard = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                val safe = acceptSpeech(heard, SystemClock.uptimeMillis(), earlyOnly = true) ?: return
                if (earlyStarted != safe) {
                    earlyStarted = safe
                    runtime.submit(safe, "Voice", SystemClock.uptimeMillis())
                }
            }

            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                val end = speechEndedAt.takeIf { it > 0L } ?: SystemClock.uptimeMillis()
                if (heard.isNullOrBlank()) {
                    if (earlyStarted == null) resultView.text = "No speech was heard. Type the request instead."
                } else {
                    val text = acceptSpeech(heard, end, earlyOnly = false)
                    if (text != null && text != earlyStarted) runtime.submit(text, "Voice", end)
                }
                earlyStarted = null
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
        }
        try {
            next.startListening(intent)
            resultView.text = "Listening."
        } catch (_: Exception) {
            listenWithIntent()
        }
    }

    /**
     * Returns the text to run, or null when it was ignored or already handed to Stop.
     * A partial only returns a command that is safe to start before the person finishes.
     */
    private fun acceptSpeech(heard: String, at: Long, earlyOnly: Boolean = false): String? {
        if (SpeechAddress.isStop(heard)) {
            runtime.requestStop()
            return null
        }
        val text = SpeechAddress.spoken(heard)
            ?: when {
                runtime.awaitingAnswer() -> SpeechAddress.answerReply(heard)
                runtime.awaitingPlace() -> SpeechAddress.placeName(heard)
                else -> null
            }
        if (text == null) {
            if (!earlyOnly) {
                requestView.setText(heard)
                if (earlyStarted == null) resultView.text = "Ignored that. It was not a request for Tailspin."
            }
            return null
        }
        requestView.setText(text)
        if (!earlyOnly) return text
        return EarlySpeech.firstSafe(text)
    }

    private fun listenWithIntent() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Tell Tailspin what to do")
        }
        try {
            speech.launch(intent)
        } catch (_: ActivityNotFoundException) {
            resultView.text = "Speech recognition is not available on this phone. Type the request instead."
        }
    }

    private fun refreshStatus() {
        val accessibility = if (AgentAccessibilityService.instance != null) "on" else "off"
        val remote = if (RemoteForegroundService.isRunning) "listening" else "off"
        val busy = if (runtime.running) " · running" else ""
        statusView.text = "Accessibility $accessibility · Remote $remote$busy"
    }

    companion object {
        const val ACTION_ASK = "app.phoneagent.ASK"
    }
}
