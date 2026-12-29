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
 * Realistic multi-layer Vintage Liquid Glass modifier:
 * - Smoked obsidian-sepia translucent glass body
 * - Warm champagne-ivory top caustic glint & diagonal specular sheen
 * - Outer crisp top-lit rim + delicate antique brass recessed hairline bevel
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    tintColor: Color = Color(0xFF1A1511),
    tintAlpha: Float = 0.40f,
    sheenAlpha: Float = 0.22f,
    borderAlpha: Float = 0.48f,
    borderWidth: Dp = 1.dp,
    highlightColor: Color = Color(0xFFF5ECE0),
    accentGlow: Color? = null,
    vintageBevel: Boolean = true
): Modifier {
    val brassRim = Color(0xFFE6C068)
    val outerRimBrush = if (accentGlow != null) {
        Brush.verticalGradient(
            colors = listOf(
                accentGlow.copy(alpha = (borderAlpha + 0.36f).coerceAtMost(1f)),
                highlightColor.copy(alpha = borderAlpha * 0.50f),
                accentGlow.copy(alpha = (borderAlpha + 0.16f).coerceAtMost(0.95f))
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                highlightColor.copy(alpha = (borderAlpha + 0.14f).coerceAtMost(0.98f)),
                if (vintageBevel) brassRim.copy(alpha = borderAlpha * 0.30f) else highlightColor.copy(alpha = borderAlpha * 0.22f),
                highlightColor.copy(alpha = (borderAlpha + 0.04f).coerceAtMost(0.86f))
            )
        )
    }

    return this
        .clip(shape)
        .background(tintColor.copy(alpha = tintAlpha.coerceIn(0f, 1f)))
        .drawBehind {
            // Subtle warm top highlight & deep vintage bottom refraction shadow
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to highlightColor.copy(alpha = sheenAlpha * 0.62f),
                        0.24f to highlightColor.copy(alpha = sheenAlpha * 0.12f),
                        0.68f to Color.Transparent,
                        1.0f to Color(0xFF0A0705).copy(alpha = 0.24f)
                    )
                )
            )
            // Diagonal optical specular sheen
            if (sheenAlpha > 0.005f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to highlightColor.copy(alpha = sheenAlpha * 1.05f),
                            0.24f to highlightColor.copy(alpha = sheenAlpha * 0.24f),
                            0.55f to Color.Transparent,
                            0.82f to brassRim.copy(alpha = sheenAlpha * 0.12f),
                            1.0f to highlightColor.copy(alpha = sheenAlpha * 0.28f)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            // Top glossy champagne specular glint bar
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        highlightColor.copy(alpha = (sheenAlpha * 1.2f).coerceAtMost(0.42f)),
                        Color.Transparent
                    )
                ),
                topLeft = Offset(size.width * 0.12f, 1.dp.toPx()),
                size = Size(size.width * 0.76f, 1.4.dp.toPx()),
                cornerRadius = CornerRadius(2f, 2f)
            )
            // Inner recessed hairline bevel with warm antique brass hint
            if (size.width > 12f && size.height > 12f) {
                val inset = 1.6.dp.toPx()
                val bevelColor = if (vintageBevel) brassRim.copy(alpha = borderAlpha * 0.22f)
                else highlightColor.copy(alpha = borderAlpha * 0.18f)
                drawRoundRect(
                    color = bevelColor,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(width = 0.65.dp.toPx())
                )
            }
            if (accentGlow != null) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentGlow.copy(alpha = 0.24f), Color.Transparent),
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
    tintColor: Color = Color(0xFF1A1511),
    tintAlpha: Float = 0.36f,
    sheenAlpha: Float = 0.24f,
    borderAlpha: Float = 0.50f,
    accentGlow: Color? = null
): Modifier = liquidGlass(
    shape = CircleShape,
    tintColor = tintColor,
    tintAlpha = tintAlpha,
    sheenAlpha = sheenAlpha,
    borderAlpha = borderAlpha,
    borderWidth = 1.dp,
    accentGlow = accentGlow
)
