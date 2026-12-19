package dev.navi.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import dev.navi.actions.AppShortcut

/** Each app gets one full-width touch and accessibility target. The app name remains readable by
 * TalkBack even when a small display needs an ellipsis. */
@SuppressLint("ViewConstructor")
internal class RecentAppsList(context: Context, apps: List<Pair<AppShortcut, Bitmap>>,
    choose: (AppShortcut) -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val entries = apps.map { it.first }
    private var highlighted = -1
    val selection get() = entries.getOrNull(highlighted)

    init {
        orientation = VERTICAL
        setPadding(0, context.dp(5), 0, context.dp(5))
        background = GlassSheet(context, 25f * density, sheet = intArrayOf(0x85646160.toInt(), 0x89302F30.toInt()))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        for ((app, bitmap) in apps) {
            val row = Button(context, null, 0).apply {
                text = app.label
                isAllCaps = false
                isFocusable = true
                gravity = Gravity.CENTER_VERTICAL
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Glass.INK)
                setShadowLayer(2f * density, 0f, density, Glass.SHADOW)
                val icon = BitmapDrawable(resources, bitmap)
                setCompoundDrawablesRelative(icon, null, null, null)
                background = StateListDrawable().apply {
                    for (state in listOf(android.R.attr.state_pressed, android.R.attr.state_activated, android.R.attr.state_focused)) {
                        addState(intArrayOf(state), GlassTile(density, fill = Glass.TRACK, stroke = Glass.RIM_SOFT))
                    }
                }
                setOnClickListener { choose(app) }
            }
            addView(row, LayoutParams(-1, context.dp(52)).apply {
                leftMargin = context.dp(4)
                rightMargin = leftMargin
            })
        }
    }

    fun place(bounds: RecentBounds?) {
        visibility = if (bounds != null) VISIBLE else INVISIBLE
        if (bounds == null) return
        val narrow = bounds.width < context.dp(126)
        val size = context.dp(if (narrow) 28 else 32)
        val pad = context.dp(if (narrow) 3 else 7)
        for (i in entries.indices) {
            val row = getChildAt(i) as Button
            row.visibility = if (i < bounds.count) VISIBLE else GONE
            val icon = row.compoundDrawablesRelative[0]!!
            if (icon.bounds.width() != size) {
                row.setPadding(pad, 0, pad, 0)
                row.textSize = if (narrow) 12f else 14f
                row.compoundDrawablePadding = context.dp(if (narrow) 5 else 9)
                icon.setBounds(0, 0, size, size)
                row.setCompoundDrawablesRelative(icon, null, null, null)
            }
        }
        measure(MeasureSpec.makeMeasureSpec(bounds.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(bounds.height, MeasureSpec.EXACTLY))
        layout(bounds.left, bounds.top, bounds.left + bounds.width, bounds.top + bounds.height)
    }

    fun aim(x: Float, y: Float) {
        val next = if (isShown && x >= left && x < right) entries.indices.firstOrNull {
            val row = getChildAt(it)
            row.visibility == VISIBLE && y >= top + row.top && y < top + row.bottom
        } ?: -1 else -1
        if (next == highlighted) return
        getChildAt(highlighted)?.isActivated = false
        highlighted = next
        getChildAt(next)?.isActivated = true
    }
}
