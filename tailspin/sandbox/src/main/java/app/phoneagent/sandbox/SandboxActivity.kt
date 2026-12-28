package app.phoneagent.sandbox

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** A small target used to show the confirmation pause. Not part of Phone Agent itself. */
class SandboxActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sandbox)
        val log = findViewById<TextView>(R.id.log)
        fun wire(id: Int, name: String) {
            findViewById<Button>(id).setOnClickListener { log.text = "Tapped $name" }
        }
        wire(R.id.send, "Send")
        wire(R.id.post, "Post")
        wire(R.id.delete, "Delete")
        wire(R.id.pay, "Pay")
    }
}
