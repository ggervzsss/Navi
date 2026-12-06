package dev.navi.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import dev.navi.R
import kotlin.math.roundToInt

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
internal fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
}

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class NaviButton(context: Context, private val command: (Command) -> Unit,
    private val startMove: () -> Unit = {}, move: (Float, Float) -> Unit = { _, _ -> },
    finishMove: (Boolean) -> Unit = {}) : ImageButton(context) {
    private val main = Handler(Looper.getMainLooper())
    private val config = ViewConfiguration.get(context)
    private val input = GestureInterpreter(object : Deadlines {
        override fun schedule(at: Long, action: () -> Unit): () -> Unit {
            val runnable = Runnable(action)
            main.postAtTime(runnable, at)
            return { main.removeCallbacks(runnable) }
        }
    }, config.scaledTouchSlop.toFloat(), config.scaledDoubleTapSlop.toFloat(),
        ViewConfiguration.getDoubleTapTimeout().toLong(), ViewConfiguration.getLongPressTimeout().toLong(),
        command, move, finishMove)

    init {
        contentDescription = "Navi button"
        isFocusable = true
        setImageResource(R.drawable.mark)
        imageTintList = ColorStateList.valueOf(context.getColor(R.color.on_primary))
        val pad = context.dp(8)
        setPadding(pad, pad, pad, pad)
        val fill = rounded(context.getColor(R.color.primary), context.dp(40).toFloat()).apply {
            setStroke(context.dp(2), context.getColor(R.color.accent))
        }
        background = RippleDrawable(ColorStateList.valueOf(0x558899ff), fill, null)
        setOnClickListener { cancelInput(); command(Command.Back) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(event)
                isPressed = true
                drawableHotspotChanged(event.x, event.y)
                startMove()
                input.down(event.rawX, event.rawY, event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) input.motion(event.rawX, event.rawY)
            MotionEvent.ACTION_UP -> { isPressed = false; input.up(event.rawX, event.rawY, event.eventTime) }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancelInput()
        }
        return true
    }

    fun cancelInput() { isPressed = false; input.cancel() }
    override fun onDetachedFromWindow() { cancelInput(); super.onDetachedFromWindow() }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, "Back"))
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_recents, "Recent apps"))
        info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.action_menu, "Open menu"))
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val selected = when (action) {
            R.id.action_recents -> Command.Recents
            R.id.action_menu -> Command.OpenMenu
            else -> return super.performAccessibilityAction(action, arguments)
        }
        cancelInput()
        command(selected)
        return true
    }
}
