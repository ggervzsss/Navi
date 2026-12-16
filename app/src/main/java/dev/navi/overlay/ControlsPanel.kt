package dev.navi.overlay

import kotlinx.coroutines.*
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import androidx.core.net.toUri
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import dev.navi.R
import dev.navi.actions.AppLauncher
import dev.navi.actions.BrightnessState
import dev.navi.actions.DisplayBrightness
import dev.navi.actions.Level
import dev.navi.actions.LevelControl
import dev.navi.actions.MediaVolume
import dev.navi.preferences.AppShortcut
import dev.navi.setup.SetupActivity

internal enum class ControlPage(val title: String, val icon: Int) {
    Media("Media volume", R.drawable.volume), Brightness("Brightness", R.drawable.brightness),
    Apps("Apps", R.drawable.apps)
}

// App icons share one row of four, like a launcher's grid.
private const val APP_COLUMNS = 4

/** A small focusable sheet. System Back and Close always dismiss the entire panel. */
@SuppressLint("ViewConstructor")
internal class ControlsPanel(
    context: Context, private val launcher: AppLauncher, private val apps: () -> List<AppShortcut>,
    private val page: ControlPage, private val close: () -> Unit, private val allControls: () -> Unit, private val resize: () -> Unit
) : FrameLayout(context) {
    /** Room around the sheet for its shadow. */
    val inset = context.dp(14)
    private val radius = resources.getDimension(R.dimen.panel_radius)
    private val density = resources.displayMetrics.density
    private val pad = context.dp(16)
    private val ink = context.getColor(R.color.ink)
    private val muted = context.getColor(R.color.muted)
    private val tile = context.getColor(R.color.switch_track)
    private val edge = context.getColor(R.color.line)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context)
    private val volume = MediaVolume(context)
    private val brightness = DisplayBrightness(context)
    // The first render can request shortcut icons before the panel is attached.
    private val iconLoads = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val iconWorker = Dispatchers.IO.limitedParallelism(1)
    private var refreshLevel: (() -> Unit)? = null
    private val tick = object : Runnable {
        override fun run() {
            refreshLevel?.invoke()
            if (isAttachedToWindow && refreshLevel != null) postDelayed(this, 750)
        }
    }

    init {
        background = GlassSheet(context, radius, inset.toFloat())
        body.setPadding(pad, context.dp(8), pad, context.dp(12))
        scroll.addView(body)
        scroll.isVerticalScrollBarEnabled = false
        scroll.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        scroll.clipToOutline = true
        addView(scroll, LayoutParams(-1, -2).apply { setMargins(inset, inset, inset, inset) })
        render()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
        return true
    }

    fun appsChanged() { if (page == ControlPage.Apps) render() }

    private fun pressed(shape: Int, corner: Float = 0f) = RippleDrawable(ColorStateList.valueOf(tile), null,
        GradientDrawable().apply { this.shape = shape; cornerRadius = corner; setColor(Color.WHITE) })

    private fun iconButton(icon: Int, label: String, click: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(ink)
        background = pressed(GradientDrawable.OVAL)
        contentDescription = label
        tooltipText = label
        setOnClickListener { click() }
    }

    private fun render() {
        removeCallbacks(tick)
        refreshLevel = null
        body.removeAllViews()
        scroll.scrollTo(0, 0)
        accessibilityPaneTitle = page.title
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        // The header's buttons hang into the padding so their icons align with the content edge.
        header.addView(iconButton(R.drawable.back, "All controls", allControls), LinearLayout.LayoutParams(context.dp(48), context.dp(48)).apply {
            marginStart = -context.dp(12)
        })
        header.addView(TextView(context).apply {
            text = page.title
            textSize = 17f
            typeface = medium
            setTextColor(ink)
            isAccessibilityHeading = true
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val closeIcon = iconButton(R.drawable.close, "Close", close)
        header.addView(closeIcon, LinearLayout.LayoutParams(context.dp(48), context.dp(48)).apply { marginEnd = -context.dp(12) })
        body.addView(header)
        when (page) {
            ControlPage.Media -> levelControls("Media volume", volume) { it.value.toString() }
            ControlPage.Brightness -> brightnessPage()
            ControlPage.Apps -> appsPage()
        }
        if (isAttachedToWindow) {
            resize()
            closeIcon.requestFocus()
            if (refreshLevel != null) postDelayed(tick, 750)
        }
    }

    private fun message(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setLineSpacing(0f, 1.15f)
        setTextColor(muted)
        setPadding(0, context.dp(4), 0, context.dp(8))
        body.addView(this)
    }

    /** A navigation row. Every row in every panel has the same height, type and chevron. */
    private fun row(label: String, click: () -> Unit) {
        body.addView(TextView(context).apply {
            text = label
            textSize = 16f
            setTextColor(ink)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            minHeight = context.dp(52)
            // The press state bleeds to the sheet's edges while the text stays on the content edge.
            setPadding(pad, 0, pad, 0)
            background = pressed(GradientDrawable.RECTANGLE, context.dp(14).toFloat())
            val chevron = context.getDrawable(R.drawable.forward)?.mutate()
            chevron?.setTint(muted)
            chevron?.setBounds(0, 0, context.dp(18), context.dp(18))
            setCompoundDrawablesRelative(null, null, chevron, null)
            isClickable = true
            isFocusable = true
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(-1, -2).apply { marginStart = -pad; marginEnd = -pad })
    }

    private fun feedback(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    /** A round frosted button that moves a level one step. */
    private fun stepper(icon: Int, label: String, step: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(ink)
        background = RippleDrawable(ColorStateList.valueOf(tile), GlassTile(density, fill = tile, stroke = edge),
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) })
        contentDescription = label
        tooltipText = label
        setOnClickListener {
            step()
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /**
     * The slider with a decrease and an increase button on either side. Each tap moves one step:
     * one volume level, or a tenth of the brightness range. [after] runs after every change.
     */
    private fun levelControls(name: String, control: LevelControl, after: () -> Unit = {}, describe: (Level) -> String) {
        lateinit var view: LevelSlider
        lateinit var lower: ImageButton
        lateinit var raise: ImageButton
        val status = message("")
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        fun refresh() {
            val current = control.read()
            view.level = current
            val adjustable = current?.adjustable == true
            lower.isEnabled = adjustable && current.value > current.min
            raise.isEnabled = adjustable && current.value < current.max
            lower.alpha = if (lower.isEnabled) 1f else .38f
            raise.alpha = if (raise.isEnabled) 1f else .38f
            val note = when {
                current == null -> "$name is unavailable."
                !adjustable -> "This device has a fixed volume."
                else -> ""
            }
            if (status.text != note) {
                status.text = note
                status.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
                if (isAttachedToWindow) resize()
            }
        }
        fun apply(value: Int) {
            control.set(value)?.let(::feedback)
            after()
            refresh()
        }
        fun step(direction: Int) { control.read()?.let { apply(it.stepped(direction)) } }
        view = LevelSlider(context, false, page.icon, "$name level", describe, ::apply)
        lower = stepper(R.drawable.remove, "Decrease ${name.lowercase()}") { step(-1) }
        raise = stepper(R.drawable.plus, "Increase ${name.lowercase()}") { step(1) }
        val button = context.dp(48)
        row.addView(lower, LinearLayout.LayoutParams(button, button))
        row.addView(view, LinearLayout.LayoutParams(0, context.dp(56), 1f).apply {
            marginStart = context.dp(8)
            marginEnd = context.dp(8)
        })
        row.addView(raise, LinearLayout.LayoutParams(button, button))
        body.addView(row, body.indexOfChild(status), LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = context.dp(4)
            bottomMargin = context.dp(8)
        })
        status.visibility = View.GONE
        refreshLevel = ::refresh
        refresh()
    }

    /** A frosted switch: a clear track when off, a silver track when on. */
    private fun glassSwitch(label: String) = Switch(context).apply {
        text = label
        textSize = 16f
        setTextColor(ink)
        minHeight = context.dp(52)
        showText = false
        val thumbSize = context.dp(22)
        val checked = intArrayOf(android.R.attr.state_checked)
        fun thumb(color: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setSize(thumbSize, thumbSize)
            setStroke(context.dp(3), Color.TRANSPARENT)
        }
        thumbDrawable = StateListDrawable().apply {
            addState(checked, thumb(context.getColor(R.color.on_primary)))
            addState(intArrayOf(), thumb(ink))
        }
        trackDrawable = StateListDrawable().apply {
            addState(checked, GradientDrawable().apply {
                cornerRadius = thumbSize.toFloat()
                colors = intArrayOf(ink, context.getColor(R.color.primary))
                orientation = GradientDrawable.Orientation.TL_BR
            })
            addState(intArrayOf(), GlassTile(density, thumbSize.toFloat(), tile, edge))
        }
        thumbTintList = null
        trackTintList = null
        switchMinWidth = context.dp(48)
    }

    private fun brightnessPage() {
        when (val state = brightness.read()) {
            is BrightnessState.Direct -> {
                val adaptive = glassSwitch("Adaptive brightness")
                val hint = TextView(context)
                fun sync() {
                    val now = brightness.read()
                    // A grant revoked or a mode the panel cannot show rebuilds the page.
                    if (now !is BrightnessState.Direct) return render()
                    adaptive.isChecked = now.adaptive
                    val text = if (now.adaptive) "Android adjusts from this level as the light changes." else ""
                    val shown = if (text.isEmpty()) View.GONE else View.VISIBLE
                    if (hint.text != text || hint.visibility != shown) {
                        hint.text = text
                        hint.visibility = shown
                        if (isAttachedToWindow) resize()
                    }
                }
                levelControls("Brightness", brightness.level, ::sync) { "${it.percent}%" }
                val level = refreshLevel
                refreshLevel = { level?.invoke(); sync() }
                hint.apply {
                    textSize = 13f
                    setTextColor(muted)
                    setPadding(0, 0, 0, context.dp(4))
                }
                body.addView(hint)
                adaptive.setOnClickListener {
                    brightness.setAdaptive(adaptive.isChecked)?.let(::feedback)
                    refreshLevel?.invoke()
                }
                body.addView(adaptive, LinearLayout.LayoutParams(-1, -2))
                adaptive.isChecked = state.adaptive
                sync()
            }
            is BrightnessState.NeedsAccess -> {
                message("Allow Navi to modify system settings to adjust brightness and adaptive brightness here.")
                row("Allow direct control") { open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${context.packageName}".toUri())) }
            }
            BrightnessState.Unavailable -> message("Direct brightness control is unavailable on this device.")
        }
        row("Display settings") { open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
    }

    private fun appsPage() {
        val saved = apps()
        if (saved.isEmpty()) message("Choose the apps you want within reach. They appear here as icons.")
        val iconSize = context.dp(48)
        var line: LinearLayout? = null
        for ((index, app) in saved.withIndex()) {
            if (index % APP_COLUMNS == 0) line = LinearLayout(context).also {
                body.addView(it, LinearLayout.LayoutParams(-1, -2).apply { marginStart = -context.dp(6); marginEnd = -context.dp(6) })
            }
            line?.addView(appCell(app, iconSize), LinearLayout.LayoutParams(0, -2, 1f))
        }
        // A partly filled last line keeps its icons in the grid's columns.
        line?.let { while (it.childCount < APP_COLUMNS) it.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
        if (saved.isNotEmpty()) body.addView(View(context), LinearLayout.LayoutParams(-1, context.dp(6)))
        row("Choose apps") { open(Intent(context, SetupActivity::class.java).setAction(SetupActivity.CHOOSE_APPS)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    /** An app's icon with its name below. Icons are drawn off the main thread and cached while the panel is open. */
    private fun appCell(app: AppShortcut, iconSize: Int) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(context.dp(2), context.dp(8), context.dp(2), context.dp(6))
        background = pressed(GradientDrawable.RECTANGLE, context.dp(16).toFloat())
        contentDescription = app.label
        isClickable = true
        isFocusable = true
        val icon = ImageView(context).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            // A frosted placeholder holds the icon's place until it is drawn.
            launcher.cachedIcon(app, iconSize)?.let(::setImageBitmap) ?: run { background = GlassTile(density, context.dp(14).toFloat(), tile, edge) }
        }
        addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))
        if (icon.drawable == null) iconLoads.launch {
            val bitmap = withContext(iconWorker) { launcher.icon(app, iconSize) }
            if (bitmap != null) { icon.background = null; icon.setImageBitmap(bitmap) } else icon.alpha = .38f
        }
        addView(TextView(context).apply {
            text = app.label
            textSize = 12f
            setTextColor(ink)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(0, context.dp(6), 0, 0)
        }, LinearLayout.LayoutParams(-1, -2))
        setOnClickListener {
            val failure = launcher.launch(app)
            if (failure == null) close() else {
                render()
                val detail = message("")
                body.removeView(detail)
                body.addView(detail, 1)
                detail.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                detail.text = failure
                resize()
            }
        }
    }

    private fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            close()
        } catch (_: ActivityNotFoundException) { feedback("This settings page is unavailable on this device.") }
          catch (_: SecurityException) { feedback("Android could not open this page. Open it from Settings.") }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (refreshLevel != null) postDelayed(tick, 750)
    }

    override fun onDetachedFromWindow() {
        iconLoads.cancel()
        if (page == ControlPage.Apps) launcher.clearIcons()
        removeCallbacks(tick)
        animate().cancel()
        super.onDetachedFromWindow()
    }
}
