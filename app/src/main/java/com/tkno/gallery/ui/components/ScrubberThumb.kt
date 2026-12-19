package com.tkno.gallery.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tkno.gallery.data.model.ScrubberShape
import kotlin.math.cos
import kotlin.math.sin

/**
 * Centered thumb indicator for video progress bar / scrubber.
 * Supports various shapes: Circle, Star, Triangle, Square.
 * Guaranteed to be geometrically centered on both axes.
 */
@Composable
fun ScrubberThumb(
    shape: ScrubberShape,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp
) {
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val cx = center.x
            val cy = center.y
            val r = this.size.minDimension / 2f

            when (shape) {
                ScrubberShape.CIRCLE -> {
                    drawCircle(
                        color = color,
                        radius = r,
                        center = center
                    )
                }

                ScrubberShape.STAR -> {
                    val path = Path()
                    val outerR = r
                    val innerR = outerR * 0.42f
                    val step = Math.PI / 5.0

                    for (i in 0 until 10) {
                        val currentR = if (i % 2 == 0) outerR else innerR
                        val angle = -Math.PI / 2.0 + i * step
                        val x = (cx + currentR * cos(angle)).toFloat()
                        val y = (cy + currentR * sin(angle)).toFloat()
                        if (i == 0) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    path.close()
                    drawPath(path = path, color = color)
                }

                ScrubberShape.TRIANGLE -> {
                    val path = Path()
                    // Top vertex
                    val topY = cy - r
                    // Equilateral triangle bottom vertices
                    val rad30 = Math.toRadians(30.0)
                    val bottomY = (cy + r * sin(rad30)).toFloat()
                    val rightX = (cx + r * cos(rad30)).toFloat()
                    val leftX = (cx - r * cos(rad30)).toFloat()

                    path.moveTo(cx, topY)
                    path.lineTo(rightX, bottomY)
                    path.lineTo(leftX, bottomY)
                    path.close()
                    drawPath(path = path, color = color)
                }

                ScrubberShape.SQUARE -> {
                    val side = this.size.minDimension * 0.82f
                    val cornerRadius = CornerRadius(side * 0.16f, side * 0.16f)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(cx - side / 2f, cy - side / 2f),
                        size = Size(side, side),
                        cornerRadius = cornerRadius
                    )
                }
            }
        }
    }
}
