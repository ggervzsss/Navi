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
import dev.navi.actions.Gesture
import dev.navi.actions.defaultGestures
import kotlin.math.roundToInt

// A single tap waits this long for a second tap, so the window is capped below Android's 300 ms default.
private const val DOUBLE_TAP_WINDOW_MS = 250L
// The idle drift moves under five pixels a second. Faster redraws only cost power.
private const val IDLE_FRAME_MS = 80L

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class NaviButton(context: Context, private val onGesture: (Gesture) -> Unit,
    private val startMove: () -> Unit = {}, private val move: (Float, Float) -> Unit = { _, _ -> },
    private val finishMove: (Boolean) -> Unit = {}, private val toggleTuck: (() -> Unit)? = null,
    aim: (Float, Float) -> Unit = { _, _ -> }, releaseHeld: (Boolean) -> Unit = {},
    cancelHeld: () -> Unit = {}, private val endTouch: () -> Unit = {}, private val hideButton: (() -> Unit)? = null,
    private val reportVisibility: ((Boolean) -> Unit)? = null) : ImageButton(context) {
    var gestures = defaultGestures
        set(value) {
            if (field == value) return
            field = value
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        }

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
    private val drift = Runnable { invalidate() }
    private val animationSettings = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (!motionAllowed) morph?.end()
            invalidate()
        }
    }
    private val input = GestureInterpreter(object : Deadlines {
        override fun schedule(at: Long, action: () -> Unit): () -> Unit {
            val runnable = Runnable(action)
            main.postAtTime(runnable, at)
            return { main.removeCallbacks(runnable) }
        }
    }, config.scaledTouchSlop.toFloat(), config.scaledDoubleTapSlop.toFloat(),
        minOf(ViewConfiguration.getDoubleTapTimeout().toLong(), DOUBLE_TAP_WINDOW_MS),
        // Three quarters of the system hold time: 300 ms by default, and longer if the user lengthened it.
        ViewConfiguration.getLongPressTimeout() * 3L / 4,
        onGesture, move, finishMove, aim, releaseHeld, cancelHeld, restore = { toggleTuck?.invoke() })

    init {
        contentDescription = "Navi button"
        isFocusable = true
        background = null
        stateListAnimator = null
        setOnClickListener { cancelInput(); if (tucked) toggleTuck?.invoke() else onGesture(Gesture.SingleTap) }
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
            // Every draw re-arms the drift, so keep a single pending callback however many draws occur.
            removeCallbacks(drift)
            if (pulse > 0) postInvalidateOnAnimation() else postDelayed(drift, IDLE_FRAME_MS)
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
                input.down(x, y, event.eventTime, tucked)
                if (tucked) dock(false, true)
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) input.motion(x, y, event.eventTime)
            MotionEvent.ACTION_UP -> { input.up(x, y, event.eventTime); endTouch() }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> { cancelInput(); endTouch() }
        }
        return true
    }

    fun cancelInput() = input.cancel()
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, animationSettings)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        reportVisibility?.invoke(isVisible && isAttachedToWindow)
    }

    override fun onDetachedFromWindow() {
        reportVisibility?.invoke(false)
        context.contentResolver.unregisterContentObserver(animationSettings)
        cancelInput()
        removeCallbacks(drift)
        morph?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,
            if (tucked) "Restore button" else gestures.getValue(Gesture.SingleTap).label))
        if (hideButton != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_hide, "Hide button"))
        if (!tucked) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_double_tap, gestures.getValue(Gesture.DoubleTap).label))
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_hold, gestures.getValue(Gesture.Hold).label))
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
            R.id.action_double_tap -> Gesture.DoubleTap
            R.id.action_hold -> Gesture.Hold
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (tucked) return false
        cancelInput()
        onGesture(selected)
        return true
    }
}
