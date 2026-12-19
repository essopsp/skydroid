package app.skydroid.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.skydroid.agent.Phase

fun glowColor(phase: Phase): Color = when (phase) {
    Phase.IDLE -> Color(0xFF6EA8FF)
    Phase.LISTENING -> Color(0xFF3DE8D2)
    Phase.THINKING -> Color(0xFFA78BFA)
    Phase.ACTING -> Color(0xFF4CC9F0)
    Phase.ASKING -> Color(0xFFFFB454)
    Phase.DONE -> Color(0xFF5CE6A0)
    Phase.ERROR -> Color(0xFFFF6B7A)
}

fun phaseIcon(phase: Phase): ImageVector = when (phase) {
    Phase.IDLE -> Icons.Default.AutoAwesome
    Phase.LISTENING -> Icons.Default.Mic
    Phase.THINKING -> Icons.Default.AutoAwesome
    Phase.ACTING -> Icons.Default.TouchApp
    Phase.ASKING -> Icons.Default.Warning
    Phase.DONE -> Icons.Default.CheckCircle
    Phase.ERROR -> Icons.Default.Warning
}

/** A soft glowing orb that changes colour and pulses with the agent's state. */
@Composable
fun GlowOrb(
    phase: Phase,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    showIcon: Boolean = true,
) {
    val color = glowColor(phase)
    val transition = rememberInfiniteTransition(label = "glowOrb")
    val pulse by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
        ),
        label = "spin",
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val c = this.center
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.50f * pulse),
                        color.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                    center = c,
                    radius = radius,
                ),
                radius = radius,
                center = c,
            )
            drawCircle(
                color = color.copy(alpha = 0.30f * pulse),
                radius = radius * 0.82f,
                center = c,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            drawArc(
                color = color.copy(alpha = 0.9f),
                startAngle = spin,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(c.x - radius * 0.70f, c.y - radius * 0.70f),
                size = Size(radius * 1.40f, radius * 1.40f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f),
                        color,
                        color.copy(alpha = 0.75f),
                    ),
                    center = Offset(c.x - radius * 0.16f, c.y - radius * 0.18f),
                    radius = radius * 0.62f,
                ),
                radius = radius * 0.52f,
                center = c,
            )
        }
        if (showIcon) {
            Icon(
                imageVector = phaseIcon(phase),
                contentDescription = phase.name,
                tint = Color(0xFF06101F),
                modifier = Modifier.size(size * 0.34f),
            )
        }
    }
}

/** Tiny static orb for headers where animation would be distracting. */
@Composable
fun MiniGlowDot(phase: Phase, size: Dp = 12.dp) {
    val color = glowColor(phase)
    val transition = rememberInfiniteTransition(label = "dot")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotPulse",
    )
    Canvas(Modifier.size(size * 2)) {
        val radius = this.size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.45f * pulse), Color.Transparent),
                center = this.center,
                radius = radius,
            ),
            radius = radius,
            center = this.center,
        )
        drawCircle(color = color.copy(alpha = pulse), radius = radius * 0.42f, center = this.center)
    }
}
