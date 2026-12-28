package app.phoneagent.ui

import android.os.Bundle
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import app.phoneagent.R
import app.phoneagent.agent.AgentRuntime
import com.google.android.material.button.MaterialButton

class ConfirmActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_FINISH, false)) {
            finish()
            return
        }
        setContentView(R.layout.activity_confirm)
        findViewById<TextView>(R.id.headline).text = intent.getStringExtra(EXTRA_HEADLINE) ?: "Confirm this action"
        findViewById<TextView>(R.id.body).text = intent.getStringExtra(EXTRA_BODY).orEmpty()
        findViewById<MaterialButton>(R.id.allow).setOnClickListener {
            ConfirmPrompt.answer(true)
            finish()
        }
        findViewById<MaterialButton>(R.id.cancel).setOnClickListener {
            ConfirmPrompt.answer(false)
            finish()
        }
        findViewById<MaterialButton>(R.id.stop).setOnClickListener {
            AgentRuntime.from(this).requestStop()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                ConfirmPrompt.answer(false)
                finish()
            }
        })
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_FINISH, false)) {
            ConfirmPrompt.answer(false)
            finish()
        }
    }

    companion object {
        const val EXTRA_HEADLINE = "headline"
        const val EXTRA_BODY = "body"
        const val EXTRA_FINISH = "finish"
    }
}
