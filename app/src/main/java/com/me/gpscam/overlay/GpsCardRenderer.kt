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
import com.me.gpscam.model.TextEffect
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws the Apple-style Liquid Glass GPS tag card directly onto an Android [Canvas].
 * Supports optional frosted depth sheen (when Blur is ON) and all 8 TextEffects.
 */
object GpsCardRenderer {

    @Volatile
    var vibesTypeface: Typeface? = null

    @Volatile
    var striperTypeface: Typeface? = null

    @Volatile
    var verminVibesTypeface: Typeface? = null

    @Volatile
    var harryPTypeface: Typeface? = null

    data class RenderedCard(
        val bitmap: Bitmap,
        val drawLeft: Float,
        val drawTop: Float
    )

    private data class CardLayout(
        val entries: List<Triple<String, TextPaint, Float>>,
        val layouts: List<StaticLayout>,
        val boxWidth: Float,
        val boxHeight: Float,
        val left: Float,
        val top: Float,
        val padding: Float,
        val scale: Float,
        val contentWidth: Int,
        val alignment: Layout.Alignment,
        val textAlpha: Int
    )

    /**
     * Pre-renders the Liquid Glass GPS card into a compact standalone Bitmap
     * so 4K 60fps VideoCapture OverlayEffect only runs a single fast drawBitmap per frame.
     */
    fun renderCardToBitmap(
        frameWidth: Int,
        frameHeight: Int,
        config: OverlayConfig,
        location: GpsLocationData,
        timestampMillis: Long = System.currentTimeMillis()
    ): RenderedCard? {
        if (!config.visible || frameWidth <= 0 || frameHeight <= 0) return null
        val layout = measureCardLayout(frameWidth, frameHeight, config, location, timestampMillis) ?: return null
        val desiredPad = (6f * layout.scale).roundToInt().coerceAtLeast(4)
        val maxPadX = ((frameWidth - layout.boxWidth.roundToInt()) / 2).coerceAtLeast(0)
        val maxPadY = ((frameHeight - layout.boxHeight.roundToInt()) / 2).coerceAtLeast(0)
        val haloPadX = desiredPad.coerceAtMost(maxPadX)
        val haloPadY = desiredPad.coerceAtMost(maxPadY)
        val bmpW = (layout.boxWidth.roundToInt() + haloPadX * 2).coerceIn(1, frameWidth)
        val bmpH = (layout.boxHeight.roundToInt() + haloPadY * 2).coerceIn(1, frameHeight)
        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawPreparedCard(
            canvas = canvas,
            layout = layout,
            config = config,
            originX = haloPadX.toFloat(),
            originY = haloPadY.toFloat()
        )
        return RenderedCard(
            bitmap = bmp,
            drawLeft = (layout.left - haloPadX).coerceAtLeast(0f),
            drawTop = (layout.top - haloPadY).coerceAtLeast(0f)
        )
    }

    fun drawCardOnFrame(
        canvas: Canvas,
        frameWidth: Int,
        frameHeight: Int,
        config: OverlayConfig,
        location: GpsLocationData,
        timestampMillis: Long = System.currentTimeMillis()
    ) {
        if (!config.visible || frameWidth <= 0 || frameHeight <= 0) return
        val layout = measureCardLayout(frameWidth, frameHeight, config, location, timestampMillis) ?: return
        drawPreparedCard(canvas, layout, config, originX = layout.left, originY = layout.top)
    }

    private fun measureCardLayout(
        frameWidth: Int,
        frameHeight: Int,
        config: OverlayConfig,
        location: GpsLocationData,
        timestampMillis: Long
    ): CardLayout? {

        val scale = frameWidth.coerceAtMost(frameHeight) / 390f
        val margin = 14f * scale
        val maxBoxWidth = (frameWidth * config.boxWidthFraction).coerceAtLeast(180f * scale)
        val padding = config.paddingDp * scale
        val contentWidth = (maxBoxWidth - padding * 2f).coerceAtLeast(120f).roundToInt()

        val textAlpha = (config.textOpacity.coerceIn(0f, 1f) * 255).roundToInt()
        val textColor = withAlpha(config.textColorArgb, textAlpha)
        val effectColor = withAlpha(config.textEffectColorArgb, textAlpha)

        val weightStyle = when (config.fontWeight) {
            OverlayFontWeight.NORMAL -> Typeface.NORMAL
            OverlayFontWeight.MEDIUM -> Typeface.NORMAL
            OverlayFontWeight.BOLD -> Typeface.BOLD
        }
        val baseFamily: Typeface = when (config.fontFamily) {
            com.me.gpscam.model.OverlayFontFamily.SYSTEM ->
                if (config.fontWeight == OverlayFontWeight.MEDIUM) Typeface.create("sans-serif-medium", Typeface.NORMAL)
                else Typeface.create(Typeface.SANS_SERIF, weightStyle)
            com.me.gpscam.model.OverlayFontFamily.VIBES ->
                vibesTypeface ?: Typeface.create("cursive", weightStyle)
            com.me.gpscam.model.OverlayFontFamily.SERIF ->
                Typeface.create(Typeface.SERIF, weightStyle)
            com.me.gpscam.model.OverlayFontFamily.MONO ->
                Typeface.create(Typeface.MONOSPACE, weightStyle)
            com.me.gpscam.model.OverlayFontFamily.CURSIVE ->
                Typeface.create("cursive", weightStyle)
            com.me.gpscam.model.OverlayFontFamily.CONDENSED ->
                Typeface.create("sans-serif-condensed", weightStyle)
            com.me.gpscam.model.OverlayFontFamily.STRIPER ->
                striperTypeface ?: Typeface.create(Typeface.SANS_SERIF, weightStyle)
            com.me.gpscam.model.OverlayFontFamily.VERMIN_VIBES ->
                verminVibesTypeface ?: Typeface.create(Typeface.SANS_SERIF, weightStyle)
            com.me.gpscam.model.OverlayFontFamily.HARRY_P ->
                harryPTypeface ?: Typeface.create(Typeface.SERIF, weightStyle)
        }
        val bodyTypeface = baseFamily
        val headlineTypeface = Typeface.create(baseFamily, Typeface.BOLD)

        val bodySize = config.fontSizeSp * scale
        val headlineSize = bodySize * config.headlineScale

        val alignment = when (config.textAlign) {
            OverlayTextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            OverlayTextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            OverlayTextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        fun makeTextPaint(sizePx: Float, typeface: Typeface): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (config.textEffect == TextEffect.NEON) withAlpha(Color.WHITE, textAlpha) else textColor
            textSize = sizePx
            this.typeface = typeface

            when (config.textEffect) {
                TextEffect.GLOW -> setShadowLayer(8f * scale, 0f, 0f, withAlpha(config.textColorArgb, (textAlpha * 0.85f).roundToInt()))
                TextEffect.NEON -> setShadowLayer(11f * scale, 0f, 0f, withAlpha(config.textEffectColorArgb, (textAlpha * 0.95f).roundToInt()))
                TextEffect.SHADOW_3D -> setShadowLayer(1.5f * scale, 2.2f * scale, 2.6f * scale, Color.argb((textAlpha * 0.90f).roundToInt(), 0, 0, 0))
                TextEffect.ECHO -> setShadowLayer(0.5f * scale, 2.8f * scale, 1.8f * scale, withAlpha(config.textEffectColorArgb, (textAlpha * 0.72f).roundToInt()))
                TextEffect.GRADIENT -> {
                    shader = LinearGradient(
                        0f, 0f, contentWidth.toFloat(), 0f,
                        intArrayOf(
                            withAlpha(Color.rgb(255, 214, 10), textAlpha),
                            withAlpha(Color.rgb(255, 107, 107), textAlpha),
                            effectColor
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                TextEffect.CHROME -> {
                    shader = LinearGradient(
                        0f, -sizePx * 0.8f, 0f, sizePx * 0.25f,
                        intArrayOf(
                            withAlpha(Color.WHITE, textAlpha),
                            withAlpha(Color.rgb(186, 198, 214), textAlpha),
                            withAlpha(Color.WHITE, textAlpha)
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                else -> if (config.textShadowEnabled) {
                    setShadowLayer(3.5f * scale, 0f, 1.2f * scale, Color.argb((textAlpha * 0.65f).roundToInt(), 0, 0, 0))
                }
            }
        }

        val headlinePaint = makeTextPaint(headlineSize, headlineTypeface)
        val bodyPaint = makeTextPaint(bodySize, bodyTypeface)

        val entries = mutableListOf<Triple<String, TextPaint, Float>>()
        val gapPx = (config.lineSpacingMultiplier - 1f).coerceAtLeast(0.05f) * bodySize * 0.65f

        if (config.showHeadline) {
            val flag = if (config.showFlag) location.flagEmoji() else ""
            val title = buildString {
                append(location.headline())
                if (flag.isNotBlank()) append(" ").append(flag)
            }
            if (title.isNotBlank()) entries.add(Triple(title, headlinePaint, gapPx * 1.3f))
        }
        if (config.showAddress && location.fullAddress.isNotBlank()) {
            entries.add(Triple(location.fullAddress, bodyPaint, gapPx))
        }
        if (config.showCoordinates) {
            entries.add(Triple(config.formatCoordinates(location.latitude, location.longitude), bodyPaint, gapPx))
        }
        if (config.showAltitude || (config.showAccuracy && location.accuracyMeters != null)) {
            val parts = buildList {
                if (config.showAltitude) add(config.formatAltitude(location.altitudeMeters))
                if (config.showAccuracy && location.accuracyMeters != null) {
                    add(String.format("±%.1f m", location.accuracyMeters))
                }
            }
            entries.add(Triple(parts.joinToString("  •  "), bodyPaint, gapPx))
        }
        if (config.showTimestamp) {
            entries.add(Triple(config.formatTimestamp(timestampMillis), bodyPaint, gapPx))
        }
        if (config.showNote && config.noteText.isNotBlank()) {
            val noteLine = if (config.showNoteLabel) "Note : ${config.noteText}" else config.noteText
            entries.add(Triple(noteLine, bodyPaint, 0f))
        }

        if (entries.isEmpty()) return null

        val layouts = entries.map { (text, paint, _) ->
            StaticLayout.Builder
                .obtain(text, 0, text.length, paint, contentWidth)
                .setAlignment(alignment)
                .setIncludePad(false)
                .setLineSpacing(0f, config.lineSpacingMultiplier)
                .build()
        }

        var totalTextHeight = 0f
        var widestLine = 0f
        layouts.forEachIndexed { idx, layout ->
            totalTextHeight += layout.height
            if (idx < layouts.lastIndex) totalTextHeight += entries[idx].third
            for (line in 0 until layout.lineCount) {
                widestLine = max(widestLine, layout.getLineWidth(line))
            }
        }

        val boxWidth = (widestLine + padding * 2f).coerceIn(140f * scale, maxBoxWidth)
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

        return CardLayout(
            entries = entries,
            layouts = layouts,
            boxWidth = boxWidth,
            boxHeight = boxHeight,
            left = left,
            top = top,
            padding = padding,
            scale = scale,
            contentWidth = contentWidth,
            alignment = alignment,
            textAlpha = textAlpha
        )
    }

    private fun drawPreparedCard(
        canvas: Canvas,
        layout: CardLayout,
        config: OverlayConfig,
        originX: Float,
        originY: Float
    ) {
        val entries = layout.entries
        val layouts = layout.layouts
        val boxWidth = layout.boxWidth
        val boxHeight = layout.boxHeight
        val left = originX
        val top = originY
        val padding = layout.padding
        val scale = layout.scale
        val contentWidth = layout.contentWidth
        val alignment = layout.alignment
        val textAlpha = layout.textAlpha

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

        // 1b. Strong frosted depth sheen when Blur is toggled ON
        if (config.blurEnabled) {
            val frostStrength = (config.blurRadiusDp / 60f).coerceIn(0.30f, 1f)
            val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    intArrayOf(
                        Color.argb((72 * frostStrength).roundToInt(), 255, 255, 255),
                        Color.argb((28 * frostStrength).roundToInt(), 255, 255, 255),
                        Color.argb((54 * frostStrength).roundToInt(), 255, 255, 255)
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(rect, radius, radius, frostPaint)
        }

        // 2. Diagonal Apple-style specular liquid sheen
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

        // 4. Text layers (with Outline / Neon double-pass when selected)
        var y = top + padding
        layouts.forEachIndexed { idx, layout ->
            val (text, paint, gapAfter) = entries[idx]
            canvas.save()
            canvas.translate(left + padding, y)

            if (config.textEffect == TextEffect.OUTLINE) {
                val outlinePaint = TextPaint(paint).apply {
                    shader = null
                    clearShadowLayer()
                    style = Paint.Style.STROKE
                    strokeWidth = 2.6f * scale
                    strokeJoin = Paint.Join.ROUND
                    color = Color.argb((textAlpha * 0.88f).roundToInt(), 0, 0, 0)
                }
                StaticLayout.Builder
                    .obtain(text, 0, text.length, outlinePaint, contentWidth)
                    .setAlignment(alignment)
                    .setIncludePad(false)
                    .setLineSpacing(0f, config.lineSpacingMultiplier)
                    .build()
                    .draw(canvas)
            } else if (config.textEffect == TextEffect.NEON) {
                val glowPaint = TextPaint(paint).apply {
                    color = withAlpha(config.textEffectColorArgb, textAlpha)
                    setShadowLayer(14f * scale, 0f, 0f, withAlpha(config.textEffectColorArgb, textAlpha))
                }
                StaticLayout.Builder
                    .obtain(text, 0, text.length, glowPaint, contentWidth)
                    .setAlignment(alignment)
                    .setIncludePad(false)
                    .setLineSpacing(0f, config.lineSpacingMultiplier)
                    .build()
                    .draw(canvas)
            }

            layout.draw(canvas)
            canvas.restore()
            y += layout.height
            if (idx < layouts.lastIndex) y += gapAfter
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
