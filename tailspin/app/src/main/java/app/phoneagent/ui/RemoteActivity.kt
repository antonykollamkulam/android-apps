package app.phoneagent.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.phoneagent.R
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.remote.RemoteForegroundService
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText

class RemoteActivity : AppCompatActivity() {
    private val runtime by lazy { AgentRuntime.from(this) }
    private var writingSwitch = false
    private lateinit var listenSwitch: MaterialSwitch
    private lateinit var serverView: TextInputEditText
    private lateinit var tokenView: TextInputEditText
    private lateinit var inboxView: TextView
    private lateinit var outboxView: TextView
    private lateinit var taskKeyView: TextView
    private lateinit var examplesView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_remote)
        serverView = findViewById(R.id.server)
        tokenView = findViewById(R.id.token)
        inboxView = findViewById(R.id.inbox)
        outboxView = findViewById(R.id.outbox)
        taskKeyView = findViewById(R.id.task_key)
        examplesView = findViewById(R.id.examples)
        listenSwitch = findViewById(R.id.listen)
        showTopics()
        serverView.setText(runtime.settings.baseUrl)
        tokenView.setText(runtime.settings.token)
        writingSwitch = true
        listenSwitch.isChecked = RemoteForegroundService.isRunning
        writingSwitch = false
        listenSwitch.setOnCheckedChangeListener { _, checked ->
            if (writingSwitch) return@setOnCheckedChangeListener
            if (checked) startListening() else stopListening()
        }
        findViewById<MaterialButton>(R.id.save).setOnClickListener {
            saveFields()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            showTopics()
        }
        findViewById<MaterialButton>(R.id.copy_inbox).setOnClickListener { copy(runtime.settings.inbox, sensitive = true) }
        findViewById<MaterialButton>(R.id.copy_outbox).setOnClickListener { copy(runtime.settings.outbox, sensitive = true) }
        findViewById<MaterialButton>(R.id.copy_key).setOnClickListener { copy(runtime.settings.taskKey, sensitive = true) }
        findViewById<MaterialButton>(R.id.regenerate).setOnClickListener { confirmRegenerate() }
        findViewById<MaterialButton>(R.id.battery).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName"),
            )
            try {
                startActivity(intent)
            } catch (_: Exception) {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    .onFailure { toast("Battery optimization settings are not available on this device.") }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        writingSwitch = true
        listenSwitch.isChecked = RemoteForegroundService.isRunning
        writingSwitch = false
    }

    private fun startListening() {
        saveFields()
        val settings = runtime.settings
        if (!settings.baseUrl.startsWith("http://") && !settings.baseUrl.startsWith("https://")) {
            toast("The server must start with http:// or https://")
            setListen(false)
            return
        }
        if (settings.inbox == settings.outbox) {
            toast("The inbox and outbox topics have to be different.")
            setListen(false)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            toast("Allow notifications so Stop stays available.")
        }
        runtime.releaseKill()
        ContextCompat.startForegroundService(this, Intent(this, RemoteForegroundService::class.java))
    }

    private fun stopListening() {
        stopService(Intent(this, RemoteForegroundService::class.java))
        if (runtime.running) runtime.requestStop()
    }

    private fun saveFields() {
        runtime.settings.baseUrl = serverView.text?.toString().orEmpty().ifBlank { runtime.settings.baseUrl }
        runtime.settings.token = tokenView.text?.toString().orEmpty()
        serverView.setText(runtime.settings.baseUrl)
    }

    private fun showTopics() {
        val settings = runtime.settings
        inboxView.text = settings.inbox
        outboxView.text = settings.outbox
        taskKeyView.text = settings.taskKey
        val base = settings.baseUrl
        examplesView.text = """
            Send a task from the assistant. The key has to match:

            curl -H "Title: task" -d '{"id":"1","key":"${settings.taskKey}","command":"open Calculator then read the screen"}' $base/${settings.inbox}

            Or send steps:

            curl -H "Title: task" -d '{"id":"2","key":"${settings.taskKey}","steps":[{"op":"open","app":"Calculator"},{"op":"describe"}]}' $base/${settings.inbox}

            Read the result:

            curl -s "$base/${settings.outbox}/json?poll=1&since=30s"
        """.trimIndent()
    }

    private fun confirmRegenerate() {
        AlertDialog.Builder(this)
            .setTitle("New topics and key")
            .setMessage("The assistant will need the new topics and the new task key. The old ones stop working.")
            .setPositiveButton("Generate") { _, _ ->
                if (RemoteForegroundService.isRunning) stopListening()
                runtime.settings.regenerateTopics()
                showTopics()
                setListen(false)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setListen(on: Boolean) {
        writingSwitch = true
        listenSwitch.isChecked = on
        writingSwitch = false
    }

    private fun copy(text: String, sensitive: Boolean = false) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText("topic", text)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        toast("Copied")
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }
}
