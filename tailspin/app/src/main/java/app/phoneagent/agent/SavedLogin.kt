package app.phoneagent.agent

/** A saved login may be tapped. The password itself is never a value here. */
object SavedLogin {
    const val NONE = "none"
    const val USED = "used"
    const val OTP = "otp"
    const val READY = "ready"

    fun isAutofillPackage(packageName: String?, autofillPackage: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (autofillPackage != null && packageName == autofillPackage) return true
        return packageName == "com.google.android.gms" || packageName.contains("autofill")
    }
}
