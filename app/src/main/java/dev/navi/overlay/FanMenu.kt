package dev.navi.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.graphics.withSave
import dev.navi.R
import dev.navi.actions.DisplayBrightness
import dev.navi.actions.Level
import dev.navi.actions.LevelControl
import dev.navi.actions.MediaVolume
import dev.navi.actions.NaviAction
import dev.navi.actions.AppLauncher
import dev.navi.actions.AppShortcut
import dev.navi.actions.MenuItem
import dev.navi.actions.recentApps
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

// Resting on a level control this long turns the slide into a scrub.
private const val DWELL_MS = 450L
private const val SCRUB_ALPHA = .28f

/** The button keeps the original pointer stream. Taps and accessibility clicks use the same targets. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility") // Created by the overlay controller with a live anchor.
internal class FanMenu(
    context: Context, private val anchor: NaviButton, private val right: Boolean, actions: List<MenuItem>, positions: Map<MenuItem, Int>,
    private val launcher: AppLauncher, private val showRecents: Boolean, private val chooseRecent: (AppShortcut) -> Unit,
    private val choose: (MenuItem, Boolean) -> Unit, private val close: () -> Unit
) : FrameLayout(context) {
    var positions = positions
        set(value) {
            if (field == value) return
            field = value
            positionsDirty = true
            highlight(null)
            requestLayout()
        }
    private var positionsDirty = true
    private var lastAnchorX = 0
    private var lastAnchorY = 0
    private var fittedPositions = emptyMap<MenuItem, MenuPoint>()
    private val density = resources.displayMetrics.density
    private val diameter = context.dp(52)
    private val traceGap = 5f * density
    private val hubRadius get() = hub.width * 24f / 56f
    private val origin = IntArray(2)
    private val anchorOrigin = IntArray(2)
    private val targets = mutableMapOf<MenuItem, ImageButton>()
    private val discs = mutableMapOf<MenuItem, GlassDisc>()
    private val glows = mutableMapOf<MenuItem, ValueAnimator>()
    private var selected: MenuItem? = null
    private val glass = ParticleGlass()
    private val hub = object : View(context) {
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            anchor.menuFace = this
        }

        override fun onDraw(canvas: Canvas) = anchor.drawFace(canvas)

        override fun onDetachedFromWindow() {
            if (anchor.menuFace === this) anchor.menuFace = null
            super.onDetachedFromWindow()
        }
    }
    private val caption = TextView(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var scrim = 1f
    private var scrimFade: ValueAnimator? = null
    private val traces = mutableMapOf<MenuItem, Shader>()
    private val glassShape = Path()
    private var following: ValueAnimator? = null
    private var pendingEnter: Boolean? = null

    private val iconLoads = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recents: RecentAppsList? = null
    private var recentLoad: Job? = null
    private val iconSize = context.dp(32)
    private val levels: Map<MenuItem, LevelControl> = mapOf(
        NaviAction.Volume to MediaVolume(context), NaviAction.Brightness to DisplayBrightness(context).level)
    private class Scrub(val action: NaviAction, val control: LevelControl, val start: Level, val startY: Float,
        val axisX: Float, val slider: LevelSlider) {
        var value = start.value
        var changed = false
    }
    private var scrub: Scrub? = null
    /** Called once when Android moves input focus off this window. The controller sets it while closing. */
    var focusLost: (() -> Unit)? = null
    // Assistive technology is told where a control rests, not where a frame of its animation happens to be.
    private val resting = object : AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.setBoundsInScreen(Rect(origin[0] + host.left, origin[1] + host.top, origin[0] + host.right, origin[1] + host.bottom))
        }
    }
    private var lastRawY = 0f
    private val dwell = Runnable { beginScrub() }

    init {
        accessibilityPaneTitle = "Navi controls"
        setWillNotDraw(false)
        // Shadows and the highlighted control extend past their own bounds.
        clipChildren = false
        isFocusableInTouchMode = true
        setOnClickListener { close() }
        // Outside taps dismiss. Only the actions and the hub need accessibility focus.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        hub.contentDescription = "Close"
        hub.isFocusable = true
        hub.setOnClickListener { close() }
        addView(hub, anchor.width, anchor.height)
        caption.apply {
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(context.getColor(R.color.ink))
            setPadding(context.dp(12), context.dp(6), context.dp(12), context.dp(6))
            background = GlassSheet(context, 14f * density)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = INVISIBLE
        }
        addView(caption, LayoutParams(-2, -2))
        setActions(actions)
    }

    fun setActions(actions: List<MenuItem>) {
        positionsDirty = true
        highlight(null)
        endScrub()
        iconLoads.coroutineContext.cancelChildren()
        recents?.let { removeView(it) }
        recents = null
        if (showRecents) recentLoad = iconLoads.launch {
            val apps = withContext(Dispatchers.IO) {
                context.recentApps(launcher).mapNotNull { app ->
                    launcher.icon(app, iconSize)?.let { app to it }
                }
            }
            if (apps.isEmpty()) return@launch
            val list = RecentAppsList(context, apps, chooseRecent)
            recents = list
            addView(list, indexOfChild(caption), LayoutParams(-2, -2))
            if (scrub != null) list.alpha = SCRUB_ALPHA
            else if (anchor.motionAllowed) {
                list.alpha = 0f
                list.translationX = context.dp(if (right) -18 else 18).toFloat()
                list.animate().alpha(1f).translationX(0f).setDuration(Motion.STANDARD).setInterpolator(Motion.enter).start()
            }
        }
        targets.values.forEach { removeView(it) }
        targets.clear()
        discs.clear()
        for ((index, action) in actions.withIndex()) {
            val disc = GlassDisc(glass)
            val target = ImageButton(context).apply {
                contentDescription = action.label
                tooltipText = action.label
                when (action) {
                    is NaviAction -> {
                        setImageResource(action.icon)
                        imageTintList = ColorStateList.valueOf(Glass.INK)
                    }
                    is AppShortcut -> {
                        val cached = launcher.cachedIcon(action, iconSize)
                        if (cached != null) setImageBitmap(cached) else {
                            setImageResource(R.drawable.apps)
                            iconLoads.launch {
                                val icon = withContext(Dispatchers.IO) { launcher.icon(action, iconSize) }
                                if (icon != null) setImageBitmap(icon)
                            }
                        }
                    }
                }
                background = disc
                isFocusable = true
                setOnClickListener { choose(action, false) }
                setOnFocusChangeListener { _, focused ->
                    if (!isInTouchMode) highlight(if (focused) action else null)
                }
                accessibilityDelegate = resting
            }
            targets[action] = target
            discs[action] = disc
            addView(target, index, LayoutParams(diameter, diameter))
        }
        updateMicrophone()
    }

    fun updateMicrophone() {
        val target = targets[NaviAction.Microphone] ?: return
        target.setImageResource(if (anchor.microphoneMuted == true) R.drawable.microphone_muted else R.drawable.microphone)
        target.contentDescription = anchor.microphoneLabel
        target.tooltipText = anchor.microphoneLabel
        if (selected == NaviAction.Microphone) caption.text = anchor.microphoneLabel
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        getLocationOnScreen(origin)
        anchor.getLocationOnScreen(anchorOrigin)
        val ax = anchorOrigin[0] - origin[0] + anchor.width / 2
        val ay = anchorOrigin[1] - origin[1] + anchor.height / 2
        hub.layout(ax - anchor.width / 2, ay - anchor.height / 2,
            ax - anchor.width / 2 + anchor.width, ay - anchor.height / 2 + anchor.height)
        val radius = diameter / 2
        if (positionsDirty || changed || ax != lastAnchorX || ay != lastAnchorY) {
            fittedPositions = fitPositions(ax, ay)
            lastAnchorX = ax
            lastAnchorY = ay
            positionsDirty = false
            fitTraces(ax, ay)
        }
        for ((action, target) in targets) {
            val point = fittedPositions[action] ?: continue
            target.layout(point.x - radius, point.y - radius, point.x - radius + diameter, point.y - radius + diameter)
        }
        recents?.let { list ->
            list.place(fitRecents(width, height, MenuPoint(ax, ay), right, fittedPositions.values, list.childCount, density))
        }
        scrub?.let { active ->
            val w = context.dp(56)
            val h = context.dp(188)
            val margin = context.dp(8)
            val center = fittedPositions[active.action] ?: return@let
            val top = (center.y - h / 2).coerceIn(margin, maxOf(margin, height - margin - h))
            var left = center.x - w / 2
            // The slider stays clear of the button, which remains the way back out.
            if (top < hub.bottom && top + h > hub.top) {
                left = if (right) minOf(left, hub.left - margin - w) else maxOf(left, hub.right + margin)
            }
            left = left.coerceIn(margin, maxOf(margin, width - margin - w))
            active.slider.layout(left, top, left + w, top + h)
        }
        selected?.let { action ->
            val target = targets.getValue(action)
            val w = caption.measuredWidth
            val h = caption.measuredHeight
            val gap = context.dp(10)
            val x = (if (right) target.left - gap - w else target.right + gap)
                .coerceIn(0, maxOf(0, width - w))
            val top = targets.values.minOf { it.top }
            val bottom = targets.values.maxOf { it.bottom }
            val y = if (top >= h + gap) top - h - gap else (bottom + gap).coerceAtMost(height - h)
            caption.layout(x, y, x + w, y + h)
        }
        pendingEnter?.let { animate ->
            pendingEnter = null
            play(animate)
        }
    }

    /** Each trace's fade runs from the button's edge to its control's resting edge. Rebuilt only when the fan is refitted. */
    private fun fitTraces(ax: Int, ay: Int) {
        traces.clear()
        for ((action, point) in fittedPositions) {
            val dx = (point.x - ax).toFloat()
            val dy = (point.y - ay).toFloat()
            val distance = hypot(dx, dy).coerceAtLeast(1f)
            val from = hubRadius + traceGap
            val to = distance - diameter / 2f - traceGap
            if (to > from) traces[action] = LinearGradient(ax + dx * from / distance, ay + dy * from / distance,
                ax + dx * to / distance, ay + dy * to / distance, Glass.trace, null, Shader.TileMode.CLAMP)
        }
    }

    private fun fitPositions(ax: Int, ay: Int): Map<MenuItem, MenuPoint> {
        val layout = MenuSlots.layout(targets.keys.toList(), positions).filterKeys { it in targets }
        val fitted = fitMenuSlots(layout.values.toList(), MenuPoint(ax, ay), right, width, height, diameter / 2, context.dp(60), reserveRecents = showRecents)
        return layout.mapNotNull { (action, slot) -> fitted[slot]?.let { action to it } }.toMap()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.style = Paint.Style.FILL
        paint.color = Glass.SCRIM
        paint.alpha = ((Glass.SCRIM ushr 24) * scrim).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        drawTraces(canvas)
    }

    /**
     * A trace joins the button to every control and brightens for the one being aimed at. Each follows its
     * control while the fan opens, closes or dims, and none shows through another control's glass.
     */
    private fun drawTraces(canvas: Canvas) {
        if (traces.isEmpty()) return
        val radius = diameter / 2f
        glassShape.rewind()
        for (view in targets.values) if (view.alpha > 0f) {
            glassShape.addCircle(view.x + radius, view.y + radius, radius * view.scaleX + traceGap * .6f, Path.Direction.CW)
        }
        paint.style = Paint.Style.STROKE
        // Inside the block a bare density would be the canvas's own.
        val dp = density
        canvas.withSave {
            clipOutPath(glassShape)
            for ((action, view) in targets) {
                val shown = view.alpha
                val shader = traces[action] ?: continue
                if (shown <= 0f) continue
                val dx = view.x + radius - lastAnchorX
                val dy = view.y + radius - lastAnchorY
                val distance = hypot(dx, dy)
                val from = hubRadius + traceGap
                val to = distance - radius * view.scaleX - traceGap
                if (to <= from) continue
                val x0 = lastAnchorX + dx * from / distance
                val y0 = lastAnchorY + dy * from / distance
                val x1 = lastAnchorX + dx * to / distance
                val y1 = lastAnchorY + dy * to / distance
                val lit = discs[action]?.active ?: 0f
                paint.strokeWidth = 3f * dp
                paint.color = Glass.TRACE_SHADE
                paint.alpha = ((Glass.TRACE_SHADE ushr 24) * shown).toInt()
                drawLine(x0, y0, x1, y1, paint)
                paint.strokeWidth = dp
                paint.shader = shader
                paint.alpha = (255 * shown).toInt()
                drawLine(x0, y0, x1, y1, paint)
                paint.shader = null
                if (lit > 0f) {
                    paint.strokeWidth = 1.5f * dp
                    paint.color = Glass.INK
                    paint.alpha = (200 * lit * shown).toInt()
                    drawLine(x0, y0, x1, y1, paint)
                }
            }
        }
    }

    /** Redraws the traces on every frame while the controls they follow are moving. */
    private fun follow(duration: Long) {
        following?.cancel()
        following = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            addUpdateListener { invalidate() }
            start()
        }
    }

    /** Call before attaching. The controls leave the button once they are laid out. */
    fun enter(animate: Boolean) {
        pendingEnter = animate
        requestLayout()
    }

    private fun play(animate: Boolean) {
        scrimFade?.cancel()
        // Nearest first, then top to bottom, so the arc unfolds in one sweep.
        val order = targets.entries.sortedWith(compareBy({ (action, _) ->
            fittedPositions[action]?.let { hypot((it.x - lastAnchorX).toDouble(), (it.y - lastAnchorY).toDouble()).roundToInt() } ?: 0
        }, { (action, _) -> fittedPositions[action]?.y ?: 0 }))
        for ((index, entry) in order.withIndex()) {
            val view = entry.value
            view.animate().cancel()
            view.translationX = 0f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
            val point = fittedPositions[entry.key]
            if (!animate || point == null) continue
            view.translationX = (lastAnchorX - point.x) * .7f
            view.translationY = (lastAnchorY - point.y) * .7f
            view.scaleX = .5f
            view.scaleY = .5f
            view.alpha = 0f
            view.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                .setStartDelay(index * Motion.STAGGER).setDuration(Motion.EMPHASIZED).setInterpolator(Motion.spring).start()
        }
        scrim = if (animate) 0f else 1f
        if (animate) follow(Motion.EMPHASIZED + order.size * Motion.STAGGER)
        if (animate) scrimFade = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.STANDARD
            addUpdateListener { scrim = it.animatedValue as Float; invalidate() }
            start()
        }
        invalidate()
    }

    /** Folds the controls back into the button, then calls [done]. */
    fun exit(done: () -> Unit) {
        recentLoad?.cancel()
        recents?.let { list ->
            list.animate().cancel()
            list.animate().translationX(context.dp(if (right) -18 else 18).toFloat()).alpha(0f)
                .setDuration(Motion.EXIT).setInterpolator(Motion.exit).start()
        }
        // A lit control stays lit while it folds away.
        removeCallbacks(dwell)
        glows.values.forEach { it.cancel() }
        glows.clear()
        selected = null
        caption.visibility = INVISIBLE
        endScrub()
        scrimFade?.cancel()
        for ((action, view) in targets) {
            val point = fittedPositions[action] ?: continue
            view.animate().cancel()
            view.animate().translationX((lastAnchorX - point.x) * .5f).translationY((lastAnchorY - point.y) * .5f)
                .scaleX(.6f).scaleY(.6f).alpha(0f).setStartDelay(0).setDuration(Motion.EXIT).setInterpolator(Motion.exit).start()
        }
        scrimFade = ValueAnimator.ofFloat(scrim, 0f).apply {
            duration = Motion.EXIT
            addUpdateListener { scrim = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { if (!cancelled) done() }
            })
            start()
        }
    }

    fun aim(rawX: Float, rawY: Float) {
        lastRawY = rawY
        val x = rawX - origin[0]
        val y = rawY - origin[1]
        // Sliding out sideways ends the scrub. The same sample then picks whatever is under the finger.
        scrub?.let { scrubTo(it, x, rawY) }
        if (scrub != null) return
        recents?.let { list ->
            val previous = list.selection
            list.aim(x, y)
            if (list.selection != null) {
                if (previous != list.selection) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                highlight(null)
                return
            }
        }
        val next = targets.entries.minByOrNull { (_, v) ->
            hypot(x - v.left - diameter / 2, y - v.top - diameter / 2)
        }?.takeIf { (_, v) ->
            v.isLaidOut && hypot(x - v.left - diameter / 2, y - v.top - diameter / 2) <= diameter / 2 + context.dp(6)
        }?.key
        if (next != selected && next != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        highlight(next, held = true)
    }

    private fun highlight(next: MenuItem?, held: Boolean = false) {
        if (selected == next) return
        removeCallbacks(dwell)
        selected?.let { glow(it, 0f) }
        selected = next
        next?.let { glow(it, 1f) }
        invalidate()
        caption.text = targets[next]?.contentDescription
        caption.visibility = if (next == null) INVISIBLE else VISIBLE
        requestLayout()
        // A finger resting on volume or brightness can adjust it without lifting.
        if (held && next != null && levels[next]?.read()?.let { !it.fixed && it.max > it.min } == true) postDelayed(dwell, DWELL_MS)
    }

    private fun glow(action: MenuItem, to: Float) {
        val disc = discs[action] ?: return
        val view = targets[action] ?: return
        glows.remove(action)?.cancel()
        fun show(amount: Float) {
            disc.active = amount
            if (action is NaviAction) view.imageTintList = ColorStateList.valueOf(blend(Glass.INK, Glass.INK_ON_SILVER, amount))
            view.scaleX = 1f + .12f * amount
            view.scaleY = 1f + .12f * amount
            invalidate()
        }
        // A control being aimed at is fully present, even if the fan is still opening.
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
        view.alpha = 1f
        if (!anchor.motionAllowed || !isAttachedToWindow) return show(to)
        glows[action] = ValueAnimator.ofFloat(disc.active, to).apply {
            duration = Motion.QUICK
            interpolator = Motion.enter
            addUpdateListener { show(it.animatedValue as Float) }
            start()
        }
    }

    private fun describe(action: NaviAction, level: Level) =
        if (action == NaviAction.Brightness) "${level.percent}%" else level.value.toString()

    private fun beginScrub() {
        val action = selected as? NaviAction ?: return
        val control = levels[action] ?: return
        val level = control.read()?.takeUnless { it.fixed || it.max <= it.min } ?: return
        val center = fittedPositions[action] ?: return
        val slider = LevelSlider(context, true, action.icon, action.label, { describe(action, it) })
        slider.level = level
        slider.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(slider, LayoutParams(context.dp(56), context.dp(188)))
        scrub = Scrub(action, control, level, lastRawY, center.x.toFloat(), slider)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val moving = anchor.motionAllowed
        fadeForScrub(hub, SCRUB_ALPHA, moving)
        recents?.let { fadeForScrub(it, SCRUB_ALPHA, moving) }
        for ((other, view) in targets) {
            fadeForScrub(view, if (other == action) 0f else SCRUB_ALPHA, moving)
        }
        if (moving) {
            slider.alpha = 0f
            slider.scaleX = .7f
            slider.scaleY = .7f
            slider.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Motion.STANDARD).setInterpolator(Motion.spring).start()
            follow(Motion.QUICK)
        }
        invalidate()
        requestLayout()
    }

    private fun scrubTo(active: Scrub, x: Float, rawY: Float) {
        // Sliding well off to the side returns to choosing a control.
        if (abs(x - active.axisX) > context.dp(84)) return endScrub()
        val range = active.start.max - active.start.min
        // Volume moves a step at a time. Brightness is quantized so it writes at most fifty times a sweep.
        val quantum = maxOf(1, range / 50)
        val steps = ((active.startY - rawY) / context.dp(140) * range / quantum).roundToInt()
        val next = (active.start.value + steps * quantum).coerceIn(active.start.min, active.start.max)
        if (next == active.value) return
        active.control.set(next)
        val now = active.control.read() ?: return
        if (now.value == active.value) return
        active.value = now.value
        active.changed = true
        active.slider.level = now
        if (range <= 30) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun fadeForScrub(view: View, alpha: Float, moving: Boolean) {
        view.animate().cancel()
        if (moving) view.animate().alpha(alpha).setStartDelay(0).setDuration(Motion.QUICK).start()
        else view.alpha = alpha
    }

    private fun endScrub() {
        val active = scrub ?: return
        scrub = null
        active.slider.animate().cancel()
        removeView(active.slider)
        val moving = anchor.motionAllowed && isAttachedToWindow
        fadeForScrub(hub, 1f, moving)
        recents?.let { fadeForScrub(it, 1f, moving) }
        for (view in targets.values) fadeForScrub(view, 1f, moving)
        if (moving) follow(Motion.QUICK)
        invalidate()
    }

    fun release(moved: Boolean) {
        val active = scrub
        if (active != null) {
            // A scrub that changed the level is complete. One that did not still opens the full panel.
            val action = active.action
            if (active.changed) close() else choose(action, true)
            return
        }
        if (moved) recents?.selection?.let { return chooseRecent(it) }
        val action = selected
        if (action != null && moved) choose(action, true) else if (moved) close()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Children take their own touches. Anything that reaches here landed outside the controls.
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) focusLost?.invoke()
    }

    override fun onDetachedFromWindow() {
        iconLoads.cancel()
        removeCallbacks(dwell)
        scrimFade?.cancel()
        following?.cancel()
        glows.values.forEach { it.cancel() }
        glows.clear()
        hub.animate().cancel()
        targets.values.forEach { it.animate().cancel() }
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) close()
        return true
    }
}
