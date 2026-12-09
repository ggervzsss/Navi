package dev.navi.actions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import dev.navi.preferences.AppShortcut
import java.text.Collator
import java.util.concurrent.Executors

/** Lists, draws and launches the apps a user can choose. Icons are rendered once per size and shared by setup and the overlay. */
class AppLauncher(private val context: Context) {
    private val pm = context.packageManager
    private fun launcher() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    // About a hundred icons at the menu's size on a high-density phone.
    private val icons = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val loader by lazy { Executors.newSingleThreadExecutor { Thread(it, "Navi icons").apply { isDaemon = true } } }
    private val main = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    fun list(): List<AppShortcut> = pm.queryIntentActivities(launcher(), 0)
        .filter { it.activityInfo.exported && it.activityInfo.enabled && it.activityInfo.packageName != context.packageName }
        .map { AppShortcut(it.activityInfo.packageName, it.activityInfo.name, it.loadLabel(pm).toString()) }
        .distinctBy { it.id }
        .sortedWith(compareBy(Collator.getInstance()) { it.label })

    fun cachedIcon(app: AppShortcut, size: Int): Bitmap? = icons.get("${app.id}@$size")

    /** Blocking. Returns null for an app that is no longer installed. */
    fun icon(app: AppShortcut, size: Int): Bitmap? {
        val key = "${app.id}@$size"
        icons.get(key)?.let { return it }
        return try {
            pm.getActivityIcon(ComponentName(app.packageName, app.activityName)).toBitmap(size, size).also { icons.put(key, it) }
        } catch (_: PackageManager.NameNotFoundException) { null }
          catch (_: RuntimeException) { null }
    }

    /** Draws the icon off the main thread and delivers it on the main thread. Cached icons arrive at once. */
    fun loadIcon(app: AppShortcut, size: Int, deliver: (Bitmap?) -> Unit) {
        cachedIcon(app, size)?.let { return deliver(it) }
        loader.execute {
            val bitmap = icon(app, size)
            main.post { deliver(bitmap) }
        }
    }

    /** Re-query the launcher category. An explicit intent on its own could resolve a non-launcher activity. */
    @Suppress("DEPRECATION")
    fun launch(app: AppShortcut): String? {
        val query = launcher().setPackage(app.packageName)
        return try {
            val target = pm.queryIntentActivities(query, 0).any {
                it.activityInfo.name == app.activityName && it.activityInfo.exported && it.activityInfo.enabled
            }
            if (!target) return "${app.label} is no longer available. Choose apps to remove or replace it."
            context.startActivity(launcher().setComponent(ComponentName(app.packageName, app.activityName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            null
        } catch (_: android.content.ActivityNotFoundException) {
            "${app.label} is unavailable. Choose apps to update this shortcut."
        } catch (_: SecurityException) {
            "Android blocked this shortcut. Choose apps to pick another one."
        }
    }
}
