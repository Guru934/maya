package com.example.ui.assistant

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalIsAmoledTheme
import com.example.ui.theme.LocalIsDarkTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Soft, living animated gradient background for Maya's Home screen.
 * Slowly drifts two luminous radial glows tinted by the chosen accent color,
 * automatically tuned for Light, Dark, and pure-black AMOLED themes.
 */
@Composable
fun AnimatedMayaBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isAmoled = LocalIsAmoledTheme.current
    val isDark = LocalIsDarkTheme.current
    val bgColor = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val infinite = rememberInfiniteTransition(label = "maya_ambient_bg")
    val phaseA by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_phase_a"
    )
    val phaseB by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bg_phase_b"
    )

    val primaryAlpha = when {
        isAmoled -> 0.09f
        isDark -> 0.16f
        else -> 0.12f
    }
    val secondaryAlpha = when {
        isAmoled -> 0.06f
        isDark -> 0.12f
        else -> 0.09f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .testTag("animated_maya_background")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val orb1Center = Offset(
                x = w * (0.28f + 0.22f * cos(phaseA)),
                y = h * (0.18f + 0.10f * sin(phaseA))
            )
            val orb2Center = Offset(
                x = w * (0.76f + 0.18f * sin(phaseB)),
                y = h * (0.58f + 0.14f * cos(phaseB))
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = primaryAlpha),
                        primary.copy(alpha = primaryAlpha * 0.35f),
                        Color.Transparent
                    ),
                    center = orb1Center,
                    radius = maxOf(w, h) * 0.65f
                ),
                radius = maxOf(w, h) * 0.65f,
                center = orb1Center
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondary.copy(alpha = secondaryAlpha),
                        secondary.copy(alpha = secondaryAlpha * 0.3f),
                        Color.Transparent
                    ),
                    center = orb2Center,
                    radius = maxOf(w, h) * 0.60f
                ),
                radius = maxOf(w, h) * 0.60f,
                center = orb2Center
            )
        }

        content()
    }
}

/**
 * Volume-reactive glowing orb for Maya's Live voice mode.
 * Smoothly expands its outer aura, halo rings, and inner equalizer bars
 * in response to [audioLevel] (0f..1f).
 */
@Composable
fun MayaReactiveLiveOrb(
    audioLevel: Float,
    isLive: Boolean,
    isMuted: Boolean,
    isBusy: Boolean,
    orbSize: Dp,
    accessibilityLabel: String,
    modifier: Modifier = Modifier
) {
    val clampedTarget = if (isMuted || !isLive) 0f else audioLevel.coerceIn(0f, 1f)
    val smoothLevel by animateFloatAsState(
        targetValue = clampedTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "live_orb_level"
    )

    val infinite = rememberInfiniteTransition(label = "maya_reactive_orb")
    val idleBreath by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )
    val ringRotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_rotation"
    )
    val eqWave by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eq_wave"
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .semantics { contentDescription = accessibilityLabel }
            .testTag("live_voice_orb")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val reactiveScale = if (isMuted) {
                0.78f
            } else {
                (idleBreath + smoothLevel * 0.24f).coerceAtMost(1.18f)
            }

            // Outer ambient bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = if (isMuted) 0.14f else (0.36f + smoothLevel * 0.28f)),
                        secondary.copy(alpha = if (isMuted) 0.05f else (0.18f + smoothLevel * 0.18f)),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * reactiveScale
                ),
                radius = maxR * reactiveScale,
                center = center
            )

            // Secondary voice ripple ring
            if (!isMuted && isLive) {
                drawCircle(
                    color = secondary.copy(alpha = 0.20f + smoothLevel * 0.35f),
                    radius = maxR * (0.72f + smoothLevel * 0.22f),
                    center = center,
                    style = Stroke(width = (1.5f + smoothLevel * 2f).dp.toPx())
                )
            }

            // Rotating sweep gradient ring
            rotate(degrees = ringRotation, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            primary,
                            secondary,
                            tertiary.copy(alpha = 0.7f),
                            primary
                        )
                    ),
                    radius = maxR * (0.64f + smoothLevel * 0.12f),
                    center = center,
                    alpha = if (isMuted) 0.22f else (0.72f + smoothLevel * 0.25f),
                    style = Stroke(width = (2.5f + smoothLevel * 1.5f).dp.toPx())
                )
            }
        }

        val coreSize = (orbSize * 0.46f).coerceIn(84.dp, 108.dp)
        Surface(
            color = when {
                isMuted -> MaterialTheme.colorScheme.surfaceVariant
                isLive -> primary
                else -> MaterialTheme.colorScheme.primaryContainer
            },
            shape = CircleShape,
            shadowElevation = if (isMuted) 4.dp else 12.dp,
            modifier = Modifier.size(coreSize)
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    isBusy -> CircularProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        strokeWidth = 3.dp,
                        color = primary
                    )
                    isMuted -> Icon(
                        imageVector = Icons.Rounded.MicOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp)
                    )
                    else -> {
                        // 5 reactive voice equalizer bars inside the orb core
                        val barPhases = listOf(0.0f, 1.1f, 2.2f, 3.3f, 4.4f)
                        val barWeights = listOf(0.55f, 0.85f, 1.0f, 0.85f, 0.55f)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            barPhases.forEachIndexed { idx, phase ->
                                val osc = ((sin(eqWave + phase) + 1f) * 0.5f)
                                val energy = 0.22f + (0.28f + smoothLevel * 0.50f) * osc * barWeights[idx]
                                val barHeight = (10f + 30f * energy).dp
                                Box(
                                    modifier = Modifier
                                        .width(5.dp)
                                        .height(barHeight)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.onPrimary)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Formats a friendly time-group divider label for chat history bubbles.
 * Examples: "Today · 10:15 AM", "Yesterday · 8:40 PM", "Nov 25 · 4:10 PM".
 */
fun formatChatGroupHeader(
    timestampMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): String {
    val msgCal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val timePart = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMillis))

    val sameYear = msgCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)
    val dayDiff = if (sameYear) {
        nowCal.get(Calendar.DAY_OF_YEAR) - msgCal.get(Calendar.DAY_OF_YEAR)
    } else {
        -1
    }

    return when (dayDiff) {
        0 -> "Today · $timePart"
        1 -> "Yesterday · $timePart"
        else -> {
            val datePart = SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMillis))
            "$datePart · $timePart"
        }
    }
}
