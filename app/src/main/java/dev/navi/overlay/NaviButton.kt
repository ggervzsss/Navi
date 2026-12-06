package dev.navi.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import dev.navi.R
import kotlin.math.hypot
import kotlin.math.roundToInt

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class NaviButton(context: Context, private val command: (Command) -> Unit,
    private val startMove: () -> Unit = {}, private val move: (Float, Float) -> Unit = { _, _ -> },
    private val finishMove: (Boolean) -> Unit = {}, private val toggleTuck: (() -> Unit)? = null,
    aim: (Float, Float) -> Unit = { _, _ -> }, releaseHeld: (Boolean) -> Unit = {},
    cancelHeld: () -> Unit = {}, private val hideButton: (() -> Unit)? = null) : ImageButton(context) {
    private val main = Handler(Looper.getMainLooper())
    private val config = ViewConfiguration.get(context)
    private val art = ParticleGlass()
    var reduceMotion = false
        set(value) {
            if (field == value) return
            field = value
            if (value) { morph?.end(); pulseStart = -1000 }
            invalidate()
        }
    val motionAllowed get() = !reduceMotion && ValueAnimator.areAnimatorsEnabled()
    private var tucked = false
    internal var edgeAttachment = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private var amount = 0f
    private var morph: ValueAnimator? = null
    private var pulseStart = -1000L
    private val epoch = SystemClock.uptimeMillis()
    private val animationSettings = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (!motionAllowed) morph?.end()
            invalidate()
        }
    }
    private var restoring = false
    private var restoreDrag = false
    private var rawDownX = 0f
    private var rawDownY = 0f
    private val input = GestureInterpreter(object : Deadlines {
        override fun schedule(at: Long, action: () -> Unit): () -> Unit {
            val runnable = Runnable(action)
            main.postAtTime(runnable, at)
            return { main.removeCallbacks(runnable) }
        }
    }, config.scaledTouchSlop.toFloat(), config.scaledDoubleTapSlop.toFloat(),
        ViewConfiguration.getDoubleTapTimeout().toLong(), ViewConfiguration.getLongPressTimeout().toLong(),
        command, move, finishMove, aim, releaseHeld, cancelHeld)

    init {
        contentDescription = "Navi button"
        isFocusable = true
        background = null
        stateListAnimator = null
        setOnClickListener { cancelInput(); if (tucked) toggleTuck?.invoke() else command(Command.Back) }
    }

    fun dock(value: Boolean, animate: Boolean) {
        tucked = value
        contentDescription = if (value) "Tucked Navi button" else "Navi button"
        val target = if (value) 1f else 0f
        morph?.cancel()
        if (animate && motionAllowed && target != amount) {
            morph = ValueAnimator.ofFloat(amount, target).apply {
                duration = 190
                addUpdateListener { amount = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { amount = target; invalidate() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (toggleTuck != null) systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val active = motionAllowed
        val pulse = if (active) (1f - (now - pulseStart) / 300f).coerceIn(0f, 1f) else 0f
        art.draw(canvas, width, height, amount, edgeAttachment, if (active) (now - epoch) / 1000f else 0f,
            pulse, isFocused && !isInTouchMode)
        if (active && isShown && windowVisibility == VISIBLE && amount < 1f) {
            if (pulse > 0) postInvalidateOnAnimation() else postInvalidateDelayed(50)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.rawX
        val y = event.rawY
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(event)
                pulseStart = SystemClock.uptimeMillis()
                invalidate()
                startMove()
                restoring = tucked
                if (restoring) {
                    rawDownX = x; rawDownY = y
                    restoreDrag = false
                    dock(false, true)
                } else input.down(x, y, event.eventTime)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (restoring) {
                val dx = x - rawDownX
                val dy = y - rawDownY
                if (hypot(dx, dy) > config.scaledTouchSlop) restoreDrag = true
                if (restoreDrag) move(dx, dy)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    restoring = false
                    if (restoreDrag) finishMove(true) else toggleTuck?.invoke()
                }
            } else if (event.actionMasked == MotionEvent.ACTION_UP) input.up(x, y, event.eventTime)
            else if (event.pointerCount == 1) input.motion(x, y)
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancelInput()
        }
        return true
    }

    fun cancelInput() {
        input.cancel()
        if (restoring) { restoring = false; finishMove(false) }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, animationSettings)
    }

    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(animationSettings)
        cancelInput()
        morph?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,
            if (tucked) "Restore button" else "Back"))
        if (hideButton != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_hide, "Hide button"))
        if (!tucked) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_recents, "Recent apps"))
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_menu, "Open menu"))
            if (toggleTuck != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_tuck, "Tuck to edge"))
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (action == R.id.action_hide && hideButton != null) {
            cancelInput(); hideButton.invoke(); return true
        }
        if (action == R.id.action_tuck && !tucked && toggleTuck != null) {
            cancelInput(); toggleTuck.invoke(); return true
        }
        val selected = when (action) {
            R.id.action_recents -> Command.Recents
            R.id.action_menu -> Command.OpenMenu
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (tucked) return false
        cancelInput()
        command(selected)
        return true
    }
}
