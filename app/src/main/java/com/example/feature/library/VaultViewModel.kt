package com.example.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.data.ScanSessionStore
import com.example.core.database.DocumentWithPages
import com.example.core.database.FolderEntity
import com.example.core.database.TagEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class VaultSortOrder { NEWEST, TITLE_ASC }

data class VaultUiState(
    val searchQuery: String = "",
    val isGridView: Boolean = true,
    val sortOrder: VaultSortOrder = VaultSortOrder.NEWEST,
    val selectedFolderId: Long? = null,
    val selectedTagId: Long? = null,
    val folders: List<FolderEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val documents: List<DocumentWithPages> = emptyList(),
    val isSelectionMode: Boolean = false,
    val selectedDocIds: Set<Long> = emptySet(),
    val isImporting: Boolean = false,
    val statusMessage: String? = null
)

class VaultViewModel(
    private val repository: DocumentRepository,
    private val sessionStore: ScanSessionStore
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _isGridView = MutableStateFlow(true)
    private val _sortOrder = MutableStateFlow(VaultSortOrder.NEWEST)
    private val _selectedFolderId = MutableStateFlow<Long?>(null)
    private val _selectedTagId = MutableStateFlow<Long?>(null)
    private val _isSelectionMode = MutableStateFlow(false)
    private val _selectedDocIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _isImporting = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)

    private val filteredDocsFlow = repository.searchDocuments(_searchQuery)

    val uiState: StateFlow<VaultUiState> = combine(
        _searchQuery,
        _isGridView,
        _sortOrder,
        _selectedFolderId,
        _selectedTagId,
        repository.folders,
        repository.tags,
        filteredDocsFlow,
        _isSelectionMode,
        _selectedDocIds,
        _isImporting,
        _statusMessage
    ) { values ->
        val query = values[0] as String
        val grid = values[1] as Boolean
        val sort = values[2] as VaultSortOrder
        val folderId = values[3] as Long?
        val tagId = values[4] as Long?
        @Suppress("UNCHECKED_CAST")
        val folders = values[5] as List<FolderEntity>
        @Suppress("UNCHECKED_CAST")
        val tags = values[6] as List<TagEntity>
        @Suppress("UNCHECKED_CAST")
        val docs = values[7] as List<DocumentWithPages>
        val selMode = values[8] as Boolean
        @Suppress("UNCHECKED_CAST")
        val selIds = values[9] as Set<Long>
        val importing = values[10] as Boolean
        val status = values[11] as String?

        val scoped = docs.filter { item ->
            val folderMatches = folderId == null || item.document.folderId == folderId
            val tagMatches = tagId == null || item.tags.any { it.id == tagId }
            folderMatches && tagMatches
        }

        val sorted = when (sort) {
            VaultSortOrder.NEWEST -> scoped.sortedByDescending { it.document.updatedAt }
            VaultSortOrder.TITLE_ASC -> scoped.sortedBy { it.document.title.lowercase() }
        }
        VaultUiState(
            searchQuery = query,
            isGridView = grid,
            sortOrder = sort,
            selectedFolderId = folderId,
            selectedTagId = tagId,
            folders = folders,
            tags = tags,
            documents = sorted,
            isSelectionMode = selMode,
            selectedDocIds = selIds,
            isImporting = importing,
            statusMessage = status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VaultUiState()
    )

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun selectFolder(folderId: Long?) {
        _selectedFolderId.value = folderId
    }

    fun selectTag(tagId: Long?) {
        _selectedTagId.value = if (_selectedTagId.value == tagId) null else tagId
    }

    fun toggleViewMode() {
        _isGridView.value = !_isGridView.value
    }

    fun toggleSortOrder() {
        _sortOrder.value = when (_sortOrder.value) {
            VaultSortOrder.NEWEST -> VaultSortOrder.TITLE_ASC
            VaultSortOrder.TITLE_ASC -> VaultSortOrder.NEWEST
        }
    }

    fun toggleSelectionMode() {
        val next = !_isSelectionMode.value
        _isSelectionMode.value = next
        if (!next) _selectedDocIds.value = emptySet()
    }

    fun toggleDocumentSelection(docId: Long) {
        val current = _selectedDocIds.value.toMutableSet()
        if (!current.add(docId)) current.remove(docId)
        _selectedDocIds.value = current
        if (current.isEmpty() && _isSelectionMode.value) {
            // Keep selection mode active until user closes or deselects
        }
    }

    fun mergeSelectedDocuments(title: String, onMerged: (Long) -> Unit) {
        val ids = _selectedDocIds.value.toList()
        if (ids.size < 2) {
            _statusMessage.value = "Select at least 2 documents to merge."
            return
        }
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val mergedId = repository.mergeDocuments(ids, title)
                _isSelectionMode.value = false
                _selectedDocIds.value = emptySet()
                if (mergedId != null) {
                    _statusMessage.value = "Merged ${ids.size} documents into PDF Vault item."
                    onMerged(mergedId)
                }
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Merge failed."
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun createFolder(name: String, parentId: Long? = null) {
        viewModelScope.launch {
            try {
                repository.createFolder(name, parentId)
                _statusMessage.value = "Folder \"$name\" created."
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Could not create folder."
            }
        }
    }

    fun deleteFolder(folderId: Long) {
        viewModelScope.launch {
            if (_selectedFolderId.value == folderId) _selectedFolderId.value = null
            repository.deleteFolder(folderId)
            _statusMessage.value = "Folder deleted."
        }
    }

    fun moveDocumentToFolder(docId: Long, folderId: Long?) {
        viewModelScope.launch {
            repository.moveDocumentToFolder(docId, folderId)
            _statusMessage.value = "Document moved."
        }
    }

    fun addTagToDocument(docId: Long, tagName: String) {
        viewModelScope.launch {
            repository.addTagToDocument(docId, tagName)
        }
    }

    fun removeTagFromDocument(docId: Long, tagId: Long) {
        viewModelScope.launch {
            repository.removeTagFromDocument(docId, tagId)
        }
    }

    fun startNewScanSession() {
        sessionStore.reset()
    }

    fun importImages(uris: List<Uri>, onReadyForCrop: () -> Unit, onReadyForEnhance: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                sessionStore.reset()
                val drafts = uris.mapNotNull { uri -> repository.prepareDraftFromUri(uri) }
                if (drafts.isNotEmpty()) {
                    sessionStore.addPages(drafts)
                    if (drafts.size == 1) {
                        onReadyForCrop()
                    } else {
                        onReadyForEnhance()
                    }
                } else {
                    _statusMessage.value = "Could not load selected image(s)."
                }
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Failed to import images."
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun renameDocument(documentId: Long, newTitle: String) {
        viewModelScope.launch {
            repository.renameDocument(documentId, newTitle)
        }
    }

    fun deleteDocument(documentId: Long) {
        viewModelScope.launch {
            repository.deleteDocument(documentId)
        }
    }

    fun reportError(message: String) {
        _statusMessage.value = message
    }

    fun clearStatus() {
        _statusMessage.value = null
    }
}
