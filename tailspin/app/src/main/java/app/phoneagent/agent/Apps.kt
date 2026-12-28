package app.phoneagent.agent

import android.content.Intent
import android.content.pm.PackageManager

data class AppEntry(val packageName: String, val label: String)

object AppResolver {
    fun resolve(query: String, apps: List<AppEntry>): AppEntry? {
        val q = query.trim()
        if (q.isEmpty()) return null
        return apps.firstOrNull { it.label.equals(q, ignoreCase = true) }
            ?: apps.firstOrNull { it.packageName.equals(q, ignoreCase = true) }
            ?: apps.filter { it.label.contains(q, ignoreCase = true) }.minByOrNull { it.label.length }
    }
}

object Apps {
    fun launchable(pm: PackageManager): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun launchers(pm: PackageManager): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()
    }

    fun label(pm: PackageManager, packageName: String): String = try {
        val info = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(info).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

    fun resolve(query: String, apps: List<AppEntry>): AppEntry? = AppResolver.resolve(query, apps)
}
