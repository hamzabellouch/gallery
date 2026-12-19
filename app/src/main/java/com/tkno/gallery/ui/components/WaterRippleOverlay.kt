package com.tkno.gallery.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * High-performance Water Ripple & Shockwave Animation:
 * Simulates a water droplet striking the surface and radiating realistic concentric waves,
 * tinted dynamically with the application's signature Material Theme blue color.
 */
@Composable
fun WaterRippleOverlay(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    onAnimationEnd: () -> Unit = {}
) {
    val progress = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
        }
        launch {
            alpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 650, easing = LinearEasing)
            )
            onAnimationEnd()
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxRadius = hypot(size.width, size.height) / 1.4f
        val currentP = progress.value
        val currentA = alpha.value

        if (currentA > 0.005f) {
            val wave1R = currentP * maxRadius
            val wave2R = (currentP * 0.76f) * maxRadius
            val wave3R = (currentP * 0.52f) * maxRadius

            // 1. Soft Blue Ambient Sheen (Water surface flash)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.35f * currentA),
                        color.copy(alpha = 0.12f * currentA),
                        Color.Transparent
                    ),
                    center = center,
                    radius = (wave1R * 1.15f).coerceAtLeast(10f)
                ),
                radius = (wave1R * 1.15f).coerceAtLeast(10f),
                center = center
            )

            // 2. Wave 1: Leading Crest (Primary shockwave with radiant glow)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.50f * currentA),
                        color.copy(alpha = 0.20f * currentA),
                        Color.Transparent
                    ),
                    center = center,
                    radius = (wave1R + 60f).coerceAtLeast(10f)
                ),
                radius = wave1R,
                center = center
            )
            drawCircle(
                color = color.copy(alpha = 0.90f * currentA),
                radius = wave1R,
                center = center,
                style = Stroke(width = (4f * (1f - currentP) + 1.2f))
            )

            // 3. Wave 2: Secondary Body Crest (Follow-up water ripple)
            if (wave2R > 1f) {
                drawCircle(
                    color = color.copy(alpha = 0.65f * currentA),
                    radius = wave2R,
                    center = center,
                    style = Stroke(width = (3f * (1f - currentP) + 1f))
                )
            }

            // 4. Wave 3: Inner Echo Ripple (Delicate trailing wave)
            if (wave3R > 1f) {
                drawCircle(
                    color = color.copy(alpha = 0.40f * currentA),
                    radius = wave3R,
                    center = center,
                    style = Stroke(width = (2f * (1f - currentP) + 0.8f))
                )
            }
        }
    }
}
