package dev.navi

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.ComponentName
import android.view.accessibility.AccessibilityManager
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.navi.actions.*
import dev.navi.overlay.MenuSlots
import dev.navi.overlay.NavigationAccessibilityService
import dev.navi.setup.SetupActivity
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
                // The release can stay active alongside the test build on a review phone.
                if (item.text?.toString() == label || item.contentDescription?.toString() == label) {
                    if (label != "Navi button" || item.packageName == app.packageName) return item
                }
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
        see("Close")
    }

    private fun expectMenuActions(vararg expected: NaviAction) {
        waitUntil("Expected only ${expected.map { it.label }} in the menu") {
            val root = automation.windows.firstOrNull { it.title == "Navi controls" }?.root ?: return@waitUntil false
            allMenuActions.all { action ->
                if (action == NaviAction.Microphone) {
                    return@all (node("Mute microphone") != null || node("Unmute microphone") != null ||
                        node("Microphone unavailable") != null) == (action in expected)
                }
                val shown = root.findAccessibilityNodeInfosByText(action.label).any {
                    it.contentDescription == action.label && it.isVisibleToUser
                }
                shown == (action in expected)
            }
        }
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
            runBlocking { app.settings.acceptDisclosure(); app.settings.show(true); app.settings.setMenuActions(defaultMenuActions) }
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
            runBlocking { app.settings.move(initial.position); app.settings.show(initial.showButton); app.settings.setMenu(initial.menuActions, initial.menuLayout) }
            setServices(original)
        }
    }

    @Test fun expandedMenuAndRemappedGesturesOverSettings() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(testDeviceAllowed && (args.getString("naviEmulator") == "true" ||
            args.getString("naviPhoneReview") == "true"))
        automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val savedServices = shell("settings get secure enabled_accessibility_services")
        val services = savedServices.takeUnless { it == "null" }.orEmpty().split(':').filter(String::isNotBlank)
        val initial = runBlocking { app.settings.settings.first() }
        fun displaySettings() { shell("am start -W -a android.settings.DISPLAY_SETTINGS") }
        fun foreground() = shell("dumpsys activity activities").lineSequence()
            .firstOrNull { it.contains("mResumedActivity:") || it.contains("topResumedActivity=") }.orEmpty()
        fun buttonCenter(): String {
            val rect = Rect()
            // The window list can lag an activity launch, so wait for the button's node.
            see("Navi button")
            node("Navi button")!!.getBoundsInScreen(rect)
            return "${rect.centerX()} ${rect.centerY()}"
        }
        try {
            if (service in services) {
                setServices(services.filterNot { it == service }.joinToString(":"))
                waitUntil("Navi service did not disconnect") { !app.serviceConnected.value }
            }
            runBlocking {
                app.settings.acceptDisclosure()
                app.settings.setMenuActions(defaultMenuActions)
                app.settings.show(true)
                app.settings.move(initial.position.copy(tucked = false))
                Gesture.entries.forEach { app.settings.assign(it, it.default) }
            }
            setServices((services + service).distinct().joinToString(":"))
            waitUntil("Navi debug overlay did not appear") { app.buttonVisible.value }
            shell("am start -W --activity-clear-top -a android.settings.SETTINGS")
            displaySettings()
            val underlying = foreground()
            assertTrue(underlying.contains("com.android.settings"))
            val center = buttonCenter()
            shell("input swipe $center $center 900")
            expectMenuActions(*defaultMenuActions.toTypedArray())
            shell("input keyevent KEYCODE_BACK")
            waitUntil("Back should close only the menu") { node("Screenshot") == null && foreground() == underlying }

            val layout = MenuSlots.move(MenuSlots.defaults, NaviAction.Volume, 7)
            runBlocking { app.settings.setMenuLayout(layout) }
            fun verifyLayout(right: Boolean, landscape: Boolean = false) {
                menu()
                expectMenuActions(*defaultMenuActions.toTypedArray())
                fun bounds(label: String) = Rect().also { node(label)!!.getBoundsInScreen(it) }
                if (landscape) {
                    val window = automation.windows.first { it.title == "Navi controls" }
                    val menuBounds = Rect().also(window::getBoundsInScreen)
                    assertTrue("Expected a landscape control window", menuBounds.width() > menuBounds.height())
                }
                val volume = bounds("Media volume")
                val hub = bounds("Close")
                assertTrue(kotlin.math.abs(hub.centerY() - volume.centerY()) <= 1)
                assertEquals(right, volume.centerX() < hub.centerX())
                val rects = defaultMenuActions.map { bounds(it.label) }
                for ((index, rect) in rects.withIndex()) {
                    assertFalse(Rect.intersects(hub, rect))
                    assertTrue(rects.drop(index + 1).none { Rect.intersects(it, rect) })
                }
                shell("input keyevent KEYCODE_BACK")
                waitUntil("Layout preview should dismiss") { node("Screenshot") == null }
            }
            verifyLayout(initial.position.right)
            val buttonBounds = Rect().also { node("Navi button")!!.getBoundsInScreen(it) }
            val displayBounds = Rect().also { automation.rootInActiveWindow!!.getBoundsInScreen(it) }
            val targetX = if (initial.position.right) displayBounds.width() / 4 else displayBounds.width() * 3 / 4
            val nearTop = displayBounds.top + buttonBounds.height() / 2
            shell("input swipe ${buttonBounds.centerX()} ${buttonBounds.centerY()} $targetX $nearTop 450")
            waitUntil("Dragging should switch dock edges") {
                runBlocking { app.settings.settings.first().position.right != initial.position.right }
            }
            verifyLayout(!initial.position.right)
            if (args.getString("naviRotate") == "true") {
                val originalOrientation = app.resources.configuration.orientation
                val savedRotation = shell("settings get system user_rotation").toInt()
                val autoRotate = shell("settings get system accelerometer_rotation") == "1"
                try {
                    shell("wm user-rotation lock 1")
                    waitUntil("Display did not rotate to landscape") {
                        app.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE &&
                            node("Navi button") != null
                    }
                    verifyLayout(!initial.position.right, landscape = true)
                } finally {
                    shell("wm user-rotation lock $savedRotation")
                    if (autoRotate) shell("wm user-rotation free")
                }
                waitUntil("Display should return to its initial orientation") {
                    app.resources.configuration.orientation == originalOrientation && node("Navi button") != null
                }
                // The overlay is recreated during rotation. Wait for the replacement window to receive input.
                automation.waitForIdle(600, 8000)
            }
            runBlocking { app.settings.move(initial.position.copy(tucked = false)) }
            waitUntil("Button should return to its initial placement") { buttonCenter() == center }
            slideFromButton("Media volume")
            see("Media volume level")
            click("All controls")
            see("Lock screen")
            shell("input keyevent KEYCODE_BACK")
            waitUntil("Menu should close") { node("Screenshot") == null }
            assertEquals(underlying, foreground())
            menu()
            click("Back")
            waitUntil("Menu Back should navigate in Settings") { foreground() != underlying }

            displaySettings()
            menu()
            click("Recent apps")
            waitUntil("Recent apps should open over Settings") {
                foreground().let { it.isNotBlank() && !it.contains("com.android.settings") }
            }
            // A launch that lands while Recents is still opening is left behind it, so wait for Recents to settle.
            waitUntil("Recent apps should take input focus") {
                automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused &&
                    it.root?.packageName?.toString() != "com.android.settings" }
            }

            displaySettings()
            runBlocking { app.settings.setMenuActions(listOf(NaviAction.Volume)) }
            menu()
            expectMenuActions(NaviAction.Volume)
            click("Media volume")
            see("Media volume level")
            click("All controls")
            expectMenuActions(NaviAction.Volume)
            runBlocking { app.settings.setMenuActions(listOf(NaviAction.Back, NaviAction.Brightness)) }
            expectMenuActions(NaviAction.Back, NaviAction.Brightness)
            shell("input keyevent KEYCODE_BACK")
            waitUntil("Filtered menu should close") { node("Close") == null }

            runBlocking {
                // Direct gestures still work when their actions are hidden from the menu.
                app.settings.assign(Gesture.SingleTap, NaviAction.Volume)
                app.settings.assign(Gesture.DoubleTap, NaviAction.Apps)
                app.settings.assign(Gesture.Hold, NaviAction.Power)
            }
            displaySettings()
            waitUntil("Accessibility labels should reflect the new actions") {
                node("Navi button")?.actionList?.map { it.label?.toString() }?.containsAll(
                    listOf("Media volume", "Apps", "Power")) == true
            }
            shell("input tap $center")
            see("Media volume level")
            click("Close")
            waitUntil("Volume panel should close") { node("Media volume level") == null }
            // Starting two shell input processes can exceed the double-tap window on a phone.
            val bounds = Rect().also { node("Navi button")!!.getBoundsInScreen(it) }
            repeat(2) {
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                        bounds.exactCenterX(), bounds.exactCenterY(), 0)
                    try {
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(automation.injectInputEvent(event, false))
                    } finally { event.recycle() }
                    SystemClock.sleep(20)
                }
            }
            see("Choose apps")
            click("Close")
            shell("input swipe $center $center 900")
            waitUntil("Power should open Android’s power menu") {
                automation.windows.any { it.root?.packageName == "com.android.systemui" &&
                    (it.isFocused || it.isActive) } ||
                    node("Power off") != null || node("Restart") != null
            }
            shell("input keyevent KEYCODE_BACK")
            displaySettings()
            if (Build.MODEL.contains("sdk_gphone")) {
                runBlocking {
                    app.settings.setMenuActions(defaultMenuActions)
                    app.settings.assign(Gesture.SingleTap, NaviAction.OpenMenu)
                }
                menu()
                click("Lock screen")
                waitUntil("Screen should turn off") { shell("dumpsys power").contains("mWakefulness=Asleep") }
                shell("input keyevent KEYCODE_WAKEUP")
                shell("wm dismiss-keyguard")
                waitUntil("Overlay should return after unlocking") { app.buttonVisible.value }
            }
        } finally {
            runBlocking {
                app.settings.setMenu(initial.menuActions, initial.menuLayout)
                initial.gestures.forEach { (gesture, action) -> app.settings.assign(gesture, action) }
                app.settings.move(initial.position)
                app.settings.show(initial.showButton)
            }
            setServices(savedServices)
        }
    }

    @Test fun microphoneTracksExternalChangesAndDismissesOverSettings() {
        // This test changes global input mute. Keep it on disposable emulators.
        assumeTrue(Build.MODEL.contains("sdk_gphone") &&
            InstrumentationRegistry.getArguments().getString("naviEmulator") == "true")
        automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val audio = app.getSystemService(AudioManager::class.java)
        val muted = audio.isMicrophoneMute
        val original = shell("settings get secure enabled_accessibility_services")
        val enabled = original.takeUnless { it == "null" }.orEmpty().split(':').filter { it.isNotBlank() }
        val initial = runBlocking { app.settings.settings.first() }
        try {
            runBlocking {
                app.settings.acceptDisclosure()
                app.settings.show(true)
                app.settings.assign(Gesture.Hold, NaviAction.OpenMenu)
                app.settings.setMenu(allMenuActions, emptyMap())
            }
            audio.isMicrophoneMute = false
            setServices((enabled + service).distinct().joinToString(":"))
            shell("am start -W -a android.settings.DISPLAY_SETTINGS")
            menu()
            expectMenuActions(*allMenuActions.toTypedArray())
            see("Mute microphone")
            audio.isMicrophoneMute = true
            see("Unmute microphone")
            audio.isMicrophoneMute = false
            see("Mute microphone")
            click("Mute microphone")
            waitUntil("Mute should dismiss the menu and keep Settings open") {
                audio.isMicrophoneMute && node("Close") == null &&
                    automation.rootInActiveWindow?.packageName == "com.android.settings"
            }
            see("Navi button, microphone muted")
            audio.isMicrophoneMute = false
            see("Navi button")
            menu()
            audio.isMicrophoneMute = true
            click("Unmute microphone")
            waitUntil("Unmute should clear the indicator") {
                !audio.isMicrophoneMute && node("Navi button") != null && node("Close") == null
            }
        } finally {
            audio.isMicrophoneMute = muted
            setServices(original)
            runBlocking {
                app.settings.setMenu(initial.menuActions, initial.menuLayout)
                app.settings.assign(Gesture.Hold, initial.gestures.getValue(Gesture.Hold))
                app.settings.show(initial.showButton)
            }
        }
    }

    @Test fun directShortcutsLaunchAndDismissWithoutOpeningThePanel() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(testDeviceAllowed && (args.getString("naviEmulator") == "true" ||
            args.getString("naviPhoneReview") == "true"))
        automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val original = shell("settings get secure enabled_accessibility_services")
        val enabled = original.takeUnless { it == "null" }.orEmpty().split(':').filter { it.isNotBlank() }
        val initial = runBlocking { app.settings.settings.first() }
        val settings = app.launcher.list().first { it.packageName == "com.android.settings" }
        val missing = AppShortcut("dev.navi.missing", "dev.navi.missing.Main", "Removed app")
        fun openSetup() {
            shell("am start -W --activity-clear-top -n $setup")
            see("Floating button")
        }
        fun expectDestination(pkg: String) = waitUntil("Expected $pkg with the menu dismissed") {
            node("Close") == null && node("All controls") == null &&
                automation.rootInActiveWindow?.packageName == pkg
        }
        try {
            if (service in enabled) {
                setServices(enabled.filterNot { it == service }.joinToString(":"))
                waitUntil("Navi service did not disconnect") { !app.serviceConnected.value }
            }
            runBlocking {
                app.settings.acceptDisclosure()
                app.settings.show(true)
                app.settings.move(initial.position.copy(tucked = false))
                app.settings.assign(Gesture.Hold, NaviAction.OpenMenu)
                app.settings.setMenu(listOf(NaviAction.Apps, NaviAction.Screenshot, missing, settings), emptyMap())
            }
            setServices((enabled + service).distinct().joinToString(":"))
            openSetup()
            menu()
            click(missing.label)
            expectDestination(app.packageName)
            menu()
            click(settings.label)
            expectDestination(settings.packageName)
            openSetup()
            slideFromButton(settings.label)
            expectDestination(settings.packageName)
        } finally {
            setServices(original)
            runBlocking {
                app.settings.setMenu(initial.menuActions, initial.menuLayout)
                app.settings.assign(Gesture.Hold, initial.gestures.getValue(Gesture.Hold))
                app.settings.move(initial.position)
                app.settings.show(initial.showButton)
            }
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
            runBlocking { app.settings.show(true); app.settings.setMenuActions(defaultMenuActions) }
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
            val fixture = app.launcher.list().firstOrNull { it.packageName == "dev.navi.testshortcut" }
            val unavailable = fixture ?: AppShortcut("dev.navi.missing", "dev.navi.missing.Main", "Removed app")
            runBlocking { app.settings.editApps { listOf(unavailable) } }
            if (fixture != null) assertEquals("Success", shell("pm uninstall --user 0 dev.navi.testshortcut"))
            menu()
            click("Apps")
            click(unavailable.label)
            see("${unavailable.label} is no longer available. Choose apps to remove or replace it.")
            click("Choose apps")
            see("Unavailable")
            click("Remove ${unavailable.label}")
            waitUntil("Missing app persisted") { runBlocking { app.settings.settings.first().apps.isEmpty() } }

            val display = DisplayBrightness(app)
            shell("settings put system screen_brightness_mode 0")
            shell("appops set ${app.packageName} WRITE_SETTINGS deny")
            val beforeDeniedChange = shell("settings get system screen_brightness")
            assertEquals(BrightnessState.NeedsAccess(adaptive = false), display.read())
            assertNotNull(display.change(25))
            assertEquals(beforeDeniedChange, shell("settings get system screen_brightness"))
            shell("appops set ${app.packageName} WRITE_SETTINGS allow")
            val current = (display.read() as BrightnessState.Direct).level.value
            val delta = if (current >= 230) -25 else 25
            assertNull(display.change(delta))
            assertEquals((current + delta).coerceIn(1, 255), shell("settings get system screen_brightness").toInt())
            // The panel's switch turns adaptive brightness on and off. Levels stay adjustable in adaptive mode.
            assertNull(display.setAdaptive(true))
            assertEquals("1", shell("settings get system screen_brightness_mode"))
            assertEquals(true, (display.read() as BrightnessState.Direct).adaptive)
            assertNull(display.setAdaptive(false))
            assertEquals("0", shell("settings get system screen_brightness_mode"))
            shell("appops set ${app.packageName} WRITE_SETTINGS deny")
            assertNotNull(display.setAdaptive(true))
            assertEquals("0", shell("settings get system screen_brightness_mode"))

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
            runBlocking { app.settings.setMenu(initial.menuActions, initial.menuLayout); app.settings.editApps { initial.apps }; app.settings.move(initial.position); app.settings.show(initial.showButton) }
            setServices(savedServices)
        }
    }
}
