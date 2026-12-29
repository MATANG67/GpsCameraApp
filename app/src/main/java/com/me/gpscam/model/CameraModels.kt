package com.me.gpscam.model

import android.hardware.camera2.CaptureRequest
import android.util.Range

enum class CaptureMode(val label: String) {
    PHOTO("PHOTO"),
    VIDEO("VIDEO"),
    PORTRAIT("PORTRAIT"),
    GROUP("GROUP"),
    NIGHT("NIGHT"),
    HI_RES("HI-RES")
}

enum class AspectRatioOption(val label: String, val ratioW: Float, val ratioH: Float, val isOpenGate: Boolean = false) {
    RATIO_1_1("1:1", 1f, 1f),
    RATIO_4_3("4:3", 4f, 3f),
    RATIO_3_2("3:2", 3f, 2f),
    RATIO_16_9("16:9", 16f, 9f),
    RATIO_9_16("9:16", 9f, 16f),
    OPEN_GATE("Open Gate 4:3", 4f, 3f, isOpenGate = true)
}

enum class TimerOption(val seconds: Int, val label: String) {
    OFF(0, "OFF"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

enum class CameraFilter(val label: String, val matrix: FloatArray) {
    NONE(
        "Normal",
        floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    VIVID(
        "Vivid",
        floatArrayOf(
            1.25f, 0f, 0f, 0f, 5f,
            0f, 1.22f, 0f, 0f, 5f,
            0f, 0f, 1.25f, 0f, 5f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    WARM(
        "Warm",
        floatArrayOf(
            1.15f, 0f, 0f, 0f, 12f,
            0f, 1.04f, 0f, 0f, 4f,
            0f, 0f, 0.88f, 0f, -6f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    COOL(
        "Cool",
        floatArrayOf(
            0.90f, 0f, 0f, 0f, -6f,
            0f, 1.02f, 0f, 0f, 2f,
            0f, 0f, 1.18f, 0f, 14f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    // Strict pure black & white (0% color saturation)
    BW(
        "B&W",
        floatArrayOf(
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    // Strict high-contrast noir black & white (0% color saturation)
    NOIR(
        "Noir",
        floatArrayOf(
            0.42f, 0.82f, 0.16f, 0f, -42f,
            0.42f, 0.82f, 0.16f, 0f, -42f,
            0.42f, 0.82f, 0.16f, 0f, -42f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    CINEMA(
        "Cinema",
        floatArrayOf(
            1.08f, 0.05f, 0f, 0f, -8f,
            0f, 1.02f, 0.04f, 0f, -4f,
            0f, 0.06f, 1.12f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    VINTAGE(
        "Vintage",
        floatArrayOf(
            0.95f, 0.25f, 0.08f, 0f, 14f,
            0.12f, 0.88f, 0.08f, 0f, 10f,
            0.05f, 0.18f, 0.68f, 0f, 6f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    GOLDEN(
        "Golden",
        floatArrayOf(
            1.22f, 0.08f, 0f, 0f, 16f,
            0.04f, 1.08f, 0f, 0f, 8f,
            0f, 0f, 0.78f, 0f, -10f,
            0f, 0f, 0f, 1f, 0f
        )
    ),
    CYBER(
        "Cyber",
        floatArrayOf(
            1.15f, 0f, 0.15f, 0f, 4f,
            0f, 0.92f, 0.10f, 0f, -4f,
            0.12f, 0f, 1.32f, 0f, 18f,
            0f, 0f, 0f, 1f, 0f
        )
    )
}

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
    val isPhysicalSubId: Boolean = false,
    val physicalSubId: String = "",
    val fallbackZoomRatio: Float = 1f
)

data class HistogramData(
    val luma: FloatArray = FloatArray(48),
    val red: FloatArray = FloatArray(48),
    val green: FloatArray = FloatArray(48),
    val blue: FloatArray = FloatArray(48)
)

data class SceneLuminance(
    val topLuma: Float = 0.25f,
    val bottomLuma: Float = 0.25f,
    val overallLuma: Float = 0.25f
)

data class TrackedSubject(
    val normX: Float,
    val normY: Float,
    val boxSizeNorm: Float = 0.16f,
    val confidence: Float = 1f,
    val isSearching: Boolean = false,
    val label: String = "TRACKING"
)

data class CameraCapabilities(
    val isInitialized: Boolean = false,
    val supportedResolutions: List<VideoResolution> = listOf(VideoResolution.FHD_1080P),
    val supportedFps: List<TargetFps> = listOf(TargetFps.FPS_30),
    val exactFpsRanges: Map<TargetFps, Range<Int>> = emptyMap(),
    val supportedFpsByResolution: Map<VideoResolution, List<TargetFps>> = emptyMap(),
    val exactFpsRangesByResolution: Map<VideoResolution, Map<TargetFps, Range<Int>>> = emptyMap(),
    val supportsOis: Boolean = false,
    val supportsEis: Boolean = false,
    val supportsHwFaceDetect: Boolean = false,
    val maxPhotoSizeLabel: String = "",
    val isoRange: IntRange = 100..3200,
    val exposureTimeRangeNs: LongRange = 250_000L..1_000_000_000L,
    val minFocusDistance: Float = 0f,
    val evRange: IntRange = -6..6,
    val evStep: Float = 1f / 3f,
    val maxZoomRatio: Float = 8f,
    val minZoomRatio: Float = 1f,
    val backLenses: List<CameraLens> = emptyList(),
    val hardwareSummary: String = ""
) {
    fun fpsFor(resolution: VideoResolution): List<TargetFps> =
        supportedFpsByResolution[resolution]?.takeIf { it.isNotEmpty() } ?: supportedFps

    fun exactRangeFor(resolution: VideoResolution, fps: TargetFps): Range<Int>? =
        exactFpsRangesByResolution[resolution]?.get(fps) ?: exactFpsRanges[fps]
}

data class ProSettings(
    val enabled: Boolean = false,
    val showHistogram: Boolean = true,
    val autoIso: Boolean = true,
    val iso: Int = 400,
    val autoShutter: Boolean = true,
    val shutterNs: Long = 16_666_666L,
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
    val source: String = "GPS",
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
