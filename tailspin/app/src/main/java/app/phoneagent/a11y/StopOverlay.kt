package app.phoneagent.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/**
 * A Stop button drawn over other apps while a task is running.
 * It is part of the accessibility overlay, so it does not need permission to draw on top.
 */
class StopOverlay(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val window = service.getSystemService(WindowManager::class.java)
    private var button: View? = null

    fun show(onStop: () -> Unit) {
        main.post {
            if (button != null) return@post
            val view = TextView(service).apply {
                text = "Stop"
                contentDescription = "Stop Tailspin"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                val pad = dp(16)
                setPadding(pad, dp(10), pad, dp(10))
                minWidth = dp(96)
                minHeight = dp(56)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#9E2B25"))
                    cornerRadius = dp(18).toFloat()
                }
                setOnTouchListener { _, event ->
                    if (event.action == MotionEvent.ACTION_UP) onStop()
                    true
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )
            params.gravity = Gravity.TOP or Gravity.END
            params.x = dp(12)
            params.y = dp(12)
            try {
                window.addView(view, params)
                button = view
            } catch (error: Exception) {
                Log.i("PhoneAgentStop", "overlay not added: ${error.javaClass.simpleName}")
            }
        }
    }

    fun hide() {
        main.post {
            val view = button ?: return@post
            button = null
            try {
                window.removeView(view)
            } catch (_: Exception) {
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * service.resources.displayMetrics.density).toInt()
}
