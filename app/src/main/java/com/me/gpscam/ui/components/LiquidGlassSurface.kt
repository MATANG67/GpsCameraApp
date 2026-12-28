package com.me.gpscam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Realistic multi-layer Apple-style Liquid Glass modifier:
 * - Translucent tinted glass body
 * - Upper curved liquid reflection caustic
 * - Diagonal specular sheen gradient
 * - Outer crisp top-lit rim + subtle inner recessed bevel for 3D optical depth
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    tintColor: Color = Color(0xFF141822),
    tintAlpha: Float = 0.38f,
    sheenAlpha: Float = 0.22f,
    borderAlpha: Float = 0.48f,
    borderWidth: Dp = 1.dp,
    highlightColor: Color = Color.White,
    accentGlow: Color? = null
): Modifier {
    val outerRimBrush = if (accentGlow != null) {
        Brush.verticalGradient(
            colors = listOf(
                accentGlow.copy(alpha = (borderAlpha + 0.38f).coerceAtMost(1f)),
                Color.White.copy(alpha = borderAlpha * 0.55f),
                accentGlow.copy(alpha = (borderAlpha + 0.18f).coerceAtMost(0.95f))
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                highlightColor.copy(alpha = (borderAlpha + 0.16f).coerceAtMost(0.98f)),
                highlightColor.copy(alpha = borderAlpha * 0.22f),
                highlightColor.copy(alpha = (borderAlpha + 0.06f).coerceAtMost(0.88f))
            )
        )
    }

    return this
        .clip(shape)
        .background(tintColor.copy(alpha = tintAlpha.coerceIn(0f, 1f)))
        .drawBehind {
            // Subtle bottom internal refraction shadow for thickness
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = sheenAlpha * 0.65f),
                        0.26f to Color.White.copy(alpha = sheenAlpha * 0.12f),
                        0.68f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.16f)
                    )
                )
            )
            // Diagonal optical specular sheen
            if (sheenAlpha > 0.005f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = sheenAlpha * 1.15f),
                            0.24f to Color.White.copy(alpha = sheenAlpha * 0.28f),
                            0.55f to Color.Transparent,
                            0.82f to Color.White.copy(alpha = sheenAlpha * 0.10f),
                            1.0f to Color.White.copy(alpha = sheenAlpha * 0.32f)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            // Top glossy specular glint bar
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = (sheenAlpha * 1.25f).coerceAtMost(0.45f)),
                        Color.Transparent
                    )
                ),
                topLeft = Offset(size.width * 0.12f, 1.dp.toPx()),
                size = Size(size.width * 0.76f, 1.5.dp.toPx()),
                cornerRadius = CornerRadius(2f, 2f)
            )
            // Inner recessed hairline bevel
            if (size.width > 12f && size.height > 12f) {
                val inset = 1.6.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = borderAlpha * 0.18f),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(width = 0.6.dp.toPx())
                )
            }
            if (accentGlow != null) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentGlow.copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.maxDimension * 0.9f
                    )
                )
            }
        }
        .then(
            if (borderWidth > 0.dp && borderAlpha > 0.01f) {
                Modifier.border(width = borderWidth, brush = outerRimBrush, shape = shape)
            } else {
                Modifier
            }
        )
}

fun Modifier.liquidGlassCircle(
    tintAlpha: Float = 0.34f,
    sheenAlpha: Float = 0.24f,
    borderAlpha: Float = 0.50f,
    accentGlow: Color? = null
): Modifier = liquidGlass(
    shape = CircleShape,
    tintAlpha = tintAlpha,
    sheenAlpha = sheenAlpha,
    borderAlpha = borderAlpha,
    borderWidth = 1.dp,
    accentGlow = accentGlow
)
