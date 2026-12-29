package com.me.gpscam.data

import android.content.Context
import com.me.gpscam.BuildConfig
import com.me.gpscam.audio.ShutterSound
import com.me.gpscam.model.AltitudeUnit
import com.me.gpscam.model.AspectRatioOption
import com.me.gpscam.model.CoordFormat
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.OverlayFontWeight
import com.me.gpscam.model.OverlayPosition
import com.me.gpscam.model.OverlayTextAlign

class OverlayPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("gps_cam_prefs", Context.MODE_PRIVATE)

    fun loadOverlayConfig(): OverlayConfig {
        val def = OverlayConfig()
        return OverlayConfig(
            visible = prefs.getBoolean("visible", def.visible),
            blockColorArgb = prefs.getInt("blockColorArgb", def.blockColorArgb),
            blockOpacity = prefs.getFloat("blockOpacity", def.blockOpacity),
            textColorArgb = prefs.getInt("textColorArgb", def.textColorArgb),
            textOpacity = prefs.getFloat("textOpacity", def.textOpacity),
            borderColorArgb = prefs.getInt("borderColorArgb", def.borderColorArgb),
            borderOpacity = prefs.getFloat("borderOpacity", def.borderOpacity),
            borderWidthDp = prefs.getFloat("borderWidthDp", def.borderWidthDp),
            sheenOpacity = prefs.getFloat("sheenOpacity", def.sheenOpacity),
            blurEnabled = prefs.getBoolean("blurEnabled", def.blurEnabled),
            blurRadiusDp = prefs.getFloat("blurRadiusDp", def.blurRadiusDp),
            cornerRadiusDp = prefs.getFloat("cornerRadiusDp", def.cornerRadiusDp),
            boxWidthFraction = prefs.getFloat("boxWidthFraction", def.boxWidthFraction),
            paddingDp = prefs.getFloat("paddingDp", def.paddingDp),
            position = OverlayPosition.entries.getOrElse(
                prefs.getInt("position", def.position.ordinal)
            ) { def.position },
            offsetXFraction = prefs.getFloat("offsetXFraction", def.offsetXFraction),
            offsetYFraction = prefs.getFloat("offsetYFraction", def.offsetYFraction),
            fontSizeSp = prefs.getFloat("fontSizeSp", def.fontSizeSp),
            headlineScale = prefs.getFloat("headlineScale", def.headlineScale),
            fontWeight = OverlayFontWeight.entries.getOrElse(
                prefs.getInt("fontWeight", def.fontWeight.ordinal)
            ) { def.fontWeight },
            fontFamily = com.me.gpscam.model.OverlayFontFamily.entries.getOrElse(
                prefs.getInt("fontFamily", def.fontFamily.ordinal)
            ) { def.fontFamily },
            textAlign = OverlayTextAlign.entries.getOrElse(
                prefs.getInt("textAlign", def.textAlign.ordinal)
            ) { def.textAlign },
            lineSpacingMultiplier = prefs.getFloat("lineSpacingMultiplier", def.lineSpacingMultiplier),
            textShadowEnabled = prefs.getBoolean("textShadowEnabled", def.textShadowEnabled),
            textEffect = com.me.gpscam.model.TextEffect.entries.getOrElse(
                prefs.getInt("textEffect", def.textEffect.ordinal)
            ) { def.textEffect },
            textEffectColorArgb = prefs.getInt("textEffectColorArgb", def.textEffectColorArgb),
            showHeadline = prefs.getBoolean("showHeadline", def.showHeadline),
            showFlag = prefs.getBoolean("showFlag", def.showFlag),
            showAddress = prefs.getBoolean("showAddress", def.showAddress),
            showCoordinates = prefs.getBoolean("showCoordinates", def.showCoordinates),
            showAltitude = prefs.getBoolean("showAltitude", def.showAltitude),
            showAccuracy = prefs.getBoolean("showAccuracy", def.showAccuracy),
            showTimestamp = prefs.getBoolean("showTimestamp", def.showTimestamp),
            showNote = prefs.getBoolean("showNote", def.showNote),
            showNoteLabel = prefs.getBoolean("showNoteLabel", def.showNoteLabel),
            noteText = prefs.getString("noteText", def.noteText) ?: def.noteText,
            coordFormat = CoordFormat.entries.getOrElse(
                prefs.getInt("coordFormat", def.coordFormat.ordinal)
            ) { def.coordFormat },
            altitudeUnit = AltitudeUnit.entries.getOrElse(
                prefs.getInt("altitudeUnit", def.altitudeUnit.ordinal)
            ) { def.altitudeUnit },
            use24Hour = prefs.getBoolean("use24Hour", def.use24Hour),
            showDayOfWeek = prefs.getBoolean("showDayOfWeek", def.showDayOfWeek),
            showTimezone = prefs.getBoolean("showTimezone", def.showTimezone)
        )
    }

    fun saveOverlayConfig(c: OverlayConfig) {
        prefs.edit()
            .putBoolean("visible", c.visible)
            .putInt("blockColorArgb", c.blockColorArgb)
            .putFloat("blockOpacity", c.blockOpacity)
            .putInt("textColorArgb", c.textColorArgb)
            .putFloat("textOpacity", c.textOpacity)
            .putInt("borderColorArgb", c.borderColorArgb)
            .putFloat("borderOpacity", c.borderOpacity)
            .putFloat("borderWidthDp", c.borderWidthDp)
            .putFloat("sheenOpacity", c.sheenOpacity)
            .putBoolean("blurEnabled", c.blurEnabled)
            .putFloat("blurRadiusDp", c.blurRadiusDp)
            .putFloat("cornerRadiusDp", c.cornerRadiusDp)
            .putFloat("boxWidthFraction", c.boxWidthFraction)
            .putFloat("paddingDp", c.paddingDp)
            .putInt("position", c.position.ordinal)
            .putFloat("offsetXFraction", c.offsetXFraction)
            .putFloat("offsetYFraction", c.offsetYFraction)
            .putFloat("fontSizeSp", c.fontSizeSp)
            .putFloat("headlineScale", c.headlineScale)
            .putInt("fontWeight", c.fontWeight.ordinal)
            .putInt("fontFamily", c.fontFamily.ordinal)
            .putInt("textAlign", c.textAlign.ordinal)
            .putFloat("lineSpacingMultiplier", c.lineSpacingMultiplier)
            .putBoolean("textShadowEnabled", c.textShadowEnabled)
            .putInt("textEffect", c.textEffect.ordinal)
            .putInt("textEffectColorArgb", c.textEffectColorArgb)
            .putBoolean("showHeadline", c.showHeadline)
            .putBoolean("showFlag", c.showFlag)
            .putBoolean("showAddress", c.showAddress)
            .putBoolean("showCoordinates", c.showCoordinates)
            .putBoolean("showAltitude", c.showAltitude)
            .putBoolean("showAccuracy", c.showAccuracy)
            .putBoolean("showTimestamp", c.showTimestamp)
            .putBoolean("showNote", c.showNote)
            .putBoolean("showNoteLabel", c.showNoteLabel)
            .putString("noteText", c.noteText)
            .putInt("coordFormat", c.coordFormat.ordinal)
            .putInt("altitudeUnit", c.altitudeUnit.ordinal)
            .putBoolean("use24Hour", c.use24Hour)
            .putBoolean("showDayOfWeek", c.showDayOfWeek)
            .putBoolean("showTimezone", c.showTimezone)
            .apply()
    }

    fun getMapsApiKey(): String {
        val saved = prefs.getString("maps_api_key", "") ?: ""
        return saved.ifBlank { BuildConfig.MAPS_API_KEY }
    }

    fun setMapsApiKey(key: String) {
        prefs.edit().putString("maps_api_key", key.trim()).apply()
    }

    fun getShutterSound(): ShutterSound {
        val idx = prefs.getInt("shutter_sound", ShutterSound.CLASSIC_DSLR.ordinal)
        return ShutterSound.entries.getOrElse(idx) { ShutterSound.CLASSIC_DSLR }
    }

    fun setShutterSound(sound: ShutterSound) {
        prefs.edit().putInt("shutter_sound", sound.ordinal).apply()
    }

    fun getAspectRatio(): AspectRatioOption {
        val idx = prefs.getInt("aspect_ratio", AspectRatioOption.RATIO_4_3.ordinal)
        return AspectRatioOption.entries.getOrElse(idx) { AspectRatioOption.RATIO_4_3 }
    }

    fun setAspectRatio(ratio: AspectRatioOption) {
        prefs.edit().putInt("aspect_ratio", ratio.ordinal).apply()
    }

    fun getAutoTracking(): Boolean = prefs.getBoolean("auto_tracking", true)
    fun setAutoTracking(enabled: Boolean) {
        prefs.edit().putBoolean("auto_tracking", enabled).apply()
    }

    fun getSelfieHelper(): Boolean = prefs.getBoolean("selfie_helper", true)
    fun setSelfieHelper(enabled: Boolean) {
        prefs.edit().putBoolean("selfie_helper", enabled).apply()
    }

    fun getShowHistogram(): Boolean = prefs.getBoolean("show_histogram", true)
    fun setShowHistogram(enabled: Boolean) {
        prefs.edit().putBoolean("show_histogram", enabled).apply()
    }

    fun getTimerOption(): com.me.gpscam.model.TimerOption {
        val idx = prefs.getInt("timer_option", com.me.gpscam.model.TimerOption.OFF.ordinal)
        return com.me.gpscam.model.TimerOption.entries.getOrElse(idx) { com.me.gpscam.model.TimerOption.OFF }
    }

    fun setTimerOption(option: com.me.gpscam.model.TimerOption) {
        prefs.edit().putInt("timer_option", option.ordinal).apply()
    }
}
