package app.phoneagent.agent

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Phone features that Android lets an ordinary app change, or the settings panel when it does not.
 * Shade, quick settings, home, back, and recents are global actions on the accessibility service.
 */
class PhoneController(private val context: Context) {
    fun run(id: String, direction: String?): String {
        return try {
            when (id) {
                "volume" -> volume(direction)
                "brightness" -> brightness(direction)
                "wifi" -> panel(Settings.Panel.ACTION_WIFI, "Wi-Fi")
                "bluetooth" -> panel(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")
                "flashlight" -> flashlight(direction)
                "rotation" -> rotation(direction)
                "dnd" -> dnd(direction)
                "camera" -> camera()
                else -> "${PhoneFeatures.label(id)} is not available from here."
            }
        } catch (_: SecurityException) {
            "Android blocked ${PhoneFeatures.label(id)}. The permission screen is the way to allow it."
        } catch (_: Exception) {
            "Could not change ${PhoneFeatures.label(id)}."
        }
    }

    private fun volume(direction: String?): String {
        val audio = context.getSystemService(AudioManager::class.java)
        val adjust = when (direction) {
            "up" -> AudioManager.ADJUST_RAISE
            "down" -> AudioManager.ADJUST_LOWER
            else -> AudioManager.ADJUST_MUTE
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjust, AudioManager.FLAG_SHOW_UI)
        return when (direction) {
            "up" -> "Turned the volume up."
            "down" -> "Turned the volume down."
            else -> "Muted the volume."
        }
    }

    private fun brightness(direction: String?): String {
        if (!Settings.System.canWrite(context)) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri()))
            return "Android needs permission to change system settings before brightness can change. That screen is open."
        }
        val current = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val next = if (direction == "down") (current - 40).coerceAtLeast(1) else (current + 40).coerceAtMost(255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
        return "Brightness is $next."
    }

    private fun panel(action: String, name: String): String {
        open(Intent(action))
        return "Android does not let an app turn $name on or off by itself. The $name panel is open."
    }

    private fun flashlight(direction: String?): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return "Flashlight needs the camera permission. Open Phone features and tap Allow camera."
        }
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull { cameraId ->
            cameras.getCameraCharacteristics(cameraId).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "This phone has no flash."
        val on = direction != "off"
        cameras.setTorchMode(id, on)
        return if (on) "Flashlight is on." else "Flashlight is off."
    }

    private fun rotation(direction: String?): String {
        if (!Settings.System.canWrite(context)) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, packageUri()))
            return "Android needs permission to change system settings before rotation can change. That screen is open."
        }
        val on = direction != "off"
        Settings.System.putInt(
            context.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            if (on) 1 else 0,
        )
        return if (on) "Auto-rotate is on." else "Auto-rotate is off."
    }

    private fun dnd(direction: String?): String {
        val notifications = context.getSystemService(android.app.NotificationManager::class.java)
        if (!notifications.isNotificationPolicyAccessGranted) {
            open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Android needs Do Not Disturb access. That screen is open. Turn on Tailspin, then ask again."
        }
        val on = direction != "off"
        notifications.setInterruptionFilter(
            if (on) android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else android.app.NotificationManager.INTERRUPTION_FILTER_ALL,
        )
        return if (on) "Do Not Disturb is on." else "Do Not Disturb is off."
    }

    private fun camera(): String {
        open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        return "Opened the camera. Taps inside the camera app need that app in Allowed apps."
    }

    private fun packageUri() = Uri.parse("package:${context.packageName}")

    private fun open(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
