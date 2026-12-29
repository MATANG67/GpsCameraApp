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
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.media.FaceDetector
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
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
import androidx.camera.core.AspectRatio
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
import com.me.gpscam.model.TargetFps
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
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalCamera2Interop::class)
class GpsCameraController(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val captureExecutor: ExecutorService = Executors.newFixedThreadPool(2)
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val effectHandler = Handler(Looper.getMainLooper())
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
    private var lastAnalysisMs: Long = 0L

    @Volatile
    private var analysisNeedsHistogram: Boolean = true

    @Volatile
    private var analysisNeedsSelfieHelper: Boolean = true

    @Volatile
    private var activeLensFacing: Int = CameraSelector.LENS_FACING_BACK

    @Volatile
    private var activeCaptureMode: CaptureMode = CaptureMode.PHOTO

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

    private val _histogram = MutableStateFlow(HistogramData())
    val histogram: StateFlow<HistogramData> = _histogram.asStateFlow()

    private val _selfieScale = MutableStateFlow(1f)
    val selfieScale: StateFlow<Float> = _selfieScale.asStateFlow()

    private val _selfieHint = MutableStateFlow<String?>(null)
    val selfieHint: StateFlow<String?> = _selfieHint.asStateFlow()

    private var timerRunnable: Runnable? = null
    private var recordingStartMs: Long = 0L

    fun updateLiveOverlay(config: OverlayConfig, location: GpsLocationData) {
        liveOverlayConfig = config
        liveLocationData = location
    }

    fun updateAnalysisFlags(needHistogram: Boolean, needSelfieHelper: Boolean) {
        analysisNeedsHistogram = needHistogram
        analysisNeedsSelfieHelper = needSelfieHelper
        if (!needSelfieHelper) {
            _selfieScale.value = 1f
            _selfieHint.value = null
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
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
        currentPreviewView = previewView
        activeLensFacing = lensFacing

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val backLenses = discoverBackLenses(provider)

            // In Group (panorama) mode, auto-prefer Ultra-Wide lens if no specific lens was forced
            val resolvedLens = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                when {
                    selectedLens != null && backLenses.any { it.cameraId == selectedLens.cameraId && it.label == selectedLens.label } ->
                        selectedLens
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

            val selector = buildSelector(lensFacing, resolvedLens)
            val caps = queryCapabilities(provider, selector, lensFacing, backLenses)
            _capabilities.value = caps

            val effectiveFps = pickBestFps(targetFps, caps.supportedFps)
            val exactFpsRange = caps.exactFpsRanges[effectiveFps]
            val effectiveRes = pickBestResolution(resolution, caps.supportedResolutions)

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
                videoBuilder.setTargetFrameRate(exactFpsRange)
            }
            if (eisEnabled && caps.supportsEis) {
                videoBuilder.setVideoStabilizationEnabled(true)
            }
            val vidCapture = videoBuilder.build()
            videoCapture = vidCapture

            // Lightweight throttled analyzer for Live Pro Histogram + Selfie Helper
            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(160, 120), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                processAnalysisFrame(proxy)
            }

            overlayEffect?.close()
            val videoOverlayEffect = createVideoOverlayEffect()
            overlayEffect = videoOverlayEffect

            val isVideo = mode == CaptureMode.VIDEO
            val groupBuilder = UseCaseGroup.Builder().addUseCase(preview)
            if (isVideo) {
                groupBuilder.addUseCase(vidCapture)
                groupBuilder.addEffect(videoOverlayEffect)
            } else {
                groupBuilder.addUseCase(imgCapture)
                groupBuilder.addUseCase(imageAnalysis)
            }

            try {
                provider.unbindAll()
                val camera = provider.bindToLifecycle(lifecycleOwner, selector, groupBuilder.build())
                activeCamera = camera
                activeBackCameraId = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    Camera2CameraInfo.from(camera.cameraInfo).cameraId
                } else null

                if (resolvedLens != null && resolvedLens.isLogicalZoom) {
                    setZoomRatio(resolvedLens.targetZoomRatio)
                } else {
                    _zoomRatio.value = camera.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                }

                camera.cameraControl.enableTorch(flashOption == FlashOption.TORCH)
                applyProSettings(proSettings, oisEnabled && caps.supportsOis, eisEnabled && caps.supportsEis, effectiveFps, mode)
            } catch (e: Exception) {
                // Retry cleanly without OverlayEffect / ImageAnalysis so high-res & 8K/4K60 always bind
                try {
                    provider.unbindAll()
                    val cleanGroup = UseCaseGroup.Builder()
                        .addUseCase(preview)
                        .addUseCase(if (isVideo) vidCapture else imgCapture)
                        .build()
                    val camera = provider.bindToLifecycle(lifecycleOwner, selector, cleanGroup)
                    activeCamera = camera
                    if (resolvedLens != null && resolvedLens.isLogicalZoom) {
                        setZoomRatio(resolvedLens.targetZoomRatio)
                    }
                    if (isVideo) _statusMessage.value = "${effectiveRes.shortLabel} ${effectiveFps.label}fps active"
                } catch (ex: Exception) {
                    _statusMessage.value = "Compatible mode: ${ex.message?.take(40)}"
                }
            }
        }, mainExecutor)
    }

    private fun processAnalysisFrame(proxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastAnalysisMs < 420L || (!analysisNeedsHistogram && !analysisNeedsSelfieHelper)) {
            proxy.close()
            return
        }
        lastAnalysisMs = now

        try {
            val plane = proxy.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val w = proxy.width
            val h = proxy.height
            if (w <= 0 || h <= 0) return

            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)

            if (analysisNeedsHistogram) {
                val bins = 48
                val r = FloatArray(bins)
                val g = FloatArray(bins)
                val b = FloatArray(bins)
                val l = FloatArray(bins)
                val step = max(1, (w * h) / 2400)
                var i = 0
                val pixelCount = w * h
                while (i < pixelCount) {
                    val idx = i * 4
                    if (idx + 2 < bytes.size) {
                        val rv = bytes[idx].toInt() and 0xFF
                        val gv = bytes[idx + 1].toInt() and 0xFF
                        val bv = bytes[idx + 2].toInt() and 0xFF
                        val lv = (0.299f * rv + 0.587f * gv + 0.114f * bv).toInt().coerceIn(0, 255)
                        r[(rv * bins / 256).coerceIn(0, bins - 1)] += 1f
                        g[(gv * bins / 256).coerceIn(0, bins - 1)] += 1f
                        b[(bv * bins / 256).coerceIn(0, bins - 1)] += 1f
                        l[(lv * bins / 256).coerceIn(0, bins - 1)] += 1f
                    }
                    i += step
                }
                val maxVal = listOf(r.maxOrNull() ?: 1f, g.maxOrNull() ?: 1f, b.maxOrNull() ?: 1f, l.maxOrNull() ?: 1f).maxOrNull()?.coerceAtLeast(1f) ?: 1f
                for (k in 0 until bins) {
                    r[k] /= maxVal
                    g[k] /= maxVal
                    b[k] /= maxVal
                    l[k] /= maxVal
                }
                _histogram.value = HistogramData(l, r, g, b)
            }

            val shouldAutoAdjust = analysisNeedsSelfieHelper && (
                activeLensFacing == CameraSelector.LENS_FACING_FRONT ||
                    activeCaptureMode == CaptureMode.GROUP ||
                    activeCaptureMode == CaptureMode.VIDEO
                )
            if (shouldAutoAdjust) {
                val argbBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                buffer.rewind()
                argbBmp.copyPixelsFromBuffer(buffer)
                val rgb565 = argbBmp.copy(Bitmap.Config.RGB_565, false)
                argbBmp.recycle()

                val rotated = if (proxy.imageInfo.rotationDegrees != 0) {
                    val m = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()) }
                    Bitmap.createBitmap(rgb565, 0, 0, rgb565.width, rgb565.height, m, false).also { rgb565.recycle() }
                } else rgb565

                val faces = arrayOfNulls<FaceDetector.Face>(6)
                val detector = FaceDetector(rotated.width, rotated.height, 6)
                val count = detector.findFaces(rotated, faces)
                val largestEyeDist = faces.filterNotNull().maxOfOrNull { it.eyesDistance() } ?: 0f
                val faceRatio = if (rotated.width > 0) largestEyeDist / rotated.width else 0f
                rotated.recycle()

                val modeTag = when (activeCaptureMode) {
                    CaptureMode.GROUP -> "Group"
                    CaptureMode.VIDEO -> "Video"
                    else -> "Selfie"
                }

                when {
                    count >= 3 -> {
                        _selfieScale.value = 0.72f
                        _selfieHint.value = "$modeTag ($count) • Compact box"
                    }
                    count == 2 -> {
                        _selfieScale.value = 0.86f
                        _selfieHint.value = "$modeTag (2) • Scaled box"
                    }
                    count == 1 && faceRatio >= 0.24f -> {
                        _selfieScale.value = 1.15f
                        _selfieHint.value = "Close $modeTag • Large box"
                    }
                    count == 1 -> {
                        _selfieScale.value = 1.0f
                        _selfieHint.value = "$modeTag • Standard box"
                    }
                    activeCaptureMode == CaptureMode.GROUP -> {
                        _selfieScale.value = 0.84f
                        _selfieHint.value = "Group • Wide compact box"
                    }
                    else -> {
                        _selfieScale.value = 1.0f
                        _selfieHint.value = null
                    }
                }
            } else {
                _selfieScale.value = 1.0f
                _selfieHint.value = null
            }
        } catch (_: Exception) {
            // Safe ignore transient analysis failure
        } finally {
            proxy.close()
        }
    }

    fun switchBackLensIfLogical(lens: CameraLens): Boolean {
        _selectedBackLens.value = lens
        if (lens.isLogicalZoom || activeBackCameraId == lens.cameraId) {
            setZoomRatio(lens.targetZoomRatio)
            return false
        }
        return true
    }

    private fun buildSelector(lensFacing: Int, selectedLens: CameraLens?): CameraSelector {
        if (lensFacing == CameraSelector.LENS_FACING_BACK && selectedLens != null && !selectedLens.isLogicalZoom) {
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
        val exposedBackIds = provider.availableCameraInfos.mapNotNull { info ->
            runCatching {
                val c2 = Camera2CameraInfo.from(info)
                val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) c2.cameraId else null
            }.getOrNull()
        }.toSet()

        val mgr = cameraManager
        val physicalSpecs = mutableListOf<Triple<String, Float, Boolean>>()

        if (mgr != null) {
            runCatching {
                for (id in mgr.cameraIdList) {
                    val chars = mgr.getCameraCharacteristics(id)
                    if (chars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue
                    val eq = computeEquiv35(chars)
                    if (eq != null) physicalSpecs.add(Triple(id, eq, id in exposedBackIds))
                }
            }
        }

        if (physicalSpecs.isEmpty()) {
            provider.availableCameraInfos.forEach { info ->
                runCatching {
                    val c2 = Camera2CameraInfo.from(info)
                    if (c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) return@runCatching
                    val f = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return@runCatching
                    val sw = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: return@runCatching
                    if (sw > 0f) physicalSpecs.add(Triple(c2.cameraId, f * 36f / sw, true))
                }
            }
        }

        val primaryId = exposedBackIds.firstOrNull() ?: physicalSpecs.firstOrNull()?.first ?: "0"
        var minZoom = 1f
        var maxZoom = 8f
        if (mgr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                mgr.getCameraCharacteristics(primaryId).get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { range ->
                    minZoom = range.lower
                    maxZoom = range.upper
                }
            }
        }
        provider.availableCameraInfos.firstOrNull {
            runCatching { Camera2CameraInfo.from(it).cameraId == primaryId }.getOrDefault(false)
        }?.zoomState?.value?.let { zs ->
            minZoom = minOf(minZoom, zs.minZoomRatio)
            maxZoom = maxOf(maxZoom, zs.maxZoomRatio)
        }

        val wideEq = physicalSpecs.minByOrNull { abs(it.second - 24f) }?.second ?: 24f
        val result = mutableListOf<CameraLens>()

        val directlyExposed = physicalSpecs.filter { it.third }.sortedBy { it.second }
        if (directlyExposed.map { classifyFocal(it.second) }.toSet().size >= 2) {
            directlyExposed.filter { classifyFocal(it.second) == LensType.ULTRA_WIDE }
                .minByOrNull { it.second }
                ?.let { (id, eq, _) ->
                    result.add(CameraLens(id, LensType.ULTRA_WIDE, formatZoomLabel((eq / wideEq).coerceIn(0.4f, 0.9f)), eq))
                }
            directlyExposed.minByOrNull { abs(it.second - 24f) }
                ?.let { (id, eq, _) ->
                    result.add(CameraLens(id, LensType.WIDE, "1×", eq))
                }
            directlyExposed.filter { classifyFocal(it.second) == LensType.TELEPHOTO }
                .sortedBy { it.second }
                .forEach { (id, eq, _) ->
                    val label = formatZoomLabel((eq / wideEq).coerceAtLeast(1.8f))
                    if (result.none { it.label == label }) {
                        result.add(CameraLens(id, LensType.TELEPHOTO, label, eq))
                    }
                }
        }

        if (result.none { it.type == LensType.ULTRA_WIDE } && minZoom < 0.95f) {
            result.add(CameraLens(primaryId, LensType.ULTRA_WIDE, formatZoomLabel(minZoom), 24f * minZoom, isLogicalZoom = true, targetZoomRatio = minZoom))
        }
        if (result.none { it.type == LensType.WIDE }) {
            result.add(CameraLens(primaryId, LensType.WIDE, "1×", wideEq, isLogicalZoom = true, targetZoomRatio = 1f))
        }
        if (result.none { it.type == LensType.TELEPHOTO }) {
            listOf(2f, 3f, 5f, 10f).filter { it <= maxZoom }.forEach { z ->
                val label = "${z.toInt()}×"
                if (result.none { it.label == label }) {
                    result.add(CameraLens(primaryId, LensType.TELEPHOTO, label, 24f * z, isLogicalZoom = true, targetZoomRatio = z))
                }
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

                canvas.save()
                canvas.translate(cw / 2f, ch / 2f)
                // Undo sensor rotation so the GPS card always appears upright in playback
                canvas.rotate(-rotation.toFloat())
                canvas.translate(-drawW / 2f, -drawH / 2f)
                GpsCardRenderer.drawCardOnFrame(
                    canvas = canvas,
                    frameWidth = drawW,
                    frameHeight = drawH,
                    config = cfg,
                    location = liveLocationData,
                    timestampMillis = System.currentTimeMillis()
                )
                canvas.restore()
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
        if (fpsRange != null) ext.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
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
        fps: TargetFps = TargetFps.FPS_30,
        mode: CaptureMode = CaptureMode.PHOTO
    ) {
        val camera = activeCamera ?: return
        val caps = _capabilities.value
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

        caps.exactFpsRanges[fps]?.let { optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }

        if (!pro.enabled) {
            val nightBoostEv = if (mode == CaptureMode.NIGHT) (2).coerceIn(caps.evRange.first, caps.evRange.last) else 0
            optionsBuilder
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (mode == CaptureMode.VIDEO) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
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
                optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            } else {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, pro.focusDistance.coerceIn(0f, caps.minFocusDistance.coerceAtLeast(0f)))
            }

            optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, pro.whiteBalance.awbMode)
        }

        runCatching { c2Control.setCaptureRequestOptions(optionsBuilder.build()) }
    }

    fun setZoomRatio(ratio: Float) {
        val camera = activeCamera ?: return
        val caps = _capabilities.value
        val clamped = ratio.coerceIn(caps.minZoomRatio, caps.maxZoomRatio)
        camera.cameraControl.setZoomRatio(clamped)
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
        camera.cameraControl.startFocusAndMetering(builder.build())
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
        val capture = imageCapture ?: run {
            onError("Camera not ready")
            return
        }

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
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    mainExecutor.execute { onError("Capture error: ${exception.message}") }
                }
            }
        )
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
        val evOffsets = listOf(0, 1, 2, 3).map { it.coerceIn(caps.evRange.first, caps.evRange.last) }
        val frames = mutableListOf<Pair<ByteArray, Int>>()

        onShutterTriggered()

        fun snapNext(index: Int) {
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
                    }
                }
                return
            }

            _statusMessage.value = "Night ${index + 1}/${evOffsets.size} • Hold steady"
            camera?.let {
                runCatching { it.cameraControl.setExposureCompensationIndex(evOffsets[index]) }
            }

            // Small settle delay so bracketed exposure actually takes effect
            effectHandler.postDelayed({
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
                                mainExecutor.execute { onError("Night error: ${exception.message}") }
                            }
                        }
                    }
                )
            }, if (index == 0) 60L else 190L)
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

        val w = bitmaps.first().width
        val h = bitmaps.first().height
        val count = w * h
        val rSum = IntArray(count)
        val gSum = IntArray(count)
        val bSum = IntArray(count)
        val rowBuf = IntArray(count)

        val validBitmaps = bitmaps.filter { it.width == w && it.height == h }
        val n = validBitmaps.size
        validBitmaps.forEach { bmp ->
            bmp.getPixels(rowBuf, 0, w, 0, 0, w, h)
            for (i in 0 until count) {
                val p = rowBuf[i]
                rSum[i] += (p shr 16) and 0xFF
                gSum[i] += (p shr 8) and 0xFF
                bSum[i] += p and 0xFF
            }
            if (bmp !== bitmaps.first()) bmp.recycle()
        }

        // Average all frames pixel-by-pixel to cancel sensor grain and accumulate light
        for (i in 0 until count) {
            val r = (rSum[i] / n).coerceIn(0, 255)
            val g = (gSum[i] / n).coerceIn(0, 255)
            val b = (bSum[i] / n).coerceIn(0, 255)
            rowBuf[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val out = bitmaps.first()
        out.setPixels(rowBuf, 0, w, 0, 0, w, h)
        return out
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
        // Match orientation of portrait/landscape frame except explicit 16:9 / 9:16
        val effectiveTarget = when (aspect) {
            AspectRatioOption.RATIO_16_9 -> if (bh > bw && target > 1f) target else target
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
                effectHandler.postDelayed(this, 500L)
            }
        }
        timerRunnable = runnable
        effectHandler.post(runnable)
    }

    private fun stopTimer() {
        timerRunnable?.let { effectHandler.removeCallbacks(it) }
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

        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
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
        val rawCaps = c2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        val isoRange = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val evRange = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evStep = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: (1f / 3f)

        val supportedQualities = QualitySelector.getSupportedQualities(info)
        val recorderSizes = runCatching { streamMap?.getOutputSizes(MediaRecorder::class.java) }.getOrNull().orEmpty()
        val surfaceSizes = runCatching { streamMap?.getOutputSizes(SurfaceTexture::class.java) }.getOrNull().orEmpty()
        val jpegSizes = runCatching { streamMap?.getOutputSizes(ImageFormat.JPEG) }.getOrNull().orEmpty()
        val maxJpeg = jpegSizes.maxByOrNull { it.width * it.height }
        val maxPhotoLabel = maxJpeg?.let {
            val mp = (it.width.toLong() * it.height.toLong()) / 1_000_000.0
            String.format(Locale.US, "%.1fMP (%d×%d)", mp, it.width, it.height)
        } ?: ""

        val allVideoSizes = recorderSizes.toList() + surfaceSizes.toList()
        val has8k = allVideoSizes.any { maxOf(it.width, it.height) >= 7600 && minOf(it.width, it.height) >= 4200 }
        val has4k = Quality.UHD in supportedQualities ||
            allVideoSizes.any { maxOf(it.width, it.height) >= 3800 && minOf(it.width, it.height) >= 2100 }
        val has1080p = Quality.FHD in supportedQualities ||
            allVideoSizes.any { maxOf(it.width, it.height) >= 1900 && minOf(it.width, it.height) >= 1000 }
        val has720p = Quality.HD in supportedQualities ||
            allVideoSizes.any { maxOf(it.width, it.height) >= 1200 && minOf(it.width, it.height) >= 700 }

        val resolutions = buildList {
            if (has8k) add(VideoResolution.UHD_8K)
            if (has4k) add(VideoResolution.UHD_4K)
            if (has1080p) add(VideoResolution.FHD_1080P)
            if (has720p) add(VideoResolution.HD_720P)
        }.ifEmpty { listOf(VideoResolution.FHD_1080P) }

        val highSpeedRanges = runCatching { streamMap?.highSpeedVideoFpsRanges?.toList() }.getOrNull().orEmpty()
        val normalRanges = aeFpsRanges?.toList().orEmpty()
        val combinedFpsRanges: List<Range<Int>> = (normalRanges + highSpeedRanges).distinct()

        val exactRanges = mutableMapOf<TargetFps, Range<Int>>()
        val supportedFps = buildList {
            for (target in TargetFps.entries) {
                val fixed = aeFpsRanges?.firstOrNull { it.lower == target.fps && it.upper == target.fps }
                val covering = aeFpsRanges
                    ?.filter { it.upper >= target.fps && it.lower <= target.fps }
                    ?.maxByOrNull { it.lower }
                val hsMatch = combinedFpsRanges.firstOrNull { it.upper >= target.fps }
                val chosen = fixed ?: covering
                if (chosen != null) {
                    exactRanges[target] = chosen
                    add(target)
                } else if (hsMatch != null && target.fps >= 60) {
                    add(target)
                }
            }
        }.ifEmpty { listOf(TargetFps.FPS_30) }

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
        val summary = buildString {
            append("$sideLabel Cam ID: $camId\n")
            append("Max Sensor Photo: $maxPhotoLabel\n")
            append("Video: ${resolutions.joinToString("/") { it.shortLabel }} @ ${supportedFps.joinToString("/") { it.label }}fps\n")
            append("OIS: ${if (supportsOis) "Yes" else "No"}  •  EIS: ${if (supportsEis) "Yes" else "No"}\n")
            append(String.format(Locale.US, "Zoom: %.1f× – %.1f×\n", minZ, maxZ))
            if (backLenses.isNotEmpty()) {
                append("Lenses: ${backLenses.joinToString(", ") { "${it.label}(id:${it.cameraId}${if (it.isLogicalZoom) ",zoom" else ""})" }}")
            }
        }

        return CameraCapabilities(
            supportedResolutions = resolutions,
            supportedFps = supportedFps,
            exactFpsRanges = exactRanges,
            supportsOis = supportsOis,
            supportsEis = supportsEis,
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
        if (desired in supported) desired else supported.lastOrNull() ?: TargetFps.FPS_30

    private fun pickBestResolution(desired: VideoResolution, supported: List<VideoResolution>): VideoResolution =
        if (desired in supported) desired else supported.firstOrNull() ?: VideoResolution.FHD_1080P

    private fun fileTimestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun release() {
        stopTimer()
        activeRecording?.stop()
        overlayEffect?.close()
        captureExecutor.shutdown()
        analysisExecutor.shutdown()
    }
}
