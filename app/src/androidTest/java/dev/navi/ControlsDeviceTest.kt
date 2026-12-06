package dev.navi

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.ComponentName
import android.view.accessibility.AccessibilityManager
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.navi.actions.*
import dev.navi.overlay.NavigationAccessibilityService
import dev.navi.setup.SetupActivity
import dev.navi.preferences.Favorite
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Uses a test emulator by default. A physical phone requires explicit opt-in for settings changes. */
@RunWith(AndroidJUnit4::class)
class ControlsDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var automation: UiAutomation
    private val app get() = instrumentation.targetContext.applicationContext as NaviApp
    private val testDeviceAllowed get() = Build.MODEL.contains("sdk_gphone") ||
        Build.FINGERPRINT.contains("generic") ||
        InstrumentationRegistry.getArguments().getString("naviPhoneReview") == "true"
    private val service get() = ComponentName(app, NavigationAccessibilityService::class.java).flattenToString()
    private val setup get() = ComponentName(app, SetupActivity::class.java).flattenToString()

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        automation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }

    private fun waitUntil(message: String, predicate: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 45_000
        do {
            if (predicate()) return
            SystemClock.sleep(200)
        } while (SystemClock.uptimeMillis() < end)
        val visible = automation.windows.sortedByDescending { it.layer }.mapNotNull { window ->
            val root = window.root ?: return@mapNotNull null
            val labels = mutableListOf<String>()
            fun collect(item: AccessibilityNodeInfo) {
                (item.text ?: item.contentDescription)?.let { labels.add(it.toString()) }
                for (i in 0 until item.childCount) item.getChild(i)?.let(::collect)
            }
            collect(root)
            "${window.title}: ${labels.take(24)}"
        }
        fail("$message. Visible windows: $visible")
    }

    private fun node(label: String): AccessibilityNodeInfo? {
        for (window in automation.windows.sortedByDescending { it.layer }) {
            val root = window.root ?: continue
            val nodes = ArrayDeque<AccessibilityNodeInfo>()
            nodes.add(root)
            while (nodes.isNotEmpty()) {
                val item = nodes.removeFirst()
                if (item.text?.toString() == label || item.contentDescription?.toString() == label) return item
                for (i in 0 until item.childCount) item.getChild(i)?.let(nodes::addLast)
            }
        }
        return null
    }

    private fun see(label: String) = waitUntil("Expected $label") { node(label) != null }
    private fun click(label: String) = waitUntil("Could not activate $label") {
        var item = node(label)
        while (item != null && !item.isClickable) item = item.parent
        item?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun menu() {
        waitUntil("Open menu action is missing") {
            val button = node("Navi button") ?: return@waitUntil false
            val action = button.actionList.singleOrNull { it.label == "Open menu" }
            action != null && button.performAction(action.id)
        }
        see("Screenshot")
    }

    private fun slideFromButton(label: String) {
        fun bounds(name: String) = Rect().also { node(name)!!.getBoundsInScreen(it) }
        val start = bounds("Navi button")
        val downTime = SystemClock.uptimeMillis()
        fun touch(action: Int, at: Rect) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                at.exactCenterX(), at.exactCenterY(), 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        touch(MotionEvent.ACTION_DOWN, start)
        val target = try {
            see("Screenshot")
            bounds(label)
        } catch (failure: Throwable) {
            touch(MotionEvent.ACTION_CANCEL, start)
            throw failure
        }
        touch(MotionEvent.ACTION_MOVE, target)
        touch(MotionEvent.ACTION_UP, target)
    }

    private fun setServices(value: String) {
        if (value.isEmpty() || value == "null") shell("settings delete secure enabled_accessibility_services")
        else shell("settings put secure enabled_accessibility_services $value")
    }


    @Test fun namedActionsWithTalkBack() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("naviTalkBack") == "true" &&
            testDeviceAllowed)
        automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val original = shell("settings get secure enabled_accessibility_services")
        val initial = runBlocking { app.settings.settings.first() }
        val reader = "com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService"
        assumeTrue(shell("pm path com.google.android.marvin.talkback").contains("package:"))
        try {
            runBlocking { app.settings.acceptDisclosure(); app.settings.show(true) }
            val services = original.takeUnless { it == "null" }.orEmpty().split(':').filter(String::isNotBlank)
            // Instrumentation restarts Navi and can leave its already-enabled service unbound.
            if (service in services) {
                setServices(services.filterNot { it == service }.joinToString(":"))
                waitUntil("Navi service did not disconnect") { !app.serviceConnected.value }
            }
            setServices((services + service + reader).distinct().joinToString(":"))
            waitUntil("TalkBack did not enable touch exploration") {
                app.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled
            }
            shell("am start -W --activity-clear-top -n $setup")
            if (initial.position.tucked) click("Tucked Navi button")
            see("Navi button")
            val labels = node("Navi button")!!.actionList.map { it.label?.toString() }
            assertTrue(labels.containsAll(listOf("Back", "Recent apps", "Open menu")))
            val control = node("Navi button")!!
            assertTrue(control.performAction(control.actionList.single { it.label == "Tuck to edge" }.id))
            see("Tucked Navi button")
            val tab = node("Tucked Navi button")!!
            assertTrue(tab.actionList.any { it.label == "Restore button" })
            click("Tucked Navi button")
            see("Floating button")
            menu()
            see("Brightness")
            click("Close")
            waitUntil("Focus did not return to the button") { node("Navi button")?.isAccessibilityFocused == true }
            menu()
            see("Brightness")
            shell("input keyevent KEYCODE_BACK")
            waitUntil("Back did not dismiss the menu and restore focus") {
                node("Close") == null && node("Navi button")?.isAccessibilityFocused == true
            }
        } finally {
            runBlocking { app.settings.move(initial.position); app.settings.show(initial.showButton) }
            setServices(original)
        }
    }

    @Test fun verifySystemMenuAndFailurePaths() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("naviEmulator") == "true" &&
            testDeviceAllowed)
        automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }

        val savedServices = shell("settings get secure enabled_accessibility_services")
        val oldMode = shell("settings get system screen_brightness_mode")
        val oldPermission = Regex("WRITE_SETTINGS: (allow|ignore|deny|default|foreground)").find(
            shell("cmd appops get ${app.packageName} WRITE_SETTINGS"))?.groupValues?.get(1) ?: "default"
        val oldValue = shell("settings get system screen_brightness")
        val initial = runBlocking { app.settings.settings.first() }
        try {
            // Drive the same disclosure flow used by a person. Simulate the Settings switch on this emulator.
            shell("am start -W --activity-clear-top -n $setup")
            if (!initial.consent) {
                click("Enable in Android Settings")
                click("Agree and continue")
                waitUntil("Android Accessibility settings did not open") {
                    automation.rootInActiveWindow?.packageName == "com.android.settings"
                }
            }
            runBlocking { app.settings.show(true) }
            val enabled = savedServices.takeUnless { it == "null" }.orEmpty().split(':').filter { it.isNotBlank() }
            // Starting instrumentation may stop a previously bound service on a review phone.
            if (service in enabled) {
                setServices(enabled.filterNot { it == service }.joinToString(":"))
                waitUntil("Navi service did not disconnect") { !app.serviceConnected.value }
            }
            setServices((enabled + service).distinct().joinToString(":"))
            shell("am start -W --activity-clear-top -n $setup")
            see("Floating button")
            if (initial.position.tucked) click("Tucked Navi button")
            see("Navi button")
            val button = node("Navi button")!!
            assertTrue(button.actionList.map { it.label?.toString() }.containsAll(listOf("Back", "Recent apps", "Open menu")))
            slideFromButton("Brightness")
            see("Display settings")
            shell("input keyevent KEYCODE_BACK")
            waitUntil("Back must close the panel") { node("All controls") == null }
            see("Floating button")

            // With the optional launcher fixture installed this also tests actual package removal.
            val fixture = app.shortcuts.list().firstOrNull { it.packageName == "dev.navi.testshortcut" }
            val unavailable = fixture ?: Favorite("dev.navi.missing", "dev.navi.missing.Main", "Removed app")
            runBlocking { app.settings.editFavorites { listOf(unavailable) } }
            if (fixture != null) assertEquals("Success", shell("pm uninstall --user 0 dev.navi.testshortcut"))
            menu()
            click("Favorite apps")
            click(unavailable.label)
            see("${unavailable.label} is no longer available. Edit favorites to remove or replace it.")
            click("Edit favorites")
            see("Unavailable")
            click("Remove ${unavailable.label}")
            waitUntil("Missing favorite persisted") { runBlocking { app.settings.settings.first().favorites.isEmpty() } }

            val display = DisplayBrightness(app)
            shell("settings put system screen_brightness_mode 0")
            shell("appops set ${app.packageName} WRITE_SETTINGS deny")
            val beforeDeniedChange = shell("settings get system screen_brightness")
            assertEquals(BrightnessState.NeedsAccess, display.read())
            assertNotNull(display.change(25))
            assertEquals(beforeDeniedChange, shell("settings get system screen_brightness"))
            shell("appops set ${app.packageName} WRITE_SETTINGS allow")
            val current = (display.read() as BrightnessState.Manual).level.value
            val delta = if (current >= 230) -25 else 25
            assertNull(display.change(delta))
            assertEquals((current + delta).coerceIn(1, 255), shell("settings get system screen_brightness").toInt())
            shell("settings put system screen_brightness_mode 1")
            assertEquals(BrightnessState.Adaptive, display.read())
            assertNotNull(display.change(25))
            assertEquals("1", shell("settings get system screen_brightness_mode"))

            val floating = node("Navi button")!!
            assertTrue(floating.performAction(floating.actionList.single { it.label == "Hide button" }.id))
            waitUntil("Hide should remove the overlay") { node("Navi button") == null }
            shell("input keyevent KEYCODE_BACK")
            see("Paused")
            click("Show button")
            see("Navi button")
        } finally {
            shell("settings put system screen_brightness_mode 0")
            shell("settings put system screen_brightness $oldValue")
            shell("settings put system screen_brightness_mode $oldMode")
            shell("appops set ${app.packageName} WRITE_SETTINGS $oldPermission")
            runBlocking { app.settings.editFavorites { initial.favorites }; app.settings.move(initial.position); app.settings.show(initial.showButton) }
            setServices(savedServices)
        }
    }
}
