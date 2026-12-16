package dev.navi

import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.navi.overlay.ParticleGlass
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ParticleGlassTest {
    private val art = ParticleGlass()

    private fun render(edge: Float, tucked: Boolean, cached: Boolean, background: Int = Color.TRANSPARENT,
        muted: Boolean = false) =
        createBitmap(168, 168).also {
            it.eraseColor(background)
            art.draw(Canvas(it), it.width, it.height, if (tucked) 1f else 0f, edge,
                phase = 0f, pulse = 0f, focus = false, reuse = cached, muted = muted)
        }

    @Test fun lensStaysTranslucentEvenWithTheEdgeBacking() {
        for (edge in listOf(0f, -1f, 1f)) for (cached in listOf(false, true)) {
            val center = render(edge, tucked = false, cached).getPixel(84, 84)
            // Sample between particles, before the overlay's additional fade at rest.
            assertTrue("Lens alpha at edge $edge was ${Color.alpha(center)}", Color.alpha(center) in 40..165)
            assertTrue("Lens has a dark fill", Color.red(center) > 75)
            assertTrue("Lens should be neutral", Color.red(center) == Color.blue(center) &&
                Color.green(center) == Color.red(center))
        }
    }

    @Test fun upperLeftGlintFadesAtTheSidesAndBackingHasNoStroke() {
        val lens = render(1f, tucked = false, cached = true, Color.BLACK)
        val glint = (31..37).maxOf { Color.green(lens.getPixel(it, it)) }
        val side = (11..17).maxOf { Color.green(lens.getPixel(it, 84)) }
        assertTrue("Expected directional edge light", glint > side + 50)

        // Sample the straight top edge. At 3x the antialiased corner starts at x = 162.
        for (cached in listOf(false, true)) {
            val handle = render(1f, tucked = false, cached)
            for (y in 4..16) {
                val alpha = Color.alpha(handle.getPixel(150, y))
                val expected = if (y < 6) 0 else 48
                assertTrue("Handle alpha at y=$y was $alpha (cached=$cached)", alpha == expected)
            }
        }
    }

    @Test fun muteIndicatorFollowsTheLensAndClearsWithoutRebuildingTheGlass() {
        for (edge in listOf(-1f, 1f)) for (tucked in listOf(false, true)) {
            val x = 84 + edge.toInt() * (if (tucked) 57 else -42)
            val y = if (tucked) 45 else 42
            for (muted in listOf(false, true, false)) {
                val pixel = render(edge, tucked, cached = true, muted = muted).getPixel(x, y)
                assertTrue((Color.red(pixel) - Color.green(pixel) > 120) == muted)
            }
        }
    }

    @Test fun tuckedGripStaysVisibleOnLightAndDarkBackgrounds() {
        for (background in listOf(Color.WHITE, Color.BLACK)) for (edge in listOf(-1f, 1f)) {
            val tab = render(edge, tucked = true, cached = true, background)
            fun contrast(pixel: Int) = kotlin.math.abs(Color.green(pixel) - Color.green(background))
            val grip = if (edge < 0f) 24 else 144
            assertTrue("Grip blends into background", (grip-6..grip+6).maxOf { contrast(tab.getPixel(it, 84)) } > 120)
        }
    }
}
