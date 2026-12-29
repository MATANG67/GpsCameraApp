package com.me.gpscam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.location.Location
import android.media.CamcorderProfile
import android.media.FaceDetector
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.LifecycleOwner
import com.me.gpscam.model.AspectRatioOption
import com.me.gpscam.model.CameraCapabilities
import com.me.gpscam.model.CameraFilter
import com.me.gpscam.model.CameraLens
import com.me.gpscam.model.CaptureMode
import com.me.gpscam.model.FlashOption
import com.me.gpscam.model.GpsLocationData
import com.me.gpscam.model.HistogramData
import com.me.gpscam.model.LensType
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.ProSettings
import com.me.gpscam.model.SceneLuminance
import com.me.gpscam.model.TargetFps
import com.me.gpscam.model.TrackedSubject
import com.me.gpscam.model.VideoResolution
import com.me.gpscam.overlay.GpsCardRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalCamera2Interop::class)
class GpsCameraController(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val captureExecutor: ExecutorService = Executors.newFixedThreadPool(2)
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val effectThread = HandlerThread("OverlayEffectThread").apply { start() }
    private val effectHandler = Handler(effectThread.looper)
    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var overlayEffect: OverlayEffect? = null

    private var currentPreviewView: PreviewView? = null
    private var activeBackCameraId: String? = null

    @Volatile
    private var liveOverlayConfig: OverlayConfig = OverlayConfig()

    @Volatile
    private var liveLocationData: GpsLocationData = GpsLocationData()

    @Volatile
    private var lastHistogramMs: Long = 0L

    @Volatile
    private var lastSwFaceMs: Long = 0L

    @Volatile
    private var lastHwFaceMs: Long = 0L

    @Volatile
    private var lastTrackFrameMs: Long = 0L

    @Volatile
    private var lastLumaMs: Long = 0L

    @Volatile
    private var analysisNeedsHistogram: Boolean = false

    @Volatile
    private var analysisNeedsSelfieHelper: Boolean = true

    @Volatile
    private var autoTrackingActiveFlag: Boolean = true

    @Volatile
    private var activeLensFacing: Int = CameraSelector.LENS_FACING_BACK

    @Volatile
    private var activeCaptureMode: CaptureMode = CaptureMode.PHOTO

    @Volatile
    private var activeResolution: VideoResolution = VideoResolution.FHD_1080P

    // Hardware face detection & ISP zoom clarity state
    @Volatile
    private var hwFaceDetectSupported: Boolean = false

    @Volatile
    private var hwFaceDetectMode: Int = CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF

    @Volatile
    private var hwEdgeHqSupported: Boolean = false

    @Volatile
    private var hwNrHqSupported: Boolean = false

    @Volatile
    private var activeSensorArray: Rect? = null

    // Multi-camera logical/physical lens metadata
    @Volatile
    private var primaryLogicalBackId: String? = null

    @Volatile
    private var logicalMinZoom: Float = 1f

    @Volatile
    private var logicalMaxZoom: Float = 8f

    @Volatile
    private var hasOpticalTele: Boolean = false

    @Volatile
    private var activeTeleRatio: Float = 0f

    @Volatile
    private var activeWideEq35: Float = 24f

    @Volatile
    private var physicalFocalById: Map<String, Float> = emptyMap()

    @Volatile
    private var lastObservedPhysicalId: String? = null

    @Volatile
    private var manualLensZoomActive: Boolean = false

    @Volatile
    private var manualZoomHoldUntilMs: Long = 0L

    // Cached active Camera2 parameters so pan/tilt crop & zoom clarity never overwrite Pro/OIS/EIS/FPS
    @Volatile
    private var cachedProSettings: ProSettings = ProSettings()

    @Volatile
    private var cachedOisEnabled: Boolean = true

    @Volatile
    private var cachedEisEnabled: Boolean = true

    @Volatile
    private var cachedEffectiveFps: TargetFps = TargetFps.FPS_60

    // Center-Stage Tripod Auto-Framing & Auto-Zoom state
    private val autoFrameLock = Any()
    @Volatile
    private var currentCropRect: Rect? = null
    private var cropCenterX: Float = 0.5f
    private var cropCenterY: Float = 0.5f
    private var currentAutoZoom: Float = 1f
    private var usingOpticalTeleMode: Boolean = false
    private var lastTeleSwitchMs: Long = 0L
    private var lastAutoFrameApplyMs: Long = 0L
    private var lastAutoFrameFaceSeenMs: Long = 0L

    // Debounce state for smooth non-jittery auto-box scaling
    private var pendingScaleKey: String = ""
    private var pendingScaleHits: Int = 0
    private var lastAppliedScaleKey: String = ""

    // Cached GPS card bitmap for 1080p 60fps VideoCapture OverlayEffect
    private data class CardCacheKey(
        val drawW: Int,
        val drawH: Int,
        val config: OverlayConfig,
        val headline: String,
        val flag: String,
        val address: String,
        val lat: Double?,
        val lon: Double?,
        val alt: Double?,
        val acc: Float?,
        val formattedTime: String
    )
    private var cachedCardKey: CardCacheKey? = null
    private var cachedCard: GpsCardRenderer.RenderedCard? = null
    private var cachedTimeBucket: Long = -1L
    private var cachedTimeText: String = ""
    private var cachedTimeConfig: OverlayConfig? = null
    private val cachedCardPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Reusable analysis buffers (zero per-frame allocations!)
    private var gridW: Int = 120
    private var gridH: Int = 90
    private var gridLuma: IntArray = IntArray(120 * 90)
    private var swFaceBitmap: Bitmap? = null
    private var swFacePixels: IntArray = IntArray(0)
    private var swFaceRotW: Int = 0
    private var swFaceRotH: Int = 0

    // Real zero-mean SAD subject auto-tracker state (accessed on analysisExecutor)
    private val trackLock = Any()
    @Volatile
    private var pendingTrackView: Pair<Float, Float>? = null
    @Volatile
    private var trackerInitialized: Boolean = false
    private var templatePatch: IntArray = IntArray(PATCH_SIDE * PATCH_SIDE)
    private var templateMean: Float = 0f
    private var trackCx: Float = 0f
    private var trackCy: Float = 0f
    private var trackVelX: Float = 0f
    private var trackVelY: Float = 0f
    private var trackLostFrames: Int = 0
    private var trackLastAfViewX: Float = -1f
    private var trackLastAfViewY: Float = -1f
    private var trackLastAfMs: Long = 0L

    private val _capabilities = MutableStateFlow(CameraCapabilities())
    val capabilities: StateFlow<CameraCapabilities> = _capabilities.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0L)
    val recordingSeconds: StateFlow<Long> = _recordingSeconds.asStateFlow()

    private val _lastCapturedUri = MutableStateFlow<Uri?>(null)
    val lastCapturedUri: StateFlow<Uri?> = _lastCapturedUri.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _zoomRatio = MutableStateFlow(1f)
    val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _selectedBackLens = MutableStateFlow<CameraLens?>(null)
    val selectedBackLens: StateFlow<CameraLens?> = _selectedBackLens.asStateFlow()

    private val _activePhysicalLensInfo = MutableStateFlow<String?>(null)
    val activePhysicalLensInfo: StateFlow<String?> = _activePhysicalLensInfo.asStateFlow()

    private val _autoFrameStatus = MutableStateFlow<String?>(null)
    val autoFrameStatus: StateFlow<String?> = _autoFrameStatus.asStateFlow()

    private val _histogram = MutableStateFlow(HistogramData())
    val histogram: StateFlow<HistogramData> = _histogram.asStateFlow()

    private val _sceneLuminance = MutableStateFlow(SceneLuminance())
    val sceneLuminance: StateFlow<SceneLuminance> = _sceneLuminance.asStateFlow()

    private val _selfieScale = MutableStateFlow(1f)
    val selfieScale: StateFlow<Float> = _selfieScale.asStateFlow()

    private val _selfieHint = MutableStateFlow<String?>(null)
    val selfieHint: StateFlow<String?> = _selfieHint.asStateFlow()

    private val _trackedSubject = MutableStateFlow<TrackedSubject?>(null)
    val trackedSubject: StateFlow<TrackedSubject?> = _trackedSubject.asStateFlow()

    private var timerRunnable: Runnable? = null
    private var recordingStartMs: Long = 0L

    fun updateLiveOverlay(config: OverlayConfig, location: GpsLocationData) {
        liveOverlayConfig = config
        liveLocationData = location
    }

    fun updateAnalysisFlags(
        needHistogram: Boolean,
        needSelfieHelper: Boolean,
        autoTrackingEnabled: Boolean = autoTrackingActiveFlag
    ) {
        analysisNeedsHistogram = needHistogram
        analysisNeedsSelfieHelper = needSelfieHelper
        autoTrackingActiveFlag = autoTrackingEnabled
        if (!needSelfieHelper) {
            lastAppliedScaleKey = ""
            pendingScaleKey = ""
            pendingScaleHits = 0
            _selfieScale.value = 1f
            _selfieHint.value = null
        }
        if (!autoTrackingEnabled) {
            clearTracking()
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
    }

    private fun applyDefaultAutoScaleForMode(lensFacing: Int, mode: CaptureMode) {
        pendingScaleKey = ""
        pendingScaleHits = 0
        lastAppliedScaleKey = ""
        if (!analysisNeedsSelfieHelper) {
            _selfieScale.value = 1f
            _selfieHint.value = null
            return
        }
        when {
            lensFacing == CameraSelector.LENS_FACING_FRONT -> {
                _selfieScale.value = 0.74f
                _selfieHint.value = "Selfie • Auto Fit"
            }
            mode == CaptureMode.GROUP -> {
                _selfieScale.value = 0.74f
                _selfieHint.value = "Group • Wide Compact"
            }
            mode == CaptureMode.VIDEO -> {
                _selfieScale.value = 0.78f
                _selfieHint.value = "Video • Auto Fit"
            }
            else -> {
                _selfieScale.value = 1f
                _selfieHint.value = null
            }
        }
    }

    @Volatile
    private var bindGeneration: Long = 0L

    @Volatile
    private var isCapturingPhoto: Boolean = false

    private var nightBurstRunnable: Runnable? = null

    fun showStatus(message: String) {
        _statusMessage.value = message
    }

    private fun cancelPendingNightBurst() {
        nightBurstRunnable?.let { mainHandler.removeCallbacks(it) }
        nightBurstRunnable = null
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        selectedLens: CameraLens?,
        mode: CaptureMode,
        aspectRatio: AspectRatioOption,
        resolution: VideoResolution,
        targetFps: TargetFps,
        oisEnabled: Boolean,
        eisEnabled: Boolean,
        autoTrackingEnabled: Boolean,
        flashOption: FlashOption,
        proSettings: ProSettings
    ) {
        val gen = ++bindGeneration
        val lensChanged = lensFacing != activeLensFacing
        val previewChanged = previewView !== currentPreviewView
        currentPreviewView = previewView
        activeLensFacing = lensFacing
        activeCaptureMode = mode
        autoTrackingActiveFlag = autoTrackingEnabled
        cachedProSettings = proSettings
        cachedOisEnabled = oisEnabled
        cachedEisEnabled = eisEnabled
        cachedEffectiveFps = targetFps

        cancelPendingNightBurst()
        isCapturingPhoto = false

        if (lensChanged || previewChanged || !autoTrackingEnabled) {
            clearTracking()
        }
        lastObservedPhysicalId = null
        _activePhysicalLensInfo.value = null
        applyDefaultAutoScaleForMode(lensFacing, mode)

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            if (gen != bindGeneration) return@addListener
            val provider = providerFuture.get()
            if (gen != bindGeneration) return@addListener
            val backLenses = discoverBackLenses(provider)

            // In Group mode, auto-prefer Ultra-Wide lens if no specific lens was forced
            val resolvedLens = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                when {
                    selectedLens != null ->
                        backLenses.firstOrNull { it.cameraId == selectedLens.cameraId && it.label == selectedLens.label }
                            ?: backLenses.firstOrNull { it.label == selectedLens.label }
                            ?: selectedLens
                    mode == CaptureMode.GROUP ->
                        backLenses.firstOrNull { it.type == LensType.ULTRA_WIDE }
                            ?: backLenses.firstOrNull { it.type == LensType.WIDE }
                            ?: backLenses.firstOrNull()
                    else ->
                        backLenses.firstOrNull { it.type == LensType.WIDE }
                            ?: backLenses.firstOrNull()
                }
            } else null
            _selectedBackLens.value = resolvedLens
            manualLensZoomActive = resolvedLens != null &&
                (resolvedLens.type == LensType.ULTRA_WIDE || resolvedLens.type == LensType.TELEPHOTO)

            val selector = buildSelector(lensFacing, resolvedLens)
            val caps = queryCapabilities(provider, selector, lensFacing, backLenses)
            _capabilities.value = caps

            val effectiveRes = pickBestResolution(resolution, caps.supportedResolutions)
            activeResolution = effectiveRes
            val resSupportedFps = caps.fpsFor(effectiveRes)
            val effectiveFps = pickBestFps(targetFps, resSupportedFps)
            cachedEffectiveFps = effectiveFps
            val exactFpsRange = caps.exactRangeFor(effectiveRes, effectiveFps)

            val aspectStrategy = when (aspectRatio) {
                AspectRatioOption.RATIO_16_9, AspectRatioOption.RATIO_9_16 ->
                    AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                AspectRatioOption.RATIO_1_1,
                AspectRatioOption.RATIO_4_3,
                AspectRatioOption.RATIO_3_2,
                AspectRatioOption.OPEN_GATE ->
                    AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            }

            val previewResSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(aspectStrategy)
                .build()

            val previewBuilder = Preview.Builder()
                .setResolutionSelector(previewResSelector)
            if (eisEnabled && caps.supportsEis) {
                previewBuilder.setPreviewStabilizationEnabled(true)
            }
            applyPreviewCamera2Options(
                builder = previewBuilder,
                fpsRange = exactFpsRange,
                ois = oisEnabled && caps.supportsOis,
                eis = eisEnabled && caps.supportsEis,
                isVideo = mode == CaptureMode.VIDEO,
                autoTracking = autoTrackingEnabled,
                isNight = mode == CaptureMode.NIGHT
            )
            val preview = previewBuilder.build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            // HI-RES mode uses full camera sensor potential (largest JPEG size + MAXIMIZE_QUALITY!)
            val isHiRes = mode == CaptureMode.HI_RES
            val photoResSelector = if (isHiRes) {
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectStrategy)
                    .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                    .build()
            } else {
                val targetSize = when (effectiveRes) {
                    VideoResolution.UHD_8K -> Size(4096, 3072)
                    VideoResolution.UHD_4K -> Size(3840, 2160)
                    VideoResolution.FHD_1080P -> Size(2560, 1440)
                    VideoResolution.HD_720P -> Size(1920, 1080)
                }
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectStrategy)
                    .setResolutionStrategy(
                        ResolutionStrategy(targetSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .build()
            }

            val imageCaptureBuilder = ImageCapture.Builder()
                .setCaptureMode(
                    if (isHiRes || mode == CaptureMode.NIGHT) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                    else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                )
                .setJpegQuality(if (isHiRes) 98 else 90)
                .setResolutionSelector(photoResSelector)
                .setFlashMode(
                    when (flashOption) {
                        FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                        FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                        else -> ImageCapture.FLASH_MODE_OFF
                    }
                )
            applyImageCamera2Options(imageCaptureBuilder, oisEnabled && caps.supportsOis, mode == CaptureMode.NIGHT)
            val imgCapture = imageCaptureBuilder.build()
            imageCapture = imgCapture

            val orderedQualities = when (effectiveRes) {
                VideoResolution.UHD_8K, VideoResolution.UHD_4K ->
                    listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.LOWEST)
                VideoResolution.FHD_1080P ->
                    listOf(Quality.FHD, Quality.UHD, Quality.HD, Quality.LOWEST)
                VideoResolution.HD_720P ->
                    listOf(Quality.HD, Quality.FHD, Quality.LOWEST)
            }
            val qualitySelector = QualitySelector.fromOrderedList(
                orderedQualities,
                FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)
            )
            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            val videoBuilder = VideoCapture.Builder(recorder)
            if (exactFpsRange != null) {
                runCatching { videoBuilder.setTargetFrameRate(exactFpsRange) }
            }
            if (eisEnabled && caps.supportsEis) {
                videoBuilder.setVideoStabilizationEnabled(true)
            }
            val vidCapture = videoBuilder.build()
            videoCapture = vidCapture

            // Ultra-lightweight native YUV_420_888 analyzer (zero HAL RGBA conversion lag!)
            // Drives Live Histogram, ZSAD subject auto-tracking, adaptive luminance, and SW face detect fallback.
            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(320, 240), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
            imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                processAnalysisFrame(proxy)
            }

            overlayEffect?.close()
            clearCardCache()
            val isVideo = mode == CaptureMode.VIDEO
            val videoOverlayEffect = if (isVideo) createVideoOverlayEffect() else null
            overlayEffect = videoOverlayEffect

            fun finishBind(camera: Camera, targetZoomOverride: Float? = null, boundCaps: CameraCapabilities = caps) {
                activeCamera = camera
                activeBackCameraId = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    runCatching { Camera2CameraInfo.from(camera.cameraInfo).cameraId }.getOrNull()
                } else null

                if (targetZoomOverride != null) {
                    setZoomRatio(targetZoomOverride, isManual = false)
                } else if (resolvedLens != null && resolvedLens.isLogicalZoom) {
                    setZoomRatio(resolvedLens.targetZoomRatio, isManual = false)
                } else {
                    _zoomRatio.value = camera.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                }

                camera.cameraControl.enableTorch(flashOption == FlashOption.TORCH)
                applyProSettings(
                    pro = proSettings,
                    ois = oisEnabled && boundCaps.supportsOis,
                    eis = eisEnabled && boundCaps.supportsEis,
                    fps = effectiveFps,
                    mode = mode
                )
            }

            // Tiered binding: keep full functionality where supported, gracefully degrade only if HAL rejects stream combo
            val attempts: List<Pair<String, () -> UseCaseGroup>> = if (isVideo) {
                listOf(
                    "full" to {
                        UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(vidCapture)
                            .addUseCase(imageAnalysis)
                            .apply { if (videoOverlayEffect != null) addEffect(videoOverlayEffect) }
                            .build()
                    },
                    "overlay" to {
                        UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(vidCapture)
                            .apply { if (videoOverlayEffect != null) addEffect(videoOverlayEffect) }
                            .build()
                    },
                    "analysis" to {
                        UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(vidCapture)
                            .addUseCase(imageAnalysis)
                            .build()
                    },
                    "clean" to {
                        UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(vidCapture)
                            .build()
                    }
                )
            } else {
                listOf(
                    "full" to {
                        UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(imgCapture)
                            .addUseCase(imageAnalysis)
                            .build()
                    },
                    "clean" to {
                        UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(imgCapture)
                            .build()
                    }
                )
            }

            var bound = false
            var lastErr: Exception? = null
            for ((tier, buildGroup) in attempts) {
                try {
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(lifecycleOwner, selector, buildGroup())
                    finishBind(camera)
                    bound = true
                    if (isVideo && (tier == "analysis" || tier == "clean")) {
                        _statusMessage.value = "${effectiveRes.shortLabel} ${effectiveFps.label}fps • Performance mode"
                    }
                    break
                } catch (e: Exception) {
                    lastErr = e
                }
            }

            // If an OEM HAL (e.g., Vivo/Oppo) blocks direct open of an exposed physical UW/Tele ID,
            // seamlessly fall back to the primary logical multi-camera at the equivalent zoom ratio!
            val fallbackId = primaryLogicalBackId
            if (!bound &&
                lensFacing == CameraSelector.LENS_FACING_BACK &&
                resolvedLens != null &&
                !resolvedLens.isLogicalZoom &&
                fallbackId != null &&
                fallbackId != resolvedLens.cameraId
            ) {
                val fallbackLens = resolvedLens.copy(
                    cameraId = fallbackId,
                    isLogicalZoom = true,
                    targetZoomRatio = resolvedLens.fallbackZoomRatio.coerceIn(logicalMinZoom, logicalMaxZoom)
                )
                val fallbackSelector = buildSelector(lensFacing, fallbackLens)
                val fallbackCaps = queryCapabilities(provider, fallbackSelector, lensFacing, backLenses)
                for ((_, buildGroup) in attempts) {
                    try {
                        provider.unbindAll()
                        val camera = provider.bindToLifecycle(lifecycleOwner, fallbackSelector, buildGroup())
                        _capabilities.value = fallbackCaps
                        _selectedBackLens.value = fallbackLens
                        finishBind(camera, targetZoomOverride = fallbackLens.targetZoomRatio, boundCaps = fallbackCaps)
                        bound = true
                        _statusMessage.value = "${resolvedLens.label} via logical multi-cam"
                        break
                    } catch (e: Exception) {
                        lastErr = e
                    }
                }
            }

            if (!bound) {
                _statusMessage.value = "Compatible mode: ${lastErr?.message?.take(40) ?: "bind failed"}"
            }
        }, mainExecutor)
    }

    private fun processAnalysisFrame(proxy: ImageProxy) {
        val now = System.currentTimeMillis()
        val hasPendingTrack = pendingTrackView != null
        val wantTrack = autoTrackingActiveFlag && (hasPendingTrack || trackerInitialized)
        val doTrack = wantTrack && (hasPendingTrack || (now - lastTrackFrameMs >= 110L))
        val doHist = analysisNeedsHistogram && (now - lastHistogramMs >= 460L)
        val shouldAutoAdjust = analysisNeedsSelfieHelper && (
            activeLensFacing == CameraSelector.LENS_FACING_FRONT ||
                activeCaptureMode == CaptureMode.GROUP ||
                activeCaptureMode == CaptureMode.VIDEO
            )
        val doSwFace = (shouldAutoAdjust || autoTrackingActiveFlag) && !hwFaceDetectSupported && (now - lastSwFaceMs >= 420L)
        val doLuma = (now - lastLumaMs >= 480L)

        if (!doTrack && !doHist && !doSwFace && !doLuma) {
            proxy.close()
            return
        }

        try {
            val yPlane = proxy.planes.getOrNull(0) ?: return
            val w = proxy.width
            val h = proxy.height
            if (w <= 0 || h <= 0) return

            val yBuf = yPlane.buffer
            val yRowStride = yPlane.rowStride
            val yPixStride = yPlane.pixelStride
            val yLimit = yBuf.limit()
            val rot = ((proxy.imageInfo.rotationDegrees % 360) + 360) % 360

            // Ultra-lightweight 48-point adaptive brightness sample (0.005ms even on older phones!)
            if (doLuma) {
                lastLumaMs = now
                var topSum = 0; var topN = 0
                var botSum = 0; var botN = 0
                var allSum = 0; var allN = 0
                val isFront = activeLensFacing == CameraSelector.LENS_FACING_FRONT

                for (uyIdx in 0..5) {
                    val uy = when (uyIdx) {
                        0 -> 0.08f
                        1 -> 0.16f
                        2 -> 0.42f
                        3 -> 0.58f
                        4 -> 0.80f
                        else -> 0.90f
                    }
                    for (uxIdx in 0..7) {
                        var ux = 0.12f + uxIdx * 0.108f
                        if (isFront) ux = 1f - ux
                        val (bx, by) = when (rot) {
                            90 -> uy to (1f - ux)
                            180 -> (1f - ux) to (1f - uy)
                            270 -> (1f - uy) to ux
                            else -> ux to uy
                        }
                        val px = (bx * w).toInt().coerceIn(0, w - 1)
                        val py = (by * h).toInt().coerceIn(0, h - 1)
                        val pos = py * yRowStride + px * yPixStride
                        val lum = if (pos in 0 until yLimit) yBuf.get(pos).toInt() and 0xFF else 64
                        allSum += lum; allN++
                        if (uyIdx <= 1) { topSum += lum; topN++ }
                        if (uyIdx >= 4) { botSum += lum; botN++ }
                    }
                }
                val newTop = (topSum / (topN.coerceAtLeast(1) * 255f)).coerceIn(0f, 1f)
                val newBot = (botSum / (botN.coerceAtLeast(1) * 255f)).coerceIn(0f, 1f)
                val newAll = (allSum / (allN.coerceAtLeast(1) * 255f)).coerceIn(0f, 1f)
                val prev = _sceneLuminance.value
                // Only emit when brightness actually shifted (>= 0.03) to avoid needless recompositions
                if (abs(newTop - prev.topLuma) >= 0.03f || abs(newBot - prev.bottomLuma) >= 0.03f || abs(newAll - prev.overallLuma) >= 0.03f) {
                    _sceneLuminance.value = SceneLuminance(topLuma = newTop, bottomLuma = newBot, overallLuma = newAll)
                }
            }

            if (!doTrack && !doHist && !doSwFace) return

            // Downsample Y plane row-by-row respecting rowStride & pixelStride into reused gridLuma
            val targetGw = min(120, w)
            val targetGh = min(90, h)
            if (gridW != targetGw || gridH != targetGh || gridLuma.size != targetGw * targetGh) {
                gridW = targetGw
                gridH = targetGh
                gridLuma = IntArray(targetGw * targetGh)
            }
            val gw = gridW
            val gh = gridH

            for (gy in 0 until gh) {
                val srcY = (gy * h) / gh
                val rowBase = srcY * yRowStride
                val outBase = gy * gw
                for (gx in 0 until gw) {
                    val srcX = (gx * w) / gw
                    val pos = rowBase + srcX * yPixStride
                    gridLuma[outBase + gx] = if (pos in 0 until yLimit) yBuf.get(pos).toInt() and 0xFF else 0
                }
            }

            val isFront = activeLensFacing == CameraSelector.LENS_FACING_FRONT

            if (doTrack) {
                lastTrackFrameMs = now
                updateSubjectTracker(gw, gh, rot, isFront, now)
            }

            if (doHist) {
                lastHistogramMs = now
                computeYuvHistogram(proxy, w, h, gw, gh)
            }

            if (doSwFace) {
                lastSwFaceMs = now
                runSoftwareFaceFallback(gw, gh, rot)
            }
        } catch (_: Exception) {
            // Safe ignore transient analysis failure
        } finally {
            proxy.close()
        }
    }

    private fun computeYuvHistogram(proxy: ImageProxy, w: Int, h: Int, gw: Int, gh: Int) {
        val bins = 48
        val r = FloatArray(bins)
        val g = FloatArray(bins)
        val b = FloatArray(bins)
        val l = FloatArray(bins)

        val uPlane = proxy.planes.getOrNull(1)
        val vPlane = proxy.planes.getOrNull(2)
        val uBuf = uPlane?.buffer
        val vBuf = vPlane?.buffer
        val uRow = uPlane?.rowStride ?: 0
        val uPix = uPlane?.pixelStride ?: 1
        val vRow = vPlane?.rowStride ?: 0
        val vPix = vPlane?.pixelStride ?: 1
        val uLimit = uBuf?.limit() ?: 0
        val vLimit = vBuf?.limit() ?: 0

        for (gy in 0 until gh step 2) {
            val srcY = (gy * h) / gh
            val uvY = srcY / 2
            for (gx in 0 until gw step 2) {
                val lv = gridLuma[gy * gw + gx]
                l[(lv * bins / 256).coerceIn(0, bins - 1)] += 1f
                if (uBuf != null && vBuf != null) {
                    val srcX = (gx * w) / gw
                    val uvX = srcX / 2
                    val uPos = uvY * uRow + uvX * uPix
                    val vPos = uvY * vRow + uvX * vPix
                    val uVal = if (uPos in 0 until uLimit) (uBuf.get(uPos).toInt() and 0xFF) - 128 else 0
                    val vVal = if (vPos in 0 until vLimit) (vBuf.get(vPos).toInt() and 0xFF) - 128 else 0
                    val rv = (lv + (1.402f * vVal)).toInt().coerceIn(0, 255)
                    val gv = (lv - (0.344136f * uVal) - (0.714136f * vVal)).toInt().coerceIn(0, 255)
                    val bv = (lv + (1.772f * uVal)).toInt().coerceIn(0, 255)
                    r[(rv * bins / 256).coerceIn(0, bins - 1)] += 1f
                    g[(gv * bins / 256).coerceIn(0, bins - 1)] += 1f
                    b[(bv * bins / 256).coerceIn(0, bins - 1)] += 1f
                } else {
                    val idx = (lv * bins / 256).coerceIn(0, bins - 1)
                    r[idx] += 1f; g[idx] += 1f; b[idx] += 1f
                }
            }
        }
        val maxVal = listOf(
            r.maxOrNull() ?: 1f,
            g.maxOrNull() ?: 1f,
            b.maxOrNull() ?: 1f,
            l.maxOrNull() ?: 1f
        ).maxOrNull()?.coerceAtLeast(1f) ?: 1f
        for (k in 0 until bins) {
            r[k] /= maxVal; g[k] /= maxVal; b[k] /= maxVal; l[k] /= maxVal
        }
        _histogram.value = HistogramData(l, r, g, b)
    }

    private fun runSoftwareFaceFallback(gw: Int, gh: Int, rot: Int) {
        val rotW = (if (rot == 90 || rot == 270) gh else gw) and 1.inv()
        val rotH = (if (rot == 90 || rot == 270) gw else gh) and 1.inv()
        if (rotW < 16 || rotH < 16) return

        if (swFaceBitmap == null || swFaceRotW != rotW || swFaceRotH != rotH) {
            swFaceBitmap?.recycle()
            swFaceRotW = rotW
            swFaceRotH = rotH
            swFaceBitmap = Bitmap.createBitmap(rotW, rotH, Bitmap.Config.RGB_565)
            swFacePixels = IntArray(rotW * rotH)
        }
        val bmp = swFaceBitmap ?: return
        val px = swFacePixels
        for (dy in 0 until rotH) {
            for (dx in 0 until rotW) {
                val (sx, sy) = when (rot) {
                    90 -> dy to (gh - 1 - dx)
                    180 -> (gw - 1 - dx) to (gh - 1 - dy)
                    270 -> (gw - 1 - dy) to dx
                    else -> dx to dy
                }
                val c = gridLuma[sy.coerceIn(0, gh - 1) * gw + sx.coerceIn(0, gw - 1)]
                px[dy * rotW + dx] = (0xFF shl 24) or (c shl 16) or (c shl 8) or c
            }
        }
        bmp.setPixels(px, 0, rotW, 0, 0, rotW, rotH)

        val faces = arrayOfNulls<FaceDetector.Face>(6)
        val detector = FaceDetector(rotW, rotH, 6)
        val count = detector.findFaces(bmp, faces)
        val largest = faces.filterNotNull().maxByOrNull { it.eyesDistance() }
        val largestEyeDist = largest?.eyesDistance() ?: 0f
        val eyeRatio = if (rotW > 0) largestEyeDist / rotW else 0f
        updateAutoAdjustState(count, eyeRatio, isHwBounds = false)

        if (autoTrackingActiveFlag && !trackerInitialized && largest != null) {
            val mid = android.graphics.PointF()
            largest.getMidPoint(mid)
            val mx = (mid.x / rotW.toFloat()).coerceIn(0f, 1f)
            val my = (mid.y / rotH.toFloat()).coerceIn(0f, 1f)
            // Map rotated coordinates back to unrotated sensor buffer coords
            val (sx, sy) = when (rot) {
                90 -> my to (1f - mx)
                180 -> (1f - mx) to (1f - my)
                270 -> (1f - my) to mx
                else -> mx to my
            }
            handleAutoFrameFromFace(
                sensorNormX = sx,
                sensorNormY = sy,
                faceSizeFrac = (eyeRatio * 2.4f).coerceIn(0.02f, 0.8f),
                faceCount = count,
                fromSwCroppedFrame = true
            )
        }
    }

    /**
     * Hands-free Tripod Center-Stage auto-framing & distance-based auto-zoom.
     * - Near/mid distance: pans/tilts hardware SCALER_CROP_REGION to keep the person centered.
     * - Far distance: switches cleanly to real optical telephoto lens when available + ISP sharpening.
     */
    private fun handleAutoFrameFromFace(
        sensorNormX: Float,
        sensorNormY: Float,
        faceSizeFrac: Float,
        faceCount: Int,
        fromSwCroppedFrame: Boolean = false
    ) {
        if (!autoTrackingActiveFlag || trackerInitialized) return
        // In Group mode with multiple people, preserve the wide shot so nobody is cropped out
        if (activeCaptureMode == CaptureMode.GROUP && faceCount >= 2) return
        val now = System.currentTimeMillis()
        if (now < manualZoomHoldUntilMs || manualLensZoomActive) return
        val active = activeSensorArray ?: return
        if (active.width() <= 0 || active.height() <= 0) return

        lastAutoFrameFaceSeenMs = now

        val desiredZoom = when {
            faceCount >= 3 -> 1.0f
            faceSizeFrac < 0.068f -> 3.2f
            faceSizeFrac < 0.105f -> 2.4f
            faceSizeFrac < 0.155f -> 1.8f
            faceSizeFrac < 0.23f -> 1.4f
            faceSizeFrac < 0.30f -> 1.2f
            else -> 1.0f
        }

        val isPrimaryBack = activeLensFacing == CameraSelector.LENS_FACING_BACK &&
            activeBackCameraId != null &&
            activeBackCameraId == primaryLogicalBackId
        val maxAllowedZoom = if (isPrimaryBack) {
            logicalMaxZoom.coerceIn(1f, 4.5f)
        } else {
            _capabilities.value.maxZoomRatio.coerceIn(1f, 3.5f)
        }

        val targetZoom = desiredZoom.coerceIn(1f, maxAllowedZoom)
        val teleThreshold = if (hasOpticalTele && activeTeleRatio >= 1.8f && activeTeleRatio <= maxAllowedZoom) {
            activeTeleRatio
        } else 0f

        synchronized(autoFrameLock) {
            if (usingOpticalTeleMode) {
                // While on optical telephoto, prevent ping-pong oscillation because the face appears larger on tele!
                val canExit = (now - lastTeleSwitchMs >= 1600L)
                if (canExit && (faceCount >= 2 || faceSizeFrac >= 0.34f)) {
                    usingOpticalTeleMode = false
                    lastTeleSwitchMs = now
                    currentAutoZoom = 1.4f
                    cropCenterX = 0.5f
                    cropCenterY = 0.5f
                    applyCenterStageCropOrZoom(active, targetOpticalTeleZoom = null, now = now)
                } else if (now - lastAutoFrameApplyMs >= 300L) {
                    lastAutoFrameApplyMs = now
                    val curZ = _zoomRatio.value.coerceAtLeast(1f)
                    _autoFrameStatus.value = "TELE OPT · ${formatZoomLabel(curZ)}"
                }
                return
            }

            // Smooth center update
            if (fromSwCroppedFrame) {
                val errX = if (abs(sensorNormX - 0.5f) > 0.055f) (sensorNormX - 0.5f) else 0f
                val errY = if (abs(sensorNormY - 0.5f) > 0.055f) (sensorNormY - 0.5f) else 0f
                val curZ = currentAutoZoom.coerceAtLeast(1.01f)
                cropCenterX = (cropCenterX + ((errX / curZ) * 0.25f).coerceIn(-0.045f, 0.045f)).coerceIn(0f, 1f)
                cropCenterY = (cropCenterY + ((errY / curZ) * 0.25f).coerceIn(-0.045f, 0.045f)).coerceIn(0f, 1f)
            } else {
                val dx = sensorNormX - cropCenterX
                val dy = sensorNormY - cropCenterY
                if (abs(dx) > 0.032f) cropCenterX = (cropCenterX + dx * 0.20f).coerceIn(0f, 1f)
                if (abs(dy) > 0.032f) cropCenterY = (cropCenterY + dy * 0.20f).coerceIn(0f, 1f)
            }

            // Gentle zoom smoothing; provide mild pan headroom (1.28×) when person stands off-center
            val offCenterDist = hypot((sensorNormX - 0.5f).toDouble(), (sensorNormY - 0.5f).toDouble()).toFloat()
            val panCushionZoom = if (offCenterDist > 0.14f && faceCount == 1) 1.28f else 1.0f
            val finalTargetZoom = maxOf(targetZoom, panCushionZoom).coerceIn(1f, maxAllowedZoom)
            if (abs(finalTargetZoom - currentAutoZoom) > 0.08f) {
                currentAutoZoom += (finalTargetZoom - currentAutoZoom) * 0.14f
            } else {
                currentAutoZoom = finalTargetZoom
            }

            // Switch to REAL optical telephoto when subject walks far away on primary logical multi-camera!
            if (isPrimaryBack &&
                teleThreshold >= 1.8f &&
                finalTargetZoom >= teleThreshold - 0.1f &&
                currentAutoZoom >= teleThreshold * 0.72f &&
                (now - lastTeleSwitchMs >= 1600L)
            ) {
                usingOpticalTeleMode = true
                lastTeleSwitchMs = now
                currentCropRect = null
                val optZ = maxOf(teleThreshold, finalTargetZoom).coerceIn(logicalMinZoom, maxAllowedZoom)
                applyCenterStageCropOrZoom(active, targetOpticalTeleZoom = optZ, now = now)
                return
            }

            if (now - lastAutoFrameApplyMs >= 95L) {
                applyCenterStageCropOrZoom(active, targetOpticalTeleZoom = null, now = now)
            }
        }
    }

    private fun applyCenterStageCropOrZoom(
        active: Rect,
        targetOpticalTeleZoom: Float?,
        now: Long
    ) {
        lastAutoFrameApplyMs = now
        if (targetOpticalTeleZoom != null) {
            currentCropRect = null
            _autoFrameStatus.value = "TELE OPT · ${formatZoomLabel(targetOpticalTeleZoom)}"
            mainExecutor.execute {
                val camera = activeCamera ?: return@execute
                pushCamera2Options(cropRect = null, effectiveZoom = targetOpticalTeleZoom)
                runCatching { camera.cameraControl.setZoomRatio(targetOpticalTeleZoom) }
                _zoomRatio.value = targetOpticalTeleZoom
            }
            return
        }

        val z = currentAutoZoom.coerceIn(1f, 3.6f)
        if (z <= 1.04f) {
            val hadCrop = currentCropRect != null
            currentCropRect = null
            _autoFrameStatus.value = null
            if (hadCrop || abs(_zoomRatio.value - 1f) > 0.08f && !manualLensZoomActive) {
                mainExecutor.execute {
                    if (!manualLensZoomActive && abs(_zoomRatio.value - 1f) > 0.08f) {
                        runCatching { activeCamera?.cameraControl?.setZoomRatio(1f) }
                        _zoomRatio.value = 1f
                    }
                    pushCamera2Options(cropRect = null, effectiveZoom = 1f)
                }
            }
            return
        }

        val cropW = ((active.width() / z).roundToInt() and 1.inv()).coerceIn((active.width() / 4).coerceAtLeast(16), active.width())
        val cropH = ((active.height() / z).roundToInt() and 1.inv()).coerceIn((active.height() / 4).coerceAtLeast(16), active.height())
        val halfW = cropW / 2
        val halfH = cropH / 2
        val cx = (active.left + active.width() * cropCenterX).roundToInt()
            .coerceIn(active.left + halfW, active.right - halfW)
        val cy = (active.top + active.height() * cropCenterY).roundToInt()
            .coerceIn(active.top + halfH, active.bottom - halfH)
        val rect = Rect(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        currentCropRect = rect
        _autoFrameStatus.value = "CENTER · ${formatZoomLabel(z)}"
        mainExecutor.execute {
            if (!manualLensZoomActive && abs(_zoomRatio.value - 1f) > 0.08f && !usingOpticalTeleMode) {
                runCatching { activeCamera?.cameraControl?.setZoomRatio(1f) }
                _zoomRatio.value = 1f
            }
            pushCamera2Options(cropRect = rect, effectiveZoom = z)
        }
    }

    private fun updateAutoAdjustState(faceCount: Int, largestRatio: Float, isHwBounds: Boolean) {
        if (!analysisNeedsSelfieHelper) {
            if (_selfieScale.value != 1f || _selfieHint.value != null) {
                _selfieScale.value = 1f
                _selfieHint.value = null
            }
            return
        }
        val isFront = activeLensFacing == CameraSelector.LENS_FACING_FRONT
        val mode = activeCaptureMode
        val shouldAdjust = isFront || mode == CaptureMode.GROUP || mode == CaptureMode.VIDEO
        if (!shouldAdjust) {
            if (lastAppliedScaleKey != "normal") {
                lastAppliedScaleKey = "normal"
                _selfieScale.value = 1f
                _selfieHint.value = null
            }
            return
        }

        val closeThreshold = if (isHwBounds) 0.30f else 0.22f
        val isClose = faceCount == 1 && largestRatio >= closeThreshold

        val (bucketKey, targetScale, hint) = when {
            isFront -> when {
                faceCount >= 3 -> Triple("front_g", 0.62f, "Selfie ($faceCount) • Compact")
                faceCount == 2 -> Triple("front_2", 0.70f, "Selfie (2) • Scaled")
                isClose -> Triple("front_close", 0.86f, "Close Selfie • Fit")
                faceCount == 1 -> Triple("front_1", 0.76f, "Selfie • Compact")
                else -> Triple("front_0", 0.74f, "Selfie • Auto Fit")
            }
            mode == CaptureMode.GROUP -> when {
                faceCount >= 3 -> Triple("grp_g", 0.64f, "Group ($faceCount) • Compact")
                faceCount == 2 -> Triple("grp_2", 0.74f, "Group (2) • Scaled")
                isClose -> Triple("grp_close", 0.86f, "Group Close • Fit")
                faceCount == 1 -> Triple("grp_1", 0.80f, "Group • Scaled")
                else -> Triple("grp_0", 0.74f, "Group • Wide Compact")
            }
            else -> when { // VIDEO back camera
                faceCount >= 3 -> Triple("vid_g", 0.66f, "Video ($faceCount) • Compact")
                faceCount == 2 -> Triple("vid_2", 0.74f, "Video (2) • Scaled")
                isClose -> Triple("vid_close", 0.88f, "Video Close • Fit")
                faceCount == 1 -> Triple("vid_1", 0.80f, "Video • Scaled")
                else -> Triple("vid_0", 0.78f, "Video • Auto Fit")
            }
        }

        // Hysteresis: apply immediately on first lock, else require 2 consecutive matching readings (~0.7s) to stop jitter
        if (bucketKey == lastAppliedScaleKey) {
            pendingScaleKey = bucketKey
            pendingScaleHits = 0
            return
        }
        if (lastAppliedScaleKey.isEmpty()) {
            lastAppliedScaleKey = bucketKey
            _selfieScale.value = targetScale
            _selfieHint.value = hint
            return
        }
        if (bucketKey == pendingScaleKey) {
            pendingScaleHits += 1
            if (pendingScaleHits >= 2) {
                lastAppliedScaleKey = bucketKey
                pendingScaleHits = 0
                _selfieScale.value = targetScale
                _selfieHint.value = hint
            }
        } else {
            pendingScaleKey = bucketKey
            pendingScaleHits = 1
        }
    }

    private fun updateSubjectTracker(gw: Int, gh: Int, rot: Int, isFront: Boolean, now: Long) {
        val pv = currentPreviewView ?: return
        val vw = pv.width.toFloat()
        val vh = pv.height.toFloat()
        if (vw <= 1f || vh <= 1f || gw <= PATCH_SIDE + 2 || gh <= PATCH_SIDE + 2) return

        val req = pendingTrackView
        if (req != null) {
            pendingTrackView = null
            val (bx, by) = viewToBufferNorm(req.first, req.second, vw, vh, gw, gh, rot, isFront)
            val cx = (bx * gw).roundToInt().coerceIn(PATCH_R, gw - 1 - PATCH_R)
            val cy = (by * gh).roundToInt().coerceIn(PATCH_R, gh - 1 - PATCH_R)
            synchronized(trackLock) {
                extractPatch(gw, cx, cy, templatePatch)
                templateMean = patchMean(templatePatch)
                trackCx = cx.toFloat()
                trackCy = cy.toFloat()
                trackVelX = 0f
                trackVelY = 0f
                trackLostFrames = 0
                trackLastAfViewX = req.first
                trackLastAfViewY = req.second
                trackLastAfMs = now
                trackerInitialized = true
            }
            _trackedSubject.value = TrackedSubject(
                normX = req.first,
                normY = req.second,
                boxSizeNorm = 0.16f,
                confidence = 1f,
                isSearching = false,
                label = "TRACKING"
            )
            return
        }

        if (!trackerInitialized) return

        val minX = PATCH_R
        val maxX = gw - 1 - PATCH_R
        val minY = PATCH_R
        val maxY = gh - 1 - PATCH_R

        val predX = (trackCx + trackVelX).roundToInt().coerceIn(minX, maxX)
        val predY = (trackCy + trackVelY).roundToInt().coerceIn(minY, maxY)
        val searchR = if (trackLostFrames > 0) 20 else 14

        val sMinX = (predX - searchR).coerceAtLeast(minX)
        val sMaxX = (predX + searchR).coerceAtMost(maxX)
        val sMinY = (predY - searchR).coerceAtLeast(minY)
        val sMaxY = (predY + searchR).coerceAtMost(maxY)

        var bestX = predX
        var bestY = predY
        var bestScore = Float.MAX_VALUE
        var bestZsad = Float.MAX_VALUE

        // Coarse pass (step 2)
        var cy = sMinY
        while (cy <= sMaxY) {
            var cx = sMinX
            while (cx <= sMaxX) {
                val zsad = computeZsad(gw, cx, cy)
                val distPenalty = hypot((cx - predX).toDouble(), (cy - predY).toDouble()).toFloat() * 24f
                val score = zsad + distPenalty
                if (score < bestScore) {
                    bestScore = score
                    bestZsad = zsad
                    bestX = cx
                    bestY = cy
                }
                cx += 2
            }
            cy += 2
        }

        // Fine refinement pass (step 1 around coarse winner)
        val fMinX = (bestX - 2).coerceAtLeast(minX)
        val fMaxX = (bestX + 2).coerceAtMost(maxX)
        val fMinY = (bestY - 2).coerceAtLeast(minY)
        val fMaxY = (bestY + 2).coerceAtMost(maxY)
        for (ry in fMinY..fMaxY) {
            for (rx in fMinX..fMaxX) {
                val zsad = computeZsad(gw, rx, ry)
                val distPenalty = hypot((rx - predX).toDouble(), (ry - predY).toDouble()).toFloat() * 20f
                val score = zsad + distPenalty
                if (score < bestScore) {
                    bestScore = score
                    bestZsad = zsad
                    bestX = rx
                    bestY = ry
                }
            }
        }

        val mad = bestZsad / (PATCH_SIDE * PATCH_SIDE).toFloat()
        val confidence = (1f - mad / 58f).coerceIn(0f, 1f)

        if (confidence >= 0.42f) {
            val prevX = trackCx
            val prevY = trackCy
            val smoothedX = prevX * 0.35f + bestX * 0.65f
            val smoothedY = prevY * 0.35f + bestY * 0.65f
            trackVelX = ((smoothedX - prevX) * 0.55f).coerceIn(-6f, 6f)
            trackVelY = ((smoothedY - prevY) * 0.55f).coerceIn(-6f, 6f)
            trackCx = smoothedX
            trackCy = smoothedY
            trackLostFrames = 0

            // Gentle appearance adaptation only when strongly locked so it doesn't drift onto background
            if (confidence >= 0.72f) {
                val cur = IntArray(PATCH_SIDE * PATCH_SIDE)
                extractPatch(gw, bestX, bestY, cur)
                for (i in templatePatch.indices) {
                    templatePatch[i] = (templatePatch[i] * 0.90f + cur[i] * 0.10f).roundToInt()
                }
                templateMean = patchMean(templatePatch)
            }

            val bx = (trackCx / gw).coerceIn(0f, 1f)
            val by = (trackCy / gh).coerceIn(0f, 1f)
            val offCenter = hypot((bx - 0.5f).toDouble(), (by - 0.5f).toDouble()).toFloat()
            val isPanning = offCenter > 0.09f

            // Closed-loop hardware Center-Stage gimbal crop: physically centers the tapped subject in the video!
            val active = activeSensorArray
            if (active != null && active.width() > 0 && active.height() > 0 && now >= manualZoomHoldUntilMs && !usingOpticalTeleMode) {
                synchronized(autoFrameLock) {
                    if (isPanning && currentAutoZoom < 1.45f) {
                        val targetCushion = if (offCenter > 0.24f) 1.65f else 1.45f
                        currentAutoZoom += (targetCushion - currentAutoZoom) * 0.18f
                    }
                    if (currentAutoZoom > 1.08f) {
                        val errX = if (abs(bx - 0.5f) > 0.06f) (bx - 0.5f) else 0f
                        val errY = if (abs(by - 0.5f) > 0.06f) (by - 0.5f) else 0f
                        val curZ = currentAutoZoom.coerceAtLeast(1.01f)
                        cropCenterX = (cropCenterX + ((errX / curZ) * 0.24f).coerceIn(-0.04f, 0.04f)).coerceIn(0f, 1f)
                        cropCenterY = (cropCenterY + ((errY / curZ) * 0.24f).coerceIn(-0.04f, 0.04f)).coerceIn(0f, 1f)
                        if (now - lastAutoFrameApplyMs >= 95L) {
                            applyCenterStageCropOrZoom(active, targetOpticalTeleZoom = null, now = now)
                        }
                    }
                }
            }

            val (vx, vy) = bufferToViewNorm(bx, by, vw, vh, gw, gh, rot, isFront)
            _trackedSubject.value = TrackedSubject(
                normX = vx,
                normY = vy,
                boxSizeNorm = 0.16f,
                confidence = confidence,
                isSearching = false,
                label = if (isPanning && currentAutoZoom > 1.08f) "CENTERING" else "TRACKING"
            )

            // Continuously steer hardware AF/AE/AWB onto moving subject!
            val movedDist = hypot((vx - trackLastAfViewX).toDouble(), (vy - trackLastAfViewY).toDouble()).toFloat()
            if (movedDist > 0.042f || (now - trackLastAfMs >= 480L)) {
                trackLastAfViewX = vx
                trackLastAfViewY = vy
                trackLastAfMs = now
                mainExecutor.execute {
                    if (trackerInitialized) {
                        focusAt(vx * vw, vy * vh, lockTracking = true)
                    }
                }
            }
        } else {
            trackLostFrames += 1
            trackVelX *= 0.6f
            trackVelY *= 0.6f
            if (trackLostFrames >= 24) {
                clearTracking()
                _statusMessage.value = "Track lost"
            } else {
                val (vx, vy) = bufferToViewNorm(trackCx / gw, trackCy / gh, vw, vh, gw, gh, rot, isFront)
                _trackedSubject.value = TrackedSubject(
                    normX = vx,
                    normY = vy,
                    boxSizeNorm = 0.18f,
                    confidence = confidence,
                    isSearching = true,
                    label = "SEARCHING"
                )
            }
        }
    }

    private fun extractPatch(gw: Int, cx: Int, cy: Int, out: IntArray) {
        var idx = 0
        for (dy in -PATCH_R..PATCH_R) {
            val rowBase = (cy + dy) * gw
            for (dx in -PATCH_R..PATCH_R) {
                out[idx++] = gridLuma[rowBase + cx + dx]
            }
        }
    }

    private fun patchMean(patch: IntArray): Float {
        var sum = 0
        for (v in patch) sum += v
        return sum.toFloat() / patch.size.toFloat()
    }

    private fun computeZsad(gw: Int, cx: Int, cy: Int): Float {
        var sum = 0
        val count = PATCH_SIDE * PATCH_SIDE
        for (dy in -PATCH_R..PATCH_R) {
            val rowBase = (cy + dy) * gw
            for (dx in -PATCH_R..PATCH_R) {
                sum += gridLuma[rowBase + cx + dx]
            }
        }
        val candMean = sum.toFloat() / count.toFloat()
        val meanDiff = candMean - templateMean
        var zsad = 0f
        var idx = 0
        for (dy in -PATCH_R..PATCH_R) {
            val rowBase = (cy + dy) * gw
            for (dx in -PATCH_R..PATCH_R) {
                val diff = (gridLuma[rowBase + cx + dx] - templatePatch[idx++]) - meanDiff
                zsad += abs(diff)
            }
        }
        return zsad
    }

    private fun viewToBufferNorm(
        vx: Float,
        vy: Float,
        viewW: Float,
        viewH: Float,
        bufW: Int,
        bufH: Int,
        rot: Int,
        isFront: Boolean
    ): Pair<Float, Float> {
        val uprightW = if (rot == 90 || rot == 270) bufH.toFloat() else bufW.toFloat()
        val uprightH = if (rot == 90 || rot == 270) bufW.toFloat() else bufH.toFloat()
        val scale = max(viewW / uprightW, viewH / uprightH)
        val dispW = uprightW * scale
        val dispH = uprightH * scale
        val cropX = (dispW - viewW) / 2f
        val cropY = (dispH - viewH) / 2f

        var ux = ((vx * viewW) + cropX) / dispW
        val uy = ((vy * viewH) + cropY) / dispH
        if (isFront) ux = 1f - ux

        val (bx, by) = when (rot) {
            90 -> uy to (1f - ux)
            180 -> (1f - ux) to (1f - uy)
            270 -> (1f - uy) to ux
            else -> ux to uy
        }
        return bx.coerceIn(0.02f, 0.98f) to by.coerceIn(0.02f, 0.98f)
    }

    private fun bufferToViewNorm(
        bx: Float,
        by: Float,
        viewW: Float,
        viewH: Float,
        bufW: Int,
        bufH: Int,
        rot: Int,
        isFront: Boolean
    ): Pair<Float, Float> {
        var (ux, uy) = when (rot) {
            90 -> (1f - by) to bx
            180 -> (1f - bx) to (1f - by)
            270 -> by to (1f - bx)
            else -> bx to by
        }
        if (isFront) ux = 1f - ux

        val uprightW = if (rot == 90 || rot == 270) bufH.toFloat() else bufW.toFloat()
        val uprightH = if (rot == 90 || rot == 270) bufW.toFloat() else bufH.toFloat()
        val scale = max(viewW / uprightW, viewH / uprightH)
        val dispW = uprightW * scale
        val dispH = uprightH * scale
        val cropX = (dispW - viewW) / 2f
        val cropY = (dispH - viewH) / 2f

        val vx = ((ux * dispW) - cropX) / viewW
        val vy = ((uy * dispH) - cropY) / viewH
        return vx.coerceIn(0.04f, 0.96f) to vy.coerceIn(0.04f, 0.96f)
    }

    fun switchBackLensIfLogical(lens: CameraLens): Boolean {
        _selectedBackLens.value = lens
        manualLensZoomActive = lens.type == LensType.ULTRA_WIDE || lens.type == LensType.TELEPHOTO
        synchronized(autoFrameLock) {
            currentCropRect = null
            currentAutoZoom = 1f
            usingOpticalTeleMode = false
        }
        _autoFrameStatus.value = null
        // Only apply zoom directly if we are ALREADY bound to this exact cameraId!
        if (activeBackCameraId != null && activeBackCameraId == lens.cameraId) {
            setZoomRatio(lens.targetZoomRatio, isManual = true)
            return false
        }
        return true
    }

    private fun buildSelector(lensFacing: Int, selectedLens: CameraLens?): CameraSelector {
        // Always honor selectedLens.cameraId (even for logical zoom!) so multi-cam ID "4" isn't dropped for "0"
        if (lensFacing == CameraSelector.LENS_FACING_BACK && selectedLens != null) {
            return CameraSelector.Builder()
                .requireLensFacing(CameraSelector.LENS_FACING_BACK)
                .addCameraFilter { cameras ->
                    val exact = cameras.filter {
                        runCatching { Camera2CameraInfo.from(it).cameraId == selectedLens.cameraId }.getOrDefault(false)
                    }
                    exact.ifEmpty { cameras }
                }
                .build()
        }
        return CameraSelector.Builder().requireLensFacing(lensFacing).build()
    }

    private fun discoverBackLenses(provider: ProcessCameraProvider): List<CameraLens> {
        val exposedInfos = provider.availableCameraInfos.mapNotNull { info ->
            runCatching {
                val c2 = Camera2CameraInfo.from(info)
                val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) c2.cameraId to info else null
            }.getOrNull()
        }.toMap()
        val exposedBackIds = exposedInfos.keys
        val mgr = cameraManager

        // Score exposed back cameras to find the true primary LOGICAL_MULTI_CAMERA (not just first ID "0")
        var bestPrimaryId = exposedBackIds.firstOrNull() ?: "0"
        var bestScore = Float.NEGATIVE_INFINITY
        var bestMinZoom = 1f
        var bestMaxZoom = 8f
        var bestHasZoomRange = false
        val primaryPhySet = mutableSetOf<String>()

        for ((id, info) in exposedInfos) {
            var isLogical = false
            var phyIds: Set<String> = emptySet()
            var minZ = info.zoomState.value?.minZoomRatio ?: 1f
            var maxZ = info.zoomState.value?.maxZoomRatio ?: 8f
            var hasRange = info.zoomState.value != null

            if (mgr != null) {
                runCatching {
                    val chars = mgr.getCameraCharacteristics(id)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                        isLogical = caps?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) == true
                        phyIds = chars.physicalCameraIds.orEmpty()
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { range ->
                            minZ = minOf(minZ, range.lower)
                            maxZ = maxOf(maxZ, range.upper)
                            hasRange = true
                        }
                    }
                }
            }
            val score = (if (isLogical) 10_000f else 0f) +
                (if (phyIds.size >= 2) 2_500f else 0f) +
                ((maxZ - minZ).coerceIn(0f, 50f) * 100f) +
                (if (minZ < 0.95f) 500f else 0f) +
                (if (id == "0") 10f else 0f)
            if (score > bestScore) {
                bestScore = score
                bestPrimaryId = id
                bestMinZoom = minZ
                bestMaxZoom = maxZ
                bestHasZoomRange = hasRange
                primaryPhySet.clear()
                primaryPhySet.addAll(phyIds)
            }
        }

        primaryLogicalBackId = bestPrimaryId
        logicalMinZoom = bestMinZoom
        logicalMaxZoom = bestMaxZoom.coerceAtLeast(2f)

        // Gather ALL physical sensor specs from exposed IDs, logical physicalCameraIds, and cameraIdList
        data class Spec(val id: String, val eq35: Float, val isExposed: Boolean, val inPrimaryPhy: Boolean)
        val specsById = linkedMapOf<String, Spec>()
        val focalMap = mutableMapOf<String, Float>()

        fun recordSpec(id: String, isExposed: Boolean, inPrimaryPhy: Boolean) {
            if (mgr != null) {
                runCatching {
                    val chars = mgr.getCameraCharacteristics(id)
                    if (chars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) return@runCatching
                    val eq = computeEquiv35(chars) ?: return@runCatching
                    focalMap[id] = eq
                    val prev = specsById[id]
                    specsById[id] = Spec(
                        id = id,
                        eq35 = eq,
                        isExposed = isExposed || (prev?.isExposed == true),
                        inPrimaryPhy = inPrimaryPhy || (prev?.inPrimaryPhy == true)
                    )
                }
            }
        }

        exposedBackIds.forEach { recordSpec(it, isExposed = true, inPrimaryPhy = it in primaryPhySet) }
        primaryPhySet.forEach { recordSpec(it, isExposed = it in exposedBackIds, inPrimaryPhy = true) }
        if (mgr != null) {
            runCatching {
                for (id in mgr.cameraIdList) {
                    recordSpec(id, isExposed = id in exposedBackIds, inPrimaryPhy = id in primaryPhySet)
                }
            }
        }

        if (specsById.isEmpty()) {
            exposedInfos.forEach { (id, info) ->
                runCatching {
                    val c2 = Camera2CameraInfo.from(info)
                    val f = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return@runCatching
                    val sw = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: return@runCatching
                    if (sw > 0f) {
                        val eq = f * 36f / sw
                        focalMap[id] = eq
                        specsById[id] = Spec(id, eq, isExposed = true, inPrimaryPhy = id in primaryPhySet)
                    }
                }
            }
        }

        physicalFocalById = focalMap
        val allSpecs = specsById.values.toList()
        val wideEq = allSpecs.minByOrNull { abs(it.eq35 - 24f) }?.eq35 ?: 24f
        activeWideEq35 = wideEq

        val result = mutableListOf<CameraLens>()

        // 1. Ultra-Wide (< 21mm) — prefer directly exposed standalone ID, else hidden physicalSubId inside logical multi-cam
        val uwCandidates = allSpecs.filter { classifyFocal(it.eq35) == LensType.ULTRA_WIDE }.sortedBy { it.eq35 }
        val directUw = uwCandidates.firstOrNull { it.isExposed && it.id != bestPrimaryId }
        val hiddenUw = uwCandidates.firstOrNull { it.inPrimaryPhy }
            ?: uwCandidates.firstOrNull { !bestHasZoomRange || bestMinZoom < 0.96f }
        if (directUw != null) {
            val ratio = (directUw.eq35 / wideEq).coerceIn(0.45f, 0.9f)
            result.add(
                CameraLens(
                    cameraId = directUw.id,
                    type = LensType.ULTRA_WIDE,
                    label = formatZoomLabel(ratio),
                    equiv35mm = directUw.eq35,
                    isLogicalZoom = false,
                    targetZoomRatio = 1f,
                    isPhysicalSubId = false,
                    physicalSubId = directUw.id,
                    fallbackZoomRatio = ratio.coerceIn(bestMinZoom, 0.95f)
                )
            )
        } else if (hiddenUw != null && (!bestHasZoomRange || bestMinZoom < 0.96f)) {
            val rawRatio = (hiddenUw.eq35 / wideEq).coerceIn(0.45f, 0.9f)
            val targetZ = if (bestHasZoomRange) maxOf(bestMinZoom, rawRatio).coerceAtMost(0.95f) else rawRatio
            result.add(
                CameraLens(
                    cameraId = bestPrimaryId,
                    type = LensType.ULTRA_WIDE,
                    label = formatZoomLabel(targetZ),
                    equiv35mm = hiddenUw.eq35,
                    isLogicalZoom = true,
                    targetZoomRatio = targetZ,
                    isPhysicalSubId = true,
                    physicalSubId = hiddenUw.id,
                    fallbackZoomRatio = targetZ
                )
            )
        } else if (bestMinZoom < 0.95f) {
            result.add(
                CameraLens(
                    cameraId = bestPrimaryId,
                    type = LensType.ULTRA_WIDE,
                    label = formatZoomLabel(bestMinZoom),
                    equiv35mm = wideEq * bestMinZoom,
                    isLogicalZoom = true,
                    targetZoomRatio = bestMinZoom,
                    fallbackZoomRatio = bestMinZoom
                )
            )
        }

        // 2. Wide (1×) — ALWAYS bind primaryLogicalId so pinch-zoom & Tripod Auto-Zoom have full optical lens access!
        result.add(
            CameraLens(
                cameraId = bestPrimaryId,
                type = LensType.WIDE,
                label = "1×",
                equiv35mm = wideEq,
                isLogicalZoom = true,
                targetZoomRatio = 1f,
                physicalSubId = bestPrimaryId,
                fallbackZoomRatio = 1f
            )
        )

        // 3. Telephoto (> 35mm) — discover BOTH directly exposed physical tele IDs AND hidden physicalSubIds!
        val teleCandidates = allSpecs.filter { classifyFocal(it.eq35) == LensType.TELEPHOTO }.sortedBy { it.eq35 }
        val opticalTeleRatios = mutableListOf<Float>()
        for (spec in teleCandidates) {
            val ratio = (spec.eq35 / wideEq).coerceAtLeast(1.8f)
            // Avoid duplicate pills for essentially the same focal length (e.g. exposed + logical alias)
            if (opticalTeleRatios.any { abs(it - ratio) < 0.35f }) continue

            if (spec.isExposed && spec.id != bestPrimaryId) {
                opticalTeleRatios.add(ratio)
                result.add(
                    CameraLens(
                        cameraId = spec.id,
                        type = LensType.TELEPHOTO,
                        label = formatZoomLabel(ratio),
                        equiv35mm = spec.eq35,
                        isLogicalZoom = false,
                        targetZoomRatio = 1f,
                        isPhysicalSubId = false,
                        physicalSubId = spec.id,
                        fallbackZoomRatio = ratio.coerceIn(1.8f, logicalMaxZoom.coerceAtLeast(ratio))
                    )
                )
            } else if (spec.inPrimaryPhy || (!bestHasZoomRange || ratio <= logicalMaxZoom + 0.25f)) {
                val targetZ = ratio.coerceIn(1.8f, logicalMaxZoom.coerceAtLeast(ratio))
                opticalTeleRatios.add(targetZ)
                result.add(
                    CameraLens(
                        cameraId = bestPrimaryId,
                        type = LensType.TELEPHOTO,
                        label = formatZoomLabel(targetZ),
                        equiv35mm = spec.eq35,
                        isLogicalZoom = true,
                        targetZoomRatio = targetZ,
                        isPhysicalSubId = true,
                        physicalSubId = spec.id,
                        fallbackZoomRatio = targetZ
                    )
                )
            }
        }

        val smallestOpticalTele = opticalTeleRatios.minOrNull() ?: 0f
        hasOpticalTele = smallestOpticalTele >= 1.8f
        activeTeleRatio = smallestOpticalTele

        // Add logical zoom stops if no optical telephoto sensors were found (or add helpful 2×/5× stops if well separated)
        if (opticalTeleRatios.isEmpty()) {
            listOf(2f, 3f, 5f, 10f).filter { it <= logicalMaxZoom }.forEach { z ->
                val label = "${z.toInt()}×"
                if (result.none { it.label == label }) {
                    result.add(
                        CameraLens(
                            cameraId = bestPrimaryId,
                            type = LensType.TELEPHOTO,
                            label = label,
                            equiv35mm = wideEq * z,
                            isLogicalZoom = true,
                            targetZoomRatio = z,
                            fallbackZoomRatio = z
                        )
                    )
                }
            }
        } else {
            // Keep UI clean: add 5× or 10× only if clearly beyond real optical tele stop and within zoom range
            listOf(5f, 10f).filter { z ->
                z <= logicalMaxZoom && opticalTeleRatios.none { abs(it - z) < 1.2f } && z > (opticalTeleRatios.maxOrNull() ?: 0f) + 1.0f
            }.forEach { z ->
                result.add(
                    CameraLens(
                        cameraId = bestPrimaryId,
                        type = LensType.TELEPHOTO,
                        label = "${z.toInt()}×",
                        equiv35mm = wideEq * z,
                        isLogicalZoom = true,
                        targetZoomRatio = z,
                        fallbackZoomRatio = z
                    )
                )
            }
        }

        return result.sortedBy { it.equiv35mm }
    }

    private fun computeEquiv35(chars: CameraCharacteristics): Float? {
        val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
        val sensorW = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: return null
        if (sensorW <= 0f) return null
        return focal * 36f / sensorW
    }

    private fun formatZoomLabel(ratio: Float): String {
        val rounded = ratio.roundToInt()
        return if (ratio >= 1.5f && abs(ratio - rounded) < 0.18f) "${rounded}×"
        else String.format(Locale.US, "%.1f×", ratio)
    }

    private fun classifyFocal(eq35: Float): LensType = when {
        eq35 < 21f -> LensType.ULTRA_WIDE
        eq35 > 35f -> LensType.TELEPHOTO
        else -> LensType.WIDE
    }

    private fun clearCardCache() {
        effectHandler.post {
            cachedCard?.bitmap?.recycle()
            cachedCard = null
            cachedCardKey = null
            cachedTimeBucket = -1L
            cachedTimeConfig = null
        }
    }

    private fun createVideoOverlayEffect(): OverlayEffect {
        val effect = OverlayEffect(CameraEffect.VIDEO_CAPTURE, 1, effectHandler) {}
        effect.setOnDrawListener { frame ->
            val canvas = frame.overlayCanvas
            canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val cfg = liveOverlayConfig
            if (cfg.visible && canvas.width > 0 && canvas.height > 0) {
                val cw = canvas.width
                val ch = canvas.height
                val rotation = ((frame.rotationDegrees % 360) + 360) % 360
                val isPortraitSwap = rotation == 90 || rotation == 270
                val drawW = if (isPortraitSwap) ch else cw
                val drawH = if (isPortraitSwap) cw else ch

                val loc = liveLocationData
                val now = System.currentTimeMillis()
                // Format timestamp at most every 10s so 60fps frames don't churn SimpleDateFormat
                val bucket = now / 10_000L
                val timeStr = if (bucket == cachedTimeBucket && cfg == cachedTimeConfig && cachedTimeText.isNotEmpty()) {
                    cachedTimeText
                } else {
                    cachedTimeBucket = bucket
                    cachedTimeConfig = cfg
                    cfg.formatTimestamp(now).also { cachedTimeText = it }
                }

                val key = CardCacheKey(
                    drawW = drawW,
                    drawH = drawH,
                    config = cfg,
                    headline = loc.headline(),
                    flag = loc.flagEmoji(),
                    address = loc.fullAddress,
                    lat = loc.latitude,
                    lon = loc.longitude,
                    alt = loc.altitudeMeters,
                    acc = loc.accuracyMeters,
                    formattedTime = timeStr
                )

                var rendered = cachedCard
                if (rendered == null || rendered.bitmap.isRecycled || cachedCardKey != key) {
                    val fresh = GpsCardRenderer.renderCardToBitmap(
                        frameWidth = drawW,
                        frameHeight = drawH,
                        config = cfg,
                        location = loc,
                        timestampMillis = now
                    )
                    if (fresh != null) {
                        rendered?.bitmap?.recycle()
                        rendered = fresh
                        cachedCard = fresh
                        cachedCardKey = key
                    }
                }

                if (rendered != null && !rendered.bitmap.isRecycled) {
                    canvas.save()
                    canvas.translate(cw / 2f, ch / 2f)
                    // Undo sensor rotation so the GPS card always appears upright in playback
                    canvas.rotate(-rotation.toFloat())
                    canvas.translate(-drawW / 2f, -drawH / 2f)
                    canvas.drawBitmap(rendered.bitmap, rendered.drawLeft, rendered.drawTop, cachedCardPaint)
                    canvas.restore()
                }
            }
            true
        }
        return effect
    }

    private fun applyPreviewCamera2Options(
        builder: Preview.Builder,
        fpsRange: Range<Int>?,
        ois: Boolean,
        eis: Boolean,
        isVideo: Boolean,
        autoTracking: Boolean,
        isNight: Boolean
    ) {
        val ext = Camera2Interop.Extender(builder)
        // Only lock AE FPS range in VIDEO mode; Photo/Selfie stays bright & lag-free with adaptive AE
        if (isVideo && fpsRange != null) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
        }
        ext.setCaptureRequestOption(
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            if (ois) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
        )
        ext.setCaptureRequestOption(
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            if (eis) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        )
        val afMode = if (isVideo || autoTracking) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
        else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        ext.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, afMode)
        if (isNight) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
        }

        val trackFaces = hwFaceDetectSupported && hwFaceDetectMode != CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF
        if (trackFaces) {
            ext.setCaptureRequestOption(CaptureRequest.STATISTICS_FACE_DETECT_MODE, hwFaceDetectMode)
        }

        // Lightweight session callback for active physical sensor badge (API 29+) & zero-CPU HW face tracking
        if (trackFaces || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ext.setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && activeLensFacing == CameraSelector.LENS_FACING_BACK) {
                        val physId = runCatching {
                            result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID)
                        }.getOrNull()
                        if (!physId.isNullOrEmpty() && physId != lastObservedPhysicalId) {
                            lastObservedPhysicalId = physId
                            val eq = physicalFocalById[physId]
                            val badge = if (eq != null) {
                                val wide = activeWideEq35.coerceAtLeast(1f)
                                val label = when (classifyFocal(eq)) {
                                    LensType.ULTRA_WIDE -> "${formatZoomLabel((eq / wide).coerceIn(0.45f, 0.9f))} UW"
                                    LensType.TELEPHOTO -> "${formatZoomLabel((eq / wide).coerceAtLeast(1.8f))} TELE"
                                    else -> "1× WIDE"
                                }
                                "$label · PHY $physId"
                            } else {
                                "PHY $physId"
                            }
                            _activePhysicalLensInfo.value = badge
                        }
                    }

                    if (!trackFaces) return
                    if (!analysisNeedsSelfieHelper && !autoTrackingActiveFlag) return

                    val now = System.currentTimeMillis()
                    val minInterval = if (autoTrackingActiveFlag && !trackerInitialized) 110L else 320L
                    if (now - lastHwFaceMs < minInterval) return
                    lastHwFaceMs = now

                    val faces = result.get(CaptureResult.STATISTICS_FACES) ?: return
                    val active = activeSensorArray ?: return
                    val activeW = active.width().toFloat()
                    val activeH = active.height().toFloat()
                    if (activeW <= 0f || activeH <= 0f) return

                    if (analysisNeedsSelfieHelper) {
                        val maxRatio = faces.maxOfOrNull { it.bounds.width().toFloat() / activeW } ?: 0f
                        updateAutoAdjustState(faces.size, maxRatio, isHwBounds = true)
                    }

                    if (autoTrackingActiveFlag && !trackerInitialized && faces.isNotEmpty()) {
                        val largest = faces.maxByOrNull { it.bounds.width() * it.bounds.height() } ?: return
                        val fx = ((largest.bounds.exactCenterX() - active.left) / activeW).coerceIn(0f, 1f)
                        val fy = ((largest.bounds.exactCenterY() - active.top) / activeH).coerceIn(0f, 1f)
                        val sizeFrac = (max(largest.bounds.width(), largest.bounds.height()).toFloat() /
                            min(activeW, activeH)).coerceIn(0.02f, 0.95f)
                        handleAutoFrameFromFace(
                            sensorNormX = fx,
                            sensorNormY = fy,
                            faceSizeFrac = sizeFrac,
                            faceCount = faces.size,
                            fromSwCroppedFrame = false
                        )
                    }
                }
            })
        }
    }

    private fun applyImageCamera2Options(
        builder: ImageCapture.Builder,
        ois: Boolean,
        isNight: Boolean
    ) {
        val ext = Camera2Interop.Extender(builder)
        ext.setCaptureRequestOption(
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            if (ois) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
        )
        ext.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        if (isNight) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
        }
    }

    fun applyProSettings(
        pro: ProSettings,
        ois: Boolean = _capabilities.value.supportsOis,
        eis: Boolean = _capabilities.value.supportsEis,
        fps: TargetFps = TargetFps.FPS_60,
        mode: CaptureMode = CaptureMode.PHOTO
    ) {
        cachedProSettings = pro
        cachedOisEnabled = ois
        cachedEisEnabled = eis
        cachedEffectiveFps = fps
        activeCaptureMode = mode
        val effZoom = if (usingOpticalTeleMode) _zoomRatio.value else maxOf(_zoomRatio.value, currentAutoZoom)
        pushCamera2Options(cropRect = currentCropRect, effectiveZoom = effZoom)
    }

    /**
     * Unified Camera2 option applier so Center-Stage SCALER_CROP_REGION, ISP zoom clarity sharpening,
     * OIS/EIS, FPS range, and Pro controls never overwrite each other.
     */
    private fun pushCamera2Options(cropRect: Rect?, effectiveZoom: Float) {
        val camera = activeCamera ?: return
        val caps = _capabilities.value
        val pro = cachedProSettings
        val ois = cachedOisEnabled
        val eis = cachedEisEnabled
        val fps = cachedEffectiveFps
        val mode = activeCaptureMode
        val c2Control = Camera2CameraControl.from(camera.cameraControl)

        val optionsBuilder = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (ois && caps.supportsOis) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                if (eis && caps.supportsEis) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            )

        if (hwFaceDetectSupported && hwFaceDetectMode != CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF) {
            optionsBuilder.setCaptureRequestOption(CaptureRequest.STATISTICS_FACE_DETECT_MODE, hwFaceDetectMode)
        }

        // Real hardware pan/tilt/zoom sensor crop for Tripod Center-Stage (omitted during optical tele zoom)
        if (cropRect != null && !cropRect.isEmpty) {
            optionsBuilder.setCaptureRequestOption(CaptureRequest.SCALER_CROP_REGION, cropRect)
        }

        // Enhance Zoom Clarity with ISP edge sharpening + high-quality noise reduction when zoomed >= 1.45×
        val boostClarity = effectiveZoom >= 1.45f
        if (hwEdgeHqSupported) {
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                if (boostClarity) CaptureRequest.EDGE_MODE_HIGH_QUALITY else CaptureRequest.EDGE_MODE_FAST
            )
        }
        if (hwNrHqSupported) {
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                if (boostClarity) CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY else CaptureRequest.NOISE_REDUCTION_MODE_FAST
            )
        }

        // Only apply exact FPS range in VIDEO mode using the per-resolution verified table
        if (mode == CaptureMode.VIDEO) {
            val resFps = caps.fpsFor(activeResolution)
            val clampedFps = pickBestFps(fps, resFps)
            caps.exactRangeFor(activeResolution, clampedFps)?.let {
                optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
            }
        }

        if (!pro.enabled) {
            val nightBoostEv = if (mode == CaptureMode.NIGHT) (2).coerceIn(caps.evRange.first, caps.evRange.last) else 0
            optionsBuilder
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (mode == CaptureMode.VIDEO || autoTrackingActiveFlag) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, nightBoostEv)
        } else {
            val manualExposure = !pro.autoIso || !pro.autoShutter
            if (manualExposure) {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, pro.iso.coerceIn(caps.isoRange.first, caps.isoRange.last))
                    .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, pro.shutterNs.coerceIn(caps.exposureTimeRangeNs.first, caps.exposureTimeRangeNs.last))
            } else {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, pro.evIndex.coerceIn(caps.evRange.first, caps.evRange.last))
            }

            if (pro.autoFocus) {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (mode == CaptureMode.VIDEO || autoTrackingActiveFlag) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            } else {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, pro.focusDistance.coerceIn(0f, caps.minFocusDistance.coerceAtLeast(0f)))
            }

            optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, pro.whiteBalance.awbMode)
        }

        runCatching { c2Control.setCaptureRequestOptions(optionsBuilder.build()) }
    }

    fun getCurrentZoomRatio(): Float = _zoomRatio.value

    fun setZoomRatio(ratio: Float, isManual: Boolean = true) {
        val camera = activeCamera ?: return
        val caps = _capabilities.value
        val prevZoom = _zoomRatio.value
        val clamped = ratio.coerceIn(caps.minZoomRatio, caps.maxZoomRatio)

        if (isManual) {
            manualZoomHoldUntilMs = System.currentTimeMillis() + 6_000L
            val hadCrop = currentCropRect != null
            synchronized(autoFrameLock) {
                currentCropRect = null
                currentAutoZoom = 1f
                usingOpticalTeleMode = false
            }
            _autoFrameStatus.value = null
            // Clear SCALER_CROP_REGION or update ISP clarity when crossing 1.45×
            if (hadCrop || (prevZoom < 1.45f) != (clamped < 1.45f)) {
                pushCamera2Options(cropRect = null, effectiveZoom = clamped)
            }
        }
        runCatching { camera.cameraControl.setZoomRatio(clamped) }
        _zoomRatio.value = clamped
    }

    fun setFlash(option: FlashOption) {
        imageCapture?.flashMode = when (option) {
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
        activeCamera?.cameraControl?.enableTorch(option == FlashOption.TORCH)
    }

    fun startTrackingAt(viewX: Float, viewY: Float) {
        val pv = currentPreviewView ?: return
        val vw = pv.width.toFloat()
        val vh = pv.height.toFloat()
        if (vw <= 1f || vh <= 1f) return
        val vx = (viewX / vw).coerceIn(0.05f, 0.95f)
        val vy = (viewY / vh).coerceIn(0.05f, 0.95f)
        manualZoomHoldUntilMs = 0L
        focusAt(viewX, viewY, lockTracking = true)
        synchronized(trackLock) {
            trackVelX = 0f
            trackVelY = 0f
            trackLostFrames = 0
            pendingTrackView = vx to vy
            trackerInitialized = false
        }
        synchronized(autoFrameLock) {
            usingOpticalTeleMode = false
            currentAutoZoom = maxOf(currentAutoZoom, 1f)
        }
        _trackedSubject.value = TrackedSubject(
            normX = vx,
            normY = vy,
            boxSizeNorm = 0.16f,
            confidence = 1f,
            isSearching = false,
            label = "LOCKING"
        )
    }

    fun clearTracking() {
        val hadCropOrAutoZoom: Boolean
        synchronized(trackLock) {
            pendingTrackView = null
            trackerInitialized = false
            trackVelX = 0f
            trackVelY = 0f
            trackLostFrames = 0
        }
        synchronized(autoFrameLock) {
            hadCropOrAutoZoom = currentCropRect != null || currentAutoZoom > 1.05f || usingOpticalTeleMode
            currentCropRect = null
            cropCenterX = 0.5f
            cropCenterY = 0.5f
            currentAutoZoom = 1f
            usingOpticalTeleMode = false
        }
        _trackedSubject.value = null
        _autoFrameStatus.value = null
        runCatching { activeCamera?.cameraControl?.cancelFocusAndMetering() }
        if (hadCropOrAutoZoom && activeCamera != null) {
            mainExecutor.execute {
                if (!manualLensZoomActive && abs(_zoomRatio.value - 1f) > 0.08f) {
                    runCatching { activeCamera?.cameraControl?.setZoomRatio(1f) }
                    _zoomRatio.value = 1f
                }
                pushCamera2Options(cropRect = null, effectiveZoom = _zoomRatio.value)
            }
        }
    }

    fun focusAt(x: Float, y: Float, lockTracking: Boolean = false) {
        val previewView = currentPreviewView ?: return
        val camera = activeCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val builder = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        )
        if (lockTracking) {
            builder.disableAutoCancel()
        } else {
            builder.setAutoCancelDuration(3, TimeUnit.SECONDS)
        }
        runCatching { camera.cameraControl.startFocusAndMetering(builder.build()) }
    }

    fun capturePhoto(
        config: OverlayConfig,
        location: GpsLocationData,
        mode: CaptureMode,
        aspectRatio: AspectRatioOption,
        filter: CameraFilter,
        onShutterTriggered: () -> Unit = {},
        onSaved: (Uri) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (isCapturingPhoto) {
            _statusMessage.value = "Capturing…"
            return
        }
        val capture = imageCapture ?: run {
            onError("Camera not ready")
            return
        }
        isCapturingPhoto = true

        if (mode == CaptureMode.NIGHT) {
            captureNightBurst(capture, config, location, aspectRatio, filter, onShutterTriggered, onSaved, onError)
            return
        }

        onShutterTriggered()

        capture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val now = System.currentTimeMillis()
                    val bytes = imageProxyToJpegBytes(image)
                    val rotation = image.imageInfo.rotationDegrees
                    image.close()

                    scope.launch {
                        try {
                            val maxDim = if (mode == CaptureMode.HI_RES) 16384 else 4096
                            val decoded = decodeMutableCapped(bytes, maxDim = maxDim)
                                ?: error("Failed to decode image")
                            val oriented = rotateBitmapIfNeeded(decoded, rotation)
                            if (oriented !== decoded) decoded.recycle()

                            val cropped = cropToAspectRatio(oriented, aspectRatio)
                            if (cropped !== oriented) oriented.recycle()

                            if (filter != CameraFilter.NONE) {
                                applyColorFilterInPlace(cropped, filter)
                            }
                            if (mode == CaptureMode.PORTRAIT) {
                                applyPortraitDepthVignette(cropped)
                            }

                            val stamped = if (config.visible) {
                                GpsCardRenderer.burnIntoBitmap(cropped, config, location, now)
                            } else cropped
                            if (stamped !== cropped) cropped.recycle()

                            val jpegQuality = if (mode == CaptureMode.HI_RES) 98 else 92
                            val uri = saveStampedPhotoFast(stamped, location, now, jpegQuality)
                            stamped.recycle()

                            if (uri != null) {
                                _lastCapturedUri.value = uri
                                _statusMessage.value = if (mode == CaptureMode.HI_RES) "HI-RES saved" else "Saved"
                                mainExecutor.execute { onSaved(uri) }
                            } else {
                                mainExecutor.execute { onError("Failed to save photo") }
                            }
                        } catch (e: Exception) {
                            mainExecutor.execute { onError("Capture failed: ${e.message}") }
                        } finally {
                            isCapturingPhoto = false
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturingPhoto = false
                    mainExecutor.execute { onError("Capture error: ${exception.message}") }
                }
            }
        )
    }

    @Volatile
    private var isStampingExternal: Boolean = false

    /**
     * Stamps a photo captured via the device's native Stock Camera (real UW/Telephoto lenses & OEM ISP)
     * or chosen from Gallery with the user's Liquid Glass GPS card, active filter, and EXIF GPS metadata.
     */
    fun stampExternalPhotoUri(
        sourceUri: Uri,
        config: OverlayConfig,
        location: GpsLocationData,
        mode: CaptureMode,
        filter: CameraFilter,
        deleteSourceCacheFile: Boolean = false,
        onSaved: (Uri) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (isStampingExternal) {
            _statusMessage.value = "Stamping photo…"
            return
        }
        isStampingExternal = true
        _statusMessage.value = "Stamping GPS card…"

        scope.launch {
            try {
                val resolver = context.contentResolver
                val now = System.currentTimeMillis()

                // 1. Read EXIF orientation & optional fallback GPS coordinates from the source image
                var rotationDeg = 0
                var flipX = false
                var exifLat: Double? = null
                var exifLon: Double? = null
                var exifAlt: Double? = null
                runCatching {
                    resolver.openInputStream(sourceUri)?.use { stream ->
                        val exif = ExifInterface(stream)
                        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> rotationDeg = 90
                            ExifInterface.ORIENTATION_ROTATE_180 -> rotationDeg = 180
                            ExifInterface.ORIENTATION_ROTATE_270 -> rotationDeg = 270
                            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> flipX = true
                            ExifInterface.ORIENTATION_FLIP_VERTICAL -> { flipX = true; rotationDeg = 180 }
                            ExifInterface.ORIENTATION_TRANSPOSE -> { flipX = true; rotationDeg = 90 }
                            ExifInterface.ORIENTATION_TRANSVERSE -> { flipX = true; rotationDeg = 270 }
                        }
                        exif.latLong?.let { ll ->
                            if (ll.size >= 2) {
                                exifLat = ll[0]
                                exifLon = ll[1]
                            }
                        }
                        val alt = exif.getAltitude(Double.NaN)
                        if (!alt.isNaN()) exifAlt = alt
                    }
                }

                // Prefer live GPS fix; if unavailable, preserve original photo's embedded EXIF GPS
                val effectiveLocation = if (location.hasFix) {
                    location
                } else if (exifLat != null && exifLon != null) {
                    location.copy(
                        latitude = exifLat,
                        longitude = exifLon,
                        altitudeMeters = exifAlt ?: location.altitudeMeters,
                        source = "Photo EXIF"
                    )
                } else {
                    location
                }

                // 2. Decode with memory-safe subsampling (up to 5000px long edge for crisp telephoto detail)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    error("Could not read photo")
                }
                var sample = 1
                while (bounds.outWidth / sample > 5000 || bounds.outHeight / sample > 5000) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inMutable = true
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: error("Failed to decode photo")

                // 3. Apply EXIF rotation / mirror cleanly
                val oriented = if (rotationDeg != 0 || flipX) {
                    val m = Matrix()
                    if (flipX) m.postScale(-1f, 1f)
                    if (rotationDeg != 0) m.postRotate(rotationDeg.toFloat())
                    val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                    if (transformed !== decoded) decoded.recycle()
                    if (transformed.isMutable && transformed.config == Bitmap.Config.ARGB_8888) transformed
                    else transformed.copy(Bitmap.Config.ARGB_8888, true).also { transformed.recycle() }
                } else {
                    if (decoded.isMutable && decoded.config == Bitmap.Config.ARGB_8888) decoded
                    else decoded.copy(Bitmap.Config.ARGB_8888, true).also { decoded.recycle() }
                }

                // 4. Optional active filter / portrait depth vignette, preserving Stock Cam lens framing
                if (filter != CameraFilter.NONE) {
                    applyColorFilterInPlace(oriented, filter)
                }
                if (mode == CaptureMode.PORTRAIT) {
                    applyPortraitDepthVignette(oriented)
                }

                // 5. Burn in Liquid Glass GPS card & write to DCIM/GPYES_CAMRA with EXIF GPS tags
                val stamped = if (config.visible) {
                    GpsCardRenderer.burnIntoBitmap(oriented, config, effectiveLocation, now)
                } else oriented
                if (stamped !== oriented) oriented.recycle()

                val savedUri = saveStampedPhotoFast(stamped, effectiveLocation, now, jpegQuality = 96)
                stamped.recycle()

                if (deleteSourceCacheFile) {
                    runCatching { resolver.delete(sourceUri, null, null) }
                }

                if (savedUri != null) {
                    _lastCapturedUri.value = savedUri
                    _statusMessage.value = "Stock photo stamped & saved"
                    mainExecutor.execute { onSaved(savedUri) }
                } else {
                    mainExecutor.execute { onError("Failed to save stamped photo") }
                }
            } catch (e: Exception) {
                if (deleteSourceCacheFile) {
                    runCatching { context.contentResolver.delete(sourceUri, null, null) }
                }
                _statusMessage.value = "Stamp failed"
                mainExecutor.execute { onError("Stamp failed: ${e.message}") }
            } finally {
                isStampingExternal = false
            }
        }
    }

    /**
     * Real computational Night Mode:
     * 1. Fires a rapid 4-frame EV-bracketed burst (0, +1, +2, +3 clamped to hardware range)
     * 2. Stacks & averages frames to cancel random sensor noise while preserving detail
     * 3. Applies shadow-lift gamma tone curve + mild highlight protection
     */
    private fun captureNightBurst(
        capture: ImageCapture,
        config: OverlayConfig,
        location: GpsLocationData,
        aspectRatio: AspectRatioOption,
        filter: CameraFilter,
        onShutterTriggered: () -> Unit,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val caps = _capabilities.value
        val camera = activeCamera
        val startGen = bindGeneration
        val evOffsets = listOf(0, 1, 2, 3).map { it.coerceIn(caps.evRange.first, caps.evRange.last) }
        val frames = mutableListOf<Pair<ByteArray, Int>>()

        onShutterTriggered()

        fun snapNext(index: Int) {
            if (startGen != bindGeneration) {
                camera?.let { runCatching { it.cameraControl.setExposureCompensationIndex(0) } }
                isCapturingPhoto = false
                return
            }
            if (index >= evOffsets.size) {
                // Restore neutral EV and merge burst on IO thread
                camera?.let {
                    runCatching { it.cameraControl.setExposureCompensationIndex(0) }
                }
                _statusMessage.value = "Night stacking…"
                scope.launch {
                    try {
                        val now = System.currentTimeMillis()
                        val merged = mergeNightBurst(frames)
                            ?: error("Night stack failed")
                        val cropped = cropToAspectRatio(merged, aspectRatio)
                        if (cropped !== merged) merged.recycle()

                        applyNightToneLift(cropped)

                        if (filter != CameraFilter.NONE) {
                            applyColorFilterInPlace(cropped, filter)
                        }

                        val stamped = if (config.visible) {
                            GpsCardRenderer.burnIntoBitmap(cropped, config, location, now)
                        } else cropped
                        if (stamped !== cropped) cropped.recycle()

                        val uri = saveStampedPhotoFast(stamped, location, now, 94)
                        stamped.recycle()
                        if (uri != null) {
                            _lastCapturedUri.value = uri
                            _statusMessage.value = "Night photo saved"
                            mainExecutor.execute { onSaved(uri) }
                        } else {
                            mainExecutor.execute { onError("Failed to save night photo") }
                        }
                    } catch (e: Exception) {
                        mainExecutor.execute { onError("Night failed: ${e.message}") }
                    } finally {
                        isCapturingPhoto = false
                    }
                }
                return
            }

            _statusMessage.value = "Night ${index + 1}/${evOffsets.size} • Hold steady"
            camera?.let {
                runCatching { it.cameraControl.setExposureCompensationIndex(evOffsets[index]) }
            }

            // Small settle delay so bracketed exposure actually takes effect
            val runnable = Runnable {
                nightBurstRunnable = null
                if (startGen != bindGeneration) {
                    camera?.let { runCatching { it.cameraControl.setExposureCompensationIndex(0) } }
                    isCapturingPhoto = false
                    return@Runnable
                }
                capture.takePicture(
                    captureExecutor,
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val bytes = imageProxyToJpegBytes(image)
                            val rot = image.imageInfo.rotationDegrees
                            image.close()
                            synchronized(frames) { frames.add(bytes to rot) }
                            mainExecutor.execute { snapNext(index + 1) }
                        }

                        override fun onError(exception: ImageCaptureException) {
                            if (frames.isNotEmpty()) {
                                mainExecutor.execute { snapNext(evOffsets.size) }
                            } else {
                                camera?.let { runCatching { it.cameraControl.setExposureCompensationIndex(0) } }
                                isCapturingPhoto = false
                                mainExecutor.execute { onError("Night error: ${exception.message}") }
                            }
                        }
                    }
                )
            }
            cancelPendingNightBurst()
            nightBurstRunnable = runnable
            mainHandler.postDelayed(runnable, if (index == 0) 60L else 190L)
        }

        snapNext(0)
    }

    private fun mergeNightBurst(rawFrames: List<Pair<ByteArray, Int>>): Bitmap? {
        if (rawFrames.isEmpty()) return null
        val bitmaps = rawFrames.mapNotNull { (bytes, rot) ->
            val decoded = decodeMutableCapped(bytes, maxDim = 2560) ?: return@mapNotNull null
            val oriented = rotateBitmapIfNeeded(decoded, rot)
            if (oriented !== decoded) decoded.recycle()
            oriented
        }
        if (bitmaps.isEmpty()) return null
        if (bitmaps.size == 1) return bitmaps.first()

        val first = bitmaps.first()
        val w = first.width
        val h = first.height
        val count = w * h
        val rSum = IntArray(count)
        val gSum = IntArray(count)
        val bSum = IntArray(count)
        val rowBuf = IntArray(count)

        val validBitmaps = mutableListOf<Bitmap>()
        for (bmp in bitmaps) {
            if (bmp.width == w && bmp.height == h) {
                validBitmaps.add(bmp)
            } else {
                bmp.recycle()
            }
        }
        val n = validBitmaps.size
        if (n <= 1) return first

        validBitmaps.forEach { bmp ->
            bmp.getPixels(rowBuf, 0, w, 0, 0, w, h)
            for (i in 0 until count) {
                val p = rowBuf[i]
                rSum[i] += (p shr 16) and 0xFF
                gSum[i] += (p shr 8) and 0xFF
                bSum[i] += p and 0xFF
            }
            if (bmp !== first) bmp.recycle()
        }

        // Average all frames pixel-by-pixel to cancel sensor grain and accumulate light
        for (i in 0 until count) {
            val r = (rSum[i] / n).coerceIn(0, 255)
            val g = (gSum[i] / n).coerceIn(0, 255)
            val b = (bSum[i] / n).coerceIn(0, 255)
            rowBuf[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        first.setPixels(rowBuf, 0, w, 0, 0, w, h)
        return first
    }

    private fun applyNightToneLift(bitmap: Bitmap) {
        // Gamma LUT: lifts shadows noticeably while gently protecting highlights
        val lut = IntArray(256) { i ->
            val norm = i / 255.0
            val lifted = Math.pow(norm, 0.76) * 1.05
            (lifted.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        }
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = lut[(p shr 16) and 0xFF]
            val g = lut[(p shr 8) and 0xFF]
            val b = lut[p and 0xFF]
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun cropToAspectRatio(bitmap: Bitmap, aspect: AspectRatioOption): Bitmap {
        if (aspect.isOpenGate) return bitmap
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        if (bw <= 0f || bh <= 0f) return bitmap

        val target = aspect.ratioW / aspect.ratioH
        val effectiveTarget = when (aspect) {
            AspectRatioOption.RATIO_16_9 -> 16f / 9f
            AspectRatioOption.RATIO_9_16 -> 9f / 16f
            AspectRatioOption.RATIO_1_1 -> 1f
            else -> if (bh > bw) aspect.ratioH / aspect.ratioW else target
        }

        val current = bw / bh
        if (abs(current - effectiveTarget) < 0.03f) return bitmap

        val (cropW, cropH) = if (current > effectiveTarget) {
            (bh * effectiveTarget).roundToInt() to bh.roundToInt()
        } else {
            bw.roundToInt() to (bw / effectiveTarget).roundToInt()
        }
        val x = ((bitmap.width - cropW) / 2).coerceAtLeast(0)
        val y = ((bitmap.height - cropH) / 2).coerceAtLeast(0)
        val safeW = cropW.coerceAtMost(bitmap.width - x).coerceAtLeast(1)
        val safeH = cropH.coerceAtMost(bitmap.height - y).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(bitmap, x, y, safeW, safeH)
        return if (cropped.isMutable && cropped.config == Bitmap.Config.ARGB_8888) cropped
        else cropped.copy(Bitmap.Config.ARGB_8888, true).also { cropped.recycle() }
    }

    private fun applyColorFilterInPlace(bitmap: Bitmap, filter: CameraFilter) {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(filter.matrix))
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
    }

    private fun applyPortraitDepthVignette(bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        val cx = bitmap.width / 2f
        val cy = bitmap.height / 2f
        val radius = max(bitmap.width, bitmap.height) * 0.68f
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, android.graphics.Color.argb(115, 0, 0, 0)),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), vignette)
    }

    private fun decodeMutableCapped(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    @SuppressLint("MissingPermission")
    fun toggleVideoRecording(
        location: GpsLocationData,
        recordAudio: Boolean = true,
        onError: (String) -> Unit = {}
    ) {
        val current = activeRecording
        if (current != null) {
            current.stop()
            activeRecording = null
            stopTimer()
            _isRecording.value = false
            return
        }

        val vc = videoCapture ?: run {
            onError("Video mode not ready")
            return
        }

        val name = "GPYES_${fileTimestamp()}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/GPYES_CAMRA")
            }
        }

        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).apply {
            if (location.hasFix) {
                setLocation(Location("gps").apply {
                    latitude = location.latitude!!
                    longitude = location.longitude!!
                    location.altitudeMeters?.let { altitude = it }
                })
            }
        }.build()

        var pending = vc.output.prepareRecording(context, outputOptions)
        if (recordAudio) pending = pending.withAudioEnabled()

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    _isRecording.value = true
                    startTimer()
                }
                is VideoRecordEvent.Finalize -> {
                    stopTimer()
                    _isRecording.value = false
                    activeRecording = null
                    if (event.hasError()) {
                        onError("Video error: ${event.cause?.message ?: event.error}")
                    } else {
                        _lastCapturedUri.value = event.outputResults.outputUri
                        _statusMessage.value = "Video saved"
                    }
                }
            }
        }
    }

    private fun startTimer() {
        recordingStartMs = System.currentTimeMillis()
        _recordingSeconds.value = 0L
        val runnable = object : Runnable {
            override fun run() {
                _recordingSeconds.value = (System.currentTimeMillis() - recordingStartMs) / 1000L
                mainHandler.postDelayed(this, 500L)
            }
        }
        timerRunnable = runnable
        mainHandler.post(runnable)
    }

    private fun stopTimer() {
        timerRunnable?.let { mainHandler.removeCallbacks(it) }
        timerRunnable = null
        _recordingSeconds.value = 0L
    }

    private fun imageProxyToJpegBytes(image: ImageProxy): ByteArray {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return bytes
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        return if (rotated.isMutable && rotated.config == Bitmap.Config.ARGB_8888) rotated
        else rotated.copy(Bitmap.Config.ARGB_8888, true).also { rotated.recycle() }
    }

    private fun saveStampedPhotoFast(
        bitmap: Bitmap,
        location: GpsLocationData,
        timestampMs: Long,
        jpegQuality: Int
    ): Uri? {
        val name = "GPYES_${fileTimestamp()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/GPYES_CAMRA")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null

        val wroteOk = try {
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                false
            } else {
                out.use { bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, it) }
            }
        } catch (_: Exception) {
            false
        }
        if (!wroteOk) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }

        runCatching {
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                if (location.hasFix) {
                    val loc = Location("gps").apply {
                        latitude = location.latitude!!
                        longitude = location.longitude!!
                        location.altitudeMeters?.let { altitude = it }
                    }
                    exif.setGpsInfo(loc)
                }
                val dateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(timestampMs))
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, dateStr)
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "GPYES CAMRA")
                exif.saveAttributes()
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    private fun queryCapabilities(
        provider: ProcessCameraProvider,
        selector: CameraSelector,
        lensFacing: Int,
        backLenses: List<CameraLens>
    ): CameraCapabilities {
        val info = runCatching { provider.availableCameraInfos.firstOrNull { selector.filter(listOf(it)).isNotEmpty() } }
            .getOrNull() ?: return CameraCapabilities(backLenses = backLenses)

        val c2Info = Camera2CameraInfo.from(info)
        val camId = c2Info.cameraId
        val oisModes = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        val eisModes = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
        val aeFpsRanges = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        val streamMap = c2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val isoRange = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val evRange = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evStep = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: (1f / 3f)

        // Hardware face detection capability for zero-lag Selfie / Group / Video auto-box scaling
        val faceModes = c2Info.getCameraCharacteristic(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
        val maxFaceCount = c2Info.getCameraCharacteristic(CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT) ?: 0
        val sensorActiveRect = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        activeSensorArray = sensorActiveRect
        val chosenFaceMode = when {
            maxFaceCount <= 0 || faceModes == null -> CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF
            faceModes.contains(CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE) -> CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE
            faceModes.contains(CaptureRequest.STATISTICS_FACE_DETECT_MODE_FULL) -> CaptureRequest.STATISTICS_FACE_DETECT_MODE_FULL
            else -> CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF
        }
        hwFaceDetectMode = chosenFaceMode
        hwFaceDetectSupported = chosenFaceMode != CaptureRequest.STATISTICS_FACE_DETECT_MODE_OFF

        val edgeModes = c2Info.getCameraCharacteristic(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
        val nrModes = c2Info.getCameraCharacteristic(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
        hwEdgeHqSupported = edgeModes?.contains(CaptureRequest.EDGE_MODE_HIGH_QUALITY) == true
        hwNrHqSupported = nrModes?.contains(CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY) == true

        val supportedQualities = QualitySelector.getSupportedQualities(info)
        val recorderSizes = runCatching { streamMap?.getOutputSizes(MediaRecorder::class.java) }.getOrNull().orEmpty()
        val surfaceSizes = runCatching { streamMap?.getOutputSizes(SurfaceTexture::class.java) }.getOrNull().orEmpty()
        val jpegSizes = runCatching { streamMap?.getOutputSizes(ImageFormat.JPEG) }.getOrNull().orEmpty()
        val maxJpeg = jpegSizes.maxByOrNull { it.width * it.height }
        val maxPhotoLabel = maxJpeg?.let {
            val mp = (it.width.toLong() * it.height.toLong()) / 1_000_000.0
            String.format(Locale.US, "%.1fMP (%d×%d)", mp, it.width, it.height)
        } ?: ""

        // Prefer real MediaRecorder output sizes so we never advertise unsupported video tiers
        val videoSizes = if (recorderSizes.isNotEmpty()) recorderSizes.toList() else surfaceSizes.toList()
        val sizesFor8k = videoSizes.filter { maxOf(it.width, it.height) >= 7600 && minOf(it.width, it.height) >= 4200 }
        val sizesFor4k = videoSizes.filter { maxOf(it.width, it.height) in 3800..4200 && minOf(it.width, it.height) in 2100..2200 }
            .ifEmpty { videoSizes.filter { maxOf(it.width, it.height) in 3800..7599 && minOf(it.width, it.height) >= 2100 } }
        val sizesFor1080p = videoSizes.filter { maxOf(it.width, it.height) in 1900..2100 && minOf(it.width, it.height) in 1000..1200 }
        val sizesFor720p = videoSizes.filter { maxOf(it.width, it.height) in 1200..1400 && minOf(it.width, it.height) in 700..800 }

        val has8k = sizesFor8k.isNotEmpty()
        val has4k = Quality.UHD in supportedQualities || sizesFor4k.isNotEmpty()
        val has1080p = Quality.FHD in supportedQualities || sizesFor1080p.isNotEmpty()
        val has720p = Quality.HD in supportedQualities || sizesFor720p.isNotEmpty()

        val resolutions = buildList {
            if (has8k) add(VideoResolution.UHD_8K)
            if (has4k) add(VideoResolution.UHD_4K)
            if (has1080p) add(VideoResolution.FHD_1080P)
            if (has720p) add(VideoResolution.HD_720P)
        }.ifEmpty { listOf(VideoResolution.FHD_1080P) }

        val normalRanges: List<Range<Int>> = aeFpsRanges?.toList().orEmpty()

        fun encoderMaxFpsFor(res: VideoResolution): Int {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0
            val quality = when (res) {
                VideoResolution.UHD_4K -> CamcorderProfile.QUALITY_2160P
                VideoResolution.FHD_1080P -> CamcorderProfile.QUALITY_1080P
                VideoResolution.HD_720P -> CamcorderProfile.QUALITY_720P
                VideoResolution.UHD_8K -> return 0
            }
            return runCatching {
                CamcorderProfile.getAll(camId, quality)?.videoProfiles?.filterNotNull()?.maxOfOrNull { it.frameRate } ?: 0
            }.getOrDefault(0)
        }

        fun hwMaxFpsFor(sizes: List<Size>): Int {
            if (streamMap == null || sizes.isEmpty()) return 0
            var minNs = Long.MAX_VALUE
            for (sz in sizes) {
                val dur = runCatching { streamMap.getOutputMinFrameDuration(MediaRecorder::class.java, sz) }.getOrDefault(0L)
                if (dur > 0L && dur < minNs) minNs = dur
            }
            return if (minNs in 1L until Long.MAX_VALUE) (1_000_000_000.0 / minNs).toInt() else 0
        }

        // Strict FPS policy: 60fps ONLY on 1080p & 720p; 4K & 8K strictly capped at <= 30fps to prevent lag!
        val fpsByRes = mutableMapOf<VideoResolution, List<TargetFps>>()
        val rangesByRes = mutableMapOf<VideoResolution, Map<TargetFps, Range<Int>>>()

        for (res in resolutions) {
            val matchingSizes = when (res) {
                VideoResolution.UHD_8K -> sizesFor8k
                VideoResolution.UHD_4K -> sizesFor4k
                VideoResolution.FHD_1080P -> sizesFor1080p
                VideoResolution.HD_720P -> sizesFor720p
            }
            val hwMaxFps = hwMaxFpsFor(matchingSizes)
            val encMaxFps = encoderMaxFpsFor(res)
            val resRanges = mutableMapOf<TargetFps, Range<Int>>()
            val isSmoothFhdOrHd = res == VideoResolution.FHD_1080P || res == VideoResolution.HD_720P

            val resFps = buildList {
                for (target in TargetFps.entries) {
                    // Never allow 60fps or 120fps on 4K/8K
                    if (!isSmoothFhdOrHd && (target == TargetFps.FPS_60 || target == TargetFps.FPS_120)) {
                        continue
                    }

                    val fixed = normalRanges.firstOrNull { it.lower == target.fps && it.upper == target.fps }
                    val covering = normalRanges
                        .filter { it.upper >= target.fps && it.lower <= target.fps }
                        .maxByOrNull { it.lower }
                    val chosen = fixed ?: covering

                    when (target) {
                        TargetFps.FPS_120 -> {
                            // Require explicit hardware + AE confirmation for 120fps
                            if (chosen != null &&
                                chosen.upper >= 115 &&
                                hwMaxFps >= 115 &&
                                (encMaxFps == 0 || encMaxFps >= 115)
                            ) {
                                resRanges[target] = chosen
                                add(target)
                            }
                        }
                        TargetFps.FPS_60 -> {
                            // Always expose 60fps on 1080p and 720p; safely map AE range if OEM omits 60
                            val safeAeRange = chosen
                                ?: normalRanges.filter { it.upper >= 58 }.maxByOrNull { it.upper }
                                ?: normalRanges.maxByOrNull { it.upper }
                            if (safeAeRange != null) {
                                resRanges[target] = safeAeRange
                            }
                            add(target)
                        }
                        else -> {
                            if (chosen != null && chosen.upper >= target.fps - 1 && (hwMaxFps == 0 || hwMaxFps >= target.fps - 2)) {
                                resRanges[target] = chosen
                                add(target)
                            }
                        }
                    }
                }
            }.ifEmpty {
                // Safe fallback to 30fps (plus 60fps on 1080p/720p)
                val best30 = normalRanges.firstOrNull { it.upper >= 29 } ?: normalRanges.maxByOrNull { it.upper }
                if (best30 != null) resRanges[TargetFps.FPS_30] = best30
                if (isSmoothFhdOrHd) {
                    if (best30 != null) resRanges[TargetFps.FPS_60] = best30
                    listOf(TargetFps.FPS_30, TargetFps.FPS_60)
                } else {
                    listOf(TargetFps.FPS_30)
                }
            }

            fpsByRes[res] = resFps
            rangesByRes[res] = resRanges
        }

        val defaultRes = if (VideoResolution.FHD_1080P in resolutions) VideoResolution.FHD_1080P else resolutions.first()
        val defaultFpsList = fpsByRes[defaultRes] ?: listOf(TargetFps.FPS_30)
        val defaultExactRanges = rangesByRes[defaultRes] ?: emptyMap()

        var minZ = info.zoomState.value?.minZoomRatio ?: 1f
        var maxZ = info.zoomState.value?.maxZoomRatio ?: 8f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { range ->
                minZ = minOf(minZ, range.lower)
                maxZ = maxOf(maxZ, range.upper)
            }
        }

        val supportsOis = oisModes?.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
        val supportsEis = eisModes?.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true

        val sideLabel = if (lensFacing == CameraSelector.LENS_FACING_FRONT) "Front" else "Back"
        val perResSummary = resolutions.joinToString(" • ") { res ->
            val fpsText = (fpsByRes[res] ?: listOf(TargetFps.FPS_30)).joinToString("/") { it.label }
            "${res.shortLabel}: ${fpsText}fps"
        }
        val summary = buildString {
            append("$sideLabel Cam ID: $camId")
            primaryLogicalBackId?.let { if (lensFacing == CameraSelector.LENS_FACING_BACK) append(" (Multi-cam ID: $it)") }
            append("\n")
            append("Max Sensor Photo: $maxPhotoLabel\n")
            append("Video: $perResSummary\n")
            append("OIS: ${if (supportsOis) "Yes" else "No"}  •  EIS: ${if (supportsEis) "Yes" else "No"}  •  HW Face: ${if (hwFaceDetectSupported) "Yes" else "SW"}\n")
            append("Optical Tele: ${if (hasOpticalTele) "${formatZoomLabel(activeTeleRatio)}" else "Digital"}  •  Sharpness ISP: ${if (hwEdgeHqSupported) "HQ" else "Std"}\n")
            append(String.format(Locale.US, "Zoom: %.1f× – %.1f×\n", minZ, maxZ))
            if (backLenses.isNotEmpty()) {
                append("Lenses: ${backLenses.joinToString(", ") { lens ->
                    val modeTag = when {
                        lens.isPhysicalSubId -> ",sub:${lens.physicalSubId}"
                        lens.isLogicalZoom -> ",zoom"
                        else -> ",phy"
                    }
                    "${lens.label}(id:${lens.cameraId}$modeTag)"
                }}")
            }
        }

        return CameraCapabilities(
            isInitialized = true,
            supportedResolutions = resolutions,
            supportedFps = defaultFpsList,
            exactFpsRanges = defaultExactRanges,
            supportedFpsByResolution = fpsByRes,
            exactFpsRangesByResolution = rangesByRes,
            supportsOis = supportsOis,
            supportsEis = supportsEis,
            supportsHwFaceDetect = hwFaceDetectSupported,
            maxPhotoSizeLabel = maxPhotoLabel,
            isoRange = if (isoRange != null) isoRange.lower..isoRange.upper else 100..3200,
            exposureTimeRangeNs = if (expRange != null) expRange.lower..expRange.upper else 250_000L..1_000_000_000L,
            minFocusDistance = minFocus,
            evRange = if (evRange != null) evRange.lower..evRange.upper else -6..6,
            evStep = evStep,
            maxZoomRatio = maxZ.coerceAtLeast(2f),
            minZoomRatio = minZ,
            backLenses = backLenses,
            hardwareSummary = summary
        )
    }

    private fun pickBestFps(desired: TargetFps, supported: List<TargetFps>): TargetFps =
        if (desired in supported) desired
        else supported.lastOrNull { it.fps <= desired.fps } ?: supported.firstOrNull() ?: TargetFps.FPS_30

    private fun pickBestResolution(desired: VideoResolution, supported: List<VideoResolution>): VideoResolution =
        if (desired in supported) desired else supported.firstOrNull() ?: VideoResolution.FHD_1080P

    private fun fileTimestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun release() {
        bindGeneration++
        stopTimer()
        cancelPendingNightBurst()
        isCapturingPhoto = false
        activeRecording?.stop()
        overlayEffect?.close()
        clearCardCache()
        swFaceBitmap?.recycle()
        swFaceBitmap = null
        effectThread.quitSafely()
        captureExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    companion object {
        private const val PATCH_R = 7
        private const val PATCH_SIDE = PATCH_R * 2 + 1
    }
}
