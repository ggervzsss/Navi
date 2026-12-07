package dev.navi.overlay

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
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.navi.R
import dev.navi.actions.AppShortcuts
import dev.navi.actions.BrightnessState
import dev.navi.actions.DisplayBrightness
import dev.navi.actions.Level
import dev.navi.actions.LevelControl
import dev.navi.actions.MediaVolume
import dev.navi.preferences.Favorite
import dev.navi.setup.SetupActivity

internal enum class ControlPage(val title: String, val icon: Int) {
    Media("Media volume", R.drawable.volume), Brightness("Brightness", R.drawable.brightness),
    Favorites("Favorite apps", R.drawable.favorite)
}

/** A small focusable sheet. System Back and Close always dismiss the entire panel. */
@SuppressLint("ViewConstructor")
internal class ControlsPanel(
    context: Context, private val shortcuts: AppShortcuts, private val favorites: () -> List<Favorite>,
    private val page: ControlPage, private val close: () -> Unit, private val allControls: () -> Unit, private val resize: () -> Unit
) : FrameLayout(context) {
    /** Room around the sheet for its shadow. */
    val inset = context.dp(14)
    private val radius = resources.getDimension(R.dimen.panel_radius)
    private val pad = context.dp(16)
    private val ink = context.getColor(R.color.ink)
    private val muted = context.getColor(R.color.muted)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context)
    private val volume = MediaVolume(context)
    private val brightness = DisplayBrightness(context)
    private var refreshLevel: (() -> Unit)? = null
    private val tick = object : Runnable {
        override fun run() {
            refreshLevel?.invoke()
            if (isAttachedToWindow && refreshLevel != null) postDelayed(this, 750)
        }
    }

    init {
        background = GlassSheet(resources.displayMetrics.density, radius, inset.toFloat())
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

    fun favoritesChanged() { if (page == ControlPage.Favorites) render() }

    private fun pressed(shape: Int, corner: Float = 0f) = RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null,
        GradientDrawable().apply { this.shape = shape; cornerRadius = corner; setColor(Color.WHITE) })

    private fun iconButton(icon: Int, label: String, click: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(Glass.INK)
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
            ControlPage.Media -> slider("Media volume level", volume) { it.value.toString() }
            ControlPage.Brightness -> brightnessPage()
            ControlPage.Favorites -> favoritesPage()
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

    private fun slider(name: String, control: LevelControl, describe: (Level) -> String) {
        lateinit var view: LevelSlider
        val status = message("")
        fun refresh() {
            val current = control.read()
            view.level = current
            val note = when {
                current == null -> "${page.title} is unavailable."
                current.fixed || current.max <= current.min -> "This device has a fixed volume."
                else -> ""
            }
            if (status.text != note) {
                status.text = note
                status.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
                if (isAttachedToWindow) resize()
            }
        }
        view = LevelSlider(context, false, page.icon, name, describe) { value ->
            control.set(value)?.let(::feedback)
            refresh()
        }
        body.addView(view, body.indexOfChild(status), LinearLayout.LayoutParams(-1, context.dp(56)).apply {
            topMargin = context.dp(4)
            bottomMargin = context.dp(8)
        })
        status.visibility = View.GONE
        refreshLevel = ::refresh
        refresh()
    }

    private fun brightnessPage() {
        when (brightness.read()) {
            is BrightnessState.Manual -> slider("Brightness level", brightness.level) { "${it.percent}%" }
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
                render()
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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (refreshLevel != null) postDelayed(tick, 750)
    }

    override fun onDetachedFromWindow() { removeCallbacks(tick); animate().cancel(); super.onDetachedFromWindow() }
}
