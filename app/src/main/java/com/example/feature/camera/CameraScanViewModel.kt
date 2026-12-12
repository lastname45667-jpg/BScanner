package com.example.feature.camera

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.data.ScanSessionStore
import com.example.core.model.DocumentQuad
import com.example.core.vision.DocumentQuadDetector
import com.example.core.vision.QuadSmoother
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class CameraFlashMode { OFF, ON, AUTO }

data class CameraUiState(
    val isBatchMode: Boolean = false,
    val flashMode: CameraFlashMode = CameraFlashMode.OFF,
    val showGrid: Boolean = true,
    val detectedQuad: DocumentQuad? = null,
    val isCapturing: Boolean = false,
    val isImporting: Boolean = false,
    val batchCount: Int = 0,
    val latestThumbnailPath: String? = null,
    val errorMessage: String? = null
)

class CameraScanViewModel(
    private val repository: DocumentRepository,
    private val sessionStore: ScanSessionStore
) : ViewModel() {

    private val quadSmoother = QuadSmoother(alpha = 0.28f)
    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            sessionStore.state.collect { session ->
                _uiState.update {
                    it.copy(
                        batchCount = session.pages.size,
                        latestThumbnailPath = session.pages.lastOrNull()?.processedPath
                    )
                }
            }
        }
    }

    fun toggleBatchMode(enabled: Boolean) {
        _uiState.update { it.copy(isBatchMode = enabled) }
    }

    fun cycleFlashMode() {
        _uiState.update { state ->
            val next = when (state.flashMode) {
                CameraFlashMode.OFF -> CameraFlashMode.ON
                CameraFlashMode.ON -> CameraFlashMode.AUTO
                CameraFlashMode.AUTO -> CameraFlashMode.OFF
            }
            state.copy(flashMode = next)
        }
    }

    fun toggleGrid() {
        _uiState.update { it.copy(showGrid = !it.showGrid) }
    }

    fun onFrameAnalyzed(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int
    ) {
        val raw = DocumentQuadDetector.detectFromYPlane(
            yBytes = yBytes,
            width = width,
            height = height,
            rowStride = rowStride,
            rotationDegrees = rotationDegrees
        )
        val smoothed = quadSmoother.update(raw)
        _uiState.update { it.copy(detectedQuad = smoothed) }
    }

    fun setCapturing(capturing: Boolean) {
        _uiState.update { it.copy(isCapturing = capturing) }
    }

    fun onCapturedFile(file: File, onSinglePageReady: () -> Unit) {
        viewModelScope.launch {
            try {
                sessionStore.startFreshIfEmpty()
                val draft = repository.prepareDraftFromFile(file)
                file.delete()
                if (draft != null) {
                    sessionStore.addPage(draft, selectNew = true)
                    if (!_uiState.value.isBatchMode) {
                        onSinglePageReady()
                    }
                } else {
                    _uiState.update { it.copy(errorMessage = "Could not decode captured photo.") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Capture processing failed.") }
            } finally {
                _uiState.update { it.copy(isCapturing = false) }
            }
        }
    }

    fun onGalleryImagesPicked(uris: List<Uri>, onDone: (hasMultiple: Boolean) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            try {
                sessionStore.startFreshIfEmpty()
                val drafts = uris.mapNotNull { uri -> repository.prepareDraftFromUri(uri) }
                if (drafts.isNotEmpty()) {
                    sessionStore.addPages(drafts)
                    onDone(sessionStore.state.value.pages.size > 1)
                } else {
                    _uiState.update { it.copy(errorMessage = "Unable to import selected image(s).") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Import failed.") }
            } finally {
                _uiState.update { it.copy(isImporting = false) }
            }
        }
    }

    fun onMlKitPagesScanned(context: Context, uris: List<Uri>, onDone: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            try {
                sessionStore.startFreshIfEmpty()
                val drafts = uris.mapNotNull { uri -> repository.prepareDraftFromUri(uri) }
                if (drafts.isNotEmpty()) {
                    sessionStore.addPages(drafts)
                    onDone()
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "ML Kit import failed.") }
            } finally {
                _uiState.update { it.copy(isImporting = false) }
            }
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message, isCapturing = false, isImporting = false) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
