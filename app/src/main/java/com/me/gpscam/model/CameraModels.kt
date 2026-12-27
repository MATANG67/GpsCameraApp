package com.me.gpscam.model

import android.hardware.camera2.CaptureRequest
import android.util.Range

enum class CaptureMode { PHOTO, VIDEO }

enum class VideoResolution(val label: String, val shortLabel: String, val width: Int, val height: Int) {
    UHD_8K("8K UHD (7680×4320)", "8K", 7680, 4320),
    UHD_4K("4K UHD (3840×2160)", "4K", 3840, 2160),
    FHD_1080P("1080p FHD (1920×1080)", "1080P", 1920, 1080),
    HD_720P("720p HD (1280×720)", "720P", 1280, 720)
}

enum class TargetFps(val fps: Int, val label: String) {
    FPS_24(24, "24"),
    FPS_30(30, "30"),
    FPS_60(60, "60"),
    FPS_120(120, "120")
}

enum class FlashOption(val label: String) {
    OFF("Off"),
    ON("On"),
    AUTO("Auto"),
    TORCH("Torch")
}

enum class WhiteBalanceOption(val label: String, val awbMode: Int) {
    AUTO("AWB", CaptureRequest.CONTROL_AWB_MODE_AUTO),
    DAYLIGHT("Day", CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUDY("Cloud", CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    SHADE("Shade", CaptureRequest.CONTROL_AWB_MODE_SHADE),
    INCANDESCENT("Tung", CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT),
    FLUORESCENT("Fluor", CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT)
}

enum class ProControlTab(val label: String) {
    ISO("ISO"),
    SHUTTER("S"),
    FOCUS("F"),
    WB("WB"),
    EV("EV")
}

enum class LensType(val shortLabel: String) {
    ULTRA_WIDE("UW"),
    WIDE("1×"),
    TELEPHOTO("TELE"),
    FRONT("FRONT")
}

data class CameraLens(
    val cameraId: String,
    val type: LensType,
    val label: String,
    val equiv35mm: Float = 24f,
    val isLogicalZoom: Boolean = false,
    val targetZoomRatio: Float = 1f,
    val isPhysicalSubId: Boolean = false
)

data class CameraCapabilities(
    val supportedResolutions: List<VideoResolution> = listOf(VideoResolution.FHD_1080P),
    val supportedFps: List<TargetFps> = listOf(TargetFps.FPS_30),
    val exactFpsRanges: Map<TargetFps, Range<Int>> = emptyMap(),
    val supportsOis: Boolean = false,
    val supportsEis: Boolean = false,
    val supportsRaw: Boolean = false,
    val isoRange: IntRange = 100..3200,
    val exposureTimeRangeNs: LongRange = 250_000L..1_000_000_000L, // 1/4000s to 1s
    val minFocusDistance: Float = 0f,
    val evRange: IntRange = -6..6,
    val evStep: Float = 1f / 3f,
    val maxZoomRatio: Float = 8f,
    val minZoomRatio: Float = 1f,
    val backLenses: List<CameraLens> = emptyList(),
    val hardwareSummary: String = ""
)

data class ProSettings(
    val enabled: Boolean = false,
    val rawEnabled: Boolean = false,
    val autoIso: Boolean = true,
    val iso: Int = 400,
    val autoShutter: Boolean = true,
    val shutterNs: Long = 16_666_666L, // 1/60s
    val autoFocus: Boolean = true,
    val focusDistance: Float = 0f,
    val whiteBalance: WhiteBalanceOption = WhiteBalanceOption.AUTO,
    val evIndex: Int = 0
) {
    fun shutterLabel(): String {
        if (autoShutter) return "AUTO"
        val sec = shutterNs / 1_000_000_000.0
        return if (sec >= 1.0) String.format("%.1fs", sec)
        else "1/${(1.0 / sec).toInt().coerceAtLeast(1)}"
    }
}

data class GpsLocationData(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val city: String = "",
    val state: String = "",
    val country: String = "",
    val countryCode: String = "",
    val fullAddress: String = "Locating via GPS…",
    val source: String = "GPS", // "Google Maps" or "GPS" or "Offline"
    val timestampMillis: Long = System.currentTimeMillis()
) {
    val hasFix: Boolean get() = latitude != null && longitude != null

    fun headline(): String {
        val parts = listOf(city, state, country).filter { it.isNotBlank() }
        return if (parts.isNotEmpty()) parts.joinToString(", ") else "Acquiring Location"
    }

    fun flagEmoji(): String {
        val code = countryCode.uppercase()
        if (code.length != 2 || !code.all { it in 'A'..'Z' }) return ""
        val first = Character.toChars(0x1F1E6 + (code[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (code[1] - 'A'))
        return String(first) + String(second)
    }
}
