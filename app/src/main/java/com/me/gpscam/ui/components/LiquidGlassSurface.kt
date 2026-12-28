package com.me.gpscam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Reusable Apple-style Liquid Glass modifier applied across the entire app UI:
 * - Translucent tinted glass body
 * - Diagonal specular liquid light sheen
 * - Top-lit hairline glass rim border (bright top edge, soft mid, glowing lower edge)
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    tintColor: Color = Color(0xFF141822),
    tintAlpha: Float = 0.42f,
    sheenAlpha: Float = 0.16f,
    borderAlpha: Float = 0.42f,
    borderWidth: Dp = 1.dp,
    highlightColor: Color = Color.White,
    accentGlow: Color? = null
): Modifier {
    val borderBrush = if (accentGlow != null) {
        Brush.verticalGradient(
            colors = listOf(
                accentGlow.copy(alpha = (borderAlpha + 0.35f).coerceAtMost(1f)),
                Color.White.copy(alpha = borderAlpha * 0.65f),
                accentGlow.copy(alpha = (borderAlpha + 0.15f).coerceAtMost(0.95f))
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                highlightColor.copy(alpha = borderAlpha),
                highlightColor.copy(alpha = borderAlpha * 0.32f),
                highlightColor.copy(alpha = borderAlpha * 0.72f)
            )
        )
    }

    return this
        .clip(shape)
        .background(tintColor.copy(alpha = tintAlpha.coerceIn(0f, 1f)))
        .drawBehind {
            if (sheenAlpha > 0.005f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = sheenAlpha),
                            0.28f to Color.White.copy(alpha = sheenAlpha * 0.25f),
                            0.65f to Color.Transparent,
                            1.0f to Color.White.copy(alpha = sheenAlpha * 0.28f)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            if (accentGlow != null) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentGlow.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.maxDimension * 0.85f
                    )
                )
            }
        }
        .then(
            if (borderWidth > 0.dp && borderAlpha > 0.01f) {
                Modifier.border(width = borderWidth, brush = borderBrush, shape = shape)
            } else {
                Modifier
            }
        )
}

fun Modifier.liquidGlassCircle(
    tintAlpha: Float = 0.38f,
    sheenAlpha: Float = 0.20f,
    borderAlpha: Float = 0.45f,
    accentGlow: Color? = null
): Modifier = liquidGlass(
    shape = CircleShape,
    tintAlpha = tintAlpha,
    sheenAlpha = sheenAlpha,
    borderAlpha = borderAlpha,
    borderWidth = 1.dp,
    accentGlow = accentGlow
)
