package app.phoneagent.agent

/**
 * "Book train ticket" asks where, then searches in an allowed Google app and continues in IRCTC.
 * No password is parsed, stored, or returned.
 */
object TrainBooking {
    data class Trip(val destination: String?)

    val GOOGLE_PACKAGES = setOf(
        "com.google.android.googlequicksearchbox",
        "com.android.chrome",
        "com.google.android.apps.searchlite",
    )
    val BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.android.browser",
        "com.google.android.apps.chrome",
        "org.mozilla.firefox",
        "com.sec.android.app.sbrowser",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.opera.browser",
    )
    val IRCTC_PACKAGES = setOf("cris.org.in.prs.ima")

    private val book = Regex(
        """^(?:please\s+)?book(?:\s+a)?\s+train(?:\s+ticket)?(?:\s+to\s+(.+))?$""",
        RegexOption.IGNORE_CASE,
    )
    private val resume = Regex(
        """^(?:please\s+)?(?:done|continue|signed in|logged in)$""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(text: String): Trip? {
        val match = book.matchEntire(text.trim()) ?: return null
        val place = match.groupValues[1].trim().trimEnd('?').ifBlank { null }
        return Trip(place)
    }

    fun isResume(text: String): Boolean = resume.matches(text.trim())

    fun searchQuery(destination: String): String = "IRCTC trains to $destination"

    sealed class Pick {
        data class Open(val app: AppEntry) : Pick()
        data object NotInstalled : Pick()
        data class NotAllowed(val label: String) : Pick()
    }

    fun pickGoogle(apps: List<AppEntry>, allowed: Set<String>): Pick = pick(
        apps,
        allowed,
        GOOGLE_PACKAGES,
        labelMatch = { it.equals("Google", true) || it.equals("Chrome", true) },
    )

    fun pickIrctc(apps: List<AppEntry>, allowed: Set<String>): Pick = pick(
        apps,
        allowed,
        IRCTC_PACKAGES,
        labelMatch = { it.contains("IRCTC", true) },
    )

    /** A browser other than the Google app, used only when Google itself is not installed. */
    fun pickBrowser(apps: List<AppEntry>, allowed: Set<String>): Pick = pick(
        apps,
        allowed,
        BROWSER_PACKAGES,
        labelMatch = {
            it.equals("Browser", true) || it.equals("Chrome", true) || it.equals("Firefox", true)
        },
    )

    fun googleRefusal(label: String) =
        "$label is not an allowed app. Tailspin will not open it. Turn it on in Allowed apps."

    fun irctcRefusal(label: String) =
        "$label is not an allowed app. Tailspin will not open it or log in. Turn it on in Allowed apps."

    const val ASK = "Where?"
    const val NOT_INSTALLED_GOOGLE = "Google is not installed on this phone, so Tailspin did not search."
    const val MISSING_SEARCH =
        "Google is not installed, and no browser is installed, so Tailspin did not search."

    fun searchingInBrowser(label: String) = "Google is not installed. Searching in $label."
    const val NOT_INSTALLED_IRCTC =
        "The IRCTC app is not installed. Tailspin will keep the search in the allowed browser and will not invent a login."
    const val SAVED_LOGIN = "Used the saved login. The password was not read."
    const val ALREADY_IN = "IRCTC is already signed in. No password was read."
    const val TYPE_YOURSELF =
        "No saved IRCTC password is being offered. Enter it on the phone. Tailspin will not read it or type it. Say continue when you have signed in."
    const val OTP =
        "IRCTC is asking for a code. Enter it on the phone. Tailspin will not read it. Say continue when you are done."
    const val PAY_WAIT = "Payment is on screen. Nothing is paid until you allow it."

    private fun pick(
        apps: List<AppEntry>,
        allowed: Set<String>,
        packages: Set<String>,
        labelMatch: (String) -> Boolean,
    ): Pick {
        val matches = apps.filter { it.packageName in packages || labelMatch(it.label) }
        if (matches.isEmpty()) return Pick.NotInstalled
        val openable = matches.firstOrNull { it.packageName in allowed }
        return if (openable != null) Pick.Open(openable) else Pick.NotAllowed(matches.first().label)
    }
}
