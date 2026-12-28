package com.me.gpscam.ui.components

import android.os.Build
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.me.gpscam.model.GpsLocationData
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.OverlayFontWeight
import com.me.gpscam.model.OverlayTextAlign

/**
 * Apple-style Liquid Glass GPS tag card rendered in Jetpack Compose.
 * Supports optional Blur ON/OFF + Blur Strength on the glass layer ONLY (text stays razor-sharp!).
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
    val textColor = Color(config.textColorArgb).copy(alpha = config.textOpacity.coerceIn(0f, 1f))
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

    val shadow = if (config.textShadowEnabled) {
        Shadow(
            color = Color.Black.copy(alpha = 0.65f * config.textOpacity.coerceIn(0f, 1f)),
            offset = Offset(0f, 1.5f),
            blurRadius = 3f
        )
    } else null

    val bodyStyle = TextStyle(
        color = textColor,
        fontSize = config.fontSizeSp.sp,
        fontWeight = fontWeight,
        lineHeight = (config.fontSizeSp * config.lineSpacingMultiplier).sp,
        textAlign = textAlign,
        shadow = shadow
    )

    val headlineStyle = TextStyle(
        color = textColor,
        fontSize = (config.fontSizeSp * config.headlineScale).sp,
        fontWeight = FontWeight.Bold,
        lineHeight = (config.fontSizeSp * config.headlineScale * 1.18f).sp,
        textAlign = textAlign,
        shadow = shadow
    )

    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            borderBase.copy(alpha = bAlpha),
            borderBase.copy(alpha = bAlpha * 0.35f),
            borderBase.copy(alpha = bAlpha * 0.78f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth(config.boxWidthFraction.coerceIn(0.45f, 0.98f))
            .clip(shape)
            .then(
                if (config.borderWidthDp > 0.05f && bAlpha > 0.01f) {
                    Modifier.border(width = config.borderWidthDp.dp, brush = borderBrush, shape = shape)
                } else {
                    Modifier
                }
            )
    ) {
        // Glass backdrop layer (separately blurred when Blur is ON so text stays crisp!)
        val backdropBlurMod = if (config.blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.blur(
                radius = config.blurRadiusDp.coerceIn(0f, 30f).dp,
                edgeTreatment = BlurredEdgeTreatment.Rectangle
            )
        } else Modifier

        Box(
            modifier = Modifier
                .matchParentSize()
                .then(backdropBlurMod)
                .background(fillColor)
                .drawBehind {
                    // Multi-layered frosted depth sheen when blur is ON
                    if (config.blurEnabled) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.White.copy(alpha = 0.06f),
                                    Color.White.copy(alpha = 0.12f)
                                )
                            )
                        )
                    }
                    // Apple-style diagonal liquid specular reflection
                    if (sheenAlpha > 0.005f) {
                        drawRect(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = sheenAlpha),
                                    0.32f to Color.White.copy(alpha = sheenAlpha * 0.22f),
                                    0.70f to Color.Transparent,
                                    1.0f to Color.White.copy(alpha = sheenAlpha * 0.28f)
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height)
                            )
                        )
                    }
                }
        )

        // Sharp foreground text layer (never blurred)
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
                Text(text = title, style = headlineStyle, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(gapDp * 1.2f))
            }

            if (config.showAddress && location.fullAddress.isNotBlank()) {
                Text(text = location.fullAddress, style = bodyStyle, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(gapDp))
            }

            if (config.showCoordinates) {
                Text(
                    text = config.formatCoordinates(location.latitude, location.longitude),
                    style = bodyStyle,
                    modifier = Modifier.fillMaxWidth()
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
                Text(text = line, style = bodyStyle, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(gapDp))
            }

            if (config.showTimestamp) {
                Text(
                    text = config.formatTimestamp(timestampMillis),
                    style = bodyStyle,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(gapDp))
            }

            if (config.showNote && config.noteText.isNotBlank()) {
                val noteLine = if (config.showNoteLabel) "Note : ${config.noteText}" else config.noteText
                Text(text = noteLine, style = bodyStyle, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
