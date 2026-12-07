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
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import dev.navi.R
import dev.navi.actions.Gesture
import dev.navi.actions.defaultGestures
import kotlin.math.roundToInt

// A single tap waits this long for a second tap, so the window is capped below Android's 300 ms default.
private const val DOUBLE_TAP_WINDOW_MS = 250L
// After a touch the particle field swirls for this long and comes to rest. A resting button draws nothing.
private const val AWAKE_MS = 1600L
// Seconds of particle motion per second at the moment of a touch.
private const val SWIRL = 8f

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class NaviButton(context: Context, private val onGesture: (Gesture) -> Unit,
    private val startMove: () -> Unit = {}, private val move: (Float, Float) -> Unit = { _, _ -> },
    private val finishMove: (Boolean) -> Unit = {}, private val toggleTuck: (() -> Unit)? = null,
    aim: (Float, Float) -> Unit = { _, _ -> }, releaseHeld: (Boolean) -> Unit = {},
    cancelHeld: () -> Unit = {}, private val endTouch: () -> Unit = {}, private val hideButton: (() -> Unit)? = null,
    private val reportVisibility: ((Boolean) -> Unit)? = null,
    // Opacity once the button has been left alone, so an always-on control recedes over other apps.
    private val restAlpha: Float = 1f) : ImageButton(context) {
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
    private var phase = 0f
    private var lastFrame = 0L
    private var awakeUntil = 0L
    private var bright = true
    private var touching = false
    private var tracker: VelocityTracker? = null
    /** Horizontal speed of the last release in pixels per second. */
    var releaseVelocityX = 0f
        private set
    /** A menu or panel is open. The button stays at full opacity as their anchor. */
    var engaged = false
        set(value) {
            if (field == value) return
            field = value
            wake()
        }
    private val rest = Runnable {
        if (restAlpha < 1f && !engaged && !touching && !(isFocused && !isInTouchMode)) {
            bright = false
            animate().cancel()
            if (motionAllowed) animate().alpha(restAlpha).setDuration(Motion.EMPHASIZED).start() else alpha = restAlpha
        }
    }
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
                duration = Motion.STANDARD
                interpolator = Motion.enter
                addUpdateListener { amount = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { amount = target; invalidate() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (toggleTuck != null) systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
    }

    /** Brings the button to full opacity and stirs the particle field, which then settles and dims. */
    fun wake() {
        awakeUntil = SystemClock.uptimeMillis() + AWAKE_MS
        removeCallbacks(rest)
        postDelayed(rest, AWAKE_MS)
        if (!bright) {
            bright = true
            animate().cancel()
            if (motionAllowed) animate().alpha(1f).setDuration(Motion.QUICK).start() else alpha = 1f
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val active = motionAllowed
        val energy = if (active) ((awakeUntil - now).toFloat() / AWAKE_MS).coerceIn(0f, 1f) else 0f
        // The field slows to a stop instead of freezing mid-turn.
        if (energy > 0f && lastFrame != 0L) phase += minOf(now - lastFrame, 50L) / 1000f * SWIRL * energy * energy
        lastFrame = if (energy > 0f) now else 0L
        val pulse = if (active) (1f - (now - pulseStart) / 300f).coerceIn(0f, 1f) else 0f
        art.draw(canvas, width, height, amount, edgeAttachment, phase, pulse, isFocused && !isInTouchMode)
        if ((energy > 0f || pulse > 0f) && isShown && windowVisibility == VISIBLE && amount < 1f) postInvalidateOnAnimation()
    }

    private fun track(event: MotionEvent) {
        // The window follows the finger, so only screen coordinates give a true velocity.
        val screen = MotionEvent.obtain(event)
        screen.setLocation(event.rawX, event.rawY)
        (tracker ?: VelocityTracker.obtain().also { tracker = it }).addMovement(screen)
        screen.recycle()
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        wake()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.rawX
        val y = event.rawY
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(event)
                pulseStart = SystemClock.uptimeMillis()
                touching = true
                tracker?.clear()
                track(event)
                releaseVelocityX = 0f
                wake()
                startMove()
                input.down(x, y, event.eventTime, tucked)
                if (tucked) dock(false, true)
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) {
                track(event)
                awakeUntil = event.eventTime + AWAKE_MS
                // Samples that arrived together are replayed in order, so each is judged at its own time.
                val offsetX = x - event.x
                val offsetY = y - event.y
                for (i in 0 until event.historySize) {
                    input.motion(event.getHistoricalX(i) + offsetX, event.getHistoricalY(i) + offsetY, event.getHistoricalEventTime(i))
                }
                input.motion(x, y, event.eventTime)
            }
            MotionEvent.ACTION_UP -> {
                track(event)
                releaseVelocityX = tracker?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                touching = false
                input.up(x, y, event.eventTime)
                wake()
                endTouch()
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                releaseVelocityX = 0f
                touching = false
                cancelInput()
                wake()
                endTouch()
            }
        }
        return true
    }

    fun cancelInput() = input.cancel()
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, animationSettings)
        wake()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        reportVisibility?.invoke(isVisible && isAttachedToWindow)
    }

    override fun onDetachedFromWindow() {
        reportVisibility?.invoke(false)
        context.contentResolver.unregisterContentObserver(animationSettings)
        cancelInput()
        removeCallbacks(rest)
        animate().cancel()
        tracker?.recycle()
        tracker = null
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
