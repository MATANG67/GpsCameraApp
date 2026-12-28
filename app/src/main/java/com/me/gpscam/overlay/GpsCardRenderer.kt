package com.me.gpscam.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.me.gpscam.model.GpsLocationData
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.OverlayFontWeight
import com.me.gpscam.model.OverlayPosition
import com.me.gpscam.model.OverlayTextAlign
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws the Apple-style Liquid Glass GPS tag card directly onto an Android [Canvas].
 * Strictly NO BLUR: crisp translucent tint, diagonal specular sheen, and top-lit hairline rim.
 * Used identically for JPEG photo burn-in and CameraX OverlayEffect video burn-in.
 */
object GpsCardRenderer {

    fun drawCardOnFrame(
        canvas: Canvas,
        frameWidth: Int,
        frameHeight: Int,
        config: OverlayConfig,
        location: GpsLocationData,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        if (!config.visible || frameWidth <= 0 || frameHeight <= 0) return

        // Scale relative to a 1080px reference width so photos (4K/12MP) and videos (720p/1080p/4K) match identically
        val scale = frameWidth.coerceAtMost(frameHeight) / 390f
        val margin = 14f * scale
        val maxBoxWidth = (frameWidth * config.boxWidthFraction).coerceAtLeast(180f * scale)
        val padding = config.paddingDp * scale
        val contentWidth = (maxBoxWidth - padding * 2f).coerceAtLeast(120f).roundToInt()

        val textAlpha = (config.textOpacity.coerceIn(0f, 1f) * 255).roundToInt()
        val textColor = withAlpha(config.textColorArgb, textAlpha)

        val bodyTypeface = when (config.fontWeight) {
            OverlayFontWeight.NORMAL -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            OverlayFontWeight.MEDIUM -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            OverlayFontWeight.BOLD -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headlineTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        val bodySize = config.fontSizeSp * scale
        val headlineSize = bodySize * config.headlineScale

        val alignment = when (config.textAlign) {
            OverlayTextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            OverlayTextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            OverlayTextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val shadowRadius = if (config.textShadowEnabled) 3.5f * scale else 0f
        val shadowDy = if (config.textShadowEnabled) 1.2f * scale else 0f
        val shadowColor = Color.argb((textAlpha * 0.65f).roundToInt(), 0, 0, 0)

        fun makeTextPaint(sizePx: Float, typeface: Typeface): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = sizePx
            this.typeface = typeface
            if (config.textShadowEnabled) {
                setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
            }
        }

        val headlinePaint = makeTextPaint(headlineSize, headlineTypeface)
        val bodyPaint = makeTextPaint(bodySize, bodyTypeface)

        val layouts = mutableListOf<StaticLayout>()
        val gaps = mutableListOf<Float>()
        val gapPx = (config.lineSpacingMultiplier - 1f).coerceAtLeast(0.05f) * bodySize * 0.65f

        fun addLine(text: String, paint: TextPaint, extraGapAfter: Float = gapPx) {
            if (text.isBlank()) return
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, contentWidth)
                .setAlignment(alignment)
                .setIncludePad(false)
                .setLineSpacing(0f, config.lineSpacingMultiplier)
                .build()
            layouts.add(layout)
            gaps.add(extraGapAfter)
        }

        if (config.showHeadline) {
            val flag = if (config.showFlag) location.flagEmoji() else ""
            val title = buildString {
                append(location.headline())
                if (flag.isNotBlank()) append(" ").append(flag)
            }
            addLine(title, headlinePaint, gapPx * 1.3f)
        }
        if (config.showAddress) {
            addLine(location.fullAddress, bodyPaint)
        }
        if (config.showCoordinates) {
            addLine(config.formatCoordinates(location.latitude, location.longitude), bodyPaint)
        }
        if (config.showAltitude || (config.showAccuracy && location.accuracyMeters != null)) {
            val parts = buildList {
                if (config.showAltitude) add(config.formatAltitude(location.altitudeMeters))
                if (config.showAccuracy && location.accuracyMeters != null) {
                    add(String.format("±%.1f m", location.accuracyMeters))
                }
            }
            addLine(parts.joinToString("  •  "), bodyPaint)
        }
        if (config.showTimestamp) {
            addLine(config.formatTimestamp(timestampMillis), bodyPaint)
        }
        if (config.showNote && config.noteText.isNotBlank()) {
            val noteLine = if (config.showNoteLabel) "Note : ${config.noteText}" else config.noteText
            addLine(noteLine, bodyPaint, 0f)
        }

        if (layouts.isEmpty()) return

        var totalTextHeight = 0f
        var widestLine = 0f
        layouts.forEachIndexed { idx, layout ->
            totalTextHeight += layout.height
            if (idx < layouts.lastIndex) totalTextHeight += gaps[idx]
            for (line in 0 until layout.lineCount) {
                widestLine = max(widestLine, layout.getLineWidth(line))
            }
        }

        val boxWidth = maxBoxWidth
        val boxHeight = totalTextHeight + padding * 2f

        val baseLeft = when (config.position) {
            OverlayPosition.BOTTOM_LEFT, OverlayPosition.TOP_LEFT -> margin
            OverlayPosition.BOTTOM_RIGHT, OverlayPosition.TOP_RIGHT -> frameWidth - boxWidth - margin
            OverlayPosition.BOTTOM_CENTER, OverlayPosition.TOP_CENTER -> (frameWidth - boxWidth) / 2f
        }
        val baseTop = when (config.position) {
            OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER, OverlayPosition.TOP_RIGHT -> margin * 2.5f
            OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_CENTER, OverlayPosition.BOTTOM_RIGHT ->
                frameHeight - boxHeight - margin
        }

        val left = (baseLeft + config.offsetXFraction * frameWidth)
            .coerceIn(4f * scale, (frameWidth - boxWidth - 4f * scale).coerceAtLeast(4f * scale))
        val top = (baseTop + config.offsetYFraction * frameHeight)
            .coerceIn(4f * scale, (frameHeight - boxHeight - 4f * scale).coerceAtLeast(4f * scale))

        val rect = RectF(left, top, left + boxWidth, top + boxHeight)
        val radius = config.cornerRadiusDp * scale

        // 1. Translucent liquid glass fill
        val baseAlpha = config.blockOpacity.coerceIn(0f, 1f)
        val effectiveFillAlpha = if (config.blurEnabled) (baseAlpha + 0.14f).coerceAtMost(0.92f) else baseAlpha
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = withAlpha(config.blockColorArgb, (effectiveFillAlpha * 255).roundToInt())
        }
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        // 1b. Optional frosted depth sheen when Blur is toggled ON
        if (config.blurEnabled) {
            val frostStrength = (config.blurRadiusDp / 30f).coerceIn(0.25f, 1f)
            val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    intArrayOf(
                        Color.argb((42 * frostStrength).roundToInt(), 255, 255, 255),
                        Color.argb((14 * frostStrength).roundToInt(), 255, 255, 255),
                        Color.argb((30 * frostStrength).roundToInt(), 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(rect, radius, radius, frostPaint)
        }

        // 2. Diagonal Apple-style specular liquid sheen (NO BLUR)
        if (config.sheenOpacity > 0.005f) {
            val sheenAlphaTop = (config.sheenOpacity.coerceIn(0f, 1f) * 255).roundToInt()
            val sheenAlphaMid = (sheenAlphaTop * 0.18f).roundToInt()
            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    intArrayOf(
                        Color.argb(sheenAlphaTop, 255, 255, 255),
                        Color.argb(sheenAlphaMid, 255, 255, 255),
                        Color.argb(0, 255, 255, 255),
                        Color.argb((sheenAlphaTop * 0.25f).roundToInt(), 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.35f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(rect, radius, radius, sheenPaint)
        }

        // 3. Crisp hairline top-lit glass rim border
        val strokePx = (config.borderWidthDp * scale).coerceAtLeast(0f)
        if (strokePx > 0.1f && config.borderOpacity > 0.01f) {
            val bAlpha = (config.borderOpacity.coerceIn(0f, 1f) * 255).roundToInt()
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    intArrayOf(
                        withAlpha(config.borderColorArgb, bAlpha),
                        withAlpha(config.borderColorArgb, (bAlpha * 0.45f).roundToInt()),
                        withAlpha(config.borderColorArgb, (bAlpha * 0.72f).roundToInt())
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            val inset = strokePx / 2f
            canvas.drawRoundRect(
                RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset),
                (radius - inset).coerceAtLeast(0f),
                (radius - inset).coerceAtLeast(0f),
                borderPaint
            )
        }

        // 4. Razor-sharp text layers
        var y = top + padding
        layouts.forEachIndexed { idx, layout ->
            canvas.save()
            canvas.translate(left + padding, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height
            if (idx < layouts.lastIndex) y += gaps[idx]
        }
    }

    fun burnIntoBitmap(
        source: Bitmap,
        config: OverlayConfig,
        location: GpsLocationData,
        timestampMillis: Long = System.currentTimeMillis()
    ): Bitmap {
        val mutable = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val canvas = Canvas(mutable)
        drawCardOnFrame(canvas, mutable.width, mutable.height, config, location, timestampMillis)
        return mutable
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
    }
}
