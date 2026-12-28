package app.phoneagent.ui

import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.phoneagent.R
import app.phoneagent.agent.ActionSpeed
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.agent.Provider
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Gemini, Grok, OpenAI, or Claude. Each key stays in the Android Keystore. Nothing is logged.
 */
class ModelActivity : AppCompatActivity() {
    private val runtime by lazy { AgentRuntime.from(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(getColor(R.color.paper))
        }
        column.addView(title("Model"))
        column.addView(body("Pick one. Tailspin does not sign you up. You save your own key, and it stays on this phone."))

        val group = RadioGroup(this)
        val buttons = Provider.entries.associateWith { provider ->
            RadioButton(this).apply {
                text = "${provider.label} (${provider.wiredModel})"
                id = ViewGroup.generateViewId()
                setTextColor(getColor(R.color.ink))
            }.also { group.addView(it) }
        }
        val current = Provider.fromId(runtime.settings.providerId)
        buttons[current]?.isChecked = true
        group.setOnCheckedChangeListener { _, checkedId ->
            val picked = buttons.entries.firstOrNull { it.value.id == checkedId }?.key ?: return@setOnCheckedChangeListener
            runtime.settings.providerId = picked.id
            refreshKeyStatus(column)
        }
        column.addView(group)

        val status = TextView(this).apply {
            setTextColor(getColor(R.color.muted))
            tag = "key-status"
        }
        column.addView(status)
        refreshKeyStatus(column)

        val keyField = TextInputEditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        column.addView(TextInputLayout(this).apply {
            hint = "API key for the model you picked"
            addView(keyField)
        })
        column.addView(MaterialButton(this).apply {
            text = "Save key"
            isAllCaps = false
            setOnClickListener {
                val provider = Provider.fromId(runtime.settings.providerId)
                val problem = runtime.let {
                    app.phoneagent.data.KeyVault(this@ModelActivity).save(provider, keyField.text?.toString().orEmpty())
                }
                keyField.setText("")
                if (problem != null) status.text = problem else refreshKeyStatus(column)
            }
        })

        column.addView(title("Custom instructions"))
        column.addView(body("How you like to work. Used only when a model plans a request. It does not turn off confirmations."))
        val notes = TextInputEditText(this).apply {
            setText(runtime.settings.instructions)
            minLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        column.addView(notes)
        column.addView(MaterialButton(this).apply {
            text = "Save instructions"
            isAllCaps = false
            setOnClickListener {
                runtime.settings.instructions = notes.text?.toString().orEmpty()
                status.text = "Instructions saved on this phone."
            }
        })

        column.addView(title("Action speed"))
        val speeds = RadioGroup(this)
        val speedButtons = listOf(
            ActionSpeed.DELIBERATE to "Deliberate",
            ActionSpeed.BALANCED to "Balanced",
            ActionSpeed.FAST to "Fast",
        ).associate { (id, label) ->
            id to RadioButton(this).apply {
                text = label
                this.id = ViewGroup.generateViewId()
                setTextColor(getColor(R.color.ink))
            }.also { speeds.addView(it) }
        }
        speedButtons[runtime.settings.actionSpeed]?.isChecked = true
        speeds.setOnCheckedChangeListener { _, checkedId ->
            val picked = speedButtons.entries.firstOrNull { it.value.id == checkedId }?.key ?: return@setOnCheckedChangeListener
            runtime.settings.actionSpeed = picked
        }
        column.addView(speeds)
        column.addView(body("These model names are wired. A provider is not treated as tested until a request with your key succeeds."))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.paper))
            addView(column)
        })
    }

    private fun refreshKeyStatus(column: LinearLayout) {
        val status = column.findViewWithTag<TextView>("key-status") ?: return
        val provider = Provider.fromId(runtime.settings.providerId)
        val saved = app.phoneagent.data.KeyVault(this).has(provider)
        status.text = if (saved) "A ${provider.label} key is saved on this phone." else "No ${provider.label} key saved."
    }

    private fun title(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(getColor(R.color.ink))
        textSize = 22f
        setPadding(0, (18 * resources.displayMetrics.density).toInt(), 0, 8)
    }

    private fun body(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(getColor(R.color.ink))
        textSize = 15f
        setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
    }
}
