package app.phoneagent.data

import android.content.Context
import android.util.Base64
import java.security.SecureRandom

/**
 * Allowlist, mailbox topics, and the task key live in app-private preferences. The topics and
 * the key are secrets: they are generated on the phone and are never written into the project
 * or into logs.
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("phone_agent", Context.MODE_PRIVATE)

    var allowed: Set<String>
        get() = prefs.getStringSet(KEY_ALLOWED, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_ALLOWED, value.toHashSet()).apply()
        }

    var baseUrl: String
        get() = prefs.getString(KEY_BASE, DEFAULT_BASE) ?: DEFAULT_BASE
        set(value) {
            prefs.edit().putString(KEY_BASE, value.trim().trimEnd('/')).apply()
        }

    val inbox: String
        get() = topic(KEY_INBOX)

    val outbox: String
        get() = topic(KEY_OUTBOX)

    /** Required on every remote task. A stranger who only knows the topic cannot run anything. */
    val taskKey: String
        get() = topic(KEY_TASK_KEY)

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_TOKEN, value.trim()).apply()
        }

    var lastMessageId: String
        get() = prefs.getString(KEY_LAST, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_LAST, value).apply()
        }

    fun regenerateTopics() {
        prefs.edit()
            .putString(KEY_INBOX, newTopic())
            .putString(KEY_OUTBOX, newTopic())
            .putString(KEY_TASK_KEY, newTopic())
            .putString(KEY_LAST, "")
            .apply()
    }

    var phoneFeatures: Set<String>
        get() = prefs.getStringSet(KEY_FEATURES, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_FEATURES, value.toHashSet()).apply()
        }

    var dryRun: Boolean
        get() = prefs.getBoolean(KEY_DRY, false)
        set(value) {
            prefs.edit().putBoolean(KEY_DRY, value).apply()
        }

    /** Spoken replies are on until the person turns them off. */
    var speakReplies: Boolean
        get() = prefs.getBoolean(KEY_SPEAK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SPEAK, value).apply()
        }

    var actionSpeed: String
        get() = prefs.getString(KEY_SPEED, "balanced") ?: "balanced"
        set(value) {
            prefs.edit().putString(KEY_SPEED, value).apply()
        }

    var providerId: String
        get() = prefs.getString(KEY_PROVIDER, "gemini") ?: "gemini"
        set(value) {
            prefs.edit().putString(KEY_PROVIDER, value).apply()
        }

    /** How the person likes the model to work. Kept on the phone. Not sent for a local command. */
    var instructions: String
        get() = prefs.getString(KEY_INSTRUCTIONS, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_INSTRUCTIONS, value.trim().take(500)).apply()
        }

    fun allow(packageName: String, on: Boolean) {
        val next = allowed.toMutableSet()
        if (on) next.add(packageName) else next.remove(packageName)
        allowed = next
    }

    fun allowFeature(id: String, on: Boolean) {
        val next = phoneFeatures.toMutableSet()
        if (on) next.add(id) else next.remove(id)
        phoneFeatures = next
    }

    private fun topic(key: String): String {
        val existing = prefs.getString(key, null)
        if (!existing.isNullOrBlank()) return existing
        val created = newTopic()
        prefs.edit().putString(key, created).apply()
        return created
    }

    private fun newTopic(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        return "pa" + Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        const val DEFAULT_BASE = "https://ntfy.sh"
        private const val KEY_ALLOWED = "allowed"
        private const val KEY_BASE = "base_url"
        private const val KEY_INBOX = "inbox"
        private const val KEY_OUTBOX = "outbox"
        private const val KEY_TASK_KEY = "task_key"
        private const val KEY_TOKEN = "token"
        private const val KEY_LAST = "last_message_id"
        private const val KEY_FEATURES = "phone_features"
        private const val KEY_DRY = "dry_run"
        private const val KEY_SPEAK = "speak_replies"
        private const val KEY_SPEED = "action_speed"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_INSTRUCTIONS = "instructions"
    }
}
