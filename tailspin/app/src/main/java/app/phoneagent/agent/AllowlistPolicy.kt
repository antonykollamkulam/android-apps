package app.phoneagent.agent

/**
 * Decides whether Tailspin may read or act. Pure, so both the on-phone path and the remote
 * path share one set of rules and the rules can be tested without a device.
 */
object AllowlistPolicy {
    const val OWN_PACKAGE = "app.phoneagent"

    /** Permission dialogs. Refused unless the person turned that package on. */
    val PERMISSION_PACKAGES = setOf(
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
    )

    /** The installer. Refused unless the person turned that package on. */
    val INSTALLER_PACKAGES = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

    const val SETTINGS_PACKAGE = "com.android.settings"

    sealed class Decision {
        data object Allow : Decision()
        data class Refuse(val message: String) : Decision()
    }

    fun openDecision(packageName: String, appLabel: String, allowed: Set<String>): Decision {
        if (packageName == OWN_PACKAGE) {
            return Decision.Refuse(ownScreen())
        }
        if (packageName !in allowed) {
            return Decision.Refuse(blocked(packageName, appLabel, inFront = false))
        }
        return Decision.Allow
    }

    fun readDecision(
        packageName: String?,
        appLabel: String,
        allowed: Set<String>,
        launcherPackages: Set<String>,
    ): Decision {
        if (packageName.isNullOrBlank()) {
            return Decision.Refuse("Nothing is in front to read.")
        }
        if (packageName == OWN_PACKAGE) {
            return Decision.Refuse(ownScreen())
        }
        if (packageName in launcherPackages) {
            return Decision.Refuse(launcherRead())
        }
        if (packageName !in allowed) {
            return Decision.Refuse(blocked(packageName, appLabel, inFront = true))
        }
        return Decision.Allow
    }

    fun actDecision(
        packageName: String?,
        appLabel: String,
        allowed: Set<String>,
        launcherPackages: Set<String>,
        tapText: String?,
        allowedLabels: Set<String>,
    ): Decision {
        if (packageName != null && packageName in launcherPackages) {
            if (tapText != null && matchesAllowedLabel(tapText, allowedLabels)) {
                return Decision.Allow
            }
            return Decision.Refuse(
                if (tapText == null) launcherRead() else launcherTapBlocked(),
            )
        }
        return readDecision(packageName, appLabel, allowed, launcherPackages)
    }

    fun matchesAllowedLabel(tapText: String, allowedLabels: Set<String>): Boolean {
        val query = tapText.trim()
        if (query.isEmpty()) return false
        return allowedLabels.any { it.equals(query, ignoreCase = true) }
    }

    fun confirmBody(control: String, appLabel: String): String =
        "This would tap \"$control\" in $appLabel.\n\nThat can send a message, post, delete, or pay.\n\nNothing is tapped until you allow it."

    fun confirmTypeBody(appLabel: String): String =
        "This would type into a password or code field in $appLabel.\n\nNothing is typed until you allow it."

    private fun blocked(packageName: String, appLabel: String, inFront: Boolean): String {
        if (packageName in PERMISSION_PACKAGES) return permissionBlocked()
        if (packageName in INSTALLER_PACKAGES) return installerBlocked()
        if (packageName == SETTINGS_PACKAGE) return notAllowed(appLabel.ifBlank { "Settings" })
        return if (inFront) inFrontBlocked(appLabel) else notAllowed(appLabel)
    }

    fun permissionBlocked(): String =
        "A permission dialog is on screen and is not an allowed app. Tailspin will not read it or tap it."

    fun installerBlocked(): String =
        "The installer is on screen and is not an allowed app. Tailspin will not open it, read it, or tap it."

    fun notAllowed(appLabel: String): String =
        "$appLabel is not an allowed app. Tailspin will not open it, read it, or tap inside it. Turn it on in Allowed apps if you want that."

    fun inFrontBlocked(appLabel: String): String =
        "$appLabel is on screen and is not an allowed app. Tailspin will not read it or tap inside it."

    fun ownScreen(): String =
        "Tailspin is in front. It does not read or control its own screens. Ask it to open an allowed app."

    fun launcherRead(): String =
        "The home screen is open. Tailspin will not read the other apps there. It can open an app you have allowed."

    fun launcherTapBlocked(): String =
        "That control is not an allowed app. Tailspin will not tap it on the home screen."
}
