package com.me.gpscam.ui.components

import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.me.gpscam.model.AltitudeUnit
import com.me.gpscam.model.CoordFormat
import com.me.gpscam.model.DefaultOverlayPresets
import com.me.gpscam.model.GpsLocationData
import com.me.gpscam.model.OverlayConfig
import com.me.gpscam.model.OverlayFontWeight
import com.me.gpscam.model.OverlayPosition
import com.me.gpscam.model.OverlayTextAlign
import kotlin.math.roundToInt

private val ColorSwatches = listOf(
    AndroidColor.WHITE,
    AndroidColor.BLACK,
    AndroidColor.rgb(18, 22, 30),
    AndroidColor.rgb(20, 48, 72),
    AndroidColor.rgb(18, 56, 46),
    AndroidColor.rgb(66, 24, 34),
    AndroidColor.rgb(255, 214, 10),
    AndroidColor.rgb(100, 210, 255),
    AndroidColor.rgb(191, 90, 242),
    AndroidColor.rgb(255, 69, 58),
    AndroidColor.rgb(48, 209, 88),
    AndroidColor.rgb(255, 159, 10)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverlayEditorSheet(
    config: OverlayConfig,
    location: GpsLocationData,
    timestampMillis: Long,
    onChange: (OverlayConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Style", "Layout", "Content")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF14171D),
        contentColor = Color.White,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Edit GPS Card",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onChange(OverlayConfig()) }) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Reset", tint = Color.White.copy(alpha = 0.8f))
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            // Live mini preview over a contrasting backdrop
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF28465E), Color(0xFF1B2430), Color(0xFF3E352B))
                        )
                    )
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                LiquidGlassCard(
                    config = config.copy(offsetXFraction = 0f, offsetYFraction = 0f),
                    location = if (location.hasFix) location else GpsLocationData(
                        latitude = 27.6668532,
                        longitude = 79.556122,
                        altitudeMeters = 80.5,
                        accuracyMeters = 3.2f,
                        city = "Mirzapur",
                        state = "Uttar Pradesh",
                        country = "India",
                        countryCode = "IN",
                        fullAddress = "MH94+98J, Dhai Rd, Mirzapur, Uttar Pradesh 242221, India"
                    ),
                    timestampMillis = timestampMillis
                )
            }

            Spacer(Modifier.height(12.dp))

            // Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { idx, title ->
                    val selected = activeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color(0xFFFFD60A) else Color.Transparent)
                            .clickable { activeTab = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (selected) Color.Black else Color.White.copy(alpha = 0.8f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    0 -> StyleTab(config = config, onChange = onChange)
                    1 -> LayoutTab(config = config, onChange = onChange)
                    2 -> ContentTab(config = config, onChange = onChange)
                }
            }
        }
    }
}

@Composable
private fun StyleTab(config: OverlayConfig, onChange: (OverlayConfig) -> Unit) {
    ToggleRow("Show GPS Card", config.visible) { onChange(config.copy(visible = it)) }

    ToggleRow("Box Blur Effect", config.blurEnabled) { onChange(config.copy(blurEnabled = it)) }
    if (config.blurEnabled) {
        SliderControl(
            label = "Blur Strength",
            value = config.blurRadiusDp,
            valueText = "${config.blurRadiusDp.roundToInt()} dp",
            range = 2f..60f
        ) { onChange(config.copy(blurRadiusDp = it)) }
    }

    SectionLabel("Text Effects")
    ChipRow(
        items = com.me.gpscam.model.TextEffect.entries,
        selected = config.textEffect,
        label = { it.label }
    ) { onChange(config.copy(textEffect = it)) }

    if (config.textEffect == com.me.gpscam.model.TextEffect.NEON ||
        config.textEffect == com.me.gpscam.model.TextEffect.GRADIENT ||
        config.textEffect == com.me.gpscam.model.TextEffect.ECHO
    ) {
        ColorPickerRow("Effect Color", config.textEffectColorArgb) {
            onChange(config.copy(textEffectColorArgb = it))
        }
    }

    SectionLabel("Liquid Glass Presets")
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DefaultOverlayPresets.forEach { preset ->
            Box(
                modifier = Modifier
                    .liquidGlass(
                        shape = RoundedCornerShape(12.dp),
                        tintColor = Color.White,
                        tintAlpha = 0.08f,
                        sheenAlpha = 0.16f,
                        borderAlpha = 0.35f
                    )
                    .clickable { onChange(preset.apply(config)) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(preset.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    SliderControl(
        label = "Block Opacity",
        value = config.blockOpacity,
        valueText = "${(config.blockOpacity * 100).roundToInt()}%",
        range = 0f..1f
    ) { onChange(config.copy(blockOpacity = it)) }

    SliderControl(
        label = "Text Opacity",
        value = config.textOpacity,
        valueText = "${(config.textOpacity * 100).roundToInt()}%",
        range = 0.1f..1f
    ) { onChange(config.copy(textOpacity = it)) }

    SliderControl(
        label = "Liquid Sheen",
        value = config.sheenOpacity,
        valueText = "${(config.sheenOpacity * 100).roundToInt()}%",
        range = 0f..0.45f
    ) { onChange(config.copy(sheenOpacity = it)) }

    SliderControl(
        label = "Border Opacity",
        value = config.borderOpacity,
        valueText = "${(config.borderOpacity * 100).roundToInt()}%",
        range = 0f..1f
    ) { onChange(config.copy(borderOpacity = it)) }

    SliderControl(
        label = "Border Width",
        value = config.borderWidthDp,
        valueText = String.format("%.1f dp", config.borderWidthDp),
        range = 0f..4f
    ) { onChange(config.copy(borderWidthDp = it)) }

    ColorPickerRow("Block Color", config.blockColorArgb) {
        onChange(config.copy(blockColorArgb = it))
    }

    ColorPickerRow("Text Color", config.textColorArgb) {
        onChange(config.copy(textColorArgb = it))
    }

    ColorPickerRow("Border Color", config.borderColorArgb) {
        onChange(config.copy(borderColorArgb = it))
    }
}

@Composable
private fun LayoutTab(config: OverlayConfig, onChange: (OverlayConfig) -> Unit) {
    SliderControl(
        label = "Corner Radius",
        value = config.cornerRadiusDp,
        valueText = "${config.cornerRadiusDp.roundToInt()} dp",
        range = 0f..28f
    ) { onChange(config.copy(cornerRadiusDp = it)) }

    SliderControl(
        label = "Box Width",
        value = config.boxWidthFraction,
        valueText = "${(config.boxWidthFraction * 100).roundToInt()}%",
        range = 0.50f..0.96f
    ) { onChange(config.copy(boxWidthFraction = it)) }

    SliderControl(
        label = "Inner Padding",
        value = config.paddingDp,
        valueText = "${config.paddingDp.roundToInt()} dp",
        range = 6f..26f
    ) { onChange(config.copy(paddingDp = it)) }

    SliderControl(
        label = "Font Size",
        value = config.fontSizeSp,
        valueText = String.format("%.1f sp", config.fontSizeSp),
        range = 8f..18f
    ) { onChange(config.copy(fontSizeSp = it)) }

    SliderControl(
        label = "Title Scale",
        value = config.headlineScale,
        valueText = String.format("%.2fx", config.headlineScale),
        range = 1.0f..1.8f
    ) { onChange(config.copy(headlineScale = it)) }

    SliderControl(
        label = "Line Spacing",
        value = config.lineSpacingMultiplier,
        valueText = String.format("%.2fx", config.lineSpacingMultiplier),
        range = 1.0f..1.8f
    ) { onChange(config.copy(lineSpacingMultiplier = it)) }

    SectionLabel("Font Style")
    ChipRow(
        items = com.me.gpscam.model.OverlayFontFamily.entries,
        selected = config.fontFamily,
        label = { it.label }
    ) { onChange(config.copy(fontFamily = it)) }

    SectionLabel("Font Weight")
    ChipRow(
        items = OverlayFontWeight.entries,
        selected = config.fontWeight,
        label = { it.label }
    ) { onChange(config.copy(fontWeight = it)) }

    SectionLabel("Text Alignment")
    ChipRow(
        items = OverlayTextAlign.entries,
        selected = config.textAlign,
        label = { it.label }
    ) { onChange(config.copy(textAlign = it)) }

    ToggleRow("Crisp Text Shadow", config.textShadowEnabled) {
        onChange(config.copy(textShadowEnabled = it))
    }

    SectionLabel("Position Preset")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ChipRow(
            items = listOf(OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER, OverlayPosition.TOP_RIGHT),
            selected = config.position,
            label = { it.label.replace("Top ", "Top ") }
        ) { onChange(config.copy(position = it, offsetXFraction = 0f, offsetYFraction = 0f)) }

        ChipRow(
            items = listOf(OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_CENTER, OverlayPosition.BOTTOM_RIGHT),
            selected = config.position,
            label = { it.label.replace("Bottom ", "Bot ") }
        ) { onChange(config.copy(position = it, offsetXFraction = 0f, offsetYFraction = 0f)) }
    }

    if (config.offsetXFraction != 0f || config.offsetYFraction != 0f) {
        TextButton(onClick = { onChange(config.copy(offsetXFraction = 0f, offsetYFraction = 0f)) }) {
            Text("Reset Drag Position", color = Color(0xFFFFD60A))
        }
    }
}

@Composable
private fun ContentTab(config: OverlayConfig, onChange: (OverlayConfig) -> Unit) {
    SectionLabel("Custom Note")
    OutlinedTextField(
        value = config.noteText,
        onValueChange = { onChange(config.copy(noteText = it)) },
        singleLine = true,
        label = { Text("Note text") },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Color(0xFFFFD60A),
            unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = Color(0xFFFFD60A)
        ),
        modifier = Modifier.fillMaxWidth()
    )

    ToggleRow("Show Note", config.showNote) { onChange(config.copy(showNote = it)) }
    ToggleRow("Show \"Note :\" Label", config.showNoteLabel) { onChange(config.copy(showNoteLabel = it)) }
    ToggleRow("Show City / Country Title", config.showHeadline) { onChange(config.copy(showHeadline = it)) }
    ToggleRow("Show Country Flag", config.showFlag) { onChange(config.copy(showFlag = it)) }
    ToggleRow("Show Full Address", config.showAddress) { onChange(config.copy(showAddress = it)) }
    ToggleRow("Show Coordinates", config.showCoordinates) { onChange(config.copy(showCoordinates = it)) }
    ToggleRow("Show Altitude", config.showAltitude) { onChange(config.copy(showAltitude = it)) }
    ToggleRow("Show GPS Accuracy (±m)", config.showAccuracy) { onChange(config.copy(showAccuracy = it)) }
    ToggleRow("Show Date & Time", config.showTimestamp) { onChange(config.copy(showTimestamp = it)) }

    SectionLabel("Coordinate Format")
    ChipRow(
        items = CoordFormat.entries,
        selected = config.coordFormat,
        label = { it.label }
    ) { onChange(config.copy(coordFormat = it)) }

    SectionLabel("Altitude Unit")
    ChipRow(
        items = AltitudeUnit.entries,
        selected = config.altitudeUnit,
        label = { "${it.label} (${it.suffix})" }
    ) { onChange(config.copy(altitudeUnit = it)) }

    ToggleRow("24-Hour Time", config.use24Hour) { onChange(config.copy(use24Hour = it)) }
    ToggleRow("Show Day of Week", config.showDayOfWeek) { onChange(config.copy(showDayOfWeek = it)) }
    ToggleRow("Show Timezone (GMT)", config.showTimezone) { onChange(config.copy(showTimezone = it)) }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.72f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SliderControl(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color.White, fontSize = 13.sp)
            Text(valueText, color = Color(0xFFFFD60A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFFFD60A),
                activeTrackColor = Color(0xFFFFD60A),
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            )
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = Color(0xFFFFD60A)
            )
        )
    }
}

@Composable
private fun ColorPickerRow(
    label: String,
    selectedColor: Int,
    onSelect: (Int) -> Unit
) {
    var hexInput by remember(selectedColor) {
        mutableStateOf(String.format("#%06X", 0xFFFFFF and selectedColor))
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel(label)
            Text(
                text = hexInput,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 11.sp
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ColorSwatches.forEach { argb ->
                val isSelected = (argb and 0xFFFFFF) == (selectedColor and 0xFFFFFF)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.35f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                )
            }
        }
        OutlinedTextField(
            value = hexInput,
            onValueChange = { raw ->
                hexInput = raw
                runCatching {
                    val cleaned = if (raw.startsWith("#")) raw else "#$raw"
                    if (cleaned.length == 7) {
                        onSelect(AndroidColor.parseColor(cleaned))
                    }
                }
            },
            singleLine = true,
            label = { Text("Custom Hex (e.g. #12161E)", fontSize = 11.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFFFFD60A),
                unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            modifier = Modifier
                .width(190.dp)
        )
    }
}

@Composable
private fun <T> ChipRow(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            val active = item == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.1f))
                    .clickable { onSelect(item) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label(item),
                    color = if (active) Color.Black else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
