package app.phoneagent.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import app.phoneagent.R
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.agent.PhoneFeatures
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

class PhoneFeaturesActivity : AppCompatActivity() {
    private val runtime by lazy { AgentRuntime.from(this) }
    private val camera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(getColor(R.color.paper))
        }
        column.addView(TextView(this).apply {
            text = "Phone features"
            setTextColor(getColor(R.color.ink))
            textSize = 28f
        })
        column.addView(TextView(this).apply {
            text = "Turn on only the phone features Tailspin may use. It refuses the rest. Some features open a system screen because Android does not let an app change them directly."
            setTextColor(getColor(R.color.ink))
            textSize = 15f
            setPadding(0, pad / 2, 0, pad / 2)
        })
        for (feature in PhoneFeatures.ALL) {
            column.addView(MaterialSwitch(this).apply {
                text = feature.label
                isChecked = feature.id in runtime.settings.phoneFeatures
                setTextColor(getColor(R.color.ink))
                setOnCheckedChangeListener { _, on -> runtime.settings.allowFeature(feature.id, on) }
            })
            column.addView(TextView(this).apply {
                text = feature.detail
                setTextColor(getColor(R.color.muted))
                textSize = 13f
                setPadding(0, 0, 0, pad / 3)
            })
        }
        column.addView(MaterialButton(this).apply {
            text = "Allow camera"
            isAllCaps = false
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@PhoneFeaturesActivity, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED
                ) {
                    return@setOnClickListener
                }
                camera.launch(Manifest.permission.CAMERA)
            }
        })
        setContentView(ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.paper))
            addView(column)
        })
    }
}
