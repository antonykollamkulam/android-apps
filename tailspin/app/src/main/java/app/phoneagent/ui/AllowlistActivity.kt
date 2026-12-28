package app.phoneagent.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.phoneagent.R
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.agent.AppEntry
import app.phoneagent.agent.Apps
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AllowlistActivity : AppCompatActivity() {
    private val job = Job()
    private val scope = CoroutineScope(job + Dispatchers.Main)
    private val runtime by lazy { AgentRuntime.from(this) }
    private var apps: List<AppEntry> = emptyList()
    private lateinit var adapter: AppAdapter
    private lateinit var summary: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_allowlist)
        summary = findViewById(R.id.summary)
        adapter = AppAdapter { entry, on ->
            runtime.settings.allow(entry.packageName, on)
            refreshSummary()
        }
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        findViewById<TextInputEditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString().orEmpty())
            }
        })
        scope.launch {
            apps = withContext(Dispatchers.Default) { Apps.launchable(packageManager) }
            applyFilter("")
            refreshSummary()
        }
    }

    override fun onDestroy() {
        job.cancel()
        super.onDestroy()
    }

    private fun applyFilter(query: String) {
        val allowed = runtime.settings.allowed
        val shown = apps.filter {
            query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true)
        }
        adapter.submit(shown, allowed)
    }

    private fun refreshSummary() {
        val count = runtime.settings.allowed.size
        summary.text = if (count == 1) "1 app allowed" else "$count apps allowed"
    }

    private class AppAdapter(
        private val onToggle: (AppEntry, Boolean) -> Unit,
    ) : RecyclerView.Adapter<AppAdapter.Holder>() {
        private var rows: List<AppEntry> = emptyList()
        private var allowed: MutableSet<String> = HashSet()

        fun submit(rows: List<AppEntry>, allowed: Set<String>) {
            this.rows = rows
            this.allowed = allowed.toMutableSet()
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = rows[position]
            holder.label.text = entry.label
            holder.pkg.text = entry.packageName
            holder.toggle.setOnCheckedChangeListener(null)
            holder.toggle.isChecked = entry.packageName in allowed
            holder.toggle.contentDescription = "Allow ${entry.label}"
            holder.toggle.setOnCheckedChangeListener { _: CompoundButton, on: Boolean ->
                if (on) allowed.add(entry.packageName) else allowed.remove(entry.packageName)
                onToggle(entry, on)
            }
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val label: TextView = view.findViewById(R.id.label)
            val pkg: TextView = view.findViewById(R.id.package_name)
            val toggle: MaterialSwitch = view.findViewById(R.id.toggle)
        }
    }
}
