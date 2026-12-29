package com.me.gpscam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.me.gpscam.model.HistogramData

/**
 * Live RGB + Luminance Histogram rendered in a crisp Liquid Glass pill for Pro Mode.
 */
@Composable
fun HistogramView(
    data: HistogramData,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .liquidGlass(
                shape = RoundedCornerShape(12.dp),
                tintColor = Color(0xFF14100D),
                tintAlpha = 0.45f,
                sheenAlpha = 0.14f,
                borderAlpha = 0.34f
            )
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun drawChannel(bins: FloatArray, fillColor: Color, strokeColor: Color) {
                if (bins.size < 2) return
                val step = w / (bins.size - 1)
                val path = Path().apply {
                    moveTo(0f, h)
                    bins.forEachIndexed { i, v ->
                        val x = i * step
                        val y = h - (v.coerceIn(0f, 1f) * (h - 2f))
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(path, color = fillColor, style = Fill)
                drawPath(path, color = strokeColor, style = Stroke(width = 1.2f))
            }

            // Subtle vertical exposure guide lines
            val guideColor = Color.White.copy(alpha = 0.10f)
            for (i in 1..3) {
                val x = w * (i / 4f)
                drawLine(guideColor, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, h), strokeWidth = 1f)
            }

            drawChannel(data.red, Color(0xFFFF453A).copy(alpha = 0.18f), Color(0xFFFF453A).copy(alpha = 0.72f))
            drawChannel(data.green, Color(0xFF32D74B).copy(alpha = 0.18f), Color(0xFF32D74B).copy(alpha = 0.72f))
            drawChannel(data.blue, Color(0xFF0A84FF).copy(alpha = 0.18f), Color(0xFF0A84FF).copy(alpha = 0.72f))
            drawChannel(data.luma, Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.85f))
        }
    }
}
