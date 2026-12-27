package com.me.gpscam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Range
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
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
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
import com.me.gpscam.model.CaptureMode
import com.me.gpscam.model.FlashOption
import com.me.gpscam.model.GpsLocationData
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@OptIn(ExperimentalCamera2Interop::class)
class GpsCameraController(
    private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val effectHandler = Handler(Looper.getMainLooper())

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var overlayEffect: OverlayEffect? = null

    private var currentPreviewView: PreviewView? = null
    private var currentLifecycleOwner: LifecycleOwner? = null

    // Live overlay state read by OverlayEffect during video recording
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
        mode: CaptureMode,
        resolution: VideoResolution,
        targetFps: TargetFps,
        oisEnabled: Boolean,
        eisEnabled: Boolean,
        flashOption: FlashOption,
        proSettings: ProSettings
    ) {
        currentLifecycleOwner = lifecycleOwner
        currentPreviewView = previewView

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider

            val selector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

            val caps = queryCapabilities(provider, selector)
            _capabilities.value = caps

            val effectiveFps = pickBestFps(targetFps, caps.supportedFps)
            val effectiveRes = pickBestResolution(resolution, caps.supportedResolutions)

            val previewBuilder = Preview.Builder()
            if (eisEnabled && caps.supportsEis) {
                previewBuilder.setPreviewStabilizationEnabled(true)
            }
            applyPreviewCamera2Options(previewBuilder, effectiveFps, oisEnabled && caps.supportsOis, eisEnabled && caps.supportsEis)
            val preview = previewBuilder.build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            // ImageCapture tuned for zero/minimal shutter lag
            val imageCaptureBuilder = ImageCapture.Builder()
                .setCaptureMode(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG
                    } else {
                        ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                    }
                )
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

            // VideoCapture with dynamic resolution + FPS + stabilization
            val quality = when (effectiveRes) {
                VideoResolution.UHD_4K -> Quality.UHD
                VideoResolution.FHD_1080P -> Quality.FHD
                VideoResolution.HD_720P -> Quality.HD
            }
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(quality))
                .build()
            val videoBuilder = VideoCapture.Builder(recorder)
                .setTargetFrameRate(Range(effectiveFps.fps, effectiveFps.fps))
            if (eisEnabled && caps.supportsEis) {
                videoBuilder.setVideoStabilizationEnabled(true)
            }
            val vidCapture = videoBuilder.build()
            videoCapture = vidCapture

            // Rebuild OverlayEffect for burning the no-blur liquid glass card into recorded video
            overlayEffect?.close()
            val videoOverlayEffect = createVideoOverlayEffect()
            overlayEffect = videoOverlayEffect

            val groupBuilder = UseCaseGroup.Builder()
                .addUseCase(preview)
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
                _zoomRatio.value = camera.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                camera.cameraControl.enableTorch(flashOption == FlashOption.TORCH)
                applyProSettings(proSettings, oisEnabled && caps.supportsOis, eisEnabled && caps.supportsEis, effectiveFps)
            } catch (e: Exception) {
                // Safe fallback if device rejects ZSL or OverlayEffect combo
                try {
                    provider.unbindAll()
                    val fallbackImg = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    imageCapture = fallbackImg
                    val fallbackGroup = UseCaseGroup.Builder()
                        .addUseCase(preview)
                        .addUseCase(if (mode == CaptureMode.PHOTO) fallbackImg else vidCapture)
                        .build()
                    activeCamera = provider.bindToLifecycle(lifecycleOwner, selector, fallbackGroup)
                    _statusMessage.value = "Using compatible camera mode"
                } catch (ex: Exception) {
                    _statusMessage.value = "Camera error: ${ex.message}"
                }
            }
        }, mainExecutor)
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
        fps: TargetFps,
        ois: Boolean,
        eis: Boolean
    ) {
        val ext = Camera2Interop.Extender(builder)
        ext.setCaptureRequestOption(
            CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
            Range(fps.fps, fps.fps)
        )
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
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                Range(fps.fps, fps.fps)
            )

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

        c2Control.setCaptureRequestOptions(optionsBuilder.build())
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
        val action = FocusMeteringAction.Builder(point).build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    fun capturePhoto(
        config: OverlayConfig,
        location: GpsLocationData,
        onSaved: (Uri) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val capture = imageCapture ?: run {
            onError("Camera not ready")
            return
        }

        capture.takePicture(
            ioExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val now = System.currentTimeMillis()
                    scope.launch {
                        try {
                            val bytes = imageProxyToJpegBytes(image)
                            val rotation = image.imageInfo.rotationDegrees
                            image.close()

                            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                ?: error("Failed to decode image")
                            val oriented = rotateBitmapIfNeeded(rawBitmap, rotation)
                            if (oriented !== rawBitmap) rawBitmap.recycle()

                            val stamped = if (config.visible) {
                                GpsCardRenderer.burnIntoBitmap(oriented, config, location, now)
                            } else {
                                oriented
                            }
                            if (stamped !== oriented) oriented.recycle()

                            val uri = saveStampedPhoto(stamped, location, now)
                            stamped.recycle()

                            if (uri != null) {
                                _lastCapturedUri.value = uri
                                _statusMessage.value = "Photo saved with GPS tag"
                                mainExecutor.execute { onSaved(uri) }
                            } else {
                                mainExecutor.execute { onError("Failed to save photo") }
                            }
                        } catch (e: Exception) {
                            runCatching { image.close() }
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
        if (recordAudio) {
            pending = pending.withAudioEnabled()
        }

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
                        val uri = event.outputResults.outputUri
                        _lastCapturedUri.value = uri
                        _statusMessage.value = "Video saved with GPS tag"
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
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun saveStampedPhoto(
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

        val outBytes = ByteArrayOutputStream().apply {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, this)
        }.toByteArray()

        resolver.openOutputStream(uri)?.use { out ->
            out.write(outBytes)
        }

        // Write standard EXIF GPS tags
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

    private fun queryCapabilities(provider: ProcessCameraProvider, selector: CameraSelector): CameraCapabilities {
        val info = runCatching { provider.availableCameraInfos.firstOrNull { selector.filter(listOf(it)).isNotEmpty() } }
            .getOrNull() ?: return CameraCapabilities()

        val c2Info = Camera2CameraInfo.from(info)
        val oisModes = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        val eisModes = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
        val fpsRanges = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        val isoRange = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocus = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val evRange = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evStep = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: (1f / 3f)

        val supportedQualities = QualitySelector.getSupportedQualities(info)
        val resolutions = buildList {
            if (Quality.UHD in supportedQualities) add(VideoResolution.UHD_4K)
            if (Quality.FHD in supportedQualities) add(VideoResolution.FHD_1080P)
            if (Quality.HD in supportedQualities) add(VideoResolution.HD_720P)
        }.ifEmpty { listOf(VideoResolution.FHD_1080P) }

        val supportedFps = buildList {
            if (fpsRanges?.any { it.upper >= 24 && it.lower <= 24 } == true) add(TargetFps.FPS_24)
            if (fpsRanges?.any { it.upper >= 30 && it.lower <= 30 } == true) add(TargetFps.FPS_30)
            if (fpsRanges?.any { it.upper >= 60 } == true) add(TargetFps.FPS_60)
        }.ifEmpty { listOf(TargetFps.FPS_30) }

        val zoomState = info.zoomState.value

        return CameraCapabilities(
            supportedResolutions = resolutions,
            supportedFps = supportedFps,
            supportsOis = oisModes?.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON) == true,
            supportsEis = eisModes?.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true,
            isoRange = if (isoRange != null) isoRange.lower..isoRange.upper else 100..3200,
            exposureTimeRangeNs = if (expRange != null) expRange.lower..expRange.upper else 250_000L..1_000_000_000L,
            minFocusDistance = minFocus,
            evRange = if (evRange != null) evRange.lower..evRange.upper else -6..6,
            evStep = evStep,
            maxZoomRatio = (zoomState?.maxZoomRatio ?: 8f).coerceAtLeast(2f),
            minZoomRatio = zoomState?.minZoomRatio ?: 1f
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
        ioExecutor.shutdown()
    }
}
