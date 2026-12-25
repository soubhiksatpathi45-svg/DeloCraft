package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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

/**
 * Pre-allocated paths, brushes, and strokes for [DeloCraftBlueprintLogo] so 120fps
 * intro animations allocate zero heap objects per frame — crucial on budget devices.
 */
private class LogoRenderCache {
    val squirclePath = buildSquirclePath(8f, 8f, 104f, 104f, 26f)
    val innerSquirclePath = buildSquirclePath(12.5f, 12.5f, 95f, 95f, 23f)
    val sheenPath = Path().apply {
        moveTo(0f, 0f)
        lineTo(34f, 0f)
        lineTo(-18f, 120f)
        lineTo(-52f, 120f)
        close()
    }
    val sheenBrush = Brush.linearGradient(
        colors = listOf(
            Color.Transparent,
            Color.White.copy(alpha = 0.24f),
            Color.Transparent
        ),
        start = Offset(-24f, 0f),
        end = Offset(22f, 40f)
    )

    val sheetShadowPath = Path().apply {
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

    val frontSheetPath = Path().apply {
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

    val curlPath = Path().apply {
        moveTo(74.5f, 24.8f)
        cubicTo(77.6f, 27.2f, 79.4f, 31.2f, 81.2f, 35.4f)
        cubicTo(83.4f, 40.4f, 87.6f, 43.1f, 94.5f, 43.8f)
        cubicTo(88.5f, 43.5f, 84.2f, 43.6f, 80.5f, 43.6f)
        cubicTo(76.6f, 43.6f, 74f, 41f, 74f, 37.1f)
        cubicTo(74f, 32.8f, 74.1f, 28.5f, 74.5f, 24.8f)
        close()
    }

    val miniDocPath = Path().apply {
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

    val miniFoldPath = Path().apply {
        moveTo(52.6f, 31.2f)
        lineTo(52.6f, 34f)
        lineTo(55.4f, 34f)
        close()
    }

    val paperclipPath = Path().apply {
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

    val paperclipRimPath = Path().apply {
        moveTo(94.5f, 22.8f)
        lineTo(82.8f, 34.5f)
        cubicTo(80.6f, 36.7f, 80.6f, 40.2f, 82.8f, 42.4f)
        cubicTo(85f, 44.6f, 88.5f, 44.6f, 90.7f, 42.4f)
        lineTo(100.8f, 32.3f)
    }

    // Cached gradients harmonized with obsidian black, deep navy, ruby crimson & champagne gold
    val bgBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF152447), Color(0xFF091224), Color(0xFF03060E)),
        start = Offset(14f, 10f),
        end = Offset(106f, 112f)
    )
    val innerGlowBrush = Brush.radialGradient(
        colors = listOf(Color(0xFF284EA8).copy(alpha = 0.28f), Color(0xFFB92B3E).copy(alpha = 0.12f), Color.Transparent),
        center = Offset(32f, 24f),
        radius = 84f
    )
    val outerRimBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFD1AE62).copy(alpha = 0.78f),
            Color.White.copy(alpha = 0.22f),
            Color(0xFF284EA8).copy(alpha = 0.56f),
            Color(0xFFB92B3E).copy(alpha = 0.42f)
        ),
        start = Offset(12f, 10f),
        end = Offset(108f, 110f)
    )
    val rearSheetBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF1C2F59), Color(0xFF0E1A36)),
        start = Offset(26f, 27f),
        end = Offset(80f, 94f)
    )
    val frontSheetBrush = Brush.linearGradient(
        colors = listOf(Color(0xFFFFFFFF), Color(0xFFF6F4EF), Color(0xFFE5E8F0)),
        start = Offset(35f, 24f),
        end = Offset(95f, 94f)
    )
    val curlBrush = Brush.linearGradient(
        colors = listOf(Color(0xFFC5CCD9), Color(0xFFFFFFFF)),
        start = Offset(74f, 26f),
        end = Offset(93f, 43f)
    )
    val paperclipBrush = Brush.linearGradient(
        colors = listOf(Color(0xFFB89143), Color(0xFFE8D39E), Color.White),
        start = Offset(82f, 42f),
        end = Offset(101f, 24f)
    )

    // Cached strokes
    val innerRimStroke = Stroke(width = 1.0f)
    val outerRimStroke = Stroke(width = 2.3f)
    val rearRimStroke = Stroke(width = 1.6f)
    val sheetRimStroke = Stroke(width = 1.6f)
    val curlRimStroke = Stroke(width = 0.9f)
    val clipShadowStroke = Stroke(width = 5.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val clipBodyStroke = Stroke(width = 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val clipRimStroke = Stroke(width = 1.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // Cached constants
    val rearTopLeft = Offset(26f, 27f)
    val rearSize = Size(54f, 67f)
    val rearCorner = CornerRadius(8f, 8f)
    val rearPivot = Offset(54f, 63f)
    val centerPivot = Offset(60f, 60f)
    val miniPivot = Offset(48f, 38.5f)
    val miniTopLeft = Offset(43f, 33f)
    val miniSize = Size(9f, 11.2f)
    val miniCorner = CornerRadius(1.5f, 1.5f)
    val barCorner = CornerRadius(2.7f, 2.7f)
    val apexRimBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFE8D39E),
            Color(0xFFB92B3E),
            Color(0xFFD1AE62)
        ),
        start = Offset(12f, 10f),
        end = Offset(108f, 110f)
    )
    val apexInnerGlowBrush = Brush.radialGradient(
        colors = listOf(
            Color(0xFFD1AE62).copy(alpha = 0.42f),
            Color(0xFFB92B3E).copy(alpha = 0.22f),
            Color.Transparent
        ),
        center = Offset(60f, 52f),
        radius = 74f
    )
    val shadowColor = Color(0x7302040A)
    val clipShadowColor = Color(0x7302040A)
    val rearRimColor = Color(0xFFD1AE62).copy(alpha = 0.30f)
    val sheetRimColor = Color.White.copy(alpha = 0.90f)
    val curlRimColor = Color(0xFF8390A6).copy(alpha = 0.46f)
    val miniFoldColor = Color(0xFFD1AE62)
    val bar1Color = Color(0xFF1E3F8F)
    val bar2Color = Color(0xFFB92B3E)
    val bar3Color = Color(0xFFC9A45C)
}

/**
 * Static or value-driven DeloCraft blueprint logo backed by pre-allocated geometry/brushes.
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
    sheenProgress: Float = -1f
) {
    DeloCraftBlueprintLogoAnimated(
        modifier = modifier,
        contentDescription = contentDescription,
        enclosureProgress = { enclosureProgress },
        rearSheetProgress = { rearSheetProgress },
        frontSheetProgress = { frontSheetProgress },
        linesProgress = { linesProgress },
        paperclipProgress = { paperclipProgress },
        sheenProgress = { sheenProgress },
        simplified = sheenProgress < 0f
    )
}

/**
 * Zero-recomposition, draw-phase-only animated logo for silky 60–120fps intros on both
 * flagship and budget Android phones. Pass lambda readers (`{ anim.value }`) so Compose
 * skips recomposition completely and executes only GPU Canvas drawing each frame.
 */
@Composable
fun DeloCraftBlueprintLogoAnimated(
    modifier: Modifier = Modifier,
    contentDescription: String? = "DeloCraft logo",
    enclosureProgress: () -> Float = { 1f },
    rearSheetProgress: () -> Float = { 1f },
    frontSheetProgress: () -> Float = { 1f },
    linesProgress: () -> Float = { 1f },
    paperclipProgress: () -> Float = { 1f },
    sheenProgress: () -> Float = { -1f },
    apexGlow: () -> Float = { 0f },
    simplified: Boolean = false
) {
    val cache = remember { LogoRenderCache() }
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
                val enc = enclosureProgress().coerceIn(0f, 1f)
                if (enc <= 0.001f) return@scale
                val glow = if (simplified) 0f else apexGlow().coerceIn(0f, 1f)

                // 1. Squircle glass enclosure
                val encScale = 0.80f + 0.20f * enc
                scale(scaleX = encScale, scaleY = encScale, pivot = cache.centerPivot) {
                    drawPath(path = cache.squirclePath, brush = cache.bgBrush, alpha = enc)

                    if (!simplified) {
                        drawPath(
                            path = cache.squirclePath,
                            brush = cache.innerGlowBrush,
                            alpha = enc
                        )
                        if (glow > 0.01f) {
                            drawPath(
                                path = cache.squirclePath,
                                brush = cache.apexInnerGlowBrush,
                                alpha = glow * enc
                            )
                        }
                    }

                    drawPath(
                        path = cache.innerSquirclePath,
                        color = Color(0xFFD1AE62),
                        alpha = (0.18f + 0.20f * glow) * enc,
                        style = cache.innerRimStroke
                    )

                    drawPath(
                        path = cache.squirclePath,
                        brush = cache.outerRimBrush,
                        alpha = enc,
                        style = cache.outerRimStroke
                    )
                    if (glow > 0.01f) {
                        drawPath(
                            path = cache.squirclePath,
                            brush = cache.apexRimBrush,
                            alpha = 0.82f * glow * enc,
                            style = cache.outerRimStroke
                        )
                    }

                    // 2. Rear tilted document sheet
                    val rear = rearSheetProgress().coerceIn(0f, 1f)
                    if (rear > 0.001f) {
                        val rearAngle = -24f + 12.5f * rear
                        val rearDx = (1f - rear) * -10f
                        val rearDy = (1f - rear) * 12f
                        translate(left = rearDx, top = rearDy) {
                            rotate(degrees = rearAngle, pivot = cache.rearPivot) {
                                drawRoundRect(
                                    brush = cache.rearSheetBrush,
                                    topLeft = cache.rearTopLeft,
                                    size = cache.rearSize,
                                    cornerRadius = cache.rearCorner,
                                    alpha = 0.88f * rear
                                )
                                drawRoundRect(
                                    color = cache.rearRimColor,
                                    topLeft = cache.rearTopLeft,
                                    size = cache.rearSize,
                                    cornerRadius = cache.rearCorner,
                                    alpha = rear,
                                    style = cache.rearRimStroke
                                )
                            }
                        }
                    }

                    // 3. Front upright curled sheet
                    val front = frontSheetProgress().coerceIn(0f, 1f)
                    if (front > 0.001f) {
                        val frontDy = (1f - front) * 14f
                        translate(left = 0f, top = frontDy) {
                            drawFrontCurledSheetCached(
                                cache = cache,
                                alpha = front,
                                linesProgress = linesProgress()
                            )
                        }
                    }

                    // 4. Specular diagonal sheen sweep (zero heap allocation, skipped on budget/simplified)
                    if (!simplified) {
                        val sp = sheenProgress()
                        if (sp in 0f..1f) {
                            clipPath(cache.squirclePath) {
                                val sweepX = -52f + sp * 224f
                                translate(left = sweepX) {
                                    drawPath(
                                        path = cache.sheenPath,
                                        brush = cache.sheenBrush
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Diagonal metallic paperclip fastener
                val clip = paperclipProgress().coerceIn(0f, 1f)
                if (clip > 0.001f) {
                    val clipDx = (1f - clip) * 16f
                    val clipDy = (1f - clip) * -16f
                    translate(left = clipDx, top = clipDy) {
                        drawPaperclipCached(cache = cache, alpha = clip, glow = glow)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawFrontCurledSheetCached(
    cache: LogoRenderCache,
    alpha: Float,
    linesProgress: Float
) {
    drawPath(path = cache.sheetShadowPath, color = cache.shadowColor, alpha = alpha)
    drawPath(path = cache.frontSheetPath, brush = cache.frontSheetBrush, alpha = alpha)
    drawPath(
        path = cache.frontSheetPath,
        color = cache.sheetRimColor,
        alpha = alpha,
        style = cache.sheetRimStroke
    )
    drawPath(path = cache.curlPath, brush = cache.curlBrush, alpha = alpha)
    drawPath(
        path = cache.curlPath,
        color = cache.curlRimColor,
        alpha = alpha,
        style = cache.curlRimStroke
    )

    val lp = linesProgress.coerceIn(0f, 1f)
    if (lp > 0.01f) {
        val glyphAlpha = (lp * 1.6f).coerceIn(0f, 1f) * alpha
        rotate(degrees = -12f, pivot = cache.miniPivot) {
            drawRoundRect(
                color = cache.bar1Color,
                topLeft = cache.miniTopLeft,
                size = cache.miniSize,
                cornerRadius = cache.miniCorner,
                alpha = 0.34f * glyphAlpha
            )
        }
        drawPath(cache.miniDocPath, color = cache.bar1Color, alpha = glyphAlpha)
        drawPath(cache.miniFoldPath, color = cache.miniFoldColor, alpha = 0.78f * glyphAlpha)

        val b1 = (lp / 0.72f).coerceIn(0f, 1f)
        if (b1 > 0.02f) {
            drawRoundRect(
                color = cache.bar1Color,
                topLeft = Offset(44.5f, 57.5f),
                size = Size(42f * b1, 5.4f),
                cornerRadius = cache.barCorner,
                alpha = alpha
            )
        }
        val b2 = ((lp - 0.14f) / 0.72f).coerceIn(0f, 1f)
        if (b2 > 0.02f) {
            drawRoundRect(
                color = cache.bar2Color,
                topLeft = Offset(44.5f, 68.2f),
                size = Size(32.4f * b2, 5.4f),
                cornerRadius = cache.barCorner,
                alpha = alpha
            )
        }
        val b3 = ((lp - 0.28f) / 0.72f).coerceIn(0f, 1f)
        if (b3 > 0.02f) {
            drawRoundRect(
                color = cache.bar3Color,
                topLeft = Offset(44.5f, 78.9f),
                size = Size(22.7f * b3, 5.4f),
                cornerRadius = cache.barCorner,
                alpha = alpha
            )
        }
    }
}

private fun DrawScope.drawPaperclipCached(cache: LogoRenderCache, alpha: Float, glow: Float = 0f) {
    translate(left = 1.0f, top = 1.7f) {
        drawPath(
            path = cache.paperclipPath,
            color = cache.clipShadowColor,
            alpha = alpha,
            style = cache.clipShadowStroke
        )
    }
    drawPath(
        path = cache.paperclipPath,
        brush = cache.paperclipBrush,
        alpha = alpha,
        style = cache.clipBodyStroke
    )
    drawPath(
        path = cache.paperclipRimPath,
        color = Color.White,
        alpha = (0.76f + 0.24f * glow).coerceAtMost(1f) * alpha,
        style = cache.clipRimStroke
    )
}

private fun buildSquirclePath(left: Float, top: Float, width: Float, height: Float, r: Float): Path {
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
