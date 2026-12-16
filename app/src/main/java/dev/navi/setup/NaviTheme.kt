package dev.navi.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.navi.R

/** Containers share one edge and text inside them shares another, on every setup page. */
internal val PageEdge = 20.dp
internal val GroupInset = 16.dp


private val NaviShapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(24.dp),
    medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp))

// Five sizes carry every page: 30 for the app name, 22 and 18 for titles, 16 for rows and 14 for support.
private val NaviType = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.1).sp),
        headlineSmall = headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp),
        titleLarge = titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        titleMedium = titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp)
    )
}

@Composable fun NaviTheme(content: @Composable () -> Unit) {
    val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = base.copy(
        primary = colorResource(R.color.primary), onPrimary = colorResource(R.color.on_primary),
        background = colorResource(R.color.paper), onBackground = colorResource(R.color.ink),
        surface = colorResource(R.color.surface), onSurface = colorResource(R.color.ink),
        onSurfaceVariant = colorResource(R.color.muted), outlineVariant = colorResource(R.color.line),
        secondary = colorResource(R.color.primary), onSecondary = colorResource(R.color.on_primary),
        secondaryContainer = colorResource(R.color.raised), onSecondaryContainer = colorResource(R.color.ink),
        surfaceContainer = colorResource(R.color.surface), surfaceContainerHigh = colorResource(R.color.surface), outline = colorResource(R.color.outline),
        surfaceContainerHighest = colorResource(R.color.raised), surfaceTint = colorResource(R.color.primary)
    ), typography = NaviType, shapes = NaviShapes, content = content)
}

// Let the light behind the page show through the neutral frost. Only the lit corners catch a rim.
@Composable internal fun Modifier.frosted(shape: Shape): Modifier {
    val dark = isSystemInDarkTheme()
    val fill = remember(dark) {
        Brush.verticalGradient(if (dark) listOf(Color(0x24FFFFFF), Color(0x12FFFFFF))
            else listOf(Color(0xCEFFFFFF), Color(0x85FFFFFF)))
    }
    val rim = remember(dark) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = if (dark) .42f else .95f),
            Color.White.copy(alpha = .03f), Color.White.copy(alpha = if (dark) .19f else .65f)))
    }
    return clip(shape).background(fill).border(1.dp, rim, shape)
}

@Composable internal fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().frosted(MaterialTheme.shapes.large), content = content)
}

@Composable internal fun Modifier.glassBackdrop(): Modifier {
    val glow = colorResource(R.color.glow)
    val wash = colorResource(R.color.wash)
    return drawWithCache {
        val reach = size.minDimension
        val upper = Brush.radialGradient(listOf(glow.copy(alpha = .68f), glow.copy(alpha = 0f)),
            center = Offset(size.width * .96f, size.height * .16f), radius = reach * .85f)
        val lower = Brush.radialGradient(listOf(wash.copy(alpha = .66f), wash.copy(alpha = 0f)),
            center = Offset(0f, size.height * .74f), radius = reach)
        onDrawBehind {
            drawRect(upper)
            drawRect(lower)
        }
    }
}
