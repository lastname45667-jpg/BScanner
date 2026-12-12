package com.example.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.data.ScanSessionState
import com.example.core.data.ScanSessionStore
import com.example.core.model.DocumentFilterType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EnhanceUiState(
    val session: ScanSessionState = ScanSessionState(),
    val isProcessingFilter: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
)

class EnhanceViewModel(
    private val repository: DocumentRepository,
    private val sessionStore: ScanSessionStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(EnhanceUiState())
    val uiState: StateFlow<EnhanceUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            sessionStore.state.collect { session ->
                _uiState.update { it.copy(session = session) }
            }
        }
    }

    fun selectPage(index: Int) {
        sessionStore.selectPage(index)
    }

    fun updateTitle(title: String) {
        sessionStore.updateTitle(title)
    }

    fun removePage(index: Int) {
        sessionStore.removePage(index)
    }

    fun movePageLeft(index: Int) {
        if (index > 0) sessionStore.movePage(index, index - 1)
    }

    fun movePageRight(index: Int) {
        val maxIdx = sessionStore.state.value.pages.lastIndex
        if (index < maxIdx) sessionStore.movePage(index, index + 1)
    }

    fun applyFilter(filter: DocumentFilterType) {
        val session = sessionStore.state.value
        val active = session.activePage ?: return
        val index = session.activePageIndex
        if (active.filter == filter) return

        reprocess(index, filter = filter)
    }

    fun rotateActivePage() {
        val session = sessionStore.state.value
        val active = session.activePage ?: return
        val index = session.activePageIndex
        reprocess(index, rotationDegrees = (active.rotationDegrees + 90) % 360)
    }

    fun updateAdjustments(brightnessOffset: Float, contrastScale: Float) {
        val session = sessionStore.state.value
        val index = session.activePageIndex
        reprocess(index, brightnessOffset = brightnessOffset, contrastScale = contrastScale)
    }

    private fun reprocess(
        index: Int,
        filter: DocumentFilterType? = null,
        rotationDegrees: Int? = null,
        brightnessOffset: Float? = null,
        contrastScale: Float? = null
    ) {
        val current = sessionStore.state.value.pages.getOrNull(index) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingFilter = true) }
            try {
                val updated = repository.reprocessDraft(
                    draft = current,
                    filter = filter ?: current.filter,
                    rotationDegrees = rotationDegrees ?: current.rotationDegrees,
                    brightnessOffset = brightnessOffset ?: current.brightnessOffset,
                    contrastScale = contrastScale ?: current.contrastScale
                )
                sessionStore.updatePage(index, updated)
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Filter processing failed.") }
            } finally {
                _uiState.update { it.copy(isProcessingFilter = false) }
            }
        }
    }

    fun saveDocument(onSaved: (Long) -> Unit) {
        val session = sessionStore.state.value
        if (session.pages.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val docId = repository.saveDraftSession(
                    title = session.documentTitle,
                    pages = session.pages
                )
                sessionStore.reset()
                onSaved(docId)
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.localizedMessage ?: "Failed to save document.") }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
