package com.me.gpscam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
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
import androidx.camera.core.Camera
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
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
import com.me.gpscam.model.CameraCapabilities
import com.me.gpscam.model.CameraLens
import com.me.gpscam.model.CaptureMode
import com.me.gpscam.model.FlashOption
import com.me.gpscam.model.GpsLocationData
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
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalCamera2Interop::class)
class GpsCameraController(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val captureExecutor: ExecutorService = Executors.newFixedThreadPool(2)
    private val effectHandler = Handler(Looper.getMainLooper())
    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private var cameraProvider: ProcessCameraProvider? = null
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

    private var timerRunnable: Runnable? = null
    private var recordingStartMs: Long = 0L

    fun updateLiveOverlay(config: OverlayConfig, location: GpsLocationData) {
        liveOverlayConfig = config
        liveLocationData = location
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
        resolution: VideoResolution,
        targetFps: TargetFps,
        oisEnabled: Boolean,
        eisEnabled: Boolean,
        flashOption: FlashOption,
        proSettings: ProSettings
    ) {
        currentPreviewView = previewView

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider

            val backLenses = discoverBackLenses(provider)
            val resolvedLens = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                selectedLens?.takeIf { want -> backLenses.any { it.cameraId == want.cameraId && it.label == want.label } }
                    ?: backLenses.firstOrNull { it.type == LensType.WIDE }
                    ?: backLenses.firstOrNull()
            } else {
                null
            }
            _selectedBackLens.value = resolvedLens

            val selector = buildSelector(lensFacing, resolvedLens)
            val caps = queryCapabilities(provider, selector, lensFacing, backLenses)
            _capabilities.value = caps

            val effectiveFps = pickBestFps(targetFps, caps.supportedFps)
            val exactFpsRange = caps.exactFpsRanges[effectiveFps]
            val effectiveRes = pickBestResolution(resolution, caps.supportedResolutions)

            val previewBuilder = Preview.Builder()
            if (eisEnabled && caps.supportsEis) {
                previewBuilder.setPreviewStabilizationEnabled(true)
            }
            applyPreviewCamera2Options(previewBuilder, exactFpsRange, oisEnabled && caps.supportsOis, eisEnabled && caps.supportsEis)
            val preview = previewBuilder.build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            // Fast capture: MINIMIZE_LATENCY avoids long HAL 3A/ZSL stalls on all OEM sensors
            val photoTargetSize = when (effectiveRes) {
                VideoResolution.UHD_8K -> Size(4096, 3072)
                VideoResolution.UHD_4K -> Size(3840, 2160)
                VideoResolution.FHD_1080P -> Size(2560, 1440)
                VideoResolution.HD_720P -> Size(1920, 1080)
            }
            val photoResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(photoTargetSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()

            val imageCaptureBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setJpegQuality(90)
                .setResolutionSelector(photoResolutionSelector)
                .setFlashMode(
                    when (flashOption) {
                        FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                        FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                        else -> ImageCapture.FLASH_MODE_OFF
                    }
                )
            applyImageCamera2Options(imageCaptureBuilder, oisEnabled && caps.supportsOis)
            val imgCapture = imageCaptureBuilder.build()
            imageCapture = imgCapture

            // VideoCapture: ordered list starting from requested resolution prevents dropping front camera to 720p!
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

            overlayEffect?.close()
            val videoOverlayEffect = createVideoOverlayEffect()
            overlayEffect = videoOverlayEffect

            val groupBuilder = UseCaseGroup.Builder().addUseCase(preview)
            if (mode == CaptureMode.PHOTO) {
                groupBuilder.addUseCase(imgCapture)
            } else {
                groupBuilder.addUseCase(vidCapture)
                groupBuilder.addEffect(videoOverlayEffect)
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
                applyProSettings(proSettings, oisEnabled && caps.supportsOis, eisEnabled && caps.supportsEis, effectiveFps)
            } catch (e: Exception) {
                // Retry WITHOUT OverlayEffect so extreme modes (8K, 4K120, front 4K60) keep full resolution!
                try {
                    provider.unbindAll()
                    val cleanGroup = UseCaseGroup.Builder()
                        .addUseCase(preview)
                        .addUseCase(if (mode == CaptureMode.PHOTO) imgCapture else vidCapture)
                        .build()
                    val camera = provider.bindToLifecycle(lifecycleOwner, selector, cleanGroup)
                    activeCamera = camera
                    if (resolvedLens != null && resolvedLens.isLogicalZoom) {
                        setZoomRatio(resolvedLens.targetZoomRatio)
                    }
                    if (mode == CaptureMode.VIDEO) {
                        _statusMessage.value = "${effectiveRes.shortLabel} ${effectiveFps.label}fps (no live burn-in)"
                    }
                } catch (ex: Exception) {
                    try {
                        provider.unbindAll()
                        val fallbackImg = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setJpegQuality(90)
                            .build()
                        imageCapture = fallbackImg
                        val fallbackSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                        val fallbackGroup = UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(if (mode == CaptureMode.PHOTO) fallbackImg else vidCapture)
                            .build()
                        activeCamera = provider.bindToLifecycle(lifecycleOwner, fallbackSelector, fallbackGroup)
                        _statusMessage.value = "Compatible mode active"
                    } catch (err: Exception) {
                        _statusMessage.value = "Camera error: ${err.message}"
                    }
                }
            }
        }, mainExecutor)
    }

    /**
     * Switches instantly if the lens is backed by the current logical multi-camera (zero rebind!),
     * otherwise returns true so the caller rebinds to that physical camera ID.
     */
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

    /**
     * Deep multi-lens discovery using BOTH CameraX availableCameraInfos AND Camera2 CameraManager
     * (+ CONTROL_ZOOM_RATIO_RANGE on Android 11+ & physicalCameraIds on Android 9+).
     */
    private fun discoverBackLenses(provider: ProcessCameraProvider): List<CameraLens> {
        val exposedBackIds = provider.availableCameraInfos.mapNotNull { info ->
            runCatching {
                val c2 = Camera2CameraInfo.from(info)
                val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) c2.cameraId else null
            }.getOrNull()
        }.toSet()

        val mgr = cameraManager
        val physicalSpecs = mutableListOf<Triple<String, Float, Boolean>>() // id, equiv35mm, isDirectlyExposed

        if (mgr != null) {
            runCatching {
                for (id in mgr.cameraIdList) {
                    val chars = mgr.getCameraCharacteristics(id)
                    if (chars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue

                    val eq = computeEquiv35(chars)
                    if (eq != null) {
                        physicalSpecs.add(Triple(id, eq, id in exposedBackIds))
                    }
                }
            }
        }

        // Fall back to CameraX availableCameraInfos if CameraManager returned nothing
        if (physicalSpecs.isEmpty()) {
            provider.availableCameraInfos.forEach { info ->
                runCatching {
                    val c2 = Camera2CameraInfo.from(info)
                    if (c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) return@runCatching
                    val focals = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    val sensor = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                    val f = focals?.firstOrNull() ?: return@runCatching
                    val sw = sensor?.width ?: return@runCatching
                    if (sw > 0f) physicalSpecs.add(Triple(c2.cameraId, f * 36f / sw, true))
                }
            }
        }

        // Determine primary back camera zoom range directly from Camera2 CONTROL_ZOOM_RATIO_RANGE (Android 11+)
        val primaryId = exposedBackIds.firstOrNull() ?: physicalSpecs.firstOrNull()?.first ?: "0"
        var minZoom = 1f
        var maxZoom = 8f
        if (mgr != null) {
            runCatching {
                val chars = mgr.getCameraCharacteristics(primaryId)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { range ->
                        minZoom = range.lower
                        maxZoom = range.upper
                    }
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

        // 1. Add directly switchable physical lenses exposed by CameraX
        val directlyExposed = physicalSpecs.filter { it.third }.sortedBy { it.second }
        if (directlyExposed.map { classifyFocal(it.second) }.toSet().size >= 2) {
            directlyExposed.filter { classifyFocal(it.second) == LensType.ULTRA_WIDE }
                .minByOrNull { it.second }
                ?.let { (id, eq, _) ->
                    val ratio = (eq / wideEq).coerceIn(0.4f, 0.9f)
                    result.add(CameraLens(id, LensType.ULTRA_WIDE, formatZoomLabel(ratio), eq))
                }
            directlyExposed.minByOrNull { abs(it.second - 24f) }
                ?.let { (id, eq, _) ->
                    result.add(CameraLens(id, LensType.WIDE, "1×", eq))
                }
            directlyExposed.filter { classifyFocal(it.second) == LensType.TELEPHOTO }
                .sortedBy { it.second }
                .forEach { (id, eq, _) ->
                    val ratio = (eq / wideEq).coerceAtLeast(1.8f)
                    val label = formatZoomLabel(ratio)
                    if (result.none { it.label == label }) {
                        result.add(CameraLens(id, LensType.TELEPHOTO, label, eq))
                    }
                }
        }

        // 2. Always fill missing UW / Wide / Telephoto stops from logical multi-camera zoom ratio
        if (result.none { it.type == LensType.ULTRA_WIDE } && minZoom < 0.95f) {
            result.add(
                CameraLens(
                    cameraId = primaryId,
                    type = LensType.ULTRA_WIDE,
                    label = formatZoomLabel(minZoom),
                    equiv35mm = 24f * minZoom,
                    isLogicalZoom = true,
                    targetZoomRatio = minZoom
                )
            )
        }
        if (result.none { it.type == LensType.WIDE }) {
            result.add(
                CameraLens(
                    cameraId = primaryId,
                    type = LensType.WIDE,
                    label = "1×",
                    equiv35mm = wideEq,
                    isLogicalZoom = true,
                    targetZoomRatio = 1f
                )
            )
        }
        if (result.none { it.type == LensType.TELEPHOTO }) {
            val stops = listOf(2f, 3f, 5f, 10f).filter { it <= maxZoom }
            stops.forEach { z ->
                val label = "${z.toInt()}×"
                if (result.none { it.label == label }) {
                    result.add(
                        CameraLens(
                            cameraId = primaryId,
                            type = LensType.TELEPHOTO,
                            label = label,
                            equiv35mm = 24f * z,
                            isLogicalZoom = true,
                            targetZoomRatio = z
                        )
                    )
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
        return if (ratio >= 1.5f && abs(ratio - rounded) < 0.18f) {
            "${rounded}×"
        } else {
            String.format(Locale.US, "%.1f×", ratio)
        }
    }

    private fun classifyFocal(eq35: Float): LensType = when {
        eq35 < 21f -> LensType.ULTRA_WIDE
        eq35 > 35f -> LensType.TELEPHOTO
        else -> LensType.WIDE
    }

    private fun createVideoOverlayEffect(): OverlayEffect {
        val effect = OverlayEffect(
            CameraEffect.VIDEO_CAPTURE,
            1,
            effectHandler
        ) { /* ignore transient error */ }

        effect.setOnDrawListener { frame ->
            val canvas = frame.overlayCanvas
            canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val cfg = liveOverlayConfig
            if (cfg.visible) {
                GpsCardRenderer.drawCardOnFrame(
                    canvas = canvas,
                    frameWidth = canvas.width,
                    frameHeight = canvas.height,
                    config = cfg,
                    location = liveLocationData,
                    timestampMillis = System.currentTimeMillis()
                )
            }
            true
        }
        return effect
    }

    private fun applyPreviewCamera2Options(
        builder: Preview.Builder,
        fpsRange: Range<Int>?,
        ois: Boolean,
        eis: Boolean
    ) {
        val ext = Camera2Interop.Extender(builder)
        if (fpsRange != null) {
            ext.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
        }
        ext.setCaptureRequestOption(
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            if (ois) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
        )
        ext.setCaptureRequestOption(
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            if (eis) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
            else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        )
    }

    private fun applyImageCamera2Options(
        builder: ImageCapture.Builder,
        ois: Boolean
    ) {
        val ext = Camera2Interop.Extender(builder)
        ext.setCaptureRequestOption(
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            if (ois) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
        )
        ext.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        )
    }

    fun applyProSettings(
        pro: ProSettings,
        ois: Boolean = _capabilities.value.supportsOis,
        eis: Boolean = _capabilities.value.supportsEis,
        fps: TargetFps = TargetFps.FPS_30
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

        caps.exactFpsRanges[fps]?.let { safeRange ->
            optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, safeRange)
        }

        if (!pro.enabled) {
            optionsBuilder
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0)
        } else {
            val manualExposure = !pro.autoIso || !pro.autoShutter
            if (manualExposure) {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                    .setCaptureRequestOption(
                        CaptureRequest.SENSOR_SENSITIVITY,
                        pro.iso.coerceIn(caps.isoRange.first, caps.isoRange.last)
                    )
                    .setCaptureRequestOption(
                        CaptureRequest.SENSOR_EXPOSURE_TIME,
                        pro.shutterNs.coerceIn(caps.exposureTimeRangeNs.first, caps.exposureTimeRangeNs.last)
                    )
            } else {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    .setCaptureRequestOption(
                        CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                        pro.evIndex.coerceIn(caps.evRange.first, caps.evRange.last)
                    )
            }

            if (pro.autoFocus) {
                optionsBuilder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            } else {
                optionsBuilder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(
                        CaptureRequest.LENS_FOCUS_DISTANCE,
                        pro.focusDistance.coerceIn(0f, caps.minFocusDistance.coerceAtLeast(0f))
                    )
            }

            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                pro.whiteBalance.awbMode
            )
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

    fun focusAt(x: Float, y: Float) {
        val previewView = currentPreviewView ?: return
        val camera = activeCamera ?: return
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x, y)
        camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
    }

    fun capturePhoto(
        config: OverlayConfig,
        location: GpsLocationData,
        onShutterTriggered: () -> Unit = {},
        onSaved: (Uri) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val capture = imageCapture ?: run {
            onError("Camera not ready")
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
                            val decoded = decodeMutableCapped(bytes, maxDim = 4096)
                                ?: error("Failed to decode image")
                            val oriented = rotateBitmapIfNeeded(decoded, rotation)
                            if (oriented !== decoded) decoded.recycle()

                            val stamped = if (config.visible) {
                                GpsCardRenderer.burnIntoBitmap(oriented, config, location, now)
                            } else {
                                oriented
                            }
                            if (stamped !== oriented) oriented.recycle()

                            val uri = saveStampedPhotoFast(stamped, location, now)
                            stamped.recycle()

                            if (uri != null) {
                                _lastCapturedUri.value = uri
                                _statusMessage.value = "Saved"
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

        val name = "GPSCam_${fileTimestamp()}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/GPSCam")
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
        return if (rotated.isMutable && rotated.config == Bitmap.Config.ARGB_8888) {
            rotated
        } else {
            rotated.copy(Bitmap.Config.ARGB_8888, true).also { rotated.recycle() }
        }
    }

    private fun saveStampedPhotoFast(
        bitmap: Bitmap,
        location: GpsLocationData,
        timestampMs: Long
    ): Uri? {
        val name = "GPSCam_${fileTimestamp()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/GPSCam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null

        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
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
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "GPS Cam M.E.")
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

    /**
     * Deep hardware capability query combining BOTH CameraX QualitySelector AND Camera2
     * SCALER_STREAM_CONFIGURATION_MAP so front 4K60 (Vivo V70), 8K30 & 4K120 (Samsung Ultra),
     * RAW DNG, OIS, EIS, and real zoom ratio ranges are always accurately detected!
     */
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

        // Check ALL video output sources (CameraX profiles + MediaRecorder + SurfaceTexture)
        val supportedQualities = QualitySelector.getSupportedQualities(info)
        val recorderSizes = runCatching { streamMap?.getOutputSizes(MediaRecorder::class.java) }.getOrNull().orEmpty()
        val surfaceSizes = runCatching { streamMap?.getOutputSizes(SurfaceTexture::class.java) }.getOrNull().orEmpty()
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

        // Check BOTH normal AE FPS ranges AND high-speed video FPS ranges (for 60fps / 120fps!)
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

        val supportsRaw = rawCaps?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true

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
            append("Video: ${resolutions.joinToString("/") { it.shortLabel }} @ ${supportedFps.joinToString("/") { it.label }}fps\n")
            append("OIS: ${if (supportsOis) "Yes" else "No"}  •  EIS: ${if (supportsEis) "Yes" else "No"}  •  RAW DNG: ${if (supportsRaw) "Yes" else "No"}\n")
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
            supportsRaw = supportsRaw,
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

    private fun pickBestFps(desired: TargetFps, supported: List<TargetFps>): TargetFps {
        return if (desired in supported) desired else supported.lastOrNull() ?: TargetFps.FPS_30
    }

    private fun pickBestResolution(desired: VideoResolution, supported: List<VideoResolution>): VideoResolution {
        return if (desired in supported) desired else supported.firstOrNull() ?: VideoResolution.FHD_1080P
    }

    private fun fileTimestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun release() {
        stopTimer()
        activeRecording?.stop()
        overlayEffect?.close()
        captureExecutor.shutdown()
    }
}
