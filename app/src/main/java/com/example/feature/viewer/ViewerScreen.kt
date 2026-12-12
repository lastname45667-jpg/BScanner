package com.example.feature.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FilterBAndW
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.model.DocumentFilterType
import com.example.feature.library.RenameDocumentDialog
import com.example.ui.theme.CyanViewfinder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    viewModel: ViewerViewModel,
    onBack: () -> Unit,
    onOpenMarkup: (documentId: Long, pageId: Long) -> Unit,
    onOpenOcr: (documentId: Long, pageId: Long) -> Unit,
    onOpenAiLab: (imagePath: String, documentId: Long, pageId: Long) -> Unit,
    onGenerateQr: (prefillPayload: String) -> Unit,
    onOpenExtractedDocument: (Long) -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val doc = uiState.document
    val pages = remember(doc) { doc?.pages?.sortedBy { it.pageIndex }.orEmpty() }

    val snackbarHostState = remember { SnackbarHostState() }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showPdfSheet by remember { mutableStateOf(false) }
    var showPageManagerSheet by remember { mutableStateOf(false) }
    var renderEpoch by remember { mutableIntStateOf(0) }

    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    val activePage = pages.getOrNull(pagerState.currentPage)

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianBg)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("viewer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to vault",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc?.document?.title ?: "Loading…",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (pages.isNotEmpty()) {
                        Text(
                            text = "Page ${pagerState.currentPage + 1} of ${pages.size}",
                            style = MonoLabelStyle,
                            color = CyanViewfinder
                        )
                    }
                }

                IconButton(
                    onClick = { showPageManagerSheet = true },
                    enabled = pages.isNotEmpty(),
                    modifier = Modifier.testTag("viewer_pages_button")
                ) {
                    Icon(Icons.Filled.ViewModule, contentDescription = "Manage pages", tint = Color.White)
                }
                IconButton(
                    onClick = { showRenameDialog = true },
                    enabled = doc != null,
                    modifier = Modifier.testTag("viewer_rename_button")
                ) {
                    Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "Rename", tint = Color.White)
                }
                IconButton(
                    onClick = { showDeleteDialog = true },
                    enabled = doc != null,
                    modifier = Modifier.testTag("viewer_delete_button")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete document", tint = Color(0xFFF87171))
                }
            }

            // Pager Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (pages.isEmpty()) {
                    CircularProgressIndicator(color = CyanViewfinder)
                } else {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIdx ->
                        val page = pages[pageIdx]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            shadowElevation = 10.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(File(page.processedImagePath))
                                    .setParameter("epoch", renderEpoch, memoryCacheKey = null)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Page ${pageIdx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                if (uiState.isBusy) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.78f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = CyanViewfinder,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Text("Processing…", color = Color.White)
                        }
                    }
                }
            }

            // Studio Action Bar + Filter Strip
            if (activePage != null && doc != null) {
                val activeFilter = DocumentFilterType.fromName(activePage.filterType)
                Surface(
                    color = ObsidianSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(vertical = 10.dp)
                    ) {
                        // Primary Studio Actions (Markup/Sign, OCR/Translate, AI Lab, PDF & Export)
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                ViewerToolPill(
                                    icon = Icons.Filled.Draw,
                                    label = "Sign & Markup",
                                    accent = CyanViewfinder,
                                    onClick = { onOpenMarkup(doc.document.id, activePage.id) },
                                    modifier = Modifier.testTag("viewer_markup_button")
                                )
                            }
                            item {
                                ViewerToolPill(
                                    icon = Icons.Filled.TextFields,
                                    label = "OCR & Translate",
                                    accent = Color(0xFF60A5FA),
                                    onClick = { onOpenOcr(doc.document.id, activePage.id) },
                                    modifier = Modifier.testTag("viewer_ocr_button")
                                )
                            }
                            item {
                                ViewerToolPill(
                                    icon = Icons.Filled.Psychology,
                                    label = "AI Studio",
                                    accent = Color(0xFF34D399),
                                    onClick = { onOpenAiLab(activePage.processedImagePath, doc.document.id, activePage.id) },
                                    modifier = Modifier.testTag("viewer_ai_button")
                                )
                            }
                            item {
                                ViewerToolPill(
                                    icon = Icons.Filled.PictureAsPdf,
                                    label = "PDF & Export",
                                    accent = Color(0xFFFBBF24),
                                    onClick = { showPdfSheet = true },
                                    modifier = Modifier.testTag("viewer_pdf_sheet_button")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(DocumentFilterType.entries) { filter ->
                                val selected = activeFilter == filter
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (!selected && !uiState.isBusy) {
                                            viewModel.applyFilterToPage(activePage.id, filter)
                                            renderEpoch++
                                        }
                                    },
                                    label = { Text(stringResource(filter.labelRes)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (filter) {
                                                DocumentFilterType.ORIGINAL -> Icons.Filled.Image
                                                DocumentFilterType.MAGIC_COLOR -> Icons.Filled.AutoAwesome
                                                DocumentFilterType.LIGHTEN -> Icons.Filled.WbSunny
                                                DocumentFilterType.GRAYSCALE -> Icons.Filled.Contrast
                                                DocumentFilterType.BW_ADAPTIVE -> Icons.Filled.FilterBAndW
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Color.White,
                                        containerColor = Color.White.copy(alpha = 0.08f),
                                        labelColor = Color.White.copy(alpha = 0.85f),
                                        iconColor = Color.White.copy(alpha = 0.75f)
                                    ),
                                    border = null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPdfSheet && doc != null) {
        PdfToolsSheet(
            document = doc,
            isBusy = uiState.isBusy,
            estimateBytesForPreset = { preset -> viewModel.estimatePdfSize(pages, preset) },
            onExportPdf = { preset, watermark, password, includeOcr ->
                viewModel.exportPdfAndShare(preset, watermark, password, includeOcr)
            },
            onExportOther = { format ->
                viewModel.exportOtherFormat(format, activePage)
            },
            onPrintPdf = { preset, watermark, includeOcr ->
                val activity = context.findActivity() ?: return@PdfToolsSheet
                viewModel.printDocument(activity, preset, watermark, includeOcr)
            },
            onGenerateQr = {
                showPdfSheet = false
                val summary = buildString {
                    appendLine("ScanForge Document: ${doc.document.title}")
                    appendLine("Pages: ${pages.size}")
                    val snippet = pages.joinToString(" ") { it.ocrText }.trim().take(220)
                    if (snippet.isNotBlank()) appendLine(snippet)
                }
                onGenerateQr(summary)
            },
            onDismiss = { showPdfSheet = false }
        )
    }

    if (showPageManagerSheet && doc != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var selectedExtractIds by remember(pages) { mutableStateOf(emptySet<Long>()) }
        var extractTitle by remember { mutableStateOf("${doc.document.title} (Split)") }

        ModalBottomSheet(
            onDismissRequest = { showPageManagerSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Reorder, Rotate, Split & Extract",
                    style = MaterialTheme.typography.titleLarge
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                        val checked = page.id in selectedExtractIds
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedExtractIds = if (isChecked) {
                                            selectedExtractIds + page.id
                                        } else {
                                            selectedExtractIds - page.id
                                        }
                                    }
                                )
                                AsyncImage(
                                    model = File(page.processedImagePath),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 42.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Page ${idx + 1}",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.movePage(pages, idx, idx - 1) },
                                    enabled = idx > 0
                                ) {
                                    Icon(Icons.Filled.ArrowUpward, "Move up")
                                }
                                IconButton(
                                    onClick = { viewModel.movePage(pages, idx, idx + 1) },
                                    enabled = idx < pages.lastIndex
                                ) {
                                    Icon(Icons.Filled.ArrowDownward, "Move down")
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.rotatePage(page.id)
                                        renderEpoch++
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, "Rotate 90°")
                                }
                                IconButton(
                                    onClick = { viewModel.deletePage(page.id) },
                                    enabled = pages.size > 1
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, "Delete page", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                if (selectedExtractIds.isNotEmpty()) {
                    OutlinedTextField(
                        value = extractTitle,
                        onValueChange = { extractTitle = it },
                        label = { Text("New Split Document Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            val ids = selectedExtractIds
                            showPageManagerSheet = false
                            viewModel.extractPages(ids, extractTitle, onOpenExtractedDocument)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Extract ${selectedExtractIds.size} Page(s) into New Document")
                    }
                }
            }
        }
    }

    if (showRenameDialog && doc != null) {
        RenameDocumentDialog(
            initialTitle = doc.document.title,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newTitle ->
                viewModel.renameDocument(newTitle)
                showRenameDialog = false
            }
        )
    }

    if (showDeleteDialog && doc != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Document?") },
            text = { Text("Delete \"${doc.document.title}\" permanently from your vault?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteDocument(onBack)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ViewerToolPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.08f),
        modifier = modifier
            .height(44.dp)
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
