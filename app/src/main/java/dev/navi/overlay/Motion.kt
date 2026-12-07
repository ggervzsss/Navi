package dev.navi.overlay

import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** One set of timings for the overlay. Android's animator scale stretches or removes all of them. */
internal object Motion {
    /** State changes under the finger: highlight, press, wake. */
    const val QUICK = 120L
    /** Things leaving: the fan collapsing, a panel closing. */
    const val EXIT = 160L
    /** Things arriving or changing shape: panels, docking. */
    const val STANDARD = 240L
    /** The fan opening and the button settling against an edge. */
    const val EMPHASIZED = 360L
    /** Delay between fan controls so they read as leaving the button one after another. */
    const val STAGGER = 16L

    /** Starts fast and eases into place. */
    val enter: Interpolator = PathInterpolator(.16f, 1f, .3f, 1f)
    val exit: Interpolator = PathInterpolator(.4f, 0f, 1f, 1f)

    /** A spring that overshoots by about four percent and is at rest when the animation ends. */
    val spring = Interpolator { t ->
        val damping = .72f
        val frequency = 11f
        val damped = frequency * sqrt(1f - damping * damping)
        1f - exp(-damping * frequency * t) * (cos(damped * t) + damping * frequency / damped * sin(damped * t))
    }
}

/**
 * A critically damped spring in closed form. It carries the release velocity into the snap
 * and approaches the edge without bouncing past it.
 */
internal class EdgeSpring(private val frequency: Float = 18f) {
    /** Position [seconds] after release, starting at [from] with [velocity] in pixels per second. */
    fun position(seconds: Float, from: Float, to: Float, velocity: Float): Float {
        val offset = from - to
        return to + (offset + (velocity + frequency * offset) * seconds) * exp(-frequency * seconds)
    }
}
