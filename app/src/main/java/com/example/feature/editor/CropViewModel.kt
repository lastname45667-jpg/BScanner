package com.example.feature.editor

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.data.ScanSessionStore
import com.example.core.model.DocumentQuad
import com.example.core.vision.BitmapLoader
import com.example.core.vision.DocumentQuadDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CropUiState(
    val sourceBitmap: Bitmap? = null,
    val quad: DocumentQuad = DocumentQuad.DEFAULT,
    val rotationDegrees: Int = 0,
    val isApplying: Boolean = false,
    val isDetecting: Boolean = false
)

class CropViewModel(
    private val repository: DocumentRepository,
    private val sessionStore: ScanSessionStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(CropUiState())
    val uiState: StateFlow<CropUiState> = _uiState.asStateFlow()

    init {
        loadActivePage()
    }

    fun loadActivePage() {
        val active = sessionStore.state.value.activePage ?: return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                BitmapLoader.loadBitmapFromFile(active.originalPath, maxDimension = 1600)
            }
            _uiState.update {
                it.copy(
                    sourceBitmap = bmp,
                    quad = active.quad,
                    rotationDegrees = active.rotationDegrees
                )
            }
        }
    }

    fun updateQuad(newQuad: DocumentQuad) {
        _uiState.update { it.copy(quad = newQuad) }
    }

    fun rotate90() {
        _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
    }

    fun resetToFullFrame() {
        _uiState.update {
            it.copy(
                quad = DocumentQuad(
                    topLeft = com.example.core.model.NormalizedPoint(0.02f, 0.02f),
                    topRight = com.example.core.model.NormalizedPoint(0.98f, 0.02f),
                    bottomRight = com.example.core.model.NormalizedPoint(0.98f, 0.98f),
                    bottomLeft = com.example.core.model.NormalizedPoint(0.02f, 0.98f)
                )
            )
        }
    }

    fun autoDetectEdges() {
        val bmp = _uiState.value.sourceBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isDetecting = true) }
            val detected = withContext(Dispatchers.Default) {
                DocumentQuadDetector.detectDocumentQuad(bmp)
            }
            _uiState.update { it.copy(quad = detected, isDetecting = false) }
        }
    }

    fun applyCrop(onComplete: () -> Unit) {
        val session = sessionStore.state.value
        val active = session.activePage ?: return
        val index = session.activePageIndex
        val state = _uiState.value

        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            try {
                val updated = repository.reprocessDraft(
                    draft = active,
                    quad = state.quad,
                    rotationDegrees = state.rotationDegrees
                )
                sessionStore.updatePage(index, updated)
                onComplete()
            } finally {
                _uiState.update { it.copy(isApplying = false) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        _uiState.value.sourceBitmap?.recycle()
    }
}
