package app.phoneagent.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.drawable.GradientDrawable

/**
 * Marks drawn over the screen. They do not change the app underneath.
 * Nothing is saved. Touches outside the small Clear control pass through.
 */
class GuideOverlay(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val window = service.getSystemService(WindowManager::class.java)
    private val marks = ArrayList<Mark>()
    private var canvasView: MarkCanvas? = null
    private var banner: View? = null
    private var color = Color.parseColor("#0F6E56")
    private var scale = 1f

    fun point(x: Int, y: Int, label: String, circle: Boolean) {
        main.post {
            marks.add(Mark(x, y, label, circle, color, scale))
            ensureCanvas()
            canvasView?.invalidate()
            if (label.isNotEmpty()) showBanner(label)
        }
    }

    fun note(text: String) {
        main.post {
            val width = service.resources.displayMetrics.widthPixels
            marks.add(Mark(width / 2, dp(140), text, circle = false, color, scale))
            ensureCanvas()
            canvasView?.invalidate()
            showBanner(text)
        }
    }

    fun enlarge() {
        main.post {
            scale = (scale * 1.4f).coerceAtMost(3f)
            for (i in marks.indices) marks[i] = marks[i].copy(scale = scale)
            canvasView?.invalidate()
        }
    }

    /** False when the colour name is not one Tailspin draws with. */
    fun recolor(name: String): Boolean {
        val next = colorOf(name) ?: return false
        main.post {
            color = next
            for (i in marks.indices) marks[i] = marks[i].copy(color = next)
            canvasView?.invalidate()
        }
        return true
    }

    fun eraseLast(): Boolean {
        if (Looper.myLooper() != main.looper) {
            var removed = false
            val latch = java.util.concurrent.CountDownLatch(1)
            main.post {
                try {
                    removed = eraseLast()
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(2, java.util.concurrent.TimeUnit.SECONDS) }
            return removed
        }
        if (marks.isEmpty()) return false
        marks.removeAt(marks.lastIndex)
        canvasView?.invalidate()
        if (marks.isEmpty()) {
            remove(canvasView)
            remove(banner)
            canvasView = null
            banner = null
        }
        return true
    }

    fun hasMarks(): Boolean = marks.isNotEmpty()

    fun clear() {
        main.post {
            marks.clear()
            scale = 1f
            remove(canvasView)
            remove(banner)
            canvasView = null
            banner = null
        }
    }

    private fun ensureCanvas() {
        if (canvasView != null) return
        val view = MarkCanvas(service)
        val params = overlay(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
        )
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        try {
            window.addView(view, params)
            canvasView = view
        } catch (_: Exception) {
        }
    }

    private fun showBanner(text: String) {
        remove(banner)
        banner = null
        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1915"))
                cornerRadius = dp(16).toFloat()
            }
        }
        column.addView(TextView(service).apply {
            this.text = text
            setTextColor(Color.parseColor("#FFF8F2"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * scale.coerceAtMost(2f))
        })
        column.addView(TextView(service).apply {
            this.text = "Clear"
            setTextColor(Color.parseColor("#F3EDE3"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dp(10), 0, 0)
            setOnClickListener { clear() }
        })
        val params = overlay(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = dp(48)
        try {
            window.addView(column, params)
            banner = column
        } catch (_: Exception) {
        }
    }

    private fun overlay(width: Int, height: Int) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    )

    private fun remove(view: View?) {
        if (view == null) return
        try {
            window.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun dp(value: Int): Int =
        (value * service.resources.displayMetrics.density).toInt()

    private data class Mark(
        val x: Int,
        val y: Int,
        val label: String,
        val circle: Boolean,
        val color: Int,
        val scale: Float,
    )

    private inner class MarkCanvas(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            setWillNotDraw(false)
        }

        override fun onDraw(canvas: Canvas) {
            for (mark in marks) {
                val radius = (if (mark.circle) 70f else 16f) * resources.displayMetrics.density * mark.scale
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 8f * resources.displayMetrics.density
                paint.color = mark.color
                canvas.drawCircle(mark.x.toFloat(), mark.y.toFloat(), radius, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(mark.x.toFloat(), mark.y.toFloat(), 8f * resources.displayMetrics.density, paint)
                if (mark.label.isNotEmpty()) {
                    textPaint.color = mark.color
                    textPaint.textSize = 18f * resources.displayMetrics.density * mark.scale
                    canvas.drawText(mark.label, mark.x + radius + dp(8), mark.y.toFloat(), textPaint)
                }
            }
        }
    }

    companion object {
        fun colorOf(name: String): Int? = when (name.lowercase()) {
            "red" -> Color.parseColor("#9E2B25")
            "green" -> Color.parseColor("#0F6E56")
            "blue" -> Color.parseColor("#1D4E89")
            "yellow" -> Color.parseColor("#C4A035")
            "black", "ink" -> Color.parseColor("#1C1915")
            "white" -> Color.parseColor("#FFF8F2")
            else -> null
        }
    }
}
