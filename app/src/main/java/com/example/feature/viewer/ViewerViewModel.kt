package com.example.feature.viewer

import android.app.Activity
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.database.DocumentPageEntity
import com.example.core.database.DocumentWithPages
import com.example.core.export.ExportFormat
import com.example.core.export.OfficeExportEngine
import com.example.core.model.DocumentFilterType
import com.example.core.pdf.PdfCompressionPreset
import com.example.core.pdf.PdfEngine
import com.example.core.pdf.WatermarkConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class ViewerUiState(
    val document: DocumentWithPages? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null
)

class ViewerViewModel(
    private val documentId: Long,
    private val context: Context,
    private val repository: DocumentRepository,
    private val pdfEngine: PdfEngine
) : ViewModel() {

    private val _isBusy = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ViewerUiState> = combine(
        repository.observeDocument(documentId),
        _isBusy,
        _statusMessage
    ) { doc, busy, status ->
        ViewerUiState(
            document = doc,
            isBusy = busy,
            statusMessage = status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ViewerUiState()
    )

    fun estimatePdfSize(pages: List<DocumentPageEntity>, preset: PdfCompressionPreset): Long =
        pdfEngine.estimateCompressedPdfBytes(pages, preset)

    fun applyFilterToPage(pageId: Long, filter: DocumentFilterType) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.updatePageFilter(pageId, filter)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun rotatePage(pageId: Long) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.rotatePage(pageId, 90)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun movePage(pages: List<DocumentPageEntity>, fromIdx: Int, toIdx: Int) {
        if (fromIdx !in pages.indices || toIdx !in pages.indices || fromIdx == toIdx) return
        val mutable = pages.map { it.id }.toMutableList()
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        viewModelScope.launch {
            repository.reorderPages(documentId, mutable)
        }
    }

    fun deletePage(pageId: Long) {
        viewModelScope.launch {
            val deleted = repository.deletePageFromDocument(pageId)
            _statusMessage.value = if (deleted) {
                "Page removed."
            } else {
                "Cannot remove the last page. Delete the document instead."
            }
        }
    }

    fun extractPages(selectedPageIds: Set<Long>, newTitle: String, onExtracted: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val newDocId = repository.extractPagesAsNewDocument(documentId, selectedPageIds, newTitle)
                if (newDocId != null) {
                    _statusMessage.value = "Extracted ${selectedPageIds.size} page(s)."
                    onExtracted(newDocId)
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun exportPdfAndShare(
        preset: PdfCompressionPreset,
        watermark: WatermarkConfig?,
        password: String?,
        includeOcrLayer: Boolean
    ) {
        val doc = uiState.value.document ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val safeTitle = doc.document.title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "ScanForge" }
                val outFile = File(context.cacheDir, "exports/${safeTitle}_${System.currentTimeMillis()}.pdf")
                pdfEngine.exportDocumentToPdf(
                    document = doc,
                    outputFile = outFile,
                    preset = preset,
                    watermark = watermark,
                    password = password,
                    includeOcrLayer = includeOcrLayer
                )
                OfficeExportEngine.shareFile(context, outFile, "application/pdf", "Share PDF")
                _statusMessage.value = "PDF ready (${outFile.length() / 1024} KB)."
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "PDF export failed."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun printDocument(
        activity: Activity,
        preset: PdfCompressionPreset,
        watermark: WatermarkConfig?,
        includeOcrLayer: Boolean
    ) {
        val doc = uiState.value.document ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val outFile = File(context.cacheDir, "exports/print_${System.currentTimeMillis()}.pdf")
                pdfEngine.exportDocumentToPdf(
                    document = doc,
                    outputFile = outFile,
                    preset = preset,
                    watermark = watermark,
                    password = null,
                    includeOcrLayer = includeOcrLayer
                )
                pdfEngine.printPdfFile(activity, doc.document.title, outFile)
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Print failed."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun exportOtherFormat(format: ExportFormat, activePage: DocumentPageEntity?) {
        val doc = uiState.value.document ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val safeTitle = doc.document.title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "ScanForge" }
                val outFile = File(context.cacheDir, "exports/${safeTitle}_${System.currentTimeMillis()}.${format.extension}")
                val resultFile = when (format) {
                    ExportFormat.JPG -> {
                        val src = File(activePage?.processedImagePath ?: doc.pages.first().processedImagePath)
                        outFile.parentFile?.mkdirs()
                        src.copyTo(outFile, overwrite = true)
                        outFile
                    }
                    ExportFormat.LONG_IMAGE -> OfficeExportEngine.exportToLongStitchedImage(doc, outFile)
                    ExportFormat.DOCX -> OfficeExportEngine.exportToDocx(doc, outFile)
                    ExportFormat.XLSX -> OfficeExportEngine.exportToXlsx(doc, outFile)
                    ExportFormat.PPTX -> OfficeExportEngine.exportToPptx(doc, outFile)
                    ExportFormat.TXT -> OfficeExportEngine.exportToTxt(doc, outFile)
                    ExportFormat.PDF -> {
                        pdfEngine.exportDocumentToPdf(doc, outFile)
                    }
                }
                OfficeExportEngine.shareFile(context, resultFile, format.mimeType, "Share ${format.label}")
                _statusMessage.value = "Exported ${format.label}."
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Export failed."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun renameDocument(newTitle: String) {
        viewModelScope.launch {
            repository.renameDocument(documentId, newTitle)
        }
    }

    fun deleteDocument(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteDocument(documentId)
            onDeleted()
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
    }
}
