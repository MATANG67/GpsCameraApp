package com.me.gpscam.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun StockCamDialog(
    surfaceLuma: Float = 0.25f,
    onOpenStockCamera: () -> Unit,
    onPickFromGallery: () -> Unit,
    onCopyVivoRequest: () -> Unit,
    onDismiss: () -> Unit
) {
    val panelAlpha = (0.90f + surfaceLuma * 0.08f).coerceIn(0.88f, 0.97f)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 360.dp)
                .liquidGlass(
                    shape = RoundedCornerShape(28.dp),
                    tintColor = Color(0xFF1A1511),
                    tintAlpha = panelAlpha,
                    sheenAlpha = 0.24f,
                    borderAlpha = 0.62f,
                    accentGlow = Color(0xFFE6C068)
                )
                .padding(22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Stock Cam + GPS Stamp",
                    color = Color(0xFFE6C068),
                    fontSize = 18.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Use your phone's real Ultra-Wide, Telephoto & native processing, then auto-stamp your Liquid Glass GPS card (M.E., live address, coordinates & EXIF) into DCIM/GPYES_CAMRA.",
                    color = Color(0xFFF5ECE0).copy(alpha = 0.88f),
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(2.dp))

                Button(
                    onClick = {
                        onDismiss()
                        onOpenStockCamera()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE6C068),
                        contentColor = Color(0xFF1A1511)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Open Stock Camera", fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickFromGallery()
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFF7FD1AE)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Stamp Photo from Gallery", fontWeight = FontWeight.SemiBold)
                    }
                }

                Text(
                    text = "Tip: If your stock camera hides 0.6× / 3× when opened from another app, shoot in your normal Camera app first and tap \"Stamp Photo from Gallery\".",
                    color = Color(0xFFF5ECE0).copy(alpha = 0.64f),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    textAlign = TextAlign.Center
                )

                TextButton(
                    onClick = {
                        onCopyVivoRequest()
                        onDismiss()
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = Color(0xFFE6C068).copy(alpha = 0.9f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Copy Vivo Camera2 Request Text",
                            color = Color(0xFFE6C068).copy(alpha = 0.9f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                TextButton(onClick = onDismiss) {
                    Text("Close", color = Color(0xFFF5ECE0).copy(alpha = 0.72f))
                }
            }
        }
    }
}
