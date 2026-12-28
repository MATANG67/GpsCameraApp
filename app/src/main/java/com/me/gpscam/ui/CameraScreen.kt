package com.me.gpscam.ui

import android.content.Intent
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.me.gpscam.audio.ShutterSoundPlayer
import com.me.gpscam.camera.GpsCameraController
import com.me.gpscam.data.OverlayPrefs
import com.me.gpscam.location.GpsLocationRepository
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
import com.me.gpscam.ui.components.liquidGlass
import com.me.gpscam.ui.components.liquidGlassCircle
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    hasAudioPermission: Boolean,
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

    val shutterSoundPlayer = remember { ShutterSoundPlayer() }
    var selectedShutterSound by remember { mutableStateOf(prefs.getShutterSound()) }

    var overlayConfig by remember { mutableStateOf(prefs.loadOverlayConfig()) }
    var captureMode by remember { mutableStateOf(CaptureMode.PHOTO) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var requestedBackLens by remember { mutableStateOf<CameraLens?>(null) }
    var selectedResolution by remember { mutableStateOf(VideoResolution.UHD_4K) }
    var selectedFps by remember { mutableStateOf(TargetFps.FPS_60) }
    var oisEnabled by remember { mutableStateOf(true) }
    var eisEnabled by remember { mutableStateOf(true) }
    var flashOption by remember { mutableStateOf(FlashOption.OFF) }
    var proSettings by remember { mutableStateOf(ProSettings()) }
    var recordAudio by remember { mutableStateOf(true) }
    var showGrid by remember { mutableStateOf(false) }

    var showEditorSheet by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var previewSize by remember { mutableStateOf(IntSize(1, 1)) }
    var focusIndicator by remember { mutableStateOf<Offset?>(null) }
    var shutterFlash by remember { mutableStateOf(false) }
    var shutterBounce by remember { mutableStateOf(false) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }

    // Lifecycle cleanup
    DisposableEffect(Unit) {
        locationRepository.start()
        onDispose {
            locationRepository.stop()
            shutterSoundPlayer.release()
        }
    }

    // Keep live timestamp ticking every second
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(overlayConfig, location) {
        cameraController.updateLiveOverlay(overlayConfig, location)
    }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(1600L)
            cameraController.clearStatus()
        }
    }

    LaunchedEffect(focusIndicator) {
        if (focusIndicator != null) {
            delay(900L)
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

    val physicalLensKey = requestedBackLens?.takeIf { !it.isLogicalZoom }?.cameraId
    LaunchedEffect(lensFacing, physicalLensKey, captureMode, selectedResolution, selectedFps, oisEnabled, eisEnabled) {
        cameraController.bind(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = lensFacing,
            selectedLens = requestedBackLens,
            mode = captureMode,
            resolution = selectedResolution,
            targetFps = selectedFps,
            oisEnabled = oisEnabled,
            eisEnabled = eisEnabled,
            flashOption = flashOption,
            proSettings = proSettings
        )
    }

    LaunchedEffect(proSettings) {
        cameraController.applyProSettings(
            pro = proSettings,
            ois = oisEnabled,
            eis = eisEnabled,
            fps = selectedFps
        )
    }

    LaunchedEffect(capabilities.supportedResolutions, capabilities.supportedFps) {
        if (capabilities.supportedResolutions.isNotEmpty() && selectedResolution !in capabilities.supportedResolutions) {
            selectedResolution = capabilities.supportedResolutions.first()
        }
        if (capabilities.supportedFps.isNotEmpty() && selectedFps !in capabilities.supportedFps) {
            selectedFps = capabilities.supportedFps.last()
        }
    }

    fun updateOverlay(newCfg: OverlayConfig) {
        overlayConfig = newCfg
        prefs.saveOverlayConfig(newCfg)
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
            .background(Color.Black)
    ) {
        // 1. Live Camera Viewfinder
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { previewSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusIndicator = offset
                        cameraController.focusAt(offset.x, offset.y)
                    }
                }
                .pointerInput(capabilities) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            cameraController.setZoomRatio(zoomRatio * zoom)
                        }
                    }
                }
        )

        // Instant tactile shutter flash
        AnimatedVisibility(
            visible = shutterFlash,
            enter = fadeIn(tween(40)),
            exit = fadeOut(tween(110))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.52f))
            )
        }

        // Optional 3x3 grid
        if (showGrid) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val color = Color.White.copy(alpha = 0.25f)
                val w = size.width
                val h = size.height
                drawLine(color, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f)
                drawLine(color, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.5f)
                drawLine(color, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f)
                drawLine(color, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.5f)
            }
        }

        // Animated liquid glass tap-to-focus ring
        AnimatedVisibility(
            visible = focusIndicator != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(240))
        ) {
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
                            borderAlpha = 0.85f,
                            borderWidth = 1.8.dp,
                            accentGlow = Color(0xFFFFD60A)
                        )
                )
            }
        }

        // 2. Floating Liquid Glass Top Control Bar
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
                    .liquidGlass(
                        shape = RoundedCornerShape(24.dp),
                        tintColor = Color(0xFF10141E),
                        tintAlpha = 0.36f,
                        sheenAlpha = 0.20f,
                        borderAlpha = 0.42f,
                        borderWidth = 1.dp
                    )
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val resList = capabilities.supportedResolutions
                TopGlassChip(
                    label = selectedResolution.shortLabel,
                    highlighted = selectedResolution == VideoResolution.UHD_8K ||
                        selectedResolution == VideoResolution.UHD_4K
                ) {
                    val idx = resList.indexOf(selectedResolution)
                    selectedResolution = resList[(idx + 1) % resList.size]
                }

                val fpsList = capabilities.supportedFps
                TopGlassChip(
                    label = "${selectedFps.label} FPS",
                    highlighted = selectedFps == TargetFps.FPS_60 ||
                        selectedFps == TargetFps.FPS_120
                ) {
                    val idx = fpsList.indexOf(selectedFps)
                    selectedFps = fpsList[(idx + 1) % fpsList.size]
                }

                TopGlassChip(
                    label = if (capabilities.supportsOis) {
                        if (oisEnabled) "OIS ON" else "OIS OFF"
                    } else "OIS N/A",
                    highlighted = oisEnabled && capabilities.supportsOis
                ) {
                    if (capabilities.supportsOis) oisEnabled = !oisEnabled
                }

                TopGlassChip(
                    label = if (eisEnabled) "STAB ON" else "STAB OFF",
                    highlighted = eisEnabled
                ) {
                    eisEnabled = !eisEnabled
                }

                TopGlassChip(
                    label = "PRO",
                    highlighted = proSettings.enabled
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
                        .size(34.dp)
                        .liquidGlassCircle(
                            tintAlpha = 0.30f,
                            sheenAlpha = 0.22f,
                            borderAlpha = if (flashOption == FlashOption.OFF) 0.34f else 0.72f,
                            accentGlow = if (flashOption == FlashOption.OFF) null else Color(0xFFFFD60A)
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
                        tint = if (flashOption == FlashOption.OFF) Color.White else Color(0xFFFFD60A),
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { showSettingsDialog = true },
                    modifier = Modifier
                        .size(34.dp)
                        .liquidGlassCircle(tintAlpha = 0.30f, sheenAlpha = 0.22f, borderAlpha = 0.36f)
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Pulsing Liquid Glass recording pill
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
                        .liquidGlass(
                            shape = RoundedCornerShape(18.dp),
                            tintColor = Color(0xFFE53935),
                            tintAlpha = 0.72f,
                            sheenAlpha = 0.22f,
                            borderAlpha = 0.55f
                        )
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(recordPulse.value)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    Text(
                        text = String.format("%02d:%02d  •  %s %s", mm, ss, selectedResolution.shortLabel, selectedFps.label),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Floating status toast pill
            AnimatedVisibility(
                visible = statusMessage != null,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .liquidGlass(
                            shape = RoundedCornerShape(18.dp),
                            tintColor = Color(0xFF10141E),
                            tintAlpha = 0.52f,
                            sheenAlpha = 0.20f,
                            borderAlpha = 0.42f
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(statusMessage ?: "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // 3. Draggable Liquid Glass GPS Card (Blur ON/OFF supported!)
        val cardAlignment = when (overlayConfig.position) {
            OverlayPosition.TOP_LEFT -> Alignment.TopStart
            OverlayPosition.TOP_CENTER -> Alignment.TopCenter
            OverlayPosition.TOP_RIGHT -> Alignment.TopEnd
            OverlayPosition.BOTTOM_LEFT -> Alignment.BottomStart
            OverlayPosition.BOTTOM_CENTER -> Alignment.BottomCenter
            OverlayPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        }

        val topCardPad = if (overlayConfig.position.name.startsWith("TOP")) 108.dp else 0.dp
        val bottomCardPad = if (overlayConfig.position.name.startsWith("BOTTOM")) {
            if (proSettings.enabled) 295.dp else 212.dp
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
                            updateOverlay(
                                overlayConfig.copy(
                                    offsetXFraction = (overlayConfig.offsetXFraction + dx).coerceIn(-0.45f, 0.45f),
                                    offsetYFraction = (overlayConfig.offsetYFraction + dy).coerceIn(-0.55f, 0.35f)
                                )
                            )
                        }
                    }
                    .clickable { showEditorSheet = true }
            ) {
                LiquidGlassCard(
                    config = overlayConfig,
                    location = location,
                    timestampMillis = nowMillis
                )
            }
        }

        // 4. Floating Liquid Glass Bottom Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Smooth Pro Mode bar reveal
            AnimatedVisibility(
                visible = proSettings.enabled,
                enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(140)) + shrinkVertically()
            ) {
                ProControlBar(
                    pro = proSettings,
                    capabilities = capabilities,
                    onChange = { proSettings = it }
                )
            }

            // Floating Liquid Glass lens switcher (UW / 1× / TELE)
            if (lensFacing == CameraSelector.LENS_FACING_BACK && capabilities.backLenses.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .liquidGlass(
                            shape = RoundedCornerShape(22.dp),
                            tintColor = Color(0xFF10141E),
                            tintAlpha = 0.40f,
                            sheenAlpha = 0.22f,
                            borderAlpha = 0.40f
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    capabilities.backLenses.forEach { lens ->
                        val isActive = if (selectedBackLens != null) {
                            selectedBackLens?.cameraId == lens.cameraId && selectedBackLens?.label == lens.label
                        } else {
                            abs(zoomRatio - lens.targetZoomRatio) < 0.25f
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
                                .scale(pillScale)
                                .liquidGlass(
                                    shape = CircleShape,
                                    tintColor = if (isActive) Color.White else Color.Transparent,
                                    tintAlpha = if (isActive) 0.24f else 0f,
                                    sheenAlpha = if (isActive) 0.24f else 0f,
                                    borderAlpha = if (isActive) 0.65f else 0f,
                                    accentGlow = if (isActive) Color(0xFFFFD60A) else null
                                )
                                .clickable(enabled = !isRecording) {
                                    requestedBackLens = lens
                                    cameraController.switchBackLensIfLogical(lens)
                                }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isActive) displayLabel else lens.label,
                                color = if (isActive) Color(0xFFFFD60A) else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Floating Liquid Glass mode capsule + main dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .liquidGlass(
                        shape = RoundedCornerShape(30.dp),
                        tintColor = Color(0xFF10141E),
                        tintAlpha = 0.36f,
                        sheenAlpha = 0.18f,
                        borderAlpha = 0.42f,
                        borderWidth = 1.1.dp
                    )
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CaptureMode.entries.forEach { mode ->
                        val selected = captureMode == mode
                        val textColor by animateColorAsState(
                            targetValue = if (selected) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.68f),
                            label = "modeColor"
                        )
                        Box(
                            modifier = Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(14.dp),
                                    tintColor = if (selected) Color(0xFFFFD60A) else Color.Transparent,
                                    tintAlpha = if (selected) 0.18f else 0f,
                                    sheenAlpha = if (selected) 0.18f else 0f,
                                    borderAlpha = if (selected) 0.55f else 0f
                                )
                                .clickable(enabled = !isRecording) { captureMode = mode }
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = mode.name,
                                color = textColor,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Gallery
                    IconButton(
                        onClick = {
                            val intent = if (lastCapturedUri != null) {
                                Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(
                                        lastCapturedUri,
                                        if (captureMode == CaptureMode.VIDEO) "video/*" else "image/*"
                                    )
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            } else {
                                Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
                            }
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlassCircle(tintAlpha = 0.28f, sheenAlpha = 0.22f, borderAlpha = 0.42f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = "Gallery", tint = Color.White)
                    }

                    // Edit GPS Card
                    IconButton(
                        onClick = { showEditorSheet = true },
                        modifier = Modifier
                            .size(46.dp)
                            .liquidGlassCircle(
                                tintAlpha = 0.28f,
                                sheenAlpha = 0.24f,
                                borderAlpha = 0.55f,
                                accentGlow = Color(0xFFFFD60A)
                            )
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = "Edit GPS Card", tint = Color(0xFFFFD60A))
                    }

                    // Spring-animated Liquid Glass Shutter / Record button
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .scale(shutterScale)
                            .liquidGlassCircle(
                                tintAlpha = 0.14f,
                                sheenAlpha = 0.28f,
                                borderAlpha = 0.85f,
                                accentGlow = if (captureMode == CaptureMode.VIDEO) Color(0xFFFF453A) else Color.White
                            )
                            .clickable {
                                shutterBounce = true
                                shutterSoundPlayer.play(selectedShutterSound)
                                if (captureMode == CaptureMode.PHOTO) {
                                    cameraController.capturePhoto(
                                        config = overlayConfig,
                                        location = location,
                                        onShutterTriggered = { shutterFlash = true }
                                    )
                                } else {
                                    cameraController.toggleVideoRecording(
                                        location = location,
                                        recordAudio = recordAudio && hasAudioPermission
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val innerColor by animateColorAsState(
                            targetValue = if (captureMode == CaptureMode.VIDEO) Color(0xFFFF3B30) else Color.White,
                            label = "shutterInnerColor"
                        )
                        val innerShape = if (isRecording) RoundedCornerShape(9.dp) else CircleShape
                        val innerSize = if (isRecording) 28.dp else 58.dp
                        Box(
                            modifier = Modifier
                                .size(innerSize)
                                .clip(innerShape)
                                .background(innerColor)
                        )
                    }

                    // Quick Blur ON/OFF toggle right in the dock!
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .liquidGlassCircle(
                                tintAlpha = if (overlayConfig.blurEnabled) 0.36f else 0.24f,
                                sheenAlpha = 0.24f,
                                borderAlpha = if (overlayConfig.blurEnabled) 0.72f else 0.36f,
                                accentGlow = if (overlayConfig.blurEnabled) Color(0xFF64D2FF) else null
                            )
                            .clickable { updateOverlay(overlayConfig.copy(blurEnabled = !overlayConfig.blurEnabled)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (overlayConfig.blurEnabled) "BLUR\nON" else "BLUR\nOFF",
                            color = if (overlayConfig.blurEnabled) Color(0xFF64D2FF) else Color.White.copy(alpha = 0.85f),
                            fontSize = 8.5.sp,
                            lineHeight = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Switch Camera
                    IconButton(
                        enabled = !isRecording,
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else {
                                CameraSelector.LENS_FACING_BACK
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlassCircle(tintAlpha = 0.28f, sheenAlpha = 0.22f, borderAlpha = 0.42f)
                    ) {
                        Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
                    }
                }
            }
        }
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
            selectedShutterSound = selectedShutterSound,
            location = location,
            hardwareSummary = capabilities.hardwareSummary,
            onSaveMapsApiKey = {
                prefs.setMapsApiKey(it)
                locationRepository.forceRefreshAddress()
            },
            onToggleAudio = { recordAudio = it },
            onToggleGrid = { showGrid = it },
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
private fun TopGlassChip(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (highlighted) Color(0xFFFFD60A) else Color.White,
        label = "chipTint"
    )
    val textColor by animateColorAsState(
        targetValue = if (highlighted) Color.Black else Color.White,
        label = "chipText"
    )
    Box(
        modifier = Modifier
            .liquidGlass(
                shape = RoundedCornerShape(15.dp),
                tintColor = bgColor,
                tintAlpha = if (highlighted) 0.88f else 0.12f,
                sheenAlpha = 0.20f,
                borderAlpha = if (highlighted) 0.72f else 0.34f
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
