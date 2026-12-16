package dev.navi.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.navi.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val DASHES = 84
// Android draws the splash icon in a box this size. The lens must not move when setup takes over.
private val ICON_BOX = 288.dp

/**
 * Continues the system splash. The theme's halo expands behind the lens
 * while the floating button's dashes spiral out from behind the lens. The scene then dissolves into setup
 * as the lens settles onto the header logo at [logo]. It holds the system splash's frame until the
 * Reduce motion setting has loaded, so that setting applies from the first movement.
 */
@Composable internal fun SplashIntro(reduceMotion: Boolean?, logo: Rect?, onDone: () -> Unit) {
    val spread = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    val landing = remember { Animatable(0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion == null) return@LaunchedEffect
        if (reduceMotion) {
            spread.snapTo(.7f)
            delay(160)
            veil.animateTo(0f, tween(180))
        } else coroutineScope {
            launch { spread.animateTo(1f, tween(760, easing = LinearOutSlowInEasing)) }
            // The hold is part of each tween so Android's animator scale shortens it with the rest.
            launch { veil.animateTo(0f, tween(300, delayMillis = 440)) }
            landing.animateTo(1f, tween(380, delayMillis = 440, easing = FastOutSlowInEasing))
        }
        onDone()
    }
    val lens = painterResource(R.drawable.orbital_lens)
    val flat = colorResource(R.color.splash)
    val glow = colorResource(R.color.glow)
    val ink = colorResource(R.color.ink)
    // The intro covers setup, so it takes touches. A tap skips straight to the screen underneath.
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDone() } }.graphicsLayer { alpha = veil.value }) {
        val w = size.width
        val h = size.height
        val grown = spread.value
        val center = Offset(w / 2, h / 2)
        val box = ICON_BOX.toPx()
        val lensRadius = box * 31 / 108
        drawRect(flat)
        val radius = lensRadius + grown * size.maxDimension * .75f
        drawCircle(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), center, radius),
            radius, center, alpha = grown * .76f)
        // The floating button's dash field on the same golden-angle spiral, scaled to reach the corners.
        val unit = 1.5.dp.toPx()
        val reach = hypot(w, h) / 2
        for (i in 0 until DASHES) {
            val depth = sqrt((i + .7f) / DASHES)
            val orbit = lensRadius * .9f + (reach - lensRadius * .9f) * depth * grown
            val angle = i * 2.39996f + grown * 1.1f * (1.2f - depth)
            val c = cos(angle)
            val s = sin(angle)
            val x = center.x + c * orbit
            val y = center.y + s * orbit
            val length = (1.05f + (i % 4) * .35f) * unit * (1f + depth * .6f)
            val opacity = (128 + (i * 31 % 128)) / 255f * (1f - depth * .45f)
            drawLine(ink.copy(alpha = opacity * grown), Offset(x - s * length, y + c * length),
                Offset(x + s * length, y - c * length), (1.15f + (i % 3) * .23f) * unit, StrokeCap.Round)
        }
    }
    // The lens stays solid while the scene fades, unless there is no logo to land on or motion is reduced.
    val flies = logo != null && reduceMotion == false
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = if (flies) 1f else veil.value }) {
        val box = ICON_BOX.toPx()
        val start = Rect(Offset(size.width / 2 - box / 2, size.height / 2 - box / 2), Size(box, box))
        val at = if (logo != null && flies) lerp(start, logo, landing.value) else start
        translate(at.left, at.top) { with(lens) { draw(at.size) } }
    }
}
