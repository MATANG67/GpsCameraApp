package com.me.gpscam.ui

import android.content.Intent
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.draw.clip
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
import com.me.gpscam.camera.GpsCameraController
import com.me.gpscam.data.OverlayPrefs
import com.me.gpscam.location.GpsLocationRepository
import com.me.gpscam.model.CameraLens
import com.me.gpscam.model.CaptureMode
import com.me.gpscam.model.FlashOption
import com.me.gpscam.model.LensType
import com.me.gpscam.model.OverlayPosition
import com.me.gpscam.model.ProSettings
import com.me.gpscam.model.TargetFps
import com.me.gpscam.model.VideoResolution
import com.me.gpscam.ui.components.LiquidGlassCard
import com.me.gpscam.ui.components.OverlayEditorSheet
import com.me.gpscam.ui.components.ProControlBar
import com.me.gpscam.ui.components.SettingsDialog
import kotlinx.coroutines.delay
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

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }

    // Start/stop live GPS updates
    DisposableEffect(Unit) {
        locationRepository.start()
        onDispose { locationRepository.stop() }
    }

    // Keep live timestamp ticking every second
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    // Feed live overlay config & GPS into video OverlayEffect
    LaunchedEffect(overlayConfig, location) {
        cameraController.updateLiveOverlay(overlayConfig, location)
    }

    // Auto-clear toast/status banner
    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(1600L)
            cameraController.clearStatus()
        }
    }

    // Auto-hide focus ring
    LaunchedEffect(focusIndicator) {
        if (focusIndicator != null) {
            delay(900L)
            focusIndicator = null
        }
    }

    // Instant tactile shutter flash
    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(110L)
            shutterFlash = false
        }
    }

    // Bind camera whenever structural session settings or physical back lens ID change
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

    // Apply Pro Mode changes live without restarting the camera session (zero lag)
    LaunchedEffect(proSettings) {
        cameraController.applyProSettings(
            pro = proSettings,
            ois = oisEnabled,
            eis = eisEnabled,
            fps = selectedFps
        )
    }

    // Keep top-bar resolution & FPS synced to what the active lens actually supports
    LaunchedEffect(capabilities.supportedResolutions, capabilities.supportedFps) {
        if (capabilities.supportedResolutions.isNotEmpty() && selectedResolution !in capabilities.supportedResolutions) {
            selectedResolution = capabilities.supportedResolutions.first()
        }
        if (capabilities.supportedFps.isNotEmpty() && selectedFps !in capabilities.supportedFps) {
            selectedFps = capabilities.supportedFps.last()
        }
    }

    fun updateOverlay(newCfg: com.me.gpscam.model.OverlayConfig) {
        overlayConfig = newCfg
        prefs.saveOverlayConfig(newCfg)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live Camera Viewfinder with Tap-to-Focus and Pinch-to-Zoom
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

        // Instant tactile shutter flash feedback
        AnimatedVisibility(visible = shutterFlash, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.55f))
            )
        }

        // Optional 3x3 Rule-of-Thirds Grid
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

        // Tap-to-focus ring
        focusIndicator?.let { pos ->
            Box(
                modifier = Modifier
                    .offset { IntOffset((pos.x - 36).roundToInt(), (pos.y - 36).roundToInt()) }
                    .size(72.dp)
                    .border(1.8.dp, Color(0xFFFFD60A), RoundedCornerShape(10.dp))
            )
        }

        // 2. Top Controls Bar (Resolution, FPS, OIS, EIS, Flash, Settings)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 8.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Resolution switcher chip
                val resList = capabilities.supportedResolutions
                TopGlassChip(
                    label = selectedResolution.shortLabel,
                    highlighted = selectedResolution == VideoResolution.UHD_4K
                ) {
                    val idx = resList.indexOf(selectedResolution)
                    selectedResolution = resList[(idx + 1) % resList.size]
                }

                // FPS switcher chip
                val fpsList = capabilities.supportedFps
                TopGlassChip(
                    label = "${selectedFps.label} FPS",
                    highlighted = selectedFps == TargetFps.FPS_60
                ) {
                    val idx = fpsList.indexOf(selectedFps)
                    selectedFps = fpsList[(idx + 1) % fpsList.size]
                }

                // OIS toggle chip
                TopGlassChip(
                    label = if (capabilities.supportsOis) {
                        if (oisEnabled) "OIS ON" else "OIS OFF"
                    } else "OIS N/A",
                    highlighted = oisEnabled && capabilities.supportsOis
                ) {
                    if (capabilities.supportsOis) oisEnabled = !oisEnabled
                }

                // EIS / Inbuilt Photo-Video Stabilization toggle
                TopGlassChip(
                    label = if (eisEnabled) "STAB ON" else "STAB OFF",
                    highlighted = eisEnabled
                ) {
                    eisEnabled = !eisEnabled
                }

                // Pro Mode toggle chip
                TopGlassChip(
                    label = "PRO",
                    highlighted = proSettings.enabled
                ) {
                    proSettings = proSettings.copy(enabled = !proSettings.enabled)
                }

                // Flash button
                IconButton(
                    onClick = {
                        val all = FlashOption.entries
                        flashOption = all[(all.indexOf(flashOption) + 1) % all.size]
                        cameraController.setFlash(flashOption)
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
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

                // Settings button
                IconButton(
                    onClick = { showSettingsDialog = true },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Recording indicator
            AnimatedVisibility(visible = isRecording, enter = fadeIn(), exit = fadeOut()) {
                val mm = recordingSeconds / 60
                val ss = recordingSeconds % 60
                Row(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFE53935).copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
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

            // Status toast pill
            AnimatedVisibility(visible = statusMessage != null, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(statusMessage ?: "", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        // 3. Draggable Liquid Glass GPS Card (NO BLUR)
        val cardAlignment = when (overlayConfig.position) {
            OverlayPosition.TOP_LEFT -> Alignment.TopStart
            OverlayPosition.TOP_CENTER -> Alignment.TopCenter
            OverlayPosition.TOP_RIGHT -> Alignment.TopEnd
            OverlayPosition.BOTTOM_LEFT -> Alignment.BottomStart
            OverlayPosition.BOTTOM_CENTER -> Alignment.BottomCenter
            OverlayPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        }

        val topCardPad = if (overlayConfig.position.name.startsWith("TOP")) 104.dp else 0.dp
        val bottomCardPad = if (overlayConfig.position.name.startsWith("BOTTOM")) {
            if (proSettings.enabled) 270.dp else 188.dp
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

        // 4. Bottom Dock: Zoom Pills + Pro Bar + Mode Toggle + Shutter Row
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Pro mode bar
            AnimatedVisibility(visible = proSettings.enabled) {
                ProControlBar(
                    pro = proSettings,
                    capabilities = capabilities,
                    onChange = { proSettings = it }
                )
            }

            // Ultra-Wide / Wide / Telephoto lens switcher pills
            if (lensFacing == CameraSelector.LENS_FACING_BACK && capabilities.backLenses.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.50f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    capabilities.backLenses.forEach { lens ->
                        val isActive = if (selectedBackLens != null) {
                            selectedBackLens?.cameraId == lens.cameraId && selectedBackLens?.label == lens.label
                        } else {
                            kotlin.math.abs(zoomRatio - lens.targetZoomRatio) < 0.25f
                        }
                        val displayLabel = when (lens.type) {
                            LensType.ULTRA_WIDE -> "${lens.label} UW"
                            LensType.TELEPHOTO -> "${lens.label} TELE"
                            else -> lens.label
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isActive) Color.White.copy(alpha = 0.26f) else Color.Transparent)
                                .clickable(enabled = !isRecording) {
                                    requestedBackLens = lens
                                    cameraController.switchBackLensIfLogical(lens)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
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

            // PHOTO / VIDEO mode switcher
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                CaptureMode.entries.forEach { mode ->
                    val selected = captureMode == mode
                    Text(
                        text = mode.name,
                        color = if (selected) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clickable(enabled = !isRecording) { captureMode = mode }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            // Main shutter row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery / Last capture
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
                            Intent(Intent.ACTION_VIEW).apply {
                                type = "image/*"
                            }
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Gallery", tint = Color.White)
                }

                // Edit GPS Card button
                IconButton(
                    onClick = { showEditorSheet = true },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Edit GPS Card", tint = Color(0xFFFFD60A))
                }

                // Shutter / Record button
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .border(3.5.dp, Color.White, CircleShape)
                        .clickable {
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
                    val innerColor = when {
                        captureMode == CaptureMode.VIDEO -> Color(0xFFE53935)
                        else -> Color.White
                    }
                    val innerShape = if (isRecording) RoundedCornerShape(8.dp) else CircleShape
                    val innerSize = if (isRecording) 28.dp else 58.dp
                    Box(
                        modifier = Modifier
                            .size(innerSize)
                            .clip(innerShape)
                            .background(innerColor)
                    )
                }

                Spacer(Modifier.size(44.dp))

                // Lens Flip button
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
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                ) {
                    Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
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
            location = location,
            hardwareSummary = capabilities.hardwareSummary,
            onSaveMapsApiKey = {
                prefs.setMapsApiKey(it)
                locationRepository.forceRefreshAddress()
            },
            onToggleAudio = { recordAudio = it },
            onToggleGrid = { showGrid = it },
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
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (highlighted) Color(0xFFFFD60A).copy(alpha = 0.9f)
                else Color.Black.copy(alpha = 0.48f)
            )
            .border(
                width = 1.dp,
                color = if (highlighted) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.24f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (highlighted) Color.Black else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
