package dev.navi.actions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import dev.navi.preferences.Favorite
import java.text.Collator

class AppShortcuts(private val context: Context) {
    private val pm = context.packageManager
    private fun launcher() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    @Suppress("DEPRECATION")
    fun list(): List<Favorite> = pm.queryIntentActivities(launcher(), 0)
        .filter { it.activityInfo.exported && it.activityInfo.enabled && it.activityInfo.packageName != context.packageName }
        .map { Favorite(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString()) }
        .distinctBy { it.id }
        .sortedWith(compareBy(Collator.getInstance()) { it.label })

    /** Re-query the launcher category. An explicit intent on its own could resolve a non-launcher activity. */
    @Suppress("DEPRECATION")
    fun launch(favorite: Favorite): String? {
        val query = launcher().setPackage(favorite.packageName)
        return try {
            val target = pm.queryIntentActivities(query, 0).any {
                it.activityInfo.name == favorite.activityName && it.activityInfo.exported && it.activityInfo.enabled
            }
            if (!target) return "${favorite.label} is no longer available. Edit favorites to remove or replace it."
            context.startActivity(launcher().setComponent(ComponentName(favorite.packageName, favorite.activityName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            null
        } catch (_: android.content.ActivityNotFoundException) {
            "${favorite.label} is unavailable. Edit favorites to update this shortcut."
        } catch (_: SecurityException) {
            "Android blocked this shortcut. Edit favorites to choose another app."
        }
    }
}
