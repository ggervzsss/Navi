package dev.navi.actions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import java.text.Collator

/** Lists, draws and launches the apps a user can choose. Icons are rendered once per size and shared by setup and the overlay. */
class AppLauncher(private val context: Context) {
    private val pm = context.packageManager
    private fun launcher() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    // Keep a small working set for scrolling. Visible views own their displayed bitmaps.
    private var generation = 0
    private val icons = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    fun clearIcons() = synchronized(icons) {
        generation++
        icons.evictAll()
    }

    @Suppress("DEPRECATION")
    fun list(): List<AppShortcut> = pm.queryIntentActivities(launcher(), 0)
        .filter { it.activityInfo.exported && it.activityInfo.enabled && it.activityInfo.packageName != context.packageName }
        .map { AppShortcut(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString()) }
        .distinctBy { it.id }
        .sortedWith(compareBy(Collator.getInstance()) { it.label })

    /** Resolve only visible, exported launcher entries, even for packages in usage history. */
    @Suppress("DEPRECATION")
    internal fun resolve(packageName: String): AppShortcut? {
        val entry = pm.queryIntentActivities(launcher().setPackage(packageName), 0).firstOrNull {
            it.activityInfo.exported && it.activityInfo.enabled
        } ?: return null
        return AppShortcut(packageName, entry.activityInfo.name, entry.loadLabel(pm).toString())
    }

    fun cachedIcon(app: AppShortcut, size: Int): Bitmap? = icons.get("${app.id}@$size")

    /** Blocking. Returns null for an app that is no longer installed. */
    fun icon(app: AppShortcut, size: Int): Bitmap? {
        val key = "${app.id}@$size"
        val before = synchronized(icons) {
            icons.get(key)?.let { return it }
            generation
        }
        return try {
            pm.getActivityIcon(ComponentName(app.packageName, app.activityName)).toBitmap(size, size).also {
                // A slow package lookup must not refill the cache after the picker closes.
                synchronized(icons) { if (generation == before) icons.put(key, it) }
            }
        } catch (_: PackageManager.NameNotFoundException) { null }
          catch (_: RuntimeException) { null }
    }

    /** Re-query the launcher category. An explicit intent on its own could resolve a non-launcher activity. */
    @Suppress("DEPRECATION")
    fun launch(app: AppShortcut, editor: String = "Choose apps"): String? {
        val query = launcher().setPackage(app.packageName)
        return try {
            val target = pm.queryIntentActivities(query, 0).any {
                it.activityInfo.name == app.activityName && it.activityInfo.exported && it.activityInfo.enabled
            }
            if (!target) return "${app.label} is no longer available. $editor to remove or replace it."
            context.startActivity(launcher().setComponent(ComponentName(app.packageName, app.activityName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            null
        } catch (_: android.content.ActivityNotFoundException) {
            "${app.label} is unavailable. $editor to update this shortcut."
        } catch (_: SecurityException) {
            "Android blocked this shortcut. $editor to pick another one."
        }
    }
}
