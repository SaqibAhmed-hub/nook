package com.nook.chat.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nook.chat.ui.theme.LocalNookColors

/**
 * The app's one signature motion: a softly breathing amber "lantern" that marks
 * the live end of a streaming reply. It is the only ambient animation in the UI.
 */
@Composable
fun LanternDot(modifier: Modifier = Modifier, size: Dp = 10.dp) {
    val color = LocalNookColors.current.lantern
    val transition = rememberInfiniteTransition(label = "lantern")
    val glow by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Canvas(modifier.size(size * 2).testTag("lantern_dot")) {
        val center = Offset(this.size.width / 2, this.size.height / 2)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.35f * glow), color.copy(alpha = 0f)),
                center = center,
                radius = this.size.minDimension / 2,
            ),
            radius = this.size.minDimension / 2,
            center = center,
        )
        drawCircle(color = color.copy(alpha = glow), radius = this.size.minDimension / 4, center = center)
    }
}
