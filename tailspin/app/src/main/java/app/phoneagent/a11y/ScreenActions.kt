package app.phoneagent.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.provider.Settings
import android.util.Log
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import app.phoneagent.agent.AllowlistPolicy
import app.phoneagent.agent.Apps
import app.phoneagent.agent.ChangedRegion
import app.phoneagent.agent.DigestNode
import app.phoneagent.agent.SavedLogin
import app.phoneagent.agent.ScreenSettle
import app.phoneagent.agent.ScreenDigest
import app.phoneagent.agent.ScreenMemory
import app.phoneagent.agent.SensitiveAction
import app.phoneagent.agent.ShrinkChoice
import app.phoneagent.agent.TapMatch
import app.phoneagent.perception.Bounds
import app.phoneagent.perception.AccessibilityTreeReader
import app.phoneagent.perception.TreeCompressor
import app.phoneagent.perception.UiNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Taps, typing, and screenshots on top of the OpenPhoneUse tree.
 *
 * The click walks up to a clickable parent, the fallback is a short gesture, and set-text focuses
 * the field first. Those steps follow AccessibilityDeviceController in OpenPhoneUse (MIT,
 * Copyright 2026 joungminsung).
 */
class ScreenActions(
    private val service: AgentAccessibilityService,
    private val stopped: () -> Boolean,
) {
    data class Front(val packageName: String?, val label: String)
    data class Found(val label: String, val node: UiNode)

    private val reader = AccessibilityTreeReader(service)
    private val main = Handler(Looper.getMainLooper())
    private var cachedGeneration = Long.MIN_VALUE
    private var cachedSnapshot: app.phoneagent.perception.ScreenSnapshot? = null
    private var findGeneration = Long.MIN_VALUE
    private val findCache = HashMap<String, Found?>()

    data class CredentialTarget(val password: Boolean, val label: String)

    fun front(): Front {
        val root = service.rootInActiveWindow
        val pkg = root?.packageName?.toString()
        root?.recycle()
        val launchers = Apps.launchers(service.packageManager)
        val label = when {
            pkg.isNullOrBlank() -> "Nothing"
            pkg == AllowlistPolicy.OWN_PACKAGE -> "Tailspin"
            pkg in launchers -> "Home screen"
            else -> Apps.label(service.packageManager, pkg)
        }
        return Front(pkg, label)
    }

    suspend fun describe(): String = withContext(Dispatchers.Main) {
        TreeCompressor.compress(readSnapshot()).text
    }

    suspend fun find(query: String, exactOnly: Boolean): Found? = withContext(Dispatchers.Main) {
        val generation = service.generation
        if (generation != findGeneration) {
            findGeneration = generation
            findCache.clear()
        }
        val cacheKey = "$query|$exactOnly"
        if (findCache.containsKey(cacheKey)) return@withContext findCache[cacheKey]
        val snap = readSnapshot()
        val compressed = TreeCompressor.compress(snap)
        var best: Found? = null
        var bestScore = 0
        var bestLen = Int.MAX_VALUE
        for ((index, node) in compressed.elements) {
            if (node.covered) continue
            val label = compressed.fullLabels[index] ?: continue
            var score = TapMatch.score(query, label, exactOnly)
            if (score == 0) continue
            if (node.clickable || node.editable) score += 3
            if (score > bestScore || (score == bestScore && label.length < bestLen)) {
                bestScore = score
                bestLen = label.length
                best = Found(label, node)
            }
        }
        findCache[cacheKey] = best
        best
    }

    suspend fun performTap(found: Found): Boolean {
        val clicked = withContext(Dispatchers.Main) {
            val live = reader.resolve(found.node) ?: return@withContext false
            val ok = clickLive(live)
            ok
        }
        if (clicked) return true
        val bounds = found.node.uncovered ?: found.node.bounds
        return gestureTap(bounds.centerX, bounds.centerY)
    }

    /** Looks at the focused field, then the first editable field. Does not return the text in it. */
    suspend fun credentialTarget(): CredentialTarget = withContext(Dispatchers.Main) {
        val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && focused.isVisibleToUser) {
            val target = CredentialTarget(focused.isPassword, fieldLabel(focused))
            focused.recycle()
            return@withContext target
        }
        focused?.recycle()
        val field = TreeCompressor.compress(readSnapshot()).elements.values
            .firstOrNull { it.editable && !it.covered && it.visibleToUser }
            ?: return@withContext CredentialTarget(password = false, label = "")
        val label = listOfNotNull(field.hint, field.contentDescription, field.text)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
        CredentialTarget(field.password, label)
    }

    suspend fun nodeCount(): Int = withContext(Dispatchers.Main) {
        TreeCompressor.compress(readSnapshot()).elements.size
    }

    /**
     * Diffs the current allowed screen against the previous one and keeps a short description.
     * Password text is replaced with a fixed label before the diff, so it is never stored.
     */
    suspend fun observeRegion(forceFull: Boolean = false): String = withContext(Dispatchers.Main) {
        val snap = readSnapshot()
        val compressed = TreeCompressor.compress(snap)
        val treeChars = compressed.text.length
        val nodes = ArrayList<ChangedRegion.Node>()
        val digestNodes = ArrayList<DigestNode>()
        val system = snap.systemWindowIds
        for ((index, node) in compressed.elements) {
            if (node.covered || !node.visibleToUser) continue
            if (node.windowId in system) continue
            val key = node.path.joinToString(".")
            val raw = compressed.fullLabels[index].orEmpty()
            val label = if (node.password) "password field" else raw.take(40)
            nodes.add(ChangedRegion.Node(key, label, node.bounds, node.checked))
            digestNodes.add(
                DigestNode(
                    key = key,
                    role = roleOf(node),
                    label = label,
                    bounds = node.bounds,
                    clickable = node.clickable,
                    editable = node.editable,
                    checked = node.checked,
                    password = node.password,
                ),
            )
        }
        val pkg = snap.packageName ?: ""
        val start = SystemClock.uptimeMillis()
        val previousNodes = if (forceFull) null else ScreenMemory.previous(pkg)
        val diff = ChangedRegion.diff(previousNodes, nodes, snap.displayWidth, snap.displayHeight)
        val diffMs = SystemClock.uptimeMillis() - start
        val shown = if (diff.nothingRelevant) {
            emptyList()
        } else if (diff.fullScreen || diff.crop == null) {
            digestNodes
        } else {
            digestNodes.filter { it.bounds.intersects(diff.crop) }
        }
        val lines = ScreenDigest.lines(shown)
        ScreenMemory.remember(pkg, nodes, diff, diffMs, lines, treeChars)
        Log.i(REGION, ScreenMemory.stats)
        ScreenMemory.stats
    }

    /**
     * Uses a saved login only by tapping the password manager's suggestion.
     * Returns a short status. Never returns field text.
     */
    suspend fun savedLogin(): String {
        val kind = withContext(Dispatchers.Main) { loginKind() }
        if (kind != "password") return kind
        withContext(Dispatchers.Main) { focusPassword() }
        kotlinx.coroutines.delay(900)
        if (stopped()) return SavedLogin.NONE
        val tapped = withContext(Dispatchers.Main) { tapAutofillSuggestion() }
        return if (tapped) SavedLogin.USED else SavedLogin.NONE
    }

    /** Times a one-pass sample against encoding the crop unchanged. Does not block the caller. */
    fun scheduleShrinkMeasurement() {
        if (shrinkScheduled) return
        shrinkScheduled = true
        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            shotExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    try {
                        measureShrink(screenshot)
                    } catch (e: Exception) {
                        Log.i(SHRINK, "shrink unavailable")
                    }
                }

                override fun onFailure(errorCode: Int) {
                    Log.i(SHRINK, "shrink unavailable")
                }
            },
        )
    }

    /**
     * Types into the focused field, or the first editable field.
     * Password and code fields are typed only after the caller has a real confirmation.
     * The typed text is never returned.
     */
    suspend fun typeText(text: String, allowCredential: Boolean): String = withContext(Dispatchers.Main) {
        val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && focused.isVisibleToUser) {
            if (isCredential(focused) && !allowCredential) {
                focused.recycle()
                return@withContext "That field is a password or code field. Nothing was typed."
            }
            val ok = setText(focused, text)
            focused.recycle()
            if (ok) return@withContext "Typed into the focused field."
        } else {
            focused?.recycle()
        }
        val snap = readSnapshot()
        val compressed = TreeCompressor.compress(snap)
        val field = compressed.elements.values.firstOrNull { it.editable && !it.covered }
            ?: return@withContext "There is no text field on this screen."
        val live = reader.resolve(field) ?: return@withContext "Could not find the text field again."
        if (isCredential(live) && !allowCredential) {
            live.recycle()
            return@withContext "That field is a password or code field. Nothing was typed."
        }
        val ok = setText(live, text)
        live.recycle()
        if (ok) "Typed the text." else "Could not type into that field."
    }

    suspend fun scroll(direction: String): Boolean {
        val acted = withContext(Dispatchers.Main) {
            val node = firstScrollable(readSnapshot().roots) ?: return@withContext false
            val live = reader.resolve(node) ?: return@withContext false
            val action = if (direction == "down") {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            val ok = live.performAction(action)
            live.recycle()
            ok
        }
        if (acted) return true
        val dm = service.resources.displayMetrics
        val cx = dm.widthPixels / 2
        val top = (dm.heightPixels * 0.35f).toInt()
        val bottom = (dm.heightPixels * 0.72f).toInt()
        return if (direction == "down") {
            gestureSwipe(cx, bottom, cx, top)
        } else {
            gestureSwipe(cx, top, cx, bottom)
        }
    }

    fun back(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    fun home(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)

    fun notifications(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)

    fun quickSettings(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)

    fun recents(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)

    fun showGuide(x: Int, y: Int, label: String, circle: Boolean) {
        service.guide?.point(x, y, label, circle)
    }

    fun showNote(text: String) {
        service.guide?.note(text)
    }

    fun enlargeMarks() {
        service.guide?.enlarge()
    }

    fun recolorMarks(name: String): Boolean = service.guide?.recolor(name) == true

    fun eraseLastMark(): Boolean = service.guide?.eraseLast() == true

    fun clearGuide() {
        service.guide?.clear()
    }

    suspend fun swipe(direction: String): Boolean {
        val dm = service.resources.displayMetrics
        val cx = dm.widthPixels / 2
        val cy = dm.heightPixels / 2
        val left = (dm.widthPixels * 0.2f).toInt()
        val right = (dm.widthPixels * 0.8f).toInt()
        val top = (dm.heightPixels * 0.3f).toInt()
        val bottom = (dm.heightPixels * 0.75f).toInt()
        return when (direction) {
            "left" -> gestureSwipe(right, cy, left, cy)
            "right" -> gestureSwipe(left, cy, right, cy)
            "up" -> gestureSwipe(cx, bottom, cx, top)
            "down" -> gestureSwipe(cx, top, cx, bottom)
            else -> false
        }
    }

    fun launch(packageName: String): Boolean {
        val intent = service.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return try {
            service.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Returns when [packageName] is on screen and that window has settled.
     * The wait runs off the main thread and only reads the latest window event, so it does not
     * block that event or query the package manager. [timeoutMs] is only how long to wait if the
     * window never appears.
     */
    suspend fun waitForPackage(packageName: String, timeoutMs: Long): Boolean =
        withContext(Dispatchers.Default) {
            val deadline = SystemClock.uptimeMillis() + minOf(timeoutMs, ScreenSettle.CAP_MS)
            var visibleSince = 0L
            var logged = false
            while (SystemClock.uptimeMillis() < deadline) {
                if (stopped()) return@withContext false
                val now = SystemClock.uptimeMillis()
                val visible = service.activePackage == packageName
                if (visible && !logged) {
                    logged = true
                    Log.i("PhoneAgentTiming", "visible $packageName")
                }
                if (visible) {
                    if (visibleSince == 0L) visibleSince = now
                } else {
                    visibleSince = 0L
                }
                val quiet = now - service.lastChangeAt
                val since = if (visibleSince == 0L) 0L else now - visibleSince
                if (ScreenSettle.ready(visible, quiet, since)) {
                    Log.i("PhoneAgentTiming", "settled quiet=${quiet}ms since=${since}ms")
                    return@withContext !stopped()
                }
                kotlinx.coroutines.delay(16)
            }
            !stopped() && service.activePackage == packageName
        }

    suspend fun screenshotJpeg(): ByteArray? {
        val bytes = withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    shotExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val encoded = try {
                                encode(screenshot)
                            } catch (_: Exception) {
                                null
                            }
                            if (cont.isActive) cont.resume(encoded)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            }
        }
        return bytes
    }

    private fun loginKind(): String {
        val compressed = TreeCompressor.compress(readSnapshot())
        val password = compressed.elements.values.any { it.password }
        val otp = compressed.fullLabels.values.any { isOtpLabel(it) }
        if (password) return "password"
        if (otp) return SavedLogin.OTP
        return SavedLogin.READY
    }

    private fun isOtpLabel(label: String): Boolean {
        val text = label.lowercase()
        return text.contains("otp") || text.contains("one-time") || text.contains("one time") ||
            text.contains("verification code")
    }

    private fun focusPassword() {
        val compressed = TreeCompressor.compress(readSnapshot())
        val field = compressed.elements.values.firstOrNull { it.password } ?: return
        val live = reader.resolve(field) ?: return
        live.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        live.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        live.recycle()
    }

    private fun tapAutofillSuggestion(): Boolean {
        val raw = Settings.Secure.getString(service.contentResolver, "autofill_service")
        val autofill = raw?.substringBefore("/")
        val windows = service.windows ?: return false
        for (window in windows) {
            val root = window.root ?: continue
            try {
                val pkg = root.packageName?.toString()
                if (!SavedLogin.isAutofillPackage(pkg, autofill)) continue
                val target = firstClickable(root) ?: continue
                val ok = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                target.recycle()
                if (ok) return true
            } finally {
                root.recycle()
            }
        }
        return false
    }

    private fun firstClickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isPassword) return null
        if (node.isClickable && node.isVisibleToUser && node.isEnabled) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = firstClickable(child)
            child.recycle()
            if (found != null) return found
        }
        return null
    }

    private fun roleOf(node: app.phoneagent.perception.UiNode): String {
        val raw = node.className?.substringAfterLast('.')?.ifBlank { null } ?: "view"
        return when {
            node.password || node.editable -> "edit"
            raw.contains("Button", true) || node.clickable -> "button"
            raw.contains("Image", true) -> "image"
            raw.contains("Text", true) -> "text"
            else -> "view"
        }
    }

    /**
     * Samples the crop down in one pass and times that against encoding the crop unchanged.
     * The bitmaps are discarded. Nothing is uploaded from here.
     */
    private fun measureShrink(screenshot: AccessibilityService.ScreenshotResult) {
        val buffer = screenshot.hardwareBuffer
        try {
            val hw = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: run {
                Log.i(SHRINK, "shrink unavailable")
                return
            }
            val copy = hw.copy(Bitmap.Config.ARGB_8888, false)
            hw.recycle()
            if (copy == null) {
                Log.i(SHRINK, "shrink unavailable")
                return
            }
            val fullEdge = maxOf(copy.width, copy.height)
            val shrinkStart = SystemClock.uptimeMillis()
            val small = sampleDown(copy, 480)
            val shrinkMs = SystemClock.uptimeMillis() - shrinkStart
            val plainStart = SystemClock.uptimeMillis()
            val plain = jpeg(copy)
            val plainMs = SystemClock.uptimeMillis() - plainStart
            val crop = cropBitmap(copy)
            val cropStart = SystemClock.uptimeMillis()
            val cropJpeg = jpeg(if (crop.width == copy.width && crop.height == copy.height) copy else crop)
            val cropMs = SystemClock.uptimeMillis() - cropStart
            val smallBytes = if (small == null) plain.size else jpeg(small).size
            if (small != null) small.recycle()
            if (crop != copy) crop.recycle()
            copy.recycle()
            val choice = when {
                small == null -> "plain"
                ShrinkChoice.shrink(shrinkMs, plainMs) -> "sample"
                else -> "plain"
            }
            preferShrink = choice == "sample"
            Log.i(
                SHRINK,
                "shrink ${shrinkMs}ms, full jpeg ${plainMs}ms ${plain.size} bytes, " +
                    "sampled $smallBytes bytes, crop jpeg ${cropMs}ms ${cropJpeg.size} bytes, " +
                    "frame edge $fullEdge, choice $choice",
            )
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) buffer.close()
        }
    }

    private fun cropBitmap(src: Bitmap): Bitmap {
        val edge = maxOf(src.width, src.height)
        if (edge <= 480) return src
        val side = (minOf(src.width, src.height) * 0.4f).toInt().coerceAtLeast(1)
        val left = (src.width - side) / 2
        val top = (src.height - side) / 2
        return Bitmap.createBitmap(src, left, top, side, side)
    }

    /** One pass over the pixels. Returns null when the image is already small enough to send. */
    private fun sampleDown(src: Bitmap, maxEdge: Int): Bitmap? {
        val edge = maxOf(src.width, src.height)
        if (edge <= maxEdge) return null
        val scale = edge.toFloat() / maxEdge
        val width = (src.width / scale).toInt().coerceAtLeast(1)
        val height = (src.height / scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(src.width)
        val dest = IntArray(width)
        for (y in 0 until height) {
            val sy = (y * scale).toInt().coerceAtMost(src.height - 1)
            src.getPixels(row, 0, src.width, 0, sy, src.width, 1)
            for (x in 0 until width) {
                dest[x] = row[(x * scale).toInt().coerceAtMost(src.width - 1)]
            }
            out.setPixels(dest, 0, width, 0, y, width, 1)
        }
        return out
    }

    private fun jpeg(bitmap: Bitmap): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 40, out)
        return out.toByteArray()
    }

    private fun encode(screenshot: AccessibilityService.ScreenshotResult): ByteArray? {
        val buffer = screenshot.hardwareBuffer
        try {
            val hw = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: return null
            val copy = hw.copy(Bitmap.Config.ARGB_8888, false)
            hw.recycle()
            if (copy == null) return null
            val cropped = cropBitmap(copy)
            if (cropped != copy) copy.recycle()
            val sampled = if (preferShrink) sampleDown(cropped, 480) else null
            val chosen = sampled ?: cropped
            val bytes = jpeg(chosen)
            if (sampled != null && sampled != cropped) sampled.recycle()
            cropped.recycle()
            return bytes
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) buffer.close()
        }
    }

    private fun readSnapshot(): app.phoneagent.perception.ScreenSnapshot {
        val generation = service.generation
        val cached = cachedSnapshot
        if (cached != null && generation == cachedGeneration) return cached
        val fresh = reader.snapshot(
            service.resources.displayMetrics.widthPixels,
            service.resources.displayMetrics.heightPixels,
            service.resources.displayMetrics.density,
            SystemClock.uptimeMillis() + 4_000,
            2_500,
        )
        cachedSnapshot = fresh
        cachedGeneration = service.generation
        return fresh
    }

    private fun fieldLabel(node: AccessibilityNodeInfo): String {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        return listOfNotNull(hint, node.contentDescription?.toString(), node.text?.toString())
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
    }

    private fun isCredential(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        return app.phoneagent.agent.SensitiveAction.isCredentialPrompt(fieldLabel(node))
    }

    private fun firstScrollable(nodes: List<UiNode>): UiNode? {
        for (node in nodes) {
            if (node.scrollable && !node.covered && node.visibleToUser) return node
            firstScrollable(node.children)?.let { return it }
        }
        return null
    }

    /** Walk up to a clickable ancestor, the same parent walk OpenPhoneUse uses. */
    private fun clickLive(start: AccessibilityNodeInfo): Boolean {
        val extra = ArrayList<AccessibilityNodeInfo>()
        try {
            var cur: AccessibilityNodeInfo? = start
            for (depth in 0..3) {
                val node = cur ?: return false
                if (node.isEnabled && node.isClickable && node.isVisibleToUser) {
                    return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                val parent = node.parent
                if (parent != null) extra.add(parent)
                cur = parent
            }
            return false
        } finally {
            extra.forEach { runCatching { it.recycle() } }
            runCatching { start.recycle() }
        }
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private suspend fun gestureTap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        return dispatch(gesture, 50)
    }

    private suspend fun gestureSwipe(x1: Int, y1: Int, x2: Int, y2: Int): Boolean {
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        return dispatch(gesture, 300)
    }

    private suspend fun dispatch(gesture: GestureDescription, ms: Long): Boolean {
        service.armTouchSuppression()
        return try {
            dispatchUnchecked(gesture, ms)
        } finally {
            service.releaseTouchSuppression()
        }
    }

    private suspend fun dispatchUnchecked(gesture: GestureDescription, ms: Long): Boolean {
        return withTimeoutOrNull(ms + 2_000) {
            suspendCancellableCoroutine { cont ->
                val accepted = service.dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    main,
                )
                if (!accepted && cont.isActive) cont.resume(false)
            }
        } ?: false
    }

    companion object {
        private const val REGION = "PhoneAgentRegion"
        private const val SHRINK = "PhoneAgentShrink"

        private val shotExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "tailspin-shot").apply { isDaemon = true }
        }

        @Volatile
        var preferShrink: Boolean = false

        @Volatile
        private var shrinkScheduled: Boolean = false
    }
}
