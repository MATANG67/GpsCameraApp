package com.me.gpscam.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.me.gpscam.audio.ShutterSound
import com.me.gpscam.model.AspectRatioOption
import com.me.gpscam.model.GpsLocationData

@Composable
fun SettingsDialog(
    initialMapsApiKey: String,
    recordAudio: Boolean,
    showGrid: Boolean,
    selectedAspectRatio: AspectRatioOption,
    selectedTimer: com.me.gpscam.model.TimerOption,
    autoTrackingEnabled: Boolean,
    selfieHelperEnabled: Boolean,
    showHistogram: Boolean,
    selectedShutterSound: ShutterSound,
    location: GpsLocationData,
    hardwareSummary: String,
    surfaceLuma: Float = 0.25f,
    onSaveMapsApiKey: (String) -> Unit,
    onToggleAudio: (Boolean) -> Unit,
    onToggleGrid: (Boolean) -> Unit,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onSelectTimer: (com.me.gpscam.model.TimerOption) -> Unit,
    onToggleAutoTracking: (Boolean) -> Unit,
    onToggleSelfieHelper: (Boolean) -> Unit,
    onToggleHistogram: (Boolean) -> Unit,
    onSelectShutterSound: (ShutterSound) -> Unit,
    onTestShutterSound: (ShutterSound) -> Unit,
    onRefreshGps: () -> Unit,
    onDismiss: () -> Unit
) {
    var apiKey by remember { mutableStateOf(initialMapsApiKey) }
    val context = LocalContext.current
    val panelAlpha = (0.91f + surfaceLuma * 0.07f).coerceIn(0.90f, 0.98f)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1511).copy(alpha = panelAlpha),
        titleContentColor = Color(0xFFF5ECE0),
        textContentColor = Color(0xFFF5ECE0),
        shape = RoundedCornerShape(24.dp),
        title = { Text("GPYES CAMRA Settings", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Address source: ${location.source}",
                    color = Color(0xFF7FD1AE),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (hardwareSummary.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(
                                shape = RoundedCornerShape(14.dp),
                                tintColor = Color(0xFFE6C068),
                                tintAlpha = 0.08f,
                                sheenAlpha = 0.12f,
                                borderAlpha = 0.28f
                            )
                            .padding(10.dp)
                    ) {
                        Text(
                            text = hardwareSummary,
                            color = Color(0xFFE6C068).copy(alpha = 0.95f),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        )
                    }
                }

                // Aspect Ratio selector (16:9, 9:16, 4:3, Open Gate)
                Text(
                    text = "Aspect Ratio",
                    color = Color(0xFFF5ECE0).copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AspectRatioOption.entries.forEach { ratio ->
                        val active = ratio == selectedAspectRatio
                        Box(
                            modifier = Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(12.dp),
                                    tintColor = if (active) Color(0xFFE6C068) else Color.White,
                                    tintAlpha = if (active) 0.88f else 0.10f,
                                    sheenAlpha = 0.18f,
                                    borderAlpha = if (active) 0.7f else 0.28f
                                )
                                .clickable { onSelectAspectRatio(ratio) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = ratio.label,
                                color = if (active) Color.Black else Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Self-Timer selector (OFF / 3s / 5s / 10s)
                Text(
                    text = "Self-Timer",
                    color = Color(0xFFF5ECE0).copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.me.gpscam.model.TimerOption.entries.forEach { opt ->
                        val active = opt == selectedTimer
                        Box(
                            modifier = Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(12.dp),
                                    tintColor = if (active) Color(0xFFE6C068) else Color.White,
                                    tintAlpha = if (active) 0.88f else 0.10f,
                                    sheenAlpha = 0.18f,
                                    borderAlpha = if (active) 0.7f else 0.28f
                                )
                                .clickable { onSelectTimer(opt) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = opt.label,
                                color = if (active) Color.Black else Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Shutter Sound selector
                Text(
                    text = "Shutter Sound (tap to preview)",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ShutterSound.entries.forEach { sound ->
                        val active = sound == selectedShutterSound
                        Box(
                            modifier = Modifier
                                .liquidGlass(
                                    shape = RoundedCornerShape(12.dp),
                                    tintColor = if (active) Color(0xFFE6C068) else Color.White,
                                    tintAlpha = if (active) 0.88f else 0.10f,
                                    sheenAlpha = 0.18f,
                                    borderAlpha = if (active) 0.7f else 0.28f
                                )
                                .clickable {
                                    onSelectShutterSound(sound)
                                    onTestShutterSound(sound)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = sound.label,
                                color = if (active) Color.Black else Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                SettingSwitch("Auto Tracking & AF Lock (Photo & Video)", autoTrackingEnabled, onToggleAutoTracking)
                SettingSwitch("Selfie Helper (Auto-Size Box)", selfieHelperEnabled, onToggleSelfieHelper)
                SettingSwitch("Histogram in Pro Mode", showHistogram, onToggleHistogram)
                SettingSwitch("Record Video Audio", recordAudio, onToggleAudio)
                SettingSwitch("Composition Grid (3×3)", showGrid, onToggleGrid)

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    singleLine = true,
                    label = { Text("Google Maps Geocoding API Key") },
                    placeholder = { Text("Optional — uses GPS Geocoder if blank") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFE6C068),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRefreshGps,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Refresh GPS", fontSize = 12.sp)
                    }

                    if (location.hasFix) {
                        Button(
                            onClick = {
                                val uri = Uri.parse(
                                    "geo:${location.latitude},${location.longitude}?q=${location.latitude},${location.longitude}"
                                )
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF64D2FF).copy(alpha = 0.25f),
                                contentColor = Color(0xFF64D2FF)
                            )
                        ) {
                            Text("Open Maps", fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveMapsApiKey(apiKey)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE6C068),
                    contentColor = Color.Black
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.8f))
            }
        }
    )
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 12.5.sp)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = Color(0xFFE6C068)
            )
        )
    }
}
