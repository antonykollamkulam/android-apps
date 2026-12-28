package app.phoneagent.remote

import java.security.MessageDigest

/**
 * Compares the task key without branching on the secret itself. A mismatch rejects the task
 * before any step runs. Callers must not log either value.
 */
object TaskAuth {
    fun matches(expected: String, provided: String?): Boolean {
        if (expected.isEmpty()) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val left = digest.digest(expected.toByteArray(Charsets.UTF_8))
        val right = digest.digest((provided ?: "").toByteArray(Charsets.UTF_8))
        return MessageDigest.isEqual(left, right)
    }
}
