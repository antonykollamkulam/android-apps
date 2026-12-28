package app.phoneagent.agent

/**
 * A tap whose label would send, post, delete, or pay has to wait for the person at the phone.
 * Long sentences are left alone so a headline that happens to contain one of these words is not
 * treated as a button.
 */
object SensitiveAction {
    private const val MAX_LABEL = 48
    private val pattern = Regex(
        """(?i)(?<![a-z])(send|post|delete|pay|payment|purchase|buy|transfer|checkout|subscribe|paypal|trash|erase|share|forward|password|passcode|pin|otp)(?![a-z])|place order|confirm payment|permanently delete""",
    )

    private val credential = Regex(
        """(?i)(?<![a-z])(password|passcode|pin|otp|one-time|verification code|security code)(?![a-z])""",
    )

    /** A field the person would be typing a password or code into. */
    fun isCredentialPrompt(label: String?): Boolean {
        val text = label?.trim().orEmpty()
        if (text.isEmpty() || text.length > 80) return false
        return credential.containsMatchIn(text)
    }

    fun requiresConfirmation(label: String?): Boolean {
        val text = label?.trim().orEmpty()
        if (text.isEmpty() || text.length > MAX_LABEL) return false
        return pattern.containsMatchIn(text)
    }
}
