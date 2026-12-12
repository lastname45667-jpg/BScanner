package com.example.feature.viewer

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.database.DocumentWithPages
import com.example.core.export.ExportFormat
import com.example.core.pdf.PdfCompressionPreset
import com.example.core.pdf.WatermarkConfig
import com.example.ui.theme.MonoLabelStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PdfToolsSheet(
    document: DocumentWithPages,
    isBusy: Boolean,
    estimateBytesForPreset: (PdfCompressionPreset) -> Long,
    onExportPdf: (PdfCompressionPreset, WatermarkConfig?, String?, Boolean) -> Unit,
    onExportOther: (ExportFormat) -> Unit,
    onPrintPdf: (PdfCompressionPreset, WatermarkConfig?, Boolean) -> Unit,
    onGenerateQr: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedPreset by remember { mutableStateOf(PdfCompressionPreset.HIGH) }
    var includeOcrLayer by remember { mutableStateOf(true) }
    var enableWatermark by remember { mutableStateOf(false) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var watermarkOpacity by remember { mutableFloatStateOf(0.22f) }
    var watermarkColorArgb by remember { mutableIntStateOf(0xFF1D4ED8.toInt()) }
    var enablePassword by remember { mutableStateOf(false) }
    var pdfPassword by remember { mutableStateOf("") }

    val estimatedSize = remember(selectedPreset, document.pages.size) {
        Formatter.formatShortFileSize(context, estimateBytesForPreset(selectedPreset))
    }

    val watermarkConfig = if (enableWatermark && watermarkText.isNotBlank()) {
        WatermarkConfig(
            text = watermarkText.trim(),
            opacity = watermarkOpacity,
            colorArgb = watermarkColorArgb
        )
    } else null

    val passwordArg = if (enablePassword && pdfPassword.isNotBlank()) pdfPassword else null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "PDF Suite & Format Converter",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // 1. PDF Compression Presets with Live Estimated File Size
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PDF Compression", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Est. $estimatedSize",
                            style = MonoLabelStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PdfCompressionPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = { selectedPreset = preset },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Embed searchable invisible OCR layer",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(checked = includeOcrLayer, onCheckedChange = { includeOcrLayer = it })
                    }
                }
            }

            // 2. Diagonal Tiled Watermark Generator
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.WaterDrop, null, tint = MaterialTheme.colorScheme.primary)
                            Text("Diagonal Tiled Watermark", style = MaterialTheme.typography.titleSmall)
                        }
                        Switch(checked = enableWatermark, onCheckedChange = { enableWatermark = it })
                    }
                    if (enableWatermark) {
                        OutlinedTextField(
                            value = watermarkText,
                            onValueChange = { watermarkText = it },
                            label = { Text("Watermark Text") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Opacity: ${(watermarkOpacity * 100).toInt()}%", style = MonoLabelStyle)
                        Slider(
                            value = watermarkOpacity,
                            onValueChange = { watermarkOpacity = it },
                            valueRange = 0.08f..0.65f
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                0xFF1D4ED8.toInt(),
                                0xFFDC2626.toInt(),
                                0xFF0F172A.toInt(),
                                0xFF059669.toInt()
                            ).forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (watermarkColorArgb == argb) 3.dp else 1.dp,
                                            color = if (watermarkColorArgb == argb) MaterialTheme.colorScheme.onSurface else Color.White,
                                            shape = CircleShape
                                        )
                                        .clickable { watermarkColorArgb = argb }
                                )
                            }
                        }
                    }
                }
            }

            // 3. AES-256 PDF Password Protection
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary)
                            Text("AES-256 Password Protection", style = MaterialTheme.typography.titleSmall)
                        }
                        Switch(checked = enablePassword, onCheckedChange = { enablePassword = it })
                    }
                    if (enablePassword) {
                        OutlinedTextField(
                            value = pdfPassword,
                            onValueChange = { pdfPassword = it },
                            label = { Text("PDF Open Password") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Primary PDF Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onExportPdf(selectedPreset, watermarkConfig, passwordArg, includeOcrLayer) },
                    enabled = !isBusy && (!enablePassword || pdfPassword.isNotBlank()),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_pdf_button")
                ) {
                    Icon(Icons.Filled.PictureAsPdf, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export PDF")
                }
                OutlinedButton(
                    onClick = { onPrintPdf(selectedPreset, watermarkConfig, includeOcrLayer) },
                    enabled = !isBusy,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("print_pdf_button")
                ) {
                    Icon(Icons.Filled.Print, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Print")
                }
            }

            HorizontalDivider()

            // Office & Image Converters
            Text("Convert & Export Formats", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    ExportFormat.LONG_IMAGE,
                    ExportFormat.DOCX,
                    ExportFormat.XLSX,
                    ExportFormat.PPTX,
                    ExportFormat.TXT,
                    ExportFormat.JPG
                ).forEach { fmt ->
                    OutlinedButton(
                        onClick = { onExportOther(fmt) },
                        enabled = !isBusy,
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(fmt.label)
                    }
                }
                OutlinedButton(
                    onClick = onGenerateQr,
                    enabled = !isBusy,
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(Icons.Filled.QrCode2, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Document QR")
                }
            }
        }
    }
}
