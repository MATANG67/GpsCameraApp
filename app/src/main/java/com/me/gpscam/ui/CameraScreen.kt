package com.me.gpscam.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.me.gpscam.audio.ShutterSoundPlayer
import com.me.gpscam.camera.GpsCameraController
import com.me.gpscam.data.OverlayPrefs
import com.me.gpscam.location.GpsLocationRepository
import com.me.gpscam.model.CameraFilter
import com.me.gpscam.model.CameraLens
import com.me.gpscam.model.CaptureMode
import com.me.gpscam.model.FlashOption
import com.me.gpscam.model.LensType
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.OverlayPosition
import com.me.gpscam.model.ProSettings
import com.me.gpscam.model.TargetFps
import com.me.gpscam.model.VideoResolution
import com.me.gpscam.ui.components.LiquidGlassCard
import com.me.gpscam.ui.components.OverlayEditorSheet
import com.me.gpscam.ui.components.ProControlBar
import com.me.gpscam.ui.components.SettingsDialog
import com.me.gpscam.ui.components.StockCamDialog
import com.me.gpscam.ui.components.adaptiveInkColor
import com.me.gpscam.ui.components.concentricShape
import com.me.gpscam.ui.components.liquidGlass
import com.me.gpscam.ui.components.liquidGlassCircle
import com.me.gpscam.ui.components.liquidPress
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private val VintageBrass = Color(0xFFE6C068)
private val VintageIvory = Color(0xFFF5ECE0)
private val VintageGlass = Color(0xFF1A1511)
private val VintageTeal = Color(0xFF7FD1AE)
private val VintageCrimson = Color(0xFFD94A38)

@Composable
fun CameraScreen(
    hasAudioPermission: Boolean,
    hasLocationPermission: Boolean = true,
    prefs: OverlayPrefs,
    locationRepository: GpsLocationRepository,
    cameraController: GpsCameraController
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val location by locationRepository.locationFlow.collectAsState()
    val capabilities by cameraController.capabilities.collectAsState()
    val isRecording by cameraController.isRecording.collectAsState()
    val recordingSeconds by cameraController.recordingSeconds.collectAsState()
    val lastCapturedUri by cameraController.lastCapturedUri.collectAsState()
    val statusMessage by cameraController.statusMessage.collectAsState()
    val zoomRatio by cameraController.zoomRatio.collectAsState()
    val selectedBackLens by cameraController.selectedBackLens.collectAsState()
    val activePhysicalLensInfo by cameraController.activePhysicalLensInfo.collectAsState()
    val autoFrameStatus by cameraController.autoFrameStatus.collectAsState()
    val histogramData by cameraController.histogram.collectAsState()
    val selfieScaleRaw by cameraController.selfieScale.collectAsState()
    val selfieHint by cameraController.selfieHint.collectAsState()
    val trackedSubject by cameraController.trackedSubject.collectAsState()
    val sceneLuminance by cameraController.sceneLuminance.collectAsState()

    val topLuma by animateFloatAsState(
        targetValue = sceneLuminance.topLuma,
        animationSpec = tween(360),
        label = "topLuma"
    )
    val bottomLuma by animateFloatAsState(
        targetValue = sceneLuminance.bottomLuma,
        animationSpec = tween(360),
        label = "bottomLuma"
    )
    val overallLuma by animateFloatAsState(
        targetValue = sceneLuminance.overallLuma,
        animationSpec = tween(400),
        label = "overallLuma"
    )

    val shutterSoundPlayer = remember { ShutterSoundPlayer(context) }
    var selectedShutterSound by remember { mutableStateOf(prefs.getShutterSound()) }
    var selectedAspectRatio by remember { mutableStateOf(prefs.getAspectRatio()) }
    var selectedTimer by remember { mutableStateOf(prefs.getTimerOption()) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var autoTrackingEnabled by remember { mutableStateOf(prefs.getAutoTracking()) }
    var selfieHelperEnabled by remember { mutableStateOf(prefs.getSelfieHelper()) }
    var selectedFilter by remember { mutableStateOf(CameraFilter.NONE) }
    var showFilterStrip by remember { mutableStateOf(false) }

    var overlayConfig by remember { mutableStateOf(prefs.loadOverlayConfig()) }
    var captureMode by remember { mutableStateOf(CaptureMode.PHOTO) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var requestedBackLens by remember { mutableStateOf<CameraLens?>(null) }
    var lensSwitchNonce by remember { mutableIntStateOf(0) }
    var selectedResolution by remember { mutableStateOf(VideoResolution.FHD_1080P) }
    var selectedFps by remember { mutableStateOf(TargetFps.FPS_60) }
    var oisEnabled by remember { mutableStateOf(true) }
    var eisEnabled by remember { mutableStateOf(true) }
    var flashOption by remember { mutableStateOf(FlashOption.OFF) }
    var proSettings by remember { mutableStateOf(ProSettings(showHistogram = prefs.getShowHistogram())) }
    var recordAudio by remember { mutableStateOf(true) }
    var showGrid by remember { mutableStateOf(false) }

    var showEditorSheet by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showDonateDialog by remember { mutableStateOf(false) }
    var showStockCamDialog by remember { mutableStateOf(false) }
    var pendingStockPhotoUri by rememberSaveable { mutableStateOf<String?>(null) }
    var showGarageGate by remember { mutableStateOf(true) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var previewSize by remember { mutableStateOf(IntSize(1, 1)) }
    var focusIndicator by remember { mutableStateOf<Offset?>(null) }
    var shutterFlash by remember { mutableStateOf(false) }
    var shutterBounce by remember { mutableStateOf(false) }

    // PERFORMANCE (SurfaceView) eliminates TextureView copy lag on 4K 60fps & Selfie!
    // Switch to COMPATIBLE (TextureView) only when an active RenderEffect filter is selected.
    val useCompatiblePreview = selectedFilter != CameraFilter.NONE &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val previewView = remember(useCompatiblePreview) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = if (useCompatiblePreview) {
                PreviewView.ImplementationMode.COMPATIBLE
            } else {
                PreviewView.ImplementationMode.PERFORMANCE
            }
        }
    }

    DisposableEffect(Unit) {
        locationRepository.start()
        onDispose {
            locationRepository.stop()
            shutterSoundPlayer.release()
        }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            locationRepository.start()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(proSettings.enabled, proSettings.showHistogram, selfieHelperEnabled, autoTrackingEnabled) {
        cameraController.updateAnalysisFlags(
            needHistogram = proSettings.enabled && proSettings.showHistogram,
            needSelfieHelper = selfieHelperEnabled,
            autoTrackingEnabled = autoTrackingEnabled
        )
    }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(1600L)
            cameraController.clearStatus()
        }
    }

    LaunchedEffect(focusIndicator) {
        if (focusIndicator != null) {
            delay(950L)
            focusIndicator = null
        }
    }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(110L)
            shutterFlash = false
        }
    }

    LaunchedEffect(shutterBounce) {
        if (shutterBounce) {
            delay(140L)
            shutterBounce = false
        }
    }

    val physicalLensKey = requestedBackLens?.let { "${it.cameraId}:${it.isLogicalZoom}" }
    LaunchedEffect(
        useCompatiblePreview,
        lensFacing,
        physicalLensKey,
        lensSwitchNonce,
        captureMode,
        selectedAspectRatio,
        selectedResolution,
        selectedFps,
        oisEnabled,
        eisEnabled,
        autoTrackingEnabled
    ) {
        cameraController.bind(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = lensFacing,
            selectedLens = requestedBackLens,
            mode = captureMode,
            aspectRatio = selectedAspectRatio,
            resolution = selectedResolution,
            targetFps = selectedFps,
            oisEnabled = oisEnabled,
            eisEnabled = eisEnabled,
            autoTrackingEnabled = autoTrackingEnabled,
            flashOption = flashOption,
            proSettings = proSettings
        )
    }

    LaunchedEffect(proSettings, captureMode) {
        cameraController.applyProSettings(
            pro = proSettings,
            ois = oisEnabled,
            eis = eisEnabled,
            fps = selectedFps,
            mode = captureMode
        )
    }

    // Per-resolution FPS clamping — waits for real hardware query so 4K60 is NEVER downgraded to 1080p30 on launch!
    val currentResFpsList = capabilities.fpsFor(selectedResolution)
    LaunchedEffect(capabilities.isInitialized, capabilities.supportedResolutions, capabilities.supportedFpsByResolution, selectedResolution) {
        if (!capabilities.isInitialized) return@LaunchedEffect
        if (capabilities.supportedResolutions.isNotEmpty() && selectedResolution !in capabilities.supportedResolutions) {
            selectedResolution = capabilities.supportedResolutions.first()
        }
        val allowedFps = capabilities.fpsFor(selectedResolution)
        if (allowedFps.isNotEmpty() && selectedFps !in allowedFps) {
            selectedFps = allowedFps.lastOrNull { it.fps <= selectedFps.fps } ?: allowedFps.first()
        }
    }

    fun updateOverlay(newCfg: OverlayConfig) {
        overlayConfig = newCfg
        prefs.saveOverlayConfig(newCfg)
    }

    // Smooth animated Auto-Adjust box scale for Front Selfie, GROUP mode, and VIDEO mode
    // Strictly capped so the card never overwhelms or overflows the selfie frame!
    val autoScaleActive = selfieHelperEnabled && (
        lensFacing == CameraSelector.LENS_FACING_FRONT ||
            captureMode == CaptureMode.GROUP ||
            captureMode == CaptureMode.VIDEO
        )
    val targetCardScale = if (autoScaleActive) selfieScaleRaw else 1f
    val animatedCardScale by animateFloatAsState(
        targetValue = targetCardScale,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "autoBoxScale"
    )
    val effectiveOverlayConfig = remember(overlayConfig, animatedCardScale, autoScaleActive) {
        if (!autoScaleActive) overlayConfig
        else overlayConfig.copy(
            boxWidthFraction = (overlayConfig.boxWidthFraction * animatedCardScale).coerceIn(0.44f, 0.82f),
            fontSizeSp = (overlayConfig.fontSizeSp * animatedCardScale).coerceIn(7.8f, 10.6f),
            paddingDp = (overlayConfig.paddingDp * animatedCardScale).coerceIn(6f, 11f)
        )
    }

    LaunchedEffect(effectiveOverlayConfig, location) {
        cameraController.updateLiveOverlay(effectiveOverlayConfig, location)
    }

    // Fresh references so returning from heavy Stock Camera always stamps the latest GPS fix & card settings
    val latestOverlayConfig by rememberUpdatedState(effectiveOverlayConfig)
    val latestLocation by rememberUpdatedState(location)
    val latestMode by rememberUpdatedState(captureMode)
    val latestFilter by rememberUpdatedState(selectedFilter)
    val latestShutterSound by rememberUpdatedState(selectedShutterSound)

    val stockCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val rawUri = pendingStockPhotoUri
        pendingStockPhotoUri = null
        val uri = rawUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (success && uri != null) {
            shutterSoundPlayer.play(latestShutterSound)
            cameraController.stampExternalPhotoUri(
                sourceUri = uri,
                config = latestOverlayConfig,
                location = latestLocation,
                mode = latestMode,
                filter = latestFilter,
                deleteSourceCacheFile = true,
                onError = { msg -> cameraController.showStatus(msg) }
            )
        } else if (uri != null) {
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
    }

    val galleryStampLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            shutterSoundPlayer.play(latestShutterSound)
            cameraController.stampExternalPhotoUri(
                sourceUri = uri,
                config = latestOverlayConfig,
                location = latestLocation,
                mode = latestMode,
                filter = latestFilter,
                deleteSourceCacheFile = false,
                onError = { msg -> cameraController.showStatus(msg) }
            )
        }
    }

    fun launchStockCamera() {
        runCatching {
            val dir = File(context.cacheDir, "stock_captures").apply { mkdirs() }
            val photoFile = File(dir, "stock_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingStockPhotoUri = uri.toString()
            stockCameraLauncher.launch(uri)
        }.onFailure { err ->
            pendingStockPhotoUri = null
            cameraController.showStatus("Stock camera unavailable: ${err.message?.take(32) ?: "error"}")
        }
    }

    fun copyVivoCamera2Request() {
        val text = buildString {
            append("Subject: Request to enable full Camera2 multi-camera access (Ultra-Wide & Telephoto) for third-party apps\n\n")
            append("Hello Vivo Team,\n\n")
            append("I am using a Vivo smartphone and would like to request full Camera2 API access to the auxiliary rear lenses (ultra-wide and telephoto) for third-party apps via logical multi-camera zoom and/or physicalCameraIds.\n\n")
            append("Currently, third-party camera apps (including GPS camera, pro video, and photography apps) are restricted to the main lens only or digital crop, while the stock Camera app can use every lens. Opening standard Android Camera2 multi-lens support would greatly improve the camera experience for all Vivo users.\n\n")
            append("Thank you for considering this in a future Funtouch OS / OriginOS update.")
        }
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Vivo Camera2 Request", text))
            cameraController.showStatus("Copied! Paste in Vivo Feedback.")
        }.onFailure {
            cameraController.showStatus("Could not copy text")
        }
    }

    val shutterScale by animateFloatAsState(
        targetValue = if (shutterBounce) 0.84f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutterScale"
    )
    val recordPulse = rememberInfiniteTransition(label = "recordPulse").animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "recordPulseAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0B09))
    ) {
        // 1. Live Camera Viewfinder (SurfaceView by default; TextureView when RenderEffect filter is ON)
        key(useCompatiblePreview) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { previewSize = it }
                    .pointerInput(autoTrackingEnabled) {
                        detectTapGestures { offset ->
                            if (autoTrackingEnabled) {
                                focusIndicator = null
                                cameraController.startTrackingAt(offset.x, offset.y)
                            } else {
                                focusIndicator = offset
                                cameraController.focusAt(offset.x, offset.y, lockTracking = false)
                            }
                        }
                    }
                    .pointerInput(capabilities) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                cameraController.setZoomRatio(
                                    cameraController.getCurrentZoomRatio() * zoom,
                                    isManual = true
                                )
                            }
                        }
                    }
            )
        }

        // Real hardware ColorMatrix filter on live viewfinder (API 31+ — true 0% saturation pure B&W & Noir!)
        LaunchedEffect(previewView, selectedFilter, useCompatiblePreview) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                if (selectedFilter == CameraFilter.NONE) {
                    previewView.setRenderEffect(null)
                } else {
                    val cm = android.graphics.ColorMatrix(selectedFilter.matrix)
                    val effect = android.graphics.RenderEffect.createColorFilterEffect(
                        android.graphics.ColorMatrixColorFilter(cm)
                    )
                    previewView.setRenderEffect(effect)
                }
            }
        }

        // Countdown timer tick loop
        LaunchedEffect(countdownRemaining) {
            if (countdownRemaining > 0) {
                shutterSoundPlayer.play(com.me.gpscam.audio.ShutterSound.SOFT_GLASS)
                delay(1000L)
                if (countdownRemaining == 1) {
                    countdownRemaining = 0
                    shutterBounce = true
                    shutterSoundPlayer.play(selectedShutterSound)
                    if (captureMode == CaptureMode.VIDEO) {
                        cameraController.toggleVideoRecording(
                            location = location,
                            recordAudio = recordAudio && hasAudioPermission
                        )
                    } else {
                        cameraController.capturePhoto(
                            config = effectiveOverlayConfig,
                            location = location,
                            mode = captureMode,
                            aspectRatio = selectedAspectRatio,
                            filter = selectedFilter,
                            onShutterTriggered = { shutterFlash = true }
                        )
                    }
                } else if (countdownRemaining > 1) {
                    countdownRemaining -= 1
                }
            }
        }

        // Fallback subtle tint ONLY on Android 8–11 where RenderEffect isn't available
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S && selectedFilter != CameraFilter.NONE) {
            val fallbackTint = when (selectedFilter) {
                CameraFilter.VIVID -> Color(0x14FFFFFF)
                CameraFilter.WARM -> Color(0x1EFF9F0A)
                CameraFilter.COOL -> Color(0x1E0A84FF)
                CameraFilter.BW -> Color(0x55808080)
                CameraFilter.NOIR -> Color(0x55000000)
                CameraFilter.CINEMA -> Color(0x1E008080)
                CameraFilter.VINTAGE -> Color(0x22D2A679)
                CameraFilter.GOLDEN -> Color(0x24FFD60A)
                CameraFilter.CYBER -> Color(0x24BF5AF2)
                CameraFilter.NONE -> Color.Transparent
            }
            if (fallbackTint != Color.Transparent) {
                Box(modifier = Modifier.fillMaxSize().background(fallbackTint))
            }
        }

        // Big Liquid Glass self-timer countdown display
        AnimatedVisibility(
            visible = countdownRemaining > 0,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .liquidGlassCircle(tintAlpha = 0.48f, sheenAlpha = 0.28f, borderAlpha = 0.78f, accentGlow = VintageBrass),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$countdownRemaining",
                    color = VintageBrass,
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Portrait subtle depth edge preview vignette
        if (captureMode == CaptureMode.PORTRAIT) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.58f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.42f)
                            )
                        )
                    )
            )
        }

        // Group Mode (Panorama) horizontal level guide line
        if (captureMode == CaptureMode.GROUP) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .background(VintageBrass.copy(alpha = 0.58f))
            )
        }

        // Instant shutter flash
        AnimatedVisibility(visible = shutterFlash, enter = fadeIn(tween(40)), exit = fadeOut(tween(110))) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.52f)))
        }

        // Subtle vintage rangefinder corner L-ticks (lightweight static canvas)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 96.dp)
        ) {
            val tick = 18.dp.toPx()
            val stroke = 1.4.dp.toPx()
            val c = VintageBrass.copy(alpha = 0.34f)
            val w = size.width
            val h = size.height
            drawLine(c, Offset(0f, 0f), Offset(tick, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(0f, 0f), Offset(0f, tick), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(w, 0f), Offset(w - tick, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(w, 0f), Offset(w, tick), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(0f, h), Offset(tick, h), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(0f, h), Offset(0f, h - tick), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(w, h), Offset(w - tick, h), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(c, Offset(w, h), Offset(w, h - tick), strokeWidth = stroke, cap = StrokeCap.Round)
        }

        // Optional 3x3 grid
        if (showGrid) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val color = VintageIvory.copy(alpha = 0.24f)
                val w = size.width
                val h = size.height
                drawLine(color, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f)
                drawLine(color, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.5f)
                drawLine(color, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f)
                drawLine(color, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.5f)
            }
        }

        // Standard tap-to-focus ring (when Auto-Tracking is OFF)
        AnimatedVisibility(visible = focusIndicator != null && trackedSubject == null, enter = fadeIn(tween(120)), exit = fadeOut(tween(240))) {
            focusIndicator?.let { pos ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset((pos.x - 36).roundToInt(), (pos.y - 36).roundToInt()) }
                        .size(72.dp)
                        .liquidGlass(
                            shape = RoundedCornerShape(14.dp),
                            tintColor = Color.Transparent,
                            tintAlpha = 0f,
                            sheenAlpha = 0.08f,
                            borderAlpha = 0.90f,
                            borderWidth = 1.8.dp,
                            accentGlow = VintageBrass
                        )
                )
            }
        }

        // LIVE Moving Auto-Tracking Subject Reticle (follows people, animals & objects!)
        val activeTrack = trackedSubject
        val smoothTrackX by animateFloatAsState(
            targetValue = activeTrack?.normX ?: 0.5f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
            label = "trackX"
        )
        val smoothTrackY by animateFloatAsState(
            targetValue = activeTrack?.normY ?: 0.5f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
            label = "trackY"
        )
        if (activeTrack != null && previewSize.width > 1 && previewSize.height > 1) {
            val reticleColor = if (activeTrack.isSearching) VintageBrass else VintageTeal
            val boxPx = (minOf(previewSize.width, previewSize.height) * activeTrack.boxSizeNorm).coerceIn(110f, 240f)
            val centerX = smoothTrackX * previewSize.width
            val centerY = smoothTrackY * previewSize.height

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (centerX - boxPx / 2f).roundToInt(),
                            (centerY - boxPx / 2f - 28f).roundToInt()
                        )
                    }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier
                            .liquidGlass(
                                shape = RoundedCornerShape(10.dp),
                                tintColor = VintageGlass,
                                tintAlpha = 0.62f,
                                sheenAlpha = 0.16f,
                                borderAlpha = 0.68f,
                                accentGlow = reticleColor
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(reticleColor)
                        )
                        Text(
                            text = activeTrack.label,
                            color = reticleColor,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = "×",
                            color = VintageIvory,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { cameraController.clearTracking() }
                                .padding(horizontal = 2.dp)
                        )
                    }

                    Canvas(
                        modifier = Modifier.size(with(androidx.compose.ui.platform.LocalDensity.current) { boxPx.toDp() })
                    ) {
                        val s = size.width
                        val arm = s * 0.22f
                        val st = 2.4.dp.toPx()
                        // Top-left bracket
                        drawLine(reticleColor, Offset(0f, 0f), Offset(arm, 0f), strokeWidth = st, cap = StrokeCap.Round)
                        drawLine(reticleColor, Offset(0f, 0f), Offset(0f, arm), strokeWidth = st, cap = StrokeCap.Round)
                        // Top-right bracket
                        drawLine(reticleColor, Offset(s, 0f), Offset(s - arm, 0f), strokeWidth = st, cap = StrokeCap.Round)
                        drawLine(reticleColor, Offset(s, 0f), Offset(s, arm), strokeWidth = st, cap = StrokeCap.Round)
                        // Bottom-left bracket
                        drawLine(reticleColor, Offset(0f, s), Offset(arm, s), strokeWidth = st, cap = StrokeCap.Round)
                        drawLine(reticleColor, Offset(0f, s), Offset(0f, s - arm), strokeWidth = st, cap = StrokeCap.Round)
                        // Bottom-right bracket
                        drawLine(reticleColor, Offset(s, s), Offset(s - arm, s), strokeWidth = st, cap = StrokeCap.Round)
                        drawLine(reticleColor, Offset(s, s), Offset(s, s - arm), strokeWidth = st, cap = StrokeCap.Round)
                        // Precision center crosshair dot
                        drawCircle(reticleColor.copy(alpha = 0.85f), radius = 2.6.dp.toPx(), center = center)
                    }
                }
            }
        }

        // 2. Floating Optical Liquid Glass Top Bar (fluid scroll morph + concentric radii + adaptive contrast)
        val topBarScroll = rememberScrollState()
        val topCompact by remember { derivedStateOf { topBarScroll.value > 20 || isRecording } }
        val topOuterRadius by animateDpAsState(
            targetValue = if (topCompact) 22.dp else 26.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "topOuterRadius"
        )
        val topVertPad by animateDpAsState(
            targetValue = if (topCompact) 4.dp else 6.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "topVertPad"
        )
        val topChipShape = concentricShape(topOuterRadius, topVertPad)
        val topInk = adaptiveInkColor(topLuma)
        val topAccentInk = adaptiveInkColor(topLuma, accent = true)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 10.dp, start = 10.dp, end = 10.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                    .liquidGlass(
                        shape = RoundedCornerShape(topOuterRadius),
                        tintColor = VintageGlass,
                        tintAlpha = 0.30f,
                        sheenAlpha = 0.26f,
                        borderAlpha = 0.52f,
                        borderWidth = 1.dp,
                        surfaceLuma = topLuma,
                        useAdaptiveTint = true
                    )
                    .horizontalScroll(topBarScroll)
                    .padding(horizontal = 8.dp, vertical = topVertPad),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val resList = capabilities.supportedResolutions
                TopGlassChip(
                    label = if (captureMode == CaptureMode.HI_RES) "MAX" else selectedResolution.shortLabel,
                    highlighted = captureMode == CaptureMode.HI_RES ||
                        selectedResolution == VideoResolution.UHD_8K ||
                        selectedResolution == VideoResolution.UHD_4K,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    val idx = resList.indexOf(selectedResolution)
                    selectedResolution = resList[(idx + 1) % resList.size]
                }

                // Cycle FPS strictly over frame rates actually supported by the selected resolution!
                val fpsList = currentResFpsList
                TopGlassChip(
                    label = "${selectedFps.label} FPS",
                    highlighted = selectedFps == TargetFps.FPS_60 || selectedFps == TargetFps.FPS_120,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    if (fpsList.size <= 1) {
                        cameraController.showStatus("Only ${selectedFps.label} FPS supported at ${selectedResolution.shortLabel}")
                    } else {
                        val idx = fpsList.indexOf(selectedFps).coerceAtLeast(0)
                        selectedFps = fpsList[(idx + 1) % fpsList.size]
                    }
                }

                TopGlassChip(
                    label = selectedAspectRatio.label,
                    highlighted = selectedAspectRatio == com.me.gpscam.model.AspectRatioOption.OPEN_GATE,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    val all = com.me.gpscam.model.AspectRatioOption.entries
                    val next = all[(all.indexOf(selectedAspectRatio) + 1) % all.size]
                    selectedAspectRatio = next
                    prefs.setAspectRatio(next)
                }

                TopGlassChip(
                    label = if (selectedTimer == com.me.gpscam.model.TimerOption.OFF) "TIMER" else selectedTimer.label,
                    highlighted = selectedTimer != com.me.gpscam.model.TimerOption.OFF,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    val all = com.me.gpscam.model.TimerOption.entries
                    val next = all[(all.indexOf(selectedTimer) + 1) % all.size]
                    selectedTimer = next
                    prefs.setTimerOption(next)
                    cameraController.showStatus(
                        if (next == com.me.gpscam.model.TimerOption.OFF) "Timer OFF" else "Timer ${next.label}"
                    )
                }

                TopGlassChip(
                    label = if (capabilities.supportsOis) {
                        if (oisEnabled) "OIS" else "OIS OFF"
                    } else "OIS N/A",
                    highlighted = oisEnabled && capabilities.supportsOis,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    if (capabilities.supportsOis) oisEnabled = !oisEnabled
                }

                TopGlassChip(
                    label = if (eisEnabled) "STAB" else "STAB OFF",
                    highlighted = eisEnabled,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) { eisEnabled = !eisEnabled }

                TopGlassChip(
                    label = if (autoTrackingEnabled) "AF TRACK" else "AF",
                    highlighted = autoTrackingEnabled,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    autoTrackingEnabled = !autoTrackingEnabled
                    prefs.setAutoTracking(autoTrackingEnabled)
                }

                TopGlassChip(
                    label = "PRO",
                    highlighted = proSettings.enabled,
                    shape = topChipShape,
                    surfaceLuma = topLuma
                ) {
                    proSettings = proSettings.copy(enabled = !proSettings.enabled)
                }

                IconButton(
                    onClick = {
                        val all = FlashOption.entries
                        flashOption = all[(all.indexOf(flashOption) + 1) % all.size]
                        cameraController.setFlash(flashOption)
                    },
                    modifier = Modifier
                        .size(if (topCompact) 31.dp else 34.dp)
                        .liquidGlassCircle(
                            tintAlpha = 0.28f,
                            sheenAlpha = 0.26f,
                            borderAlpha = if (flashOption == FlashOption.OFF) 0.36f else 0.78f,
                            accentGlow = if (flashOption == FlashOption.OFF) null else VintageBrass,
                            surfaceLuma = topLuma,
                            useAdaptiveTint = true
                        )
                ) {
                    val icon = when (flashOption) {
                        FlashOption.OFF -> Icons.Default.FlashOff
                        FlashOption.ON -> Icons.Default.FlashOn
                        FlashOption.AUTO -> Icons.Default.FlashAuto
                        FlashOption.TORCH -> Icons.Default.FlashlightOn
                    }
                    Icon(
                        icon,
                        contentDescription = "Flash",
                        tint = if (flashOption == FlashOption.OFF) topInk else topAccentInk,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { showSettingsDialog = true },
                    modifier = Modifier
                        .size(if (topCompact) 31.dp else 34.dp)
                        .liquidGlassCircle(
                            tintAlpha = 0.28f,
                            sheenAlpha = 0.26f,
                            borderAlpha = 0.40f,
                            surfaceLuma = topLuma,
                            useAdaptiveTint = true
                        )
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = topInk, modifier = Modifier.size(18.dp))
                }
            }

            // Vintage Wordmark + Top-Right Floating Donate Button (adaptive contrast!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .liquidGlass(
                            shape = RoundedCornerShape(14.dp),
                            tintColor = VintageGlass,
                            tintAlpha = 0.26f,
                            sheenAlpha = 0.20f,
                            borderAlpha = 0.34f,
                            surfaceLuma = topLuma,
                            useAdaptiveTint = true
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "GPYES CAMRA · M.E.",
                        color = adaptiveInkColor(topLuma, alpha = 0.85f),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                }

                val donateInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .liquidPress(donateInteraction)
                        .liquidGlass(
                            shape = RoundedCornerShape(14.dp),
                            tintColor = VintageBrass,
                            tintAlpha = 0.22f,
                            sheenAlpha = 0.26f,
                            borderAlpha = 0.58f,
                            surfaceLuma = topLuma,
                            useAdaptiveTint = true
                        )
                        .clickable(interactionSource = donateInteraction, indication = null) { showDonateDialog = true }
                        .padding(horizontal = 11.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Donate",
                        color = topAccentInk,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Live Auto-Adjust / Auto-Frame / Optical Lens / HI-RES / Recording / Status pills
            AnimatedVisibility(visible = captureMode == CaptureMode.HI_RES && capabilities.maxPhotoSizeLabel.isNotBlank()) {
                InfoGlassPill("HI-RES • ${capabilities.maxPhotoSizeLabel}", VintageBrass)
            }
            AnimatedVisibility(visible = autoFrameStatus != null) {
                val isOptTele = autoFrameStatus?.startsWith("TELE OPT") == true
                InfoGlassPill(autoFrameStatus ?: "", if (isOptTele) VintageBrass else VintageTeal)
            }
            AnimatedVisibility(visible = lensFacing == CameraSelector.LENS_FACING_BACK && activePhysicalLensInfo != null) {
                InfoGlassPill(activePhysicalLensInfo ?: "", VintageIvory.copy(alpha = 0.88f))
            }
            AnimatedVisibility(visible = autoScaleActive && selfieHint != null) {
                InfoGlassPill(selfieHint ?: "", VintageTeal)
            }
            AnimatedVisibility(
                visible = isRecording,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 }
            ) {
                val mm = recordingSeconds / 60
                val ss = recordingSeconds % 60
                Row(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .liquidGlass(shape = RoundedCornerShape(18.dp), tintColor = VintageCrimson, tintAlpha = 0.78f, sheenAlpha = 0.24f, borderAlpha = 0.58f)
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(modifier = Modifier.size(9.dp).alpha(recordPulse.value).clip(CircleShape).background(Color.White))
                    Text(
                        text = String.format("%02d:%02d  •  %s %s", mm, ss, selectedResolution.shortLabel, selectedFps.label),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            AnimatedVisibility(visible = statusMessage != null, enter = fadeIn() + slideInVertically { -it / 2 }, exit = fadeOut()) {
                InfoGlassPill(statusMessage ?: "", Color.White)
            }
        }

        // 3. Draggable Liquid Glass GPS Card (with smooth Selfie Helper auto-scaling!)
        val cardAlignment = when (overlayConfig.position) {
            OverlayPosition.TOP_LEFT -> Alignment.TopStart
            OverlayPosition.TOP_CENTER -> Alignment.TopCenter
            OverlayPosition.TOP_RIGHT -> Alignment.TopEnd
            OverlayPosition.BOTTOM_LEFT -> Alignment.BottomStart
            OverlayPosition.BOTTOM_CENTER -> Alignment.BottomCenter
            OverlayPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        }

        val topCardPad = if (overlayConfig.position.name.startsWith("TOP")) 112.dp else 0.dp
        val bottomCardPad = if (overlayConfig.position.name.startsWith("BOTTOM")) {
            when {
                proSettings.enabled && proSettings.showHistogram -> 352.dp
                proSettings.enabled -> 300.dp
                showFilterStrip -> 262.dp
                else -> 216.dp
            }
        } else 0.dp

        if (overlayConfig.visible) {
            Box(
                modifier = Modifier
                    .align(cardAlignment)
                    .padding(horizontal = 12.dp)
                    .padding(top = topCardPad, bottom = bottomCardPad)
                    .offset {
                        IntOffset(
                            (overlayConfig.offsetXFraction * previewSize.width).roundToInt(),
                            (overlayConfig.offsetYFraction * previewSize.height).roundToInt()
                        )
                    }
                    .pointerInput(previewSize) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val dx = if (previewSize.width > 0) dragAmount.x / previewSize.width else 0f
                            val dy = if (previewSize.height > 0) dragAmount.y / previewSize.height else 0f
                            val (minX, maxX) = when (overlayConfig.position) {
                                OverlayPosition.TOP_LEFT, OverlayPosition.BOTTOM_LEFT -> 0f to 0.42f
                                OverlayPosition.TOP_RIGHT, OverlayPosition.BOTTOM_RIGHT -> -0.42f to 0f
                                OverlayPosition.TOP_CENTER, OverlayPosition.BOTTOM_CENTER -> -0.28f to 0.28f
                            }
                            updateOverlay(
                                overlayConfig.copy(
                                    offsetXFraction = (overlayConfig.offsetXFraction + dx).coerceIn(minX, maxX),
                                    offsetYFraction = (overlayConfig.offsetYFraction + dy).coerceIn(-0.45f, 0.30f)
                                )
                            )
                        }
                    }
                    .clickable { showEditorSheet = true }
            ) {
                LiquidGlassCard(
                    config = effectiveOverlayConfig,
                    location = location,
                    timestampMillis = nowMillis
                )
            }
        }

        // 4. Floating Optical Liquid Glass Bottom Controls (concentric radii + fluid morph + adaptive contrast)
        val bottomInk = adaptiveInkColor(bottomLuma)
        val bottomAccentInk = adaptiveInkColor(bottomLuma, accent = true)
        val dockOuterRadius by animateDpAsState(
            targetValue = if (isRecording) 38.dp else 32.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "dockOuterRadius"
        )
        val dockHorizMargin by animateDpAsState(
            targetValue = if (isRecording) 26.dp else 12.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "dockHorizMargin"
        )
        val dockVertPad by animateDpAsState(
            targetValue = if (isRecording) 8.dp else 11.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "dockVertPad"
        )
        val modeChipShape = concentricShape(dockOuterRadius, dockVertPad + 4.dp)
        val filterStripShape = RoundedCornerShape(22.dp)
        val filterChipShape = concentricShape(22.dp, 6.dp)
        val lensBarShape = RoundedCornerShape(24.dp)
        val shutterInteraction = remember { MutableInteractionSource() }
        val blurInteraction = remember { MutableInteractionSource() }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Smooth Filter Strip (concentric radii + adaptive glass)
            AnimatedVisibility(
                visible = showFilterStrip && !isRecording,
                enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .liquidGlass(
                            shape = filterStripShape,
                            tintColor = VintageGlass,
                            tintAlpha = 0.34f,
                            sheenAlpha = 0.24f,
                            borderAlpha = 0.46f,
                            surfaceLuma = bottomLuma,
                            useAdaptiveTint = true
                        )
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CameraFilter.entries.forEach { f ->
                        val active = f == selectedFilter
                        Box(
                            modifier = Modifier
                                .liquidGlass(
                                    shape = filterChipShape,
                                    tintColor = if (active) VintageBrass else Color.White,
                                    tintAlpha = if (active) 0.90f else 0.10f,
                                    sheenAlpha = 0.22f,
                                    borderAlpha = if (active) 0.74f else 0.28f,
                                    surfaceLuma = bottomLuma,
                                    useAdaptiveTint = !active
                                )
                                .clickable { selectedFilter = f }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = f.label,
                                color = if (active) Color(0xFF1A1511) else bottomInk,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Smooth Pro Mode bar with live Histogram
            AnimatedVisibility(
                visible = proSettings.enabled && !isRecording,
                enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                ProControlBar(
                    pro = proSettings,
                    capabilities = capabilities,
                    histogramData = histogramData,
                    onChange = { proSettings = it }
                )
            }

            // Bottom-Left Stock Cam + GPS Stamp | Centered Lens Switcher (UW / 1× / TELE) | Bottom-Right Effect/Filter Icon
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                // Stock Cam + GPS Stamp button (real native UW / Telephoto + auto GPS card burn-in!)
                IconButton(
                    enabled = !isRecording,
                    onClick = { showStockCamDialog = true },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(40.dp)
                        .liquidGlassCircle(
                            tintAlpha = 0.30f,
                            sheenAlpha = 0.28f,
                            borderAlpha = 0.62f,
                            accentGlow = VintageBrass,
                            surfaceLuma = bottomLuma,
                            useAdaptiveTint = true
                        )
                ) {
                    Icon(
                        Icons.Default.AddAPhoto,
                        contentDescription = "Stock Cam + GPS Stamp",
                        tint = bottomAccentInk,
                        modifier = Modifier.size(19.dp)
                    )
                }

                if (lensFacing == CameraSelector.LENS_FACING_BACK && capabilities.backLenses.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 48.dp)
                            .liquidGlass(
                                shape = lensBarShape,
                                tintColor = VintageGlass,
                                tintAlpha = 0.30f,
                                sheenAlpha = 0.26f,
                                borderAlpha = 0.46f,
                                surfaceLuma = bottomLuma,
                                useAdaptiveTint = true
                            )
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 5.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val activeBack = selectedBackLens
                        val closestLogicalLabel = if (activeBack == null || activeBack.isLogicalZoom) {
                            capabilities.backLenses
                                .filter { it.isLogicalZoom }
                                .minByOrNull { abs(zoomRatio - it.targetZoomRatio) }
                                ?.label
                        } else null
                        capabilities.backLenses.forEach { lens ->
                            val isActive = if (activeBack != null && !activeBack.isLogicalZoom) {
                                !lens.isLogicalZoom && activeBack.cameraId == lens.cameraId
                            } else {
                                lens.isLogicalZoom && lens.label == closestLogicalLabel
                            }
                            val pillScale by animateFloatAsState(
                                targetValue = if (isActive) 1.06f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "lensPillScale"
                            )
                            val displayLabel = when (lens.type) {
                                LensType.ULTRA_WIDE -> "${lens.label} UW"
                                LensType.TELEPHOTO -> "${lens.label} TELE"
                                else -> lens.label
                            }
                            Box(
                                modifier = Modifier
                                    .graphicsLayer {
                                        scaleX = pillScale
                                        scaleY = pillScale
                                    }
                                    .liquidGlass(
                                        shape = CircleShape,
                                        tintColor = if (isActive) VintageIvory else Color.Transparent,
                                        tintAlpha = if (isActive) 0.22f else 0f,
                                        sheenAlpha = if (isActive) 0.28f else 0f,
                                        borderAlpha = if (isActive) 0.68f else 0f,
                                        accentGlow = if (isActive) VintageBrass else null,
                                        surfaceLuma = bottomLuma,
                                        useAdaptiveTint = isActive
                                    )
                                    .clickable(enabled = !isRecording) {
                                        val needsRebind = cameraController.switchBackLensIfLogical(lens)
                                        requestedBackLens = lens
                                        if (needsRebind) {
                                            lensSwitchNonce++
                                        }
                                        val tag = when {
                                            lens.isPhysicalSubId -> "${displayLabel} (sub-sensor ${lens.physicalSubId})"
                                            !lens.isLogicalZoom -> "${displayLabel} (optical id:${lens.cameraId})"
                                            else -> displayLabel
                                        }
                                        cameraController.showStatus(tag)
                                    }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (isActive) displayLabel else lens.label,
                                    color = if (isActive) bottomAccentInk else bottomInk,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Bottom-Right Effect / Filter Icon Button (always accessible on both front & back cameras!)
                IconButton(
                    onClick = { showFilterStrip = !showFilterStrip },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(40.dp)
                        .liquidGlassCircle(
                            tintAlpha = 0.30f,
                            sheenAlpha = 0.28f,
                            borderAlpha = if (selectedFilter == CameraFilter.NONE && !showFilterStrip) 0.44f else 0.85f,
                            accentGlow = if (selectedFilter == CameraFilter.NONE && !showFilterStrip) null else Color(0xFFBF5AF2),
                            surfaceLuma = bottomLuma,
                            useAdaptiveTint = true
                        )
                ) {
                    Icon(
                        Icons.Default.FilterVintage,
                        contentDescription = "Effects & Filters",
                        tint = if (selectedFilter == CameraFilter.NONE && !showFilterStrip) bottomInk else bottomAccentInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Floating Concentric Liquid Glass Dock (fluidly shrinks into compact recording pill!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dockHorizMargin)
                    .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                    .liquidGlass(
                        shape = RoundedCornerShape(dockOuterRadius),
                        tintColor = VintageGlass,
                        tintAlpha = 0.28f,
                        sheenAlpha = 0.26f,
                        borderAlpha = 0.50f,
                        borderWidth = 1.1.dp,
                        surfaceLuma = bottomLuma,
                        useAdaptiveTint = true
                    )
                    .padding(horizontal = 14.dp, vertical = dockVertPad),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isRecording) 0.dp else 10.dp)
            ) {
                // Scrollable mode strip smoothly morphs out while recording video
                AnimatedVisibility(
                    visible = !isRecording,
                    enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy)),
                    exit = fadeOut(tween(120)) + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CaptureMode.entries.forEach { mode ->
                            val selected = captureMode == mode
                            val textColor by animateColorAsState(
                                targetValue = if (selected) bottomAccentInk else adaptiveInkColor(bottomLuma, alpha = 0.72f),
                                label = "modeColor"
                            )
                            Box(
                                modifier = Modifier
                                    .liquidGlass(
                                        shape = modeChipShape,
                                        tintColor = if (selected) VintageBrass else Color.Transparent,
                                        tintAlpha = if (selected) 0.20f else 0f,
                                        sheenAlpha = if (selected) 0.24f else 0f,
                                        borderAlpha = if (selected) 0.62f else 0f,
                                        surfaceLuma = bottomLuma,
                                        useAdaptiveTint = selected
                                    )
                                    .clickable(enabled = !isRecording) { captureMode = mode }
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    color = textColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val uri = lastCapturedUri
                            val intent = if (uri != null) {
                                val mime = context.contentResolver.getType(uri)
                                    ?: if (uri.toString().contains("video")) "video/*" else "image/*"
                                Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, mime)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            } else {
                                Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
                            }
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlassCircle(
                                tintAlpha = 0.24f,
                                sheenAlpha = 0.26f,
                                borderAlpha = 0.46f,
                                surfaceLuma = bottomLuma,
                                useAdaptiveTint = true
                            )
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = "Gallery", tint = bottomInk)
                    }

                    IconButton(
                        onClick = { showEditorSheet = true },
                        modifier = Modifier
                            .size(46.dp)
                            .liquidGlassCircle(
                                tintAlpha = 0.24f,
                                sheenAlpha = 0.28f,
                                borderAlpha = 0.60f,
                                accentGlow = VintageBrass,
                                surfaceLuma = bottomLuma,
                                useAdaptiveTint = true
                            )
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = "Edit GPS Card", tint = bottomAccentInk)
                    }

                    Box(
                        modifier = Modifier
                            .size(if (isRecording) 70.dp else 76.dp)
                            .liquidPress(shutterInteraction, pressedScale = 0.89f)
                            .graphicsLayer {
                                scaleX = shutterScale
                                scaleY = shutterScale
                            }
                            .liquidGlassCircle(
                                tintAlpha = 0.20f,
                                sheenAlpha = 0.34f,
                                borderAlpha = 0.90f,
                                accentGlow = if (captureMode == CaptureMode.VIDEO) VintageCrimson else VintageBrass,
                                surfaceLuma = bottomLuma,
                                useAdaptiveTint = true
                            )
                            .clickable(interactionSource = shutterInteraction, indication = null) {
                                if (countdownRemaining > 0) {
                                    countdownRemaining = 0
                                    return@clickable
                                }
                                if (selectedTimer != com.me.gpscam.model.TimerOption.OFF && !isRecording) {
                                    countdownRemaining = selectedTimer.seconds
                                    return@clickable
                                }
                                shutterBounce = true
                                shutterSoundPlayer.play(selectedShutterSound)
                                if (captureMode == CaptureMode.VIDEO) {
                                    cameraController.toggleVideoRecording(
                                        location = location,
                                        recordAudio = recordAudio && hasAudioPermission
                                    )
                                } else {
                                    cameraController.capturePhoto(
                                        config = effectiveOverlayConfig,
                                        location = location,
                                        mode = captureMode,
                                        aspectRatio = selectedAspectRatio,
                                        filter = selectedFilter,
                                        onShutterTriggered = { shutterFlash = true }
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val innerColor by animateColorAsState(
                            targetValue = when (captureMode) {
                                CaptureMode.VIDEO -> VintageCrimson
                                CaptureMode.NIGHT -> VintageTeal
                                CaptureMode.HI_RES -> VintageBrass
                                else -> VintageIvory
                            },
                            label = "shutterInnerColor"
                        )
                        val innerRadius by animateDpAsState(
                            targetValue = if (isRecording) 9.dp else 29.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "shutterInnerRadius"
                        )
                        val innerSize by animateDpAsState(
                            targetValue = if (isRecording) 26.dp else 58.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "shutterInnerSize"
                        )
                        Box(
                            modifier = Modifier
                                .size(innerSize)
                                .clip(RoundedCornerShape(innerRadius))
                                .background(innerColor)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .liquidPress(blurInteraction)
                            .liquidGlassCircle(
                                tintAlpha = if (overlayConfig.blurEnabled) 0.34f else 0.22f,
                                sheenAlpha = 0.26f,
                                borderAlpha = if (overlayConfig.blurEnabled) 0.74f else 0.38f,
                                accentGlow = if (overlayConfig.blurEnabled) VintageTeal else null,
                                surfaceLuma = bottomLuma,
                                useAdaptiveTint = true
                            )
                            .clickable(interactionSource = blurInteraction, indication = null) {
                                updateOverlay(overlayConfig.copy(blurEnabled = !overlayConfig.blurEnabled))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (overlayConfig.blurEnabled) "BLUR\nON" else "BLUR\nOFF",
                            color = if (overlayConfig.blurEnabled) VintageTeal else adaptiveInkColor(bottomLuma, alpha = 0.88f),
                            fontSize = 8.5.sp,
                            lineHeight = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        enabled = !isRecording,
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else CameraSelector.LENS_FACING_BACK
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlassCircle(
                                tintAlpha = 0.24f,
                                sheenAlpha = 0.26f,
                                borderAlpha = 0.46f,
                                surfaceLuma = bottomLuma,
                                useAdaptiveTint = true
                            )
                    ) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = bottomInk)
                    }
                }
            }
        }
        if (showGarageGate) {
            com.me.gpscam.ui.components.GarageGateLoadingScreen(
                onFinished = { showGarageGate = false }
            )
        }
    }

    if (showDonateDialog) {
        com.me.gpscam.ui.components.DonateDialog(
            surfaceLuma = overallLuma,
            onDismiss = { showDonateDialog = false }
        )
    }

    if (showStockCamDialog) {
        StockCamDialog(
            surfaceLuma = overallLuma,
            onOpenStockCamera = { launchStockCamera() },
            onPickFromGallery = {
                galleryStampLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onCopyVivoRequest = { copyVivoCamera2Request() },
            onDismiss = { showStockCamDialog = false }
        )
    }

    if (showEditorSheet) {
        OverlayEditorSheet(
            config = overlayConfig,
            location = location,
            timestampMillis = nowMillis,
            onChange = ::updateOverlay,
            onDismiss = { showEditorSheet = false }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            initialMapsApiKey = prefs.getMapsApiKey(),
            recordAudio = recordAudio,
            showGrid = showGrid,
            selectedAspectRatio = selectedAspectRatio,
            selectedTimer = selectedTimer,
            autoTrackingEnabled = autoTrackingEnabled,
            selfieHelperEnabled = selfieHelperEnabled,
            showHistogram = proSettings.showHistogram,
            selectedShutterSound = selectedShutterSound,
            location = location,
            hardwareSummary = capabilities.hardwareSummary,
            surfaceLuma = overallLuma,
            onSaveMapsApiKey = {
                prefs.setMapsApiKey(it)
                locationRepository.forceRefreshAddress()
            },
            onToggleAudio = { recordAudio = it },
            onToggleGrid = { showGrid = it },
            onSelectAspectRatio = {
                selectedAspectRatio = it
                prefs.setAspectRatio(it)
            },
            onSelectTimer = {
                selectedTimer = it
                prefs.setTimerOption(it)
            },
            onToggleAutoTracking = {
                autoTrackingEnabled = it
                prefs.setAutoTracking(it)
            },
            onToggleSelfieHelper = {
                selfieHelperEnabled = it
                prefs.setSelfieHelper(it)
            },
            onToggleHistogram = {
                proSettings = proSettings.copy(showHistogram = it)
                prefs.setShowHistogram(it)
            },
            onSelectShutterSound = {
                selectedShutterSound = it
                prefs.setShutterSound(it)
            },
            onTestShutterSound = { shutterSoundPlayer.play(it) },
            onRefreshGps = { locationRepository.forceRefreshAddress() },
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun InfoGlassPill(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .padding(top = 6.dp)
            .liquidGlass(shape = RoundedCornerShape(16.dp), tintColor = VintageGlass, tintAlpha = 0.50f, sheenAlpha = 0.24f, borderAlpha = 0.46f)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(text, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TopGlassChip(
    label: String,
    highlighted: Boolean,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    surfaceLuma: Float = 0.22f,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (highlighted) VintageBrass else Color.White,
        label = "chipTint"
    )
    val adaptiveFg = adaptiveInkColor(surfaceLuma)
    val textColor by animateColorAsState(
        targetValue = if (highlighted) Color(0xFF1A1511) else adaptiveFg,
        label = "chipText"
    )
    Box(
        modifier = Modifier
            .liquidPress(interactionSource, pressedScale = 0.91f)
            .liquidGlass(
                shape = shape,
                tintColor = bgColor,
                tintAlpha = if (highlighted) 0.90f else 0.12f,
                sheenAlpha = 0.24f,
                borderAlpha = if (highlighted) 0.74f else 0.36f,
                surfaceLuma = surfaceLuma,
                useAdaptiveTint = !highlighted
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(text = label, color = textColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
