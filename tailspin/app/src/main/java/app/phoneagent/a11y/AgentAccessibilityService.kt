package app.phoneagent.a11y

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import app.phoneagent.agent.AgentRuntime
import app.phoneagent.agent.AllowlistPolicy
import java.util.concurrent.atomic.AtomicInteger

/**
 * The person turns this on in Settings. It is the only way Phone Agent reads the screen and
 * taps. The service does nothing until a task asks it to, and tasks refuse apps that are not allowed.
 *
 * [generation] moves when the screen changes, so a task can reuse the last tree until then.
 * A touch that is not one of our own gestures pauses the task.
 */
class AgentAccessibilityService : AccessibilityService() {
    @Volatile
    var generation: Long = 0L
        private set

    /** Package from the latest window-state event. Used to notice an opened app without a package-manager query. */
    @Volatile
    var activePackage: String? = null
        private set

    /** When the active app's window last changed. Other apps' content events do not move this. */
    @Volatile
    var lastChangeAt: Long = 0L
        private set

    private val suppressTouch = AtomicInteger(0)
    private var imePackage: String? = null
    private var imeRead = false
    private val main = Handler(Looper.getMainLooper())
    var guide: GuideOverlay? = null
        private set

    private var stopOverlay: StopOverlay? = null
    private var stopAction: (() -> Unit)? = null
    private val raiseStop = Runnable {
        val action = stopAction ?: return@Runnable
        val overlay = stopOverlay ?: StopOverlay(this).also { stopOverlay = it }
        overlay.show(action)
    }

    fun clearGuide() {
        guide?.clear()
    }

    fun showStop(onStop: () -> Unit) {
        stopAction = onStop
        main.removeCallbacks(raiseStop)
        main.post(raiseStop)
    }

    fun hideStop() {
        stopAction = null
        main.removeCallbacks(raiseStop)
        stopOverlay?.hide()
    }

    val touchSuppressed: Boolean get() = suppressTouch.get() > 0

    fun armTouchSuppression() {
        suppressTouch.incrementAndGet()
    }

    fun releaseTouchSuppression() {
        main.postDelayed({
            if (suppressTouch.decrementAndGet() < 0) suppressTouch.set(0)
        }, 400)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        guide = GuideOverlay(this)
        stopOverlay = StopOverlay(this)
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopAction = null
        main.removeCallbacks(raiseStop)
        guide?.clear()
        stopOverlay?.hide()
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopAction = null
        main.removeCallbacks(raiseStop)
        guide?.clear()
        stopOverlay?.hide()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                generation++
                val pkg = event.packageName?.toString()
                if (countsAsApp(pkg, event)) notePackage(pkg)
                if (stopAction != null) {
                    main.postDelayed(raiseStop, 100)
                    main.postDelayed(raiseStop, 600)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                generation++
                val pkg = event.packageName?.toString()
                if (pkg != null && pkg == activePackage) lastChangeAt = SystemClock.uptimeMillis()
            }
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START -> onUserTouch(event)
        }
    }

    override fun onInterrupt() = Unit

    /** Records the app window. Safe to call from the wait loop when the active root is already that app. */
    fun notePackage(pkg: String?) {
        if (pkg.isNullOrBlank() || pkg == activePackage) return
        Log.i("PhoneAgentTiming", "window $pkg")
        activePackage = pkg
        lastChangeAt = SystemClock.uptimeMillis()
    }

    /** Keyboard and status-bar windows are not the app that was opened. */
    private fun countsAsApp(pkg: String?, event: AccessibilityEvent): Boolean {
        if (pkg.isNullOrBlank() || pkg == "com.android.systemui") return false
        val cls = event.className?.toString().orEmpty()
        if (cls.contains("inputmethod", ignoreCase = true)) return false
        if (pkg == defaultImePackage()) return false
        return true
    }

    private fun defaultImePackage(): String? {
        if (!imeRead) {
            imeRead = true
            imePackage = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')
                ?.takeIf { it.isNotBlank() }
        }
        return imePackage
    }

    private fun onUserTouch(event: AccessibilityEvent) {
        if (touchSuppressed) return
        val pkg = event.packageName?.toString()
        if (pkg == AllowlistPolicy.OWN_PACKAGE) return
        val runtime = runCatching { AgentRuntime.from(this) }.getOrNull() ?: return
        runtime.pauseFromTouch()
    }

    companion object {
        @Volatile
        var instance: AgentAccessibilityService? = null
    }
}
