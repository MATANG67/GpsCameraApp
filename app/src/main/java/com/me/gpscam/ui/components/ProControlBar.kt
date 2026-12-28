package com.me.gpscam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.me.gpscam.model.CameraCapabilities
import com.me.gpscam.model.ProControlTab
import com.me.gpscam.model.ProSettings
import com.me.gpscam.model.WhiteBalanceOption
import kotlin.math.roundToInt

private val ShutterPresetsNs = listOf(
    250_000L,      // 1/4000
    500_000L,      // 1/2000
    1_000_000L,    // 1/1000
    2_000_000L,    // 1/500
    4_000_000L,    // 1/250
    8_000_000L,    // 1/125
    16_666_666L,   // 1/60
    33_333_333L,   // 1/30
    66_666_666L,   // 1/15
    125_000_000L,  // 1/8
    250_000_000L,  // 1/4
    500_000_000L,  // 1/2
    1_000_000_000L // 1s
)

@Composable
fun ProControlBar(
    pro: ProSettings,
    capabilities: CameraCapabilities,
    histogramData: com.me.gpscam.model.HistogramData,
    onChange: (ProSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(ProControlTab.ISO) }
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .liquidGlass(
                shape = shape,
                tintColor = Color(0xFF10141E),
                tintAlpha = 0.44f,
                sheenAlpha = 0.22f,
                borderAlpha = 0.48f,
                borderWidth = 1.1.dp
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (pro.showHistogram) {
            HistogramView(data = histogramData)
            Spacer(Modifier.height(6.dp))
        }

        // Active parameter slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (selectedTab) {
                ProControlTab.ISO -> {
                    AutoChip(active = pro.autoIso) {
                        onChange(pro.copy(autoIso = !pro.autoIso))
                    }
                    Slider(
                        value = pro.iso.toFloat(),
                        onValueChange = {
                            onChange(pro.copy(autoIso = false, iso = it.roundToInt()))
                        },
                        valueRange = capabilities.isoRange.first.toFloat()..capabilities.isoRange.last.toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = proSliderColors()
                    )
                    Text(
                        text = if (pro.autoIso) "AUTO" else "${pro.iso}",
                        color = Color(0xFFFFD60A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                ProControlTab.SHUTTER -> {
                    AutoChip(active = pro.autoShutter) {
                        onChange(pro.copy(autoShutter = !pro.autoShutter))
                    }
                    val validShutters = ShutterPresetsNs.filter {
                        it in capabilities.exposureTimeRangeNs
                    }.ifEmpty { listOf(16_666_666L) }
                    val currentIdx = validShutters.indexOfFirst { it >= pro.shutterNs }
                        .takeIf { it >= 0 } ?: 0
                    Slider(
                        value = currentIdx.toFloat(),
                        onValueChange = {
                            val idx = it.roundToInt().coerceIn(0, validShutters.lastIndex)
                            onChange(pro.copy(autoShutter = false, shutterNs = validShutters[idx]))
                        },
                        valueRange = 0f..validShutters.lastIndex.toFloat().coerceAtLeast(1f),
                        modifier = Modifier.weight(1f),
                        colors = proSliderColors()
                    )
                    Text(
                        text = pro.shutterLabel(),
                        color = Color(0xFFFFD60A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                ProControlTab.FOCUS -> {
                    AutoChip(active = pro.autoFocus) {
                        onChange(pro.copy(autoFocus = !pro.autoFocus))
                    }
                    val maxDist = capabilities.minFocusDistance.coerceAtLeast(1f)
                    Slider(
                        value = pro.focusDistance.coerceIn(0f, maxDist),
                        onValueChange = {
                            onChange(pro.copy(autoFocus = false, focusDistance = it))
                        },
                        valueRange = 0f..maxDist,
                        modifier = Modifier.weight(1f),
                        colors = proSliderColors()
                    )
                    Text(
                        text = if (pro.autoFocus) "AF" else String.format("%.1fd", pro.focusDistance),
                        color = Color(0xFFFFD60A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                ProControlTab.WB -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WhiteBalanceOption.entries.forEach { opt ->
                            val selected = pro.whiteBalance == opt
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.12f))
                                    .clickable { onChange(pro.copy(whiteBalance = opt)) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = opt.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.Black else Color.White
                                )
                            }
                        }
                    }
                }

                ProControlTab.EV -> {
                    AutoChip(active = pro.evIndex == 0) {
                        onChange(pro.copy(evIndex = 0, autoIso = true, autoShutter = true))
                    }
                    Slider(
                        value = pro.evIndex.toFloat(),
                        onValueChange = {
                            onChange(pro.copy(evIndex = it.roundToInt(), autoIso = true, autoShutter = true))
                        },
                        valueRange = capabilities.evRange.first.toFloat()..capabilities.evRange.last.toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = proSliderColors()
                    )
                    val evValue = pro.evIndex * capabilities.evStep
                    Text(
                        text = String.format("%+.1f", evValue),
                        color = Color(0xFFFFD60A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Tab chips + RAW toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProControlTab.entries.forEach { tab ->
                val active = selectedTab == tab
                val value = when (tab) {
                    ProControlTab.ISO -> if (pro.autoIso) "A" else "${pro.iso}"
                    ProControlTab.SHUTTER -> if (pro.autoShutter) "A" else pro.shutterLabel()
                    ProControlTab.FOCUS -> if (pro.autoFocus) "AF" else "MF"
                    ProControlTab.WB -> pro.whiteBalance.label
                    ProControlTab.EV -> String.format("%+.1f", pro.evIndex * capabilities.evStep)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { selectedTab = tab }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = value,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // RAW DNG toggle chip (hardware-detected)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        when {
                            !capabilities.supportsRaw -> Color.White.copy(alpha = 0.05f)
                            pro.rawEnabled -> Color(0xFFFFD60A)
                            else -> Color.White.copy(alpha = 0.12f)
                        }
                    )
                    .clickable(enabled = capabilities.supportsRaw) {
                        onChange(pro.copy(rawEnabled = !pro.rawEnabled))
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "RAW",
                    color = when {
                        !capabilities.supportsRaw -> Color.White.copy(alpha = 0.35f)
                        pro.rawEnabled -> Color.Black
                        else -> Color.White
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (capabilities.supportsRaw) {
                        if (pro.rawEnabled) "DNG" else "OFF"
                    } else "N/A",
                    color = when {
                        !capabilities.supportsRaw -> Color.White.copy(alpha = 0.35f)
                        pro.rawEnabled -> Color.Black
                        else -> Color.White.copy(alpha = 0.8f)
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun AutoChip(active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = "A",
            color = if (active) Color.Black else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun proSliderColors() = SliderDefaults.colors(
    thumbColor = Color(0xFFFFD60A),
    activeTrackColor = Color(0xFFFFD60A),
    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
)
