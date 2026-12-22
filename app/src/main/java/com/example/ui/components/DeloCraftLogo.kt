package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.DeloCrimson
import com.example.ui.theme.DeloSapphire
import com.example.ui.theme.DeloSapphireLight

/**
 * Hardware-accelerated Jetpack Compose rendering of the DeloCraft blueprint logo
 * (squircle glass enclosure, stacked sheets with curled top-right corner, nested mini doc icon,
 * 3 decreasing text bars, and diagonal paperclip retention fastener).
 *
 * Accepts independent animation progress drivers (0f..1f) so the opening transition stays
 * razor-sharp and zero-allocation on budget Android phones.
 */
@Composable
fun DeloCraftBlueprintLogo(
    modifier: Modifier = Modifier,
    contentDescription: String? = "DeloCraft logo",
    enclosureProgress: Float = 1f,
    rearSheetProgress: Float = 1f,
    frontSheetProgress: Float = 1f,
    linesProgress: Float = 1f,
    paperclipProgress: Float = 1f,
    sheenProgress: Float = -1f // -1f disables sweep; 0f..1f sweeps diagonal liquid glass highlight
) {
    val semanticsMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Canvas(modifier = semanticsMod) {
        val sx = size.width / 120f
        val sy = size.height / 120f
        val u = minOf(sx, sy)
        val ox = (size.width - 120f * u) * 0.5f
        val oy = (size.height - 120f * u) * 0.5f

        translate(left = ox, top = oy) {
            scale(scaleX = u, scaleY = u, pivot = Offset.Zero) {
                val enc = enclosureProgress.coerceIn(0f, 1f)
                if (enc <= 0.001f) return@scale

                // 1. Squircle glass enclosure
                val encScale = 0.80f + 0.20f * enc
                scale(scaleX = encScale, scaleY = encScale, pivot = Offset(60f, 60f)) {
                    val squirclePath = squirclePath(8f, 8f, 104f, 104f, 26f)

                    drawPath(
                        path = squirclePath,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF1F2B46), Color(0xFF121826), Color(0xFF0B0E17)),
                            start = Offset(14f, 10f),
                            end = Offset(106f, 112f)
                        ),
                        alpha = enc
                    )

                    // Subtle inner sapphire refraction glow
                    drawPath(
                        path = squirclePath,
                        brush = Brush.radialGradient(
                            colors = listOf(DeloSapphire.copy(alpha = 0.30f * enc), Color.Transparent),
                            center = Offset(32f, 24f),
                            radius = 84f
                        )
                    )

                    // Inner recessed bevel rim
                    val innerSquircle = squirclePath(12.5f, 12.5f, 95f, 95f, 23f)
                    drawPath(
                        path = innerSquircle,
                        color = Color.White.copy(alpha = 0.16f * enc),
                        style = Stroke(width = 1.0f)
                    )

                    // Outer glass specular rim
                    drawPath(
                        path = squirclePath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFA8C3FF).copy(alpha = 0.88f * enc),
                                DeloSapphire.copy(alpha = 0.55f * enc),
                                DeloSapphireLight.copy(alpha = 0.34f * enc),
                                DeloCrimson.copy(alpha = 0.48f * enc)
                            ),
                            start = Offset(12f, 10f),
                            end = Offset(108f, 110f)
                        ),
                        style = Stroke(width = 2.3f)
                    )

                    // 2. Rear tilted document sheet
                    val rear = rearSheetProgress.coerceIn(0f, 1f)
                    if (rear > 0.001f) {
                        val rearAngle = -22f + 10.5f * rear
                        val rearDx = (1f - rear) * -8f
                        val rearDy = (1f - rear) * 10f
                        translate(left = rearDx, top = rearDy) {
                            rotate(degrees = rearAngle, pivot = Offset(54f, 63f)) {
                                drawRoundRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(Color(0xFF354F8C), Color(0xFF1B2847)),
                                        start = Offset(26f, 27f),
                                        end = Offset(80f, 94f)
                                    ),
                                    topLeft = Offset(26f, 27f),
                                    size = Size(54f, 67f),
                                    cornerRadius = CornerRadius(8f, 8f),
                                    alpha = 0.88f * rear
                                )
                                drawRoundRect(
                                    color = DeloSapphireLight.copy(alpha = 0.55f * rear),
                                    topLeft = Offset(26f, 27f),
                                    size = Size(54f, 67f),
                                    cornerRadius = CornerRadius(8f, 8f),
                                    style = Stroke(width = 1.6f)
                                )
                            }
                        }
                    }

                    // 3. Front upright document sheet with curled top-right corner
                    val front = frontSheetProgress.coerceIn(0f, 1f)
                    if (front > 0.001f) {
                        val frontDy = (1f - front) * 12f
                        translate(left = 0f, top = frontDy) {
                            drawFrontCurledSheet(alpha = front, linesProgress = linesProgress)
                        }
                    }

                    // 4. Optional liquid-glass specular sheen sweep across enclosure
                    if (sheenProgress in 0f..1f) {
                        clipPath(squirclePath) {
                            val sweepX = -50f + sheenProgress * 220f
                            val sheenPath = Path().apply {
                                moveTo(sweepX, 0f)
                                lineTo(sweepX + 34f, 0f)
                                lineTo(sweepX - 18f, 120f)
                                lineTo(sweepX - 52f, 120f)
                                close()
                            }
                            drawPath(
                                path = sheenPath,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.28f),
                                        Color.Transparent
                                    ),
                                    start = Offset(sweepX - 24f, 0f),
                                    end = Offset(sweepX + 24f, 40f)
                                )
                            )
                        }
                    }
                }

                // 5. Diagonal paperclip fastener clipping curled corner to enclosure
                val clip = paperclipProgress.coerceIn(0f, 1f)
                if (clip > 0.001f) {
                    val clipDx = (1f - clip) * 14f
                    val clipDy = (1f - clip) * -14f
                    translate(left = clipDx, top = clipDy) {
                        drawPaperclip(alpha = clip)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawFrontCurledSheet(alpha: Float, linesProgress: Float) {
    val shadowPath = Path().apply {
        moveTo(45f, 25.5f)
        lineTo(72f, 25.5f)
        cubicTo(78f, 25.5f, 82.5f, 30f, 85.5f, 35f)
        cubicTo(88.5f, 40f, 93f, 43.5f, 96.5f, 46f)
        lineTo(96.5f, 87f)
        cubicTo(96.5f, 91.8f, 92.8f, 95.5f, 88f, 95.5f)
        lineTo(45f, 95.5f)
        cubicTo(40.2f, 95.5f, 36.5f, 91.8f, 36.5f, 87f)
        lineTo(36.5f, 34f)
        cubicTo(36.5f, 29.2f, 40.2f, 25.5f, 45f, 25.5f)
        close()
    }
    drawPath(path = shadowPath, color = Color(0x55050810), alpha = alpha)

    val sheetPath = Path().apply {
        moveTo(44f, 23.5f)
        lineTo(69.5f, 23.5f)
        cubicTo(74.5f, 23.5f, 78.2f, 26.8f, 81.2f, 32.2f)
        cubicTo(84.1f, 37.4f, 88.2f, 41.2f, 94.2f, 43.2f)
        cubicTo(95f, 43.5f, 95.5f, 44.3f, 95.5f, 45.2f)
        lineTo(95.5f, 84.5f)
        cubicTo(95.5f, 89.5f, 91.5f, 93.5f, 86.5f, 93.5f)
        lineTo(44f, 93.5f)
        cubicTo(39f, 93.5f, 35f, 89.5f, 35f, 84.5f)
        lineTo(35f, 32.5f)
        cubicTo(35f, 27.5f, 39f, 23.5f, 44f, 23.5f)
        close()
    }
    drawPath(
        path = sheetPath,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFF6F9FF), Color(0xFFE6EEFC), Color(0xFFD1DEF7)),
            start = Offset(35f, 24f),
            end = Offset(95f, 94f)
        ),
        alpha = alpha
    )
    drawPath(
        path = sheetPath,
        color = Color.White.copy(alpha = 0.85f * alpha),
        style = Stroke(width = 1.6f)
    )

    // Curled corner fold underside
    val curlPath = Path().apply {
        moveTo(74.5f, 24.8f)
        cubicTo(77.6f, 27.2f, 79.4f, 31.2f, 81.2f, 35.4f)
        cubicTo(83.4f, 40.4f, 87.6f, 43.1f, 94.5f, 43.8f)
        cubicTo(88.5f, 43.5f, 84.2f, 43.6f, 80.5f, 43.6f)
        cubicTo(76.6f, 43.6f, 74f, 41f, 74f, 37.1f)
        cubicTo(74f, 32.8f, 74.1f, 28.5f, 74.5f, 24.8f)
        close()
    }
    drawPath(
        path = curlPath,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFB6CBFA), Color(0xFFF1F5FF)),
            start = Offset(74f, 26f),
            end = Offset(93f, 43f)
        ),
        alpha = alpha
    )
    drawPath(
        path = curlPath,
        color = Color(0xFF8FB1FF).copy(alpha = 0.45f * alpha),
        style = Stroke(width = 0.9f)
    )

    // Nested mini doc glyph + 3 horizontal decreasing text bars
    val lp = linesProgress.coerceIn(0f, 1f)
    if (lp > 0.01f) {
        val glyphAlpha = (lp * 1.6f).coerceIn(0f, 1f) * alpha
        rotate(degrees = -12f, pivot = Offset(48f, 38.5f)) {
            drawRoundRect(
                color = DeloSapphire.copy(alpha = 0.34f * glyphAlpha),
                topLeft = Offset(43f, 33f),
                size = Size(9f, 11.2f),
                cornerRadius = CornerRadius(1.5f, 1.5f)
            )
        }
        val miniDoc = Path().apply {
            moveTo(47.6f, 31.2f)
            lineTo(52.6f, 31.2f)
            lineTo(55.4f, 34f)
            lineTo(55.4f, 41.4f)
            cubicTo(55.4f, 42.2f, 54.8f, 42.8f, 54f, 42.8f)
            lineTo(47.6f, 42.8f)
            cubicTo(46.8f, 42.8f, 46.2f, 42.2f, 46.2f, 41.4f)
            lineTo(46.2f, 32.6f)
            cubicTo(46.2f, 31.8f, 46.8f, 31.2f, 47.6f, 31.2f)
            close()
        }
        drawPath(miniDoc, color = DeloSapphire, alpha = glyphAlpha)
        val miniFold = Path().apply {
            moveTo(52.6f, 31.2f)
            lineTo(52.6f, 34f)
            lineTo(55.4f, 34f)
            close()
        }
        drawPath(miniFold, color = Color(0xFFDCE8FF), alpha = 0.78f * glyphAlpha)

        // Bar 1 (longest) - DeloSapphire
        val b1 = (lp / 0.72f).coerceIn(0f, 1f)
        if (b1 > 0.02f) {
            drawRoundRect(
                color = DeloSapphire,
                topLeft = Offset(44.5f, 57.5f),
                size = Size(42f * b1, 5.4f),
                cornerRadius = CornerRadius(2.7f, 2.7f),
                alpha = alpha
            )
        }
        // Bar 2 (medium) - DeloSapphireLight
        val b2 = ((lp - 0.14f) / 0.72f).coerceIn(0f, 1f)
        if (b2 > 0.02f) {
            drawRoundRect(
                color = DeloSapphireLight,
                topLeft = Offset(44.5f, 68.2f),
                size = Size(32.4f * b2, 5.4f),
                cornerRadius = CornerRadius(2.7f, 2.7f),
                alpha = alpha
            )
        }
        // Bar 3 (shortest) - DeloCrimson brand accent
        val b3 = ((lp - 0.28f) / 0.72f).coerceIn(0f, 1f)
        if (b3 > 0.02f) {
            drawRoundRect(
                color = DeloCrimson,
                topLeft = Offset(44.5f, 78.9f),
                size = Size(22.7f * b3, 5.4f),
                cornerRadius = CornerRadius(2.7f, 2.7f),
                alpha = alpha
            )
        }
    }
}

private fun DrawScope.drawPaperclip(alpha: Float) {
    val clipPath = Path().apply {
        moveTo(94.5f, 22.8f)
        lineTo(82.8f, 34.5f)
        cubicTo(80.6f, 36.7f, 80.6f, 40.2f, 82.8f, 42.4f)
        cubicTo(85f, 44.6f, 88.5f, 44.6f, 90.7f, 42.4f)
        lineTo(100.8f, 32.3f)
        cubicTo(102.3f, 30.8f, 102.3f, 28.3f, 100.8f, 26.8f)
        cubicTo(99.3f, 25.3f, 96.8f, 25.3f, 95.3f, 26.8f)
        lineTo(86.7f, 35.4f)
        cubicTo(85.9f, 36.2f, 85.9f, 37.5f, 86.7f, 38.3f)
        cubicTo(87.5f, 39.1f, 88.8f, 39.1f, 89.6f, 38.3f)
        lineTo(96.5f, 31.4f)
    }

    // Soft cast shadow onto curled corner
    translate(left = 1.0f, top = 1.7f) {
        drawPath(
            path = clipPath,
            color = Color(0x66060A14),
            alpha = alpha,
            style = Stroke(width = 5.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Metallic gradient fastener body (crimson anchor tip -> sapphire -> bright silver)
    drawPath(
        path = clipPath,
        brush = Brush.linearGradient(
            colors = listOf(DeloCrimson, Color(0xFF8FB1FF), Color(0xFFF5F8FF)),
            start = Offset(82f, 42f),
            end = Offset(101f, 24f)
        ),
        alpha = alpha,
        style = Stroke(width = 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Thin white specular rim along paperclip outer ridge
    val rimHighlight = Path().apply {
        moveTo(94.5f, 22.8f)
        lineTo(82.8f, 34.5f)
        cubicTo(80.6f, 36.7f, 80.6f, 40.2f, 82.8f, 42.4f)
        cubicTo(85f, 44.6f, 88.5f, 44.6f, 90.7f, 42.4f)
        lineTo(100.8f, 32.3f)
    }
    drawPath(
        path = rimHighlight,
        color = Color.White.copy(alpha = 0.72f * alpha),
        style = Stroke(width = 1.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun squirclePath(left: Float, top: Float, width: Float, height: Float, r: Float): Path {
    val right = left + width
    val bottom = top + height
    return Path().apply {
        moveTo(left + r, top)
        lineTo(right - r, top)
        cubicTo(right - r * 0.35f, top, right, top + r * 0.35f, right, top + r)
        lineTo(right, bottom - r)
        cubicTo(right, bottom - r * 0.35f, right - r * 0.35f, bottom, right - r, bottom)
        lineTo(left + r, bottom)
        cubicTo(left + r * 0.35f, bottom, left, bottom - r * 0.35f, left, bottom - r)
        lineTo(left, top + r)
        cubicTo(left, top + r * 0.35f, left + r * 0.35f, top, left + r, top)
        close()
    }
}
