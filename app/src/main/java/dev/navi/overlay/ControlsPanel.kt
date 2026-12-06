package dev.navi.overlay

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.view.*
import android.util.TypedValue
import android.widget.*
import dev.navi.R
import dev.navi.actions.*
import dev.navi.preferences.Favorite
import dev.navi.setup.SetupActivity

/** A small focusable window. System Back and Close always dismiss the entire panel. */
internal class ControlsPanel(
    context: Context, private val shortcuts: AppShortcuts, private val favorites: () -> List<Favorite>,
    private val close: () -> Unit, private val hide: () -> Unit, private val resize: () -> Unit
) : ScrollView(context) {
    private enum class Page(val title: String) { Main("Navi controls"), Media("Media volume"), Brightness("Brightness"), Favorites("Favorite apps") }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val volume = MediaVolume(context)
    private val brightness = DisplayBrightness(context)
    private var page = Page.Main
    private var refreshLevel: (() -> Unit)? = null
    private val tick = object : Runnable {
        override fun run() {
            refreshLevel?.invoke()
            if (isAttachedToWindow && refreshLevel != null) postDelayed(this, 750)
        }
    }

    init {
        val pad = resources.getDimensionPixelSize(R.dimen.panel_padding)
        body.setPadding(pad, context.dp(10), pad, context.dp(10))
        addView(body)
        setBackgroundResource(R.drawable.glass_panel)
        clipToOutline = true
        render(Page.Main)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
        return true
    }

    fun favoritesChanged() { if (page == Page.Favorites) render(page) }

    private fun render(next: Page) {
        page = next
        removeCallbacks(tick)
        refreshLevel = null
        body.removeAllViews()
        scrollTo(0, 0)
        accessibilityPaneTitle = next.title
        val title = TextView(context).apply {
            text = next.title
            textSize = 22f
            setTextColor(context.getColor(R.color.ink))
            setTypeface(typeface, Typeface.BOLD)
            isAccessibilityHeading = true
        }
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val closeIcon = ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
            setImageResource(R.drawable.close)
            imageTintList = android.content.res.ColorStateList.valueOf(context.getColor(R.color.primary))
            contentDescription = "Close"
            tooltipText = "Close"
            setOnClickListener { close() }
        }
        header.addView(closeIcon, context.dp(48), context.dp(48))
        body.addView(header)
        when (next) {
            Page.Main -> {
                row("Media volume", R.drawable.volume) { render(Page.Media) }
                row("Brightness", R.drawable.brightness) { render(Page.Brightness) }
                row("Favorite apps", R.drawable.favorite) { render(Page.Favorites) }
                row("Hide button", R.drawable.hide, hide)
            }
            Page.Media -> mediaPage()
            Page.Brightness -> brightnessPage()
            Page.Favorites -> favoritesPage()
        }
        if (next != Page.Main) row("All controls", R.drawable.back) { render(Page.Main) }
        if (isAttachedToWindow) {
            resize()
            closeIcon.requestFocus()
            if (refreshLevel != null) postDelayed(tick, 750)
        }
    }

    private fun message(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 15f
        setTextColor(context.getColor(R.color.muted))
        setPadding(0, context.dp(6), 0, context.dp(6))
        body.addView(this)
    }

    private fun action(label: String, icon: Int = 0, click: () -> Unit) =
        Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.body_size))
            minHeight = context.dp(48)
            minWidth = 0
            setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
            setTextColor(context.getColor(R.color.primary))
            if (icon != 0) {
                val art = context.getDrawable(icon)?.mutate()
                art?.setTint(context.getColor(R.color.primary))
                setCompoundDrawablesRelativeWithIntrinsicBounds(art, null, null, null)
                compoundDrawablePadding = context.dp(12)
            }
            setOnClickListener { click() }
        }

    private fun row(label: String, icon: Int = 0, click: () -> Unit) {
        body.addView(View(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setBackgroundColor(context.getColor(R.color.line))
        }, -1, 1)
        body.addView(action(label, icon, click))
    }
    private fun feedback(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    private fun stepControls(name: String, read: () -> Level?, label: (Level) -> String, change: (Int) -> String?) {
        val value = message("")
        val steps = LinearLayout(context)
        fun adjust(delta: Int) {
            change(delta)?.let(::feedback)
            refreshLevel?.invoke()
        }
        val lower = action("Lower") { adjust(-1) }
        val raise = action("Raise") { adjust(1) }
        for ((button, desc) in listOf(lower to "Lower", raise to "Raise")) {
            button.contentDescription = "$desc $name"
            button.gravity = Gravity.CENTER
            steps.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
        }
        body.addView(steps)
        refreshLevel = {
            val current = read()
            val description = when {
                current == null -> "$name is unavailable."
                current.fixed || current.max <= current.min -> "${label(current)} · Fixed volume"
                else -> label(current)
            }
            if (value.text != description) value.text = description
            lower.isEnabled = current != null && !current.fixed && current.value > current.min
            raise.isEnabled = current != null && !current.fixed && current.value < current.max
            lower.alpha = if (lower.isEnabled) 1f else .45f
            raise.alpha = if (raise.isEnabled) 1f else .45f
        }
        refreshLevel?.invoke()
    }

    private fun mediaPage() = stepControls("media volume", volume::read, { "${it.value} of ${it.max}" }, volume::change)

    private fun brightnessPage() {
        when (brightness.read()) {
            is BrightnessState.Manual -> stepControls("brightness", { (brightness.read() as? BrightnessState.Manual)?.level },
                { "${it.percent}%" }, { brightness.change(it * 25) })
            BrightnessState.Adaptive -> message("Adaptive brightness is on. Use Display settings to adjust it.")
            BrightnessState.NeedsAccess -> {
                message("Allow Navi to modify system settings to adjust brightness here.")
                row("Allow direct control") { open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))) }
            }
            BrightnessState.Unavailable -> message("Direct brightness control is unavailable on this device.")
        }
        row("Display settings") { open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
    }

    private fun favoritesPage() {
        val saved = favorites()
        if (saved.isEmpty()) message("Choose the apps you want within reach.")
        for (favorite in saved) row(favorite.label) {
            val failure = shortcuts.launch(favorite)
            if (failure == null) close() else {
                render(Page.Favorites)
                val detail = message("")
                body.removeView(detail)
                body.addView(detail, 1)
                detail.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                detail.text = failure
                resize()
            }
        }
        row("Edit favorites") { open(Intent(context, SetupActivity::class.java).setAction(SetupActivity.EDIT_FAVORITES)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    private fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            close()
        } catch (_: ActivityNotFoundException) { feedback("This settings page is unavailable on this device.") }
          catch (_: SecurityException) { feedback("Android could not open this page. Open it from Settings.") }
    }

    override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }
}
