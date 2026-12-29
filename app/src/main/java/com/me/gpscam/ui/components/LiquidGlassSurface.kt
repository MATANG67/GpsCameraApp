package com.me.gpscam.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val GlassObsidian = Color(0xFF1A1511)
private val GlassIvory = Color(0xFFF5ECE0)
private val GlassBrass = Color(0xFFE6C068)
private val GlassCoolRefract = Color(0xFF9CE8F5)
private val GlassWarmRefract = Color(0xFFFFD89B)

/**
 * Concentric corner radius formula matching curved mobile displays:
 * innerRadius = max(8.dp, outerRadius - padding).
 */
fun concentricRadius(outerRadius: Dp, padding: Dp): Dp =
    (outerRadius - padding).coerceAtLeast(8.dp)

fun concentricShape(outerRadius: Dp, padding: Dp): RoundedCornerShape =
    RoundedCornerShape(concentricRadius(outerRadius, padding))

/**
 * Smooth adaptive ink color that automatically flips between bright ivory/brass
 * over dark pixels and crisp espresso/bronze ink over bright skies & highlights.
 */
fun adaptiveInkColor(
    bgLuma: Float,
    accent: Boolean = false,
    alpha: Float = 1f
): Color {
    val lightFactor = ((bgLuma - 0.50f) / 0.22f).coerceIn(0f, 1f)
    val base = if (accent) {
        lerp(GlassBrass, Color(0xFF5D3B06), lightFactor)
    } else {
        lerp(GlassIvory, Color(0xFF1A1511), lightFactor)
    }
    return base.copy(alpha = alpha)
}

/**
 * Ultra-lightweight liquid droplet press feedback using GPU-only graphicsLayer
 * (zero layout re-measure — runs smoothly even on older Android phones).
 */
fun Modifier.liquidPress(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.92f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "liquidPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight Optical Liquid Glass modifier built with drawWithCache (zero live blur,
 * zero per-frame Brush allocations — silky 60fps even on older devices!):
 * - Optical Lensing (Refraction): dual-spectrum chromatic Fresnel edge rim (cool top-left
 *   & warm amber bottom-right caustic) + curved dome meniscus bend highlight.
 * - Adaptive Tinting: smoothly shifts body tint & border contrast with [surfaceLuma] (0=dark, 1=bright).
 * - Concentric bevel depth: hairline inner recessed edge mimics curved glass thickness.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(20.dp),
    tintColor: Color = GlassObsidian,
    tintAlpha: Float = 0.34f,
    sheenAlpha: Float = 0.22f,
    borderAlpha: Float = 0.46f,
    borderWidth: Dp = 1.dp,
    highlightColor: Color = GlassIvory,
    accentGlow: Color? = null,
    vintageBevel: Boolean = true,
    surfaceLuma: Float = 0.22f,
    useAdaptiveTint: Boolean = false
): Modifier {
    val lightFactor = if (useAdaptiveTint) ((surfaceLuma - 0.50f) / 0.22f).coerceIn(0f, 1f) else 0f
    val effectiveTint = if (useAdaptiveTint) {
        lerp(tintColor, GlassIvory, lightFactor * 0.72f)
    } else tintColor
    val effectiveTintAlpha = if (useAdaptiveTint) {
        (tintAlpha + lightFactor * 0.14f).coerceIn(0.08f, 0.78f)
    } else tintAlpha.coerceIn(0f, 1f)

    // Lensing outer rim: subtle optical refraction without heavy solid border
    val outerRimBrush = if (accentGlow != null) {
        Brush.linearGradient(
            colors = listOf(
                accentGlow.copy(alpha = (borderAlpha + 0.34f).coerceAtMost(1f)),
                GlassCoolRefract.copy(alpha = borderAlpha * 0.55f),
                highlightColor.copy(alpha = borderAlpha * 0.42f),
                accentGlow.copy(alpha = (borderAlpha + 0.18f).coerceAtMost(0.95f))
            )
        )
    } else if (useAdaptiveTint && lightFactor > 0.5f) {
        // Dark-edge optical contour over bright skies so borders stay effortlessly visible
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = (borderAlpha + 0.25f).coerceAtMost(0.92f)),
                Color(0xFF1A1511).copy(alpha = borderAlpha * 0.34f * lightFactor),
                GlassWarmRefract.copy(alpha = borderAlpha * 0.42f),
                Color(0xFF1A1511).copy(alpha = borderAlpha * 0.28f * lightFactor)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                highlightColor.copy(alpha = (borderAlpha + 0.22f).coerceAtMost(0.96f)),
                GlassCoolRefract.copy(alpha = borderAlpha * 0.28f),
                if (vintageBevel) GlassBrass.copy(alpha = borderAlpha * 0.34f) else highlightColor.copy(alpha = borderAlpha * 0.24f),
                GlassWarmRefract.copy(alpha = borderAlpha * 0.46f)
            )
        )
    }

    return this
        .clip(shape)
        .background(effectiveTint.copy(alpha = effectiveTintAlpha))
        .drawWithCache {
            val w = size.width
            val h = size.height
            val minDim = size.minDimension

            // Cached gradients (allocated only on size change — huge win for older GPUs!)
            val meniscusBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to highlightColor.copy(alpha = sheenAlpha * (0.72f - lightFactor * 0.2f)),
                    0.18f to highlightColor.copy(alpha = sheenAlpha * 0.18f),
                    0.55f to Color.Transparent,
                    0.85f to Color(0xFF0A0705).copy(alpha = 0.08f + (1f - lightFactor) * 0.10f),
                    1.0f to highlightColor.copy(alpha = sheenAlpha * 0.28f)
                )
            )
            // Dual-spectrum curved lens refraction sweep (simulates background bending at edges)
            val lensWarpBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to GlassCoolRefract.copy(alpha = sheenAlpha * 0.36f),
                    0.16f to highlightColor.copy(alpha = sheenAlpha * 0.68f),
                    0.38f to Color.Transparent,
                    0.74f to Color.Transparent,
                    0.90f to GlassWarmRefract.copy(alpha = sheenAlpha * 0.30f),
                    1.0f to highlightColor.copy(alpha = sheenAlpha * 0.44f)
                ),
                start = Offset.Zero,
                end = Offset(w, h)
            )
            val glintBarBrush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = (sheenAlpha * 1.35f).coerceAtMost(0.50f)),
                    Color.Transparent
                )
            )
            val accentRadial = accentGlow?.let {
                Brush.radialGradient(
                    colors = listOf(it.copy(alpha = 0.26f), Color.Transparent),
                    center = Offset(w * 0.5f, 0f),
                    radius = size.maxDimension * 0.92f
                )
            }
            val bevelInset = 1.5.dp.toPx()
            val bevelRadius = (minDim * 0.38f).coerceAtMost(20.dp.toPx())
            val bevelColor = if (useAdaptiveTint && lightFactor > 0.5f) {
                Color(0xFF1A1511).copy(alpha = borderAlpha * 0.16f * lightFactor)
            } else if (vintageBevel) {
                GlassBrass.copy(alpha = borderAlpha * 0.24f)
            } else {
                highlightColor.copy(alpha = borderAlpha * 0.20f)
            }
            val bevelStroke = Stroke(width = 0.75.dp.toPx())
            val cornerRad = CornerRadius(bevelRadius, bevelRadius)
            val glintTop = Offset(w * 0.14f, 1.dp.toPx())
            val glintSize = Size(w * 0.72f, 1.5.dp.toPx())
            val innerArcStroke = Stroke(width = 1.1.dp.toPx())
            val innerEdgeBrush = Brush.horizontalGradient(
                colors = listOf(
                    GlassCoolRefract.copy(alpha = borderAlpha * 0.24f),
                    Color.Transparent,
                    GlassWarmRefract.copy(alpha = borderAlpha * 0.22f)
                )
            )

            onDrawBehind {
                drawRect(brush = meniscusBrush)
                if (sheenAlpha > 0.005f) {
                    drawRect(brush = lensWarpBrush)
                }
                if (w > 18f) {
                    drawRoundRect(
                        brush = glintBarBrush,
                        topLeft = glintTop,
                        size = glintSize,
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }
                if (w > 14f && h > 14f) {
                    // Subtle prismatic inner refraction arc
                    drawRoundRect(
                        brush = innerEdgeBrush,
                        topLeft = Offset(bevelInset, bevelInset),
                        size = Size(w - bevelInset * 2, h - bevelInset * 2),
                        cornerRadius = cornerRad,
                        style = innerArcStroke
                    )
                    // Hairline recessed bevel for curved glass depth
                    drawRoundRect(
                        color = bevelColor,
                        topLeft = Offset(bevelInset + 0.5f, bevelInset + 0.5f),
                        size = Size((w - bevelInset * 2 - 1f).coerceAtLeast(1f), (h - bevelInset * 2 - 1f).coerceAtLeast(1f)),
                        cornerRadius = cornerRad,
                        style = bevelStroke
                    )
                }
                if (accentRadial != null) {
                    drawRect(brush = accentRadial)
                }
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
    tintColor: Color = GlassObsidian,
    tintAlpha: Float = 0.34f,
    sheenAlpha: Float = 0.24f,
    borderAlpha: Float = 0.48f,
    accentGlow: Color? = null,
    surfaceLuma: Float = 0.22f,
    useAdaptiveTint: Boolean = false
): Modifier = liquidGlass(
    shape = CircleShape,
    tintColor = tintColor,
    tintAlpha = tintAlpha,
    sheenAlpha = sheenAlpha,
    borderAlpha = borderAlpha,
    borderWidth = 1.dp,
    accentGlow = accentGlow,
    surfaceLuma = surfaceLuma,
    useAdaptiveTint = useAdaptiveTint
)
