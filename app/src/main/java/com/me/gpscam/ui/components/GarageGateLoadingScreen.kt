package com.me.gpscam.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Vintage corrugated steel garage gate loading screen that slowly rolls UP
 * to reveal the live GPYES CAMRA viewfinder underneath.
 */
@Composable
fun GarageGateLoadingScreen(
    onFinished: () -> Unit
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        delay(350L) // Brief hold so the user sees the shutter emblem before it opens
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 2250, // Slow heavy rolling garage gate momentum
                easing = CubicBezierEasing(0.32f, 0.0f, 0.22f, 1.0f)
            )
        )
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = -progress.value * size.height * 1.04f
            }
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF2D2722),
                        Color(0xFF423931),
                        Color(0xFF26201B),
                        Color(0xFF181410)
                    )
                )
            )
    ) {
        // Horizontal corrugated steel slats + subtle warm patina shading
        Canvas(modifier = Modifier.fillMaxSize()) {
            val slatHeight = 30.dp.toPx()
            val count = (size.height / slatHeight).toInt() + 1
            for (i in 0..count) {
                val y = i * slatHeight
                // Top ridge warm metallic highlight
                drawLine(
                    color = Color(0xFFE6C068).copy(alpha = 0.14f),
                    start = Offset(0f, y + 2f),
                    end = Offset(size.width, y + 2f),
                    strokeWidth = 2.5f
                )
                // Slat metallic sheen band
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFF5ECE0).copy(alpha = if (i % 2 == 0) 0.06f else 0.03f),
                            Color.Black.copy(alpha = 0.28f)
                        ),
                        startY = y,
                        endY = y + slatHeight
                    ),
                    topLeft = Offset(0f, y),
                    size = androidx.compose.ui.geometry.Size(size.width, slatHeight)
                )
                // Deep seam between slats
                drawLine(
                    color = Color.Black.copy(alpha = 0.68f),
                    start = Offset(0f, y + slatHeight - 1f),
                    end = Offset(size.width, y + slatHeight - 1f),
                    strokeWidth = 3f
                )
            }
            // Vertical steel side tracks
            drawRect(
                color = Color(0xFF14110E),
                topLeft = Offset(0f, 0f),
                size = androidx.compose.ui.geometry.Size(14.dp.toPx(), size.height)
            )
            drawRect(
                color = Color(0xFF14110E),
                topLeft = Offset(size.width - 14.dp.toPx(), 0f),
                size = androidx.compose.ui.geometry.Size(14.dp.toPx(), size.height)
            )
        }

        // Center vintage brass liquid glass emblem
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .liquidGlass(
                        shape = RoundedCornerShape(22.dp),
                        tintColor = Color(0xFF1A1511),
                        tintAlpha = 0.62f,
                        sheenAlpha = 0.26f,
                        borderAlpha = 0.60f,
                        accentGlow = Color(0xFFE6C068)
                    )
                    .padding(horizontal = 28.dp, vertical = 18.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "GPYES CAMRA",
                        color = Color(0xFFE6C068),
                        fontSize = 24.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.4.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "M.E. Vintage Optics  •  Opening Shutter…",
                        color = Color(0xFFF5ECE0).copy(alpha = 0.78f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Bottom garage door rubber bar + metal pull handle
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(10.dp)
                    .background(Color(0xFF6B7280), RoundedCornerShape(5.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .background(Color(0xFF111317))
            )
        }
    }
}
