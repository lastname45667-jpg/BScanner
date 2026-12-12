package com.example.feature.ocr

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.export.ExportFormat
import com.example.core.ocr.OcrBlockBox
import com.example.ui.theme.CyanViewfinder
import com.example.ui.theme.MonoLabelStyle
import java.io.File
import kotlin.math.roundToInt

private enum class OcrTab(val title: String) {
    EXTRACT("OCR Text"),
    TRANSLATE("AI Translate"),
    EDIT_TEXT("Edit Text")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OcrScreen(
    viewModel: OcrViewModel,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by remember { mutableIntStateOf(0) }
    var selectedLanguage by remember { mutableStateOf("Spanish") }
    var editingBlock by remember { mutableStateOf<OcrBlockBox?>(null) }

    LaunchedEffect(uiState.page?.id) {
        uiState.page?.let { viewModel.runOcrIfNeeded(it) }
    }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("OCR, Translate & Text Edit", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${uiState.blocks.size} text blocks recognized",
                        style = MonoLabelStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = { uiState.page?.let { viewModel.runOcr(it) } },
                    enabled = !uiState.isRecognizing && uiState.page != null
                ) {
                    Icon(Icons.Filled.Refresh, "Re-run OCR")
                }
            }

            if (uiState.isRecognizing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            TabRow(selectedTabIndex = activeTab) {
                OcrTab.entries.forEachIndexed { idx, tab ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        text = { Text(tab.title) }
                    )
                }
            }

            when (OcrTab.entries[activeTab]) {
                OcrTab.EXTRACT -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted Text", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(uiState.fullText))
                                },
                                enabled = uiState.fullText.isNotBlank()
                            ) {
                                Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy All")
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SelectionContainer {
                                Text(
                                    text = uiState.fullText.ifBlank {
                                        if (uiState.isRecognizing) "Recognizing text…" else "No text extracted yet. Tap refresh to scan."
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }

                        Text("Export Recognized Text", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(ExportFormat.DOCX, ExportFormat.XLSX, ExportFormat.PPTX, ExportFormat.TXT).forEach { fmt ->
                                OutlinedButton(onClick = { viewModel.exportOcrDocument(fmt) }) {
                                    Text(fmt.label)
                                }
                            }
                        }
                    }
                }

                OcrTab.TRANSLATE -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Target Language", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Spanish", "French", "German", "Japanese", "Chinese", "Arabic", "Hindi", "Portuguese").forEach { lang ->
                                FilterChip(
                                    selected = selectedLanguage == lang,
                                    onClick = { selectedLanguage = lang },
                                    label = { Text(lang) }
                                )
                            }
                        }

                        Button(
                            onClick = { viewModel.translatePage(selectedLanguage) },
                            enabled = uiState.translateState != AiTaskState.Loading && uiState.blocks.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ocr_translate_button")
                        ) {
                            if (uiState.translateState == AiTaskState.Loading) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Translating Overlay…")
                            } else {
                                Icon(Icons.Filled.Translate, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Translate Photo to $selectedLanguage")
                            }
                        }

                        val tState = uiState.translateState
                        if (tState is AiTaskState.Error) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tState.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        uiState.translatedPreviewBitmap?.let { bmp ->
                            if (uiState.detectedSourceLanguage.isNotBlank()) {
                                Text(
                                    "Detected: ${uiState.detectedSourceLanguage} → $selectedLanguage",
                                    style = MonoLabelStyle,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Translated document overlay",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                            )
                            Button(
                                onClick = viewModel::saveTranslatedAsNewPage,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Filled.Save, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Save Translated Overlay as New Page")
                            }
                        }
                    }
                }

                OcrTab.EDIT_TEXT -> {
                    val page = uiState.page
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tap any highlighted box to edit text in-place",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.editedPreviewBitmap != null) {
                                Button(onClick = { viewModel.commitTextEditsToPage(onBack) }) {
                                    Icon(Icons.Filled.Save, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Apply")
                                }
                            }
                        }

                        if (page != null) {
                            val aspect = (page.width.toFloat().coerceAtLeast(1f) / page.height.toFloat().coerceAtLeast(1f))
                                .coerceIn(0.45f, 1.8f)

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .aspectRatio(aspect)
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                ) {
                                    val editedBmp = uiState.editedPreviewBitmap
                                    if (editedBmp != null) {
                                        Image(
                                            bitmap = editedBmp.asImageBitmap(),
                                            contentDescription = "Edited page preview",
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        AsyncImage(
                                            model = File(page.processedImagePath),
                                            contentDescription = "Page for text editing",
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    val density = LocalDensity.current
                                    val bw = constraints.maxWidth.toFloat()
                                    val bh = constraints.maxHeight.toFloat()
                                    uiState.blocks.forEach { block ->
                                        val xPx = (block.leftNorm * bw).roundToInt()
                                        val yPx = (block.topNorm * bh).roundToInt()
                                        val boxW = with(density) { ((block.rightNorm - block.leftNorm) * bw).toDp() }.coerceAtLeast(24.dp)
                                        val boxH = with(density) { ((block.bottomNorm - block.topNorm) * bh).toDp() }.coerceAtLeast(18.dp)
                                        Box(
                                            modifier = Modifier
                                                .offset { IntOffset(xPx, yPx) }
                                                .size(boxW, boxH)
                                                .border(1.5.dp, CyanViewfinder, RoundedCornerShape(4.dp))
                                                .background(CyanViewfinder.copy(alpha = 0.14f))
                                                .clickable { editingBlock = block }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingBlock?.let { box ->
        var replacement by remember(box) {
            mutableStateOf(uiState.editedBlocksMap[box.index] ?: box.text)
        }
        AlertDialog(
            onDismissRequest = { editingBlock = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Edit, null)
                    Text("Edit Image Text")
                }
            },
            text = {
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text("Replacement Text") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.applyInImageTextEdit(box, replacement)
                        editingBlock = null
                    },
                    enabled = replacement.isNotBlank()
                ) { Text("Inpaint & Render") }
            },
            dismissButton = {
                TextButton(onClick = { editingBlock = null }) { Text("Cancel") }
            }
        )
    }
}
