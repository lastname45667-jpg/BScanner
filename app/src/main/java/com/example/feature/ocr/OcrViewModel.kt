package com.example.feature.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.database.DocumentPageEntity
import com.example.core.database.DocumentWithPages
import com.example.core.export.ExportFormat
import com.example.core.export.OfficeExportEngine
import com.example.core.firebase.GeminiAiRepository
import com.example.core.ocr.OcrBlockBox
import com.example.core.ocr.OcrEngine
import com.example.core.vision.BitmapLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "OcrViewModel"

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data object Loading : AiTaskState
    data class Error(val message: String) : AiTaskState
}

data class OcrUiState(
    val document: DocumentWithPages? = null,
    val page: DocumentPageEntity? = null,
    val blocks: List<OcrBlockBox> = emptyList(),
    val fullText: String = "",
    val isRecognizing: Boolean = false,
    val translateState: AiTaskState = AiTaskState.Idle,
    val detectedSourceLanguage: String = "",
    val translatedPreviewBitmap: Bitmap? = null,
    val editedPreviewBitmap: Bitmap? = null,
    val editedBlocksMap: Map<Int, String> = emptyMap(),
    val statusMessage: String? = null
)

class OcrViewModel(
    private val documentId: Long,
    private val pageId: Long,
    private val context: Context,
    private val repository: DocumentRepository,
    private val aiRepository: GeminiAiRepository
) : ViewModel() {

    private val _blocks = MutableStateFlow<List<OcrBlockBox>>(emptyList())
    private val _fullText = MutableStateFlow("")
    private val _isRecognizing = MutableStateFlow(false)
    private val _translateState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    private val _detectedLang = MutableStateFlow("")
    private val _translatedBitmap = MutableStateFlow<Bitmap?>(null)
    private val _editedBitmap = MutableStateFlow<Bitmap?>(null)
    private val _editedBlocks = MutableStateFlow<Map<Int, String>>(emptyMap())
    private val _status = MutableStateFlow<String?>(null)

    private var hasAutoRun = false

    val uiState: StateFlow<OcrUiState> = combine(
        repository.observeDocument(documentId),
        _blocks,
        _fullText,
        _isRecognizing,
        _translateState,
        _detectedLang,
        _translatedBitmap,
        _editedBitmap,
        _editedBlocks,
        _status
    ) { values ->
        val doc = values[0] as? DocumentWithPages
        val page = doc?.pages?.firstOrNull { it.id == pageId }
        @Suppress("UNCHECKED_CAST")
        val blocks = values[1] as List<OcrBlockBox>
        val fullText = values[2] as String
        val recognizing = values[3] as Boolean
        val tState = values[4] as AiTaskState
        val lang = values[5] as String
        val tBmp = values[6] as Bitmap?
        val eBmp = values[7] as Bitmap?
        @Suppress("UNCHECKED_CAST")
        val eMap = values[8] as Map<Int, String>
        val status = values[9] as String?

        OcrUiState(
            document = doc,
            page = page,
            blocks = blocks,
            fullText = fullText,
            isRecognizing = recognizing,
            translateState = tState,
            detectedSourceLanguage = lang,
            translatedPreviewBitmap = tBmp,
            editedPreviewBitmap = eBmp,
            editedBlocksMap = eMap,
            statusMessage = status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = OcrUiState()
    )

    fun runOcrIfNeeded(page: DocumentPageEntity) {
        if (hasAutoRun || _isRecognizing.value) return
        hasAutoRun = true
        runOcr(page)
    }

    fun runOcr(page: DocumentPageEntity) {
        viewModelScope.launch {
            _isRecognizing.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val bmp = BitmapLoader.loadBitmapFromFile(page.processedImagePath)
                        ?: throw IllegalStateException("Unable to load page image.")
                    try {
                        OcrEngine.recognizeBitmap(bmp)
                    } finally {
                        bmp.recycle()
                    }
                }
                _blocks.value = result.blocks
                _fullText.value = result.fullText
                repository.updatePageOcrText(page.id, result.fullText)
                if (result.fullText.isBlank()) {
                    _status.value = "No readable text detected on this page."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "OCR failed", e)
                _status.value = e.localizedMessage ?: "OCR failed."
            } finally {
                _isRecognizing.value = false
            }
        }
    }

    fun translatePage(targetLanguage: String) {
        val page = uiState.value.page ?: return
        val blocks = _blocks.value
        if (blocks.isEmpty()) {
            _translateState.value = AiTaskState.Error("Run OCR first so text blocks can be located and translated.")
            return
        }
        viewModelScope.launch {
            _translateState.value = AiTaskState.Loading
            try {
                val (detectedLang, map) = aiRepository.translateOcrBlocks(blocks, targetLanguage)
                val overlayBmp = withContext(Dispatchers.Default) {
                    val base = BitmapLoader.loadBitmapFromFile(page.processedImagePath)
                        ?: throw IllegalStateException("Could not decode page bitmap.")
                    try {
                        val replacements = blocks.mapNotNull { box ->
                            map[box.index]?.let { translated -> box to translated }
                        }
                        OcrEngine.inpaintAndRenderTextBlocks(base, replacements, drawBadgeBorder = true)
                    } finally {
                        base.recycle()
                    }
                }
                _detectedLang.value = detectedLang
                _translatedBitmap.value = overlayBmp
                _translateState.value = AiTaskState.Idle
            } catch (e: TimeoutCancellationException) {
                _translateState.value = AiTaskState.Error("Translation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo translation failed", e)
                _translateState.value = AiTaskState.Error(e.localizedMessage ?: "AI Translation failed.")
            }
        }
    }

    fun saveTranslatedAsNewPage() {
        val bmp = _translatedBitmap.value ?: return
        viewModelScope.launch {
            repository.appendBitmapPageToDocument(documentId, bmp)
            _status.value = "Translated page appended to document."
        }
    }

    fun applyInImageTextEdit(block: OcrBlockBox, replacementText: String) {
        val page = uiState.value.page ?: return
        val updatedMap = _editedBlocks.value.toMutableMap().apply {
            put(block.index, replacementText)
        }
        _editedBlocks.value = updatedMap

        viewModelScope.launch {
            val preview = withContext(Dispatchers.Default) {
                val base = BitmapLoader.loadBitmapFromFile(page.processedImagePath)
                    ?: return@withContext null
                try {
                    val pairs = _blocks.value.mapNotNull { box ->
                        updatedMap[box.index]?.let { newTxt -> box to newTxt }
                    }
                    OcrEngine.inpaintAndRenderTextBlocks(base, pairs, drawBadgeBorder = false)
                } finally {
                    base.recycle()
                }
            }
            if (preview != null) {
                _editedBitmap.value = preview
            }
        }
    }

    fun commitTextEditsToPage(onSaved: () -> Unit) {
        val page = uiState.value.page ?: return
        val editedBmp = _editedBitmap.value ?: return
        viewModelScope.launch {
            repository.replacePageProcessedBitmap(page.id, editedBmp, alsoReplaceOriginal = false)
            val updatedText = _blocks.value.joinToString("\n\n") { b ->
                _editedBlocks.value[b.index] ?: b.text
            }
            repository.updatePageOcrText(page.id, updatedText)
            _fullText.value = updatedText
            _status.value = "Edited text baked into page."
            onSaved()
        }
    }

    fun exportOcrDocument(format: ExportFormat) {
        val doc = uiState.value.document ?: return
        viewModelScope.launch {
            try {
                val safeTitle = doc.document.title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "ScanForge" }
                val outFile = File(context.cacheDir, "exports/${safeTitle}_ocr.${format.extension}")
                val file = when (format) {
                    ExportFormat.DOCX -> OfficeExportEngine.exportToDocx(doc, outFile)
                    ExportFormat.XLSX -> OfficeExportEngine.exportToXlsx(doc, outFile)
                    ExportFormat.PPTX -> OfficeExportEngine.exportToPptx(doc, outFile)
                    ExportFormat.TXT -> OfficeExportEngine.exportToTxt(doc, outFile)
                    else -> OfficeExportEngine.exportToTxt(doc, outFile)
                }
                OfficeExportEngine.shareFile(context, file, format.mimeType, "Share ${format.label}")
            } catch (e: Exception) {
                _status.value = e.localizedMessage ?: "Export failed."
            }
        }
    }

    fun clearStatus() {
        _status.value = null
    }

    override fun onCleared() {
        super.onCleared()
        _translatedBitmap.value?.recycle()
        _editedBitmap.value?.recycle()
    }
}
