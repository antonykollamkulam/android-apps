package app.phoneagent.agent

/**
 * Phone features are chosen the same way apps are. A feature that is off is refused.
 * Back inside an app the person allowed is part of using that app.
 */
object PhoneFeatures {
    data class Feature(val id: String, val label: String, val detail: String)

    val ALL = listOf(
        Feature("volume", "Volume", "Raise, lower, or mute media volume."),
        Feature("brightness", "Brightness", "Change screen brightness. Android asks for permission to change system settings."),
        Feature("wifi", "Wi-Fi", "Open the Wi-Fi panel. Android does not let an app turn Wi-Fi on or off itself."),
        Feature("bluetooth", "Bluetooth", "Open Bluetooth settings. Android does not let an app turn Bluetooth on or off itself."),
        Feature("flashlight", "Flashlight", "Turn the torch on or off. Needs the camera permission and a flash."),
        Feature("rotation", "Rotation", "Turn auto-rotate on or off. Android asks for permission to change system settings."),
        Feature("dnd", "Do Not Disturb", "Turn Do Not Disturb on or off. Android asks for notification policy access."),
        Feature("camera", "Camera", "Open the camera. Taps inside the camera app still need that app in Allowed apps."),
        Feature("shade", "Notifications", "Open the notification shade."),
        Feature("quick_settings", "Quick settings", "Open quick settings."),
        Feature("home", "Home", "Go to the home screen."),
        Feature("back", "Back", "System back outside an allowed app. Inside an allowed app, back is part of that app."),
        Feature("recents", "Recents", "Open recent apps."),
    )

    fun label(id: String): String = ALL.firstOrNull { it.id == id }?.label ?: id

    fun featureDecision(id: String, selected: Set<String>): AllowlistPolicy.Decision {
        if (id in selected) return AllowlistPolicy.Decision.Allow
        val name = label(id)
        return AllowlistPolicy.Decision.Refuse(
            "$name is not a selected phone feature. Turn it on in Phone features. Tailspin will not use it.",
        )
    }

    fun backDecision(
        frontPackage: String?,
        allowedApps: Set<String>,
        selected: Set<String>,
    ): AllowlistPolicy.Decision {
        if (!frontPackage.isNullOrBlank() &&
            frontPackage in allowedApps &&
            frontPackage != AllowlistPolicy.OWN_PACKAGE
        ) {
            return AllowlistPolicy.Decision.Allow
        }
        return featureDecision("back", selected)
    }

    /** A fully matched phone-feature command, or null. */
    fun parse(chunk: String): Step? {
        val text = chunk.trim().lowercase()
        return when (text) {
            "volume up", "turn volume up", "louder" -> feature("volume", "up")
            "volume down", "turn volume down", "quieter" -> feature("volume", "down")
            "mute", "mute volume" -> feature("volume", "mute")
            "brightness up", "brighter" -> feature("brightness", "up")
            "brightness down", "dimmer" -> feature("brightness", "down")
            "wifi on", "wi-fi on", "turn wifi on", "turn wi-fi on" -> feature("wifi", "on")
            "wifi off", "wi-fi off", "turn wifi off", "turn wi-fi off" -> feature("wifi", "off")
            "bluetooth on", "turn bluetooth on" -> feature("bluetooth", "on")
            "bluetooth off", "turn bluetooth off" -> feature("bluetooth", "off")
            "flashlight on", "torch on", "turn flashlight on" -> feature("flashlight", "on")
            "flashlight off", "torch off", "turn flashlight off" -> feature("flashlight", "off")
            "rotation on", "auto-rotate on", "turn rotation on" -> feature("rotation", "on")
            "rotation off", "auto-rotate off", "turn rotation off" -> feature("rotation", "off")
            "do not disturb on", "dnd on", "turn on do not disturb" -> feature("dnd", "on")
            "do not disturb off", "dnd off", "turn off do not disturb" -> feature("dnd", "off")
            "open camera", "open the camera" -> feature("camera", "open")
            "open notifications", "open the notifications", "notification shade", "open the shade" ->
                feature("shade", "open")
            "open quick settings", "quick settings" -> feature("quick_settings", "open")
            "recents", "recent apps", "overview" -> feature("recents", "open")
            else -> null
        }
    }

    private fun feature(id: String, direction: String) = Step("feature", feature = id, direction = direction)
}
