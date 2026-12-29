package com.me.gpscam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.me.gpscam.model.GpsLocationData
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.OverlayFontWeight
import com.me.gpscam.model.OverlayTextAlign
import com.me.gpscam.model.TextEffect

private val VibesFontFamily by lazy {
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.me.gpscam.R.font.vibes))
}
private val StriperFontFamily by lazy {
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.me.gpscam.R.font.striper))
}
private val VerminVibesFontFamily by lazy {
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.me.gpscam.R.font.vermin_vibes))
}
private val HarryPFontFamily by lazy {
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.me.gpscam.R.font.harry_p))
}

/**
 * Apple-style Liquid Glass GPS tag card rendered in Jetpack Compose.
 * Supports frosted diffusion ON/OFF + Strength on the glass layer ONLY,
 * plus 8 crisp Text Effects rendered on razor-sharp foreground text.
 */
@Composable
fun LiquidGlassCard(
    config: OverlayConfig,
    location: GpsLocationData,
    timestampMillis: Long,
    modifier: Modifier = Modifier
) {
    if (!config.visible) return

    val shape = RoundedCornerShape(config.cornerRadiusDp.dp)
    val baseAlpha = config.blockOpacity.coerceIn(0f, 1f)
    val fillAlpha = if (config.blurEnabled) {
        (baseAlpha + 0.14f).coerceAtMost(0.92f)
    } else baseAlpha
    val fillColor = Color(config.blockColorArgb).copy(alpha = fillAlpha)
    val textAlpha = config.textOpacity.coerceIn(0f, 1f)
    val textColor = Color(config.textColorArgb).copy(alpha = textAlpha)
    val effectColor = Color(config.textEffectColorArgb).copy(alpha = textAlpha)
    val borderBase = Color(config.borderColorArgb)
    val bAlpha = config.borderOpacity.coerceIn(0f, 1f)
    val sheenAlpha = config.sheenOpacity.coerceIn(0f, 1f)

    val textAlign = when (config.textAlign) {
        OverlayTextAlign.LEFT -> TextAlign.Start
        OverlayTextAlign.CENTER -> TextAlign.Center
        OverlayTextAlign.RIGHT -> TextAlign.End
    }
    val colAlign = when (config.textAlign) {
        OverlayTextAlign.LEFT -> Alignment.Start
        OverlayTextAlign.CENTER -> Alignment.CenterHorizontally
        OverlayTextAlign.RIGHT -> Alignment.End
    }
    val fontWeight = when (config.fontWeight) {
        OverlayFontWeight.NORMAL -> FontWeight.Normal
        OverlayFontWeight.MEDIUM -> FontWeight.Medium
        OverlayFontWeight.BOLD -> FontWeight.Bold
    }

    val fontFamily = when (config.fontFamily) {
        com.me.gpscam.model.OverlayFontFamily.SYSTEM -> androidx.compose.ui.text.font.FontFamily.SansSerif
        com.me.gpscam.model.OverlayFontFamily.VIBES -> VibesFontFamily
        com.me.gpscam.model.OverlayFontFamily.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
        com.me.gpscam.model.OverlayFontFamily.MONO -> androidx.compose.ui.text.font.FontFamily.Monospace
        com.me.gpscam.model.OverlayFontFamily.CURSIVE -> androidx.compose.ui.text.font.FontFamily.Cursive
        com.me.gpscam.model.OverlayFontFamily.CONDENSED -> androidx.compose.ui.text.font.FontFamily.SansSerif
        com.me.gpscam.model.OverlayFontFamily.STRIPER -> StriperFontFamily
        com.me.gpscam.model.OverlayFontFamily.VERMIN_VIBES -> VerminVibesFontFamily
        com.me.gpscam.model.OverlayFontFamily.HARRY_P -> HarryPFontFamily
    }

    val effectShadow = when (config.textEffect) {
        TextEffect.GLOW -> Shadow(
            color = textColor.copy(alpha = 0.85f * textAlpha),
            offset = Offset.Zero,
            blurRadius = 10f
        )
        TextEffect.NEON -> Shadow(
            color = effectColor.copy(alpha = 0.95f * textAlpha),
            offset = Offset.Zero,
            blurRadius = 14f
        )
        TextEffect.SHADOW_3D -> Shadow(
            color = Color.Black.copy(alpha = 0.88f * textAlpha),
            offset = Offset(2.5f, 3f),
            blurRadius = 1.5f
        )
        TextEffect.ECHO -> Shadow(
            color = effectColor.copy(alpha = 0.72f * textAlpha),
            offset = Offset(3.5f, 2f),
            blurRadius = 0f
        )
        else -> if (config.textShadowEnabled) {
            Shadow(
                color = Color.Black.copy(alpha = 0.65f * textAlpha),
                offset = Offset(0f, 1.5f),
                blurRadius = 3f
            )
        } else null
    }

    val textBrush: Brush? = when (config.textEffect) {
        TextEffect.GRADIENT -> Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFFFD60A).copy(alpha = textAlpha),
                Color(0xFFFF6B6B).copy(alpha = textAlpha),
                effectColor
            )
        )
        TextEffect.CHROME -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = textAlpha),
                Color(0xFFBAC6D6).copy(alpha = textAlpha),
                Color.White.copy(alpha = textAlpha)
            )
        )
        else -> null
    }

    val displayColor = if (config.textEffect == TextEffect.NEON) {
        Color.White.copy(alpha = textAlpha)
    } else textColor

    val bodyStyle = if (textBrush != null) {
        TextStyle(
            brush = textBrush,
            fontSize = config.fontSizeSp.sp,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            lineHeight = (config.fontSizeSp * config.lineSpacingMultiplier).sp,
            textAlign = textAlign,
            shadow = effectShadow
        )
    } else {
        TextStyle(
            color = displayColor,
            fontSize = config.fontSizeSp.sp,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            lineHeight = (config.fontSizeSp * config.lineSpacingMultiplier).sp,
            textAlign = textAlign,
            shadow = effectShadow
        )
    }

    val headlineStyle = if (textBrush != null) {
        TextStyle(
            brush = textBrush,
            fontSize = (config.fontSizeSp * config.headlineScale).sp,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            lineHeight = (config.fontSizeSp * config.headlineScale * 1.18f).sp,
            textAlign = textAlign,
            shadow = effectShadow
        )
    } else {
        TextStyle(
            color = displayColor,
            fontSize = (config.fontSizeSp * config.headlineScale).sp,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            lineHeight = (config.fontSizeSp * config.headlineScale * 1.18f).sp,
            textAlign = textAlign,
            shadow = effectShadow
        )
    }

    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            borderBase.copy(alpha = bAlpha),
            borderBase.copy(alpha = bAlpha * 0.35f),
            borderBase.copy(alpha = bAlpha * 0.78f)
        )
    )

    val vintageIvory = Color(0xFFF5ECE0)
    Box(
        modifier = modifier
            .fillMaxWidth(config.boxWidthFraction.coerceIn(0.42f, 0.96f))
            .clip(shape)
            .then(
                if (config.borderWidthDp > 0.05f && bAlpha > 0.01f) {
                    Modifier.border(width = config.borderWidthDp.dp, brush = borderBrush, shape = shape)
                } else {
                    Modifier
                }
            )
    ) {
        // Lightweight multi-layer frosted diffusion (avoids wasteful live blur over SurfaceView at 4K60/selfie)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(fillColor)
                .drawBehind {
                    if (config.blurEnabled) {
                        val frost = (config.blurRadiusDp / 60f).coerceIn(0.32f, 1f)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    vintageIvory.copy(alpha = 0.24f * frost),
                                    vintageIvory.copy(alpha = 0.10f * frost),
                                    vintageIvory.copy(alpha = 0.19f * frost)
                                )
                            )
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    vintageIvory.copy(alpha = 0.16f * frost),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.18f),
                                radius = size.maxDimension * 0.95f
                            )
                        )
                    }
                    if (sheenAlpha > 0.005f) {
                        drawRect(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.0f to vintageIvory.copy(alpha = sheenAlpha),
                                    0.32f to vintageIvory.copy(alpha = sheenAlpha * 0.22f),
                                    0.70f to Color.Transparent,
                                    1.0f to Color(0xFFE6C068).copy(alpha = sheenAlpha * 0.22f)
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            )
                        )
                    }
                }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(config.paddingDp.dp),
            horizontalAlignment = colAlign
        ) {
            val gapDp = ((config.lineSpacingMultiplier - 1f).coerceAtLeast(0.08f) * 8f).dp

            if (config.showHeadline) {
                val flag = if (config.showFlag) location.flagEmoji() else ""
                val title = buildString {
                    append(location.headline())
                    if (flag.isNotBlank()) append(" ").append(flag)
                }
                StyledEffectText(title, headlineStyle, config.textEffect, effectColor, textAlpha)
                Spacer(Modifier.height(gapDp * 1.2f))
            }

            if (config.showAddress && location.fullAddress.isNotBlank()) {
                StyledEffectText(location.fullAddress, bodyStyle, config.textEffect, effectColor, textAlpha)
                Spacer(Modifier.height(gapDp))
            }

            if (config.showCoordinates) {
                StyledEffectText(
                    config.formatCoordinates(location.latitude, location.longitude),
                    bodyStyle, config.textEffect, effectColor, textAlpha
                )
                Spacer(Modifier.height(gapDp))
            }

            if (config.showAltitude || (config.showAccuracy && location.accuracyMeters != null)) {
                val line = buildList {
                    if (config.showAltitude) add(config.formatAltitude(location.altitudeMeters))
                    if (config.showAccuracy && location.accuracyMeters != null) {
                        add(String.format("±%.1f m", location.accuracyMeters))
                    }
                }.joinToString("  •  ")
                StyledEffectText(line, bodyStyle, config.textEffect, effectColor, textAlpha)
                Spacer(Modifier.height(gapDp))
            }

            if (config.showTimestamp) {
                StyledEffectText(
                    config.formatTimestamp(timestampMillis),
                    bodyStyle, config.textEffect, effectColor, textAlpha
                )
                Spacer(Modifier.height(gapDp))
            }

            if (config.showNote && config.noteText.isNotBlank()) {
                val noteLine = if (config.showNoteLabel) "Note : ${config.noteText}" else config.noteText
                StyledEffectText(noteLine, bodyStyle, config.textEffect, effectColor, textAlpha)
            }
        }
    }
}

@Composable
private fun StyledEffectText(
    text: String,
    style: TextStyle,
    effect: TextEffect,
    effectColor: Color,
    textAlpha: Float
) {
    when (effect) {
        TextEffect.OUTLINE -> {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = text,
                    style = style.copy(
                        color = Color.Black.copy(alpha = 0.85f * textAlpha),
                        shadow = null,
                        drawStyle = Stroke(width = 3.2f, join = StrokeJoin.Round)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(text = text, style = style, modifier = Modifier.fillMaxWidth())
            }
        }
        TextEffect.NEON -> {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = text,
                    style = style.copy(
                        color = effectColor,
                        shadow = Shadow(
                            color = effectColor.copy(alpha = 0.95f),
                            offset = Offset.Zero,
                            blurRadius = 18f
                        )
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(text = text, style = style, modifier = Modifier.fillMaxWidth())
            }
        }
        else -> {
            Text(text = text, style = style, modifier = Modifier.fillMaxWidth())
        }
    }
}
