package com.me.gpscam

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.me.gpscam.camera.GpsCameraController
import com.me.gpscam.data.OverlayPrefs
import com.me.gpscam.location.GpsLocationRepository
import com.me.gpscam.ui.CameraScreen
import com.me.gpscam.ui.theme.GpsCamTheme

class MainActivity : ComponentActivity() {
    private lateinit var prefs: OverlayPrefs
    private lateinit var locationRepository: GpsLocationRepository
    private lateinit var cameraController: GpsCameraController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefs = OverlayPrefs(applicationContext)
        locationRepository = GpsLocationRepository(applicationContext) { prefs.getMapsApiKey() }
        cameraController = GpsCameraController(applicationContext)
        runCatching {
            com.me.gpscam.overlay.GpsCardRenderer.vibesTypeface =
                androidx.core.content.res.ResourcesCompat.getFont(this, R.font.vibes)
        }
        runCatching {
            com.me.gpscam.overlay.GpsCardRenderer.striperTypeface =
                androidx.core.content.res.ResourcesCompat.getFont(this, R.font.striper)
        }
        runCatching {
            com.me.gpscam.overlay.GpsCardRenderer.verminVibesTypeface =
                androidx.core.content.res.ResourcesCompat.getFont(this, R.font.vermin_vibes)
        }
        runCatching {
            com.me.gpscam.overlay.GpsCardRenderer.harryPTypeface =
                androidx.core.content.res.ResourcesCompat.getFont(this, R.font.harry_p)
        }

        setContent {
            GpsCamTheme {
                var cameraGranted by remember {
                    mutableStateOf(hasPermission(Manifest.permission.CAMERA))
                }
                var locationGranted by remember {
                    mutableStateOf(
                        hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                }
                var audioGranted by remember {
                    mutableStateOf(hasPermission(Manifest.permission.RECORD_AUDIO))
                }

                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    cameraGranted = results[Manifest.permission.CAMERA] == true ||
                        hasPermission(Manifest.permission.CAMERA)
                    locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                        results[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                        hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                        hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                    audioGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
                        hasPermission(Manifest.permission.RECORD_AUDIO)
                }

                val requestAll = {
                    val perms = buildList {
                        add(Manifest.permission.CAMERA)
                        add(Manifest.permission.RECORD_AUDIO)
                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.P) {
                            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }.toTypedArray()
                    launcher.launch(perms)
                }

                LaunchedEffect(Unit) {
                    if (!cameraGranted || !locationGranted) {
                        requestAll()
                    }
                }

                if (cameraGranted) {
                    CameraScreen(
                        hasAudioPermission = audioGranted,
                        hasLocationPermission = locationGranted,
                        prefs = prefs,
                        locationRepository = locationRepository,
                        cameraController = cameraController
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0E0B09))
                            .padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "GPYES CAMRA needs Camera & Location access",
                            color = Color(0xFFE6C068),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Grant Camera, Microphone, and GPS permissions to capture 4K 60fps photos & videos with live location tags.",
                            color = Color(0xFFF5ECE0).copy(alpha = 0.78f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(22.dp))
                        Button(
                            onClick = requestAll,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFE6C068),
                                contentColor = Color(0xFF1A1511)
                            )
                        ) {
                            Text("Allow Permissions", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        locationRepository.stop()
        cameraController.release()
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
