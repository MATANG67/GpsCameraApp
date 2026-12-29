package com.me.gpscam.model

import android.graphics.Color
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

enum class CoordFormat(val label: String) {
    DECIMAL("Decimal"),
    DMS("DMS")
}

enum class AltitudeUnit(val label: String, val suffix: String) {
    METERS("Meters", "m"),
    FEET("Feet", "ft")
}

enum class OverlayFontWeight(val label: String) {
    NORMAL("Regular"),
    MEDIUM("Medium"),
    BOLD("Bold")
}

enum class OverlayFontFamily(val label: String) {
    SYSTEM("System"),
    VIBES("Vibes"),
    SERIF("Serif"),
    MONO("Mono"),
    CURSIVE("Cursive"),
    CONDENSED("Condensed"),
    STRIPER("Striper"),
    VERMIN_VIBES("Vermin Vibes"),
    HARRY_P("Harry P")
}

enum class OverlayTextAlign(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

enum class TextEffect(val label: String) {
    NONE("Normal"),
    GLOW("Glow"),
    NEON("Neon"),
    OUTLINE("Outline"),
    SHADOW_3D("3D"),
    GRADIENT("Gradient"),
    CHROME("Chrome"),
    ECHO("Echo")
}

enum class OverlayPosition(val label: String) {
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_RIGHT("Bottom Right"),
    TOP_CENTER("Top Center"),
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right")
}

/**
 * Fully editable Apple-style Liquid Glass GPS overlay block configuration.
 */
data class OverlayConfig(
    val visible: Boolean = true,

    // Colors & Opacities
    val blockColorArgb: Int = Color.rgb(18, 22, 30),
    val blockOpacity: Float = 0.28f,
    val textColorArgb: Int = Color.WHITE,
    val textOpacity: Float = 0.98f,
    val borderColorArgb: Int = Color.WHITE,
    val borderOpacity: Float = 0.42f,
    val borderWidthDp: Float = 1.2f,
    val sheenOpacity: Float = 0.22f, // Liquid glass diagonal reflection
    val blurEnabled: Boolean = false, // Optional strong frosted blur inside the GPS box
    val blurRadiusDp: Float = 22f,

    // Shape & Layout
    val cornerRadiusDp: Float = 16f,
    val boxWidthFraction: Float = 0.88f, // 0.50f .. 0.96f
    val paddingDp: Float = 14f,
    val position: OverlayPosition = OverlayPosition.BOTTOM_CENTER,
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f,

    // Typography & Text Effects
    val fontSizeSp: Float = 11.5f,
    val headlineScale: Float = 1.32f,
    val fontWeight: OverlayFontWeight = OverlayFontWeight.MEDIUM,
    val fontFamily: OverlayFontFamily = OverlayFontFamily.SYSTEM,
    val textAlign: OverlayTextAlign = OverlayTextAlign.LEFT,
    val lineSpacingMultiplier: Float = 1.28f,
    val textShadowEnabled: Boolean = true,
    val textEffect: TextEffect = TextEffect.NONE,
    val textEffectColorArgb: Int = Color.rgb(100, 210, 255),

    // Field Content & Toggles
    val showHeadline: Boolean = true,
    val showFlag: Boolean = true,
    val showAddress: Boolean = true,
    val showCoordinates: Boolean = true,
    val showAltitude: Boolean = true,
    val showAccuracy: Boolean = false,
    val showTimestamp: Boolean = true,
    val showNote: Boolean = true,
    val showNoteLabel: Boolean = true,
    val noteText: String = "M.E.",

    // Formatting
    val coordFormat: CoordFormat = CoordFormat.DECIMAL,
    val altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
    val use24Hour: Boolean = false,
    val showDayOfWeek: Boolean = true,
    val showTimezone: Boolean = true
) {
    fun formatCoordinates(lat: Double?, lon: Double?): String {
        if (lat == null || lon == null) return "Lat --.-------°  Long --.-------°"
        return when (coordFormat) {
            CoordFormat.DECIMAL ->
                String.format(Locale.US, "Lat %.7f° Long %.7f°", lat, lon)
            CoordFormat.DMS ->
                "${toDms(lat, 'N', 'S')}  ${toDms(lon, 'E', 'W')}"
        }
    }

    fun formatAltitude(altitudeMeters: Double?): String {
        if (altitudeMeters == null) return "Alt --"
        return when (altitudeUnit) {
            AltitudeUnit.METERS -> String.format(Locale.US, "Alt %.1f m", altitudeMeters)
            AltitudeUnit.FEET -> String.format(Locale.US, "Alt %.1f ft", altitudeMeters * 3.28084)
        }
    }

    fun formatTimestamp(millis: Long): String {
        val pattern = buildString {
            if (showDayOfWeek) append("EEEE, ")
            append("dd/MM/yyyy ")
            append(if (use24Hour) "HH:mm" else "hh:mm a")
        }
        val sdf = SimpleDateFormat(pattern, Locale.getDefault())
        val base = sdf.format(Date(millis))
        if (!showTimezone) return base
        val tz = TimeZone.getDefault()
        val offsetMs = tz.getOffset(millis)
        val sign = if (offsetMs >= 0) "+" else "-"
        val totalMin = abs(offsetMs) / 60_000
        val hh = totalMin / 60
        val mm = totalMin % 60
        return String.format(Locale.US, "%s GMT %s%02d:%02d", base, sign, hh, mm)
    }

    private fun toDms(value: Double, pos: Char, neg: Char): String {
        val hemi = if (value >= 0) pos else neg
        val absVal = abs(value)
        val deg = absVal.toInt()
        val minFull = (absVal - deg) * 60.0
        val min = minFull.toInt()
        val sec = (minFull - min) * 60.0
        return String.format(Locale.US, "%d°%02d'%.1f\"%c", deg, min, sec, hemi)
    }
}

data class OverlayPreset(
    val name: String,
    val apply: (OverlayConfig) -> OverlayConfig
)

val DefaultOverlayPresets: List<OverlayPreset> = listOf(
    OverlayPreset("Liquid Clear") {
        it.copy(
            blockColorArgb = Color.rgb(18, 22, 30),
            blockOpacity = 0.26f,
            textColorArgb = Color.WHITE,
            textOpacity = 0.98f,
            borderColorArgb = Color.WHITE,
            borderOpacity = 0.45f,
            borderWidthDp = 1.2f,
            sheenOpacity = 0.18f,
            cornerRadiusDp = 16f,
            textShadowEnabled = true
        )
    },
    OverlayPreset("Liquid Dark") {
        it.copy(
            blockColorArgb = Color.BLACK,
            blockOpacity = 0.62f,
            textColorArgb = Color.WHITE,
            textOpacity = 1.0f,
            borderColorArgb = Color.WHITE,
            borderOpacity = 0.28f,
            borderWidthDp = 1.0f,
            sheenOpacity = 0.12f,
            cornerRadiusDp = 14f,
            textShadowEnabled = true
        )
    },
    OverlayPreset("Pure White") {
        it.copy(
            blockColorArgb = Color.WHITE,
            blockOpacity = 0.22f,
            textColorArgb = Color.WHITE,
            textOpacity = 1.0f,
            borderColorArgb = Color.WHITE,
            borderOpacity = 0.65f,
            borderWidthDp = 1.4f,
            sheenOpacity = 0.24f,
            cornerRadiusDp = 18f,
            textShadowEnabled = true
        )
    },
    OverlayPreset("Arctic Glass") {
        it.copy(
            blockColorArgb = Color.rgb(20, 48, 72),
            blockOpacity = 0.34f,
            textColorArgb = Color.rgb(235, 248, 255),
            textOpacity = 0.98f,
            borderColorArgb = Color.rgb(160, 225, 255),
            borderOpacity = 0.55f,
            borderWidthDp = 1.2f,
            sheenOpacity = 0.20f,
            cornerRadiusDp = 16f,
            textShadowEnabled = true
        )
    },
    OverlayPreset("Midnight Gold") {
        it.copy(
            blockColorArgb = Color.rgb(14, 14, 18),
            blockOpacity = 0.54f,
            textColorArgb = Color.rgb(255, 218, 128),
            textOpacity = 0.98f,
            borderColorArgb = Color.rgb(255, 204, 102),
            borderOpacity = 0.55f,
            borderWidthDp = 1.3f,
            sheenOpacity = 0.16f,
            cornerRadiusDp = 14f,
            textShadowEnabled = true
        )
    },
    OverlayPreset("Square Minimal") {
        it.copy(
            blockColorArgb = Color.BLACK,
            blockOpacity = 0.18f,
            textColorArgb = Color.WHITE,
            textOpacity = 0.98f,
            borderColorArgb = Color.WHITE,
            borderOpacity = 0.38f,
            borderWidthDp = 1.0f,
            sheenOpacity = 0.10f,
            cornerRadiusDp = 2f,
            textShadowEnabled = true
        )
    },
    OverlayPreset("Vintage Brass") {
        it.copy(
            blockColorArgb = Color.rgb(26, 21, 17),
            blockOpacity = 0.44f,
            textColorArgb = Color.rgb(245, 236, 224),
            textOpacity = 0.98f,
            borderColorArgb = Color.rgb(230, 192, 104),
            borderOpacity = 0.62f,
            borderWidthDp = 1.3f,
            sheenOpacity = 0.22f,
            cornerRadiusDp = 14f,
            fontFamily = OverlayFontFamily.SERIF,
            textShadowEnabled = true
        )
    }
)
