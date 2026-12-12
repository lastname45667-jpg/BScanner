package com.example.feature.cloud

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.cloud.CloudSyncRepository
import com.example.core.cloud.CloudSyncWorker
import com.example.core.cloud.ShareLink
import com.example.core.cloud.SharedFolder
import com.example.core.cloud.SharedFolderEntry
import com.example.core.cloud.SyncedDocument
import com.example.core.data.DocumentRepository
import com.example.core.database.DocumentWithPages
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudListState<out T> {
    data object Loading : CloudListState<Nothing>
    data class Success<T>(val data: T) : CloudListState<T>
    data class Error(val message: String) : CloudListState<Nothing>
}

data class CloudWorkspaceUiState(
    val syncedState: CloudListState<List<SyncedDocument>> = CloudListState.Loading,
    val foldersState: CloudListState<List<SharedFolder>> = CloudListState.Loading,
    val shareLinksState: CloudListState<List<ShareLink>> = CloudListState.Loading,
    val activeFolderEntriesState: CloudListState<List<SharedFolderEntry>> = CloudListState.Success(emptyList()),
    val selectedFolder: SharedFolder? = null,
    val localDocuments: List<DocumentWithPages> = emptyList(),
    val isSyncingNow: Boolean = false,
    val unlockedLink: ShareLink? = null,
    val statusMessage: String? = null
)

class CloudWorkspaceViewModel(
    private val currentUserId: String,
    private val context: Context,
    private val documentRepository: DocumentRepository,
    private val cloudRepository: CloudSyncRepository
) : ViewModel() {

    private val _selectedFolderId = MutableStateFlow<String?>(null)
    private val _isSyncingNow = MutableStateFlow(false)
    private val _unlockedLink = MutableStateFlow<ShareLink?>(null)
    private val _status = MutableStateFlow<String?>(null)

    private val syncedFlow: StateFlow<CloudListState<List<SyncedDocument>>> =
        cloudRepository.observeSyncedDocuments()
            .map<List<SyncedDocument>, CloudListState<List<SyncedDocument>>> { CloudListState.Success(it) }
            .catch { error ->
                val fsErr = unwrapFirestoreError(error)
                if (fsErr == null && error is CancellationException) throw error
                emit(CloudListState.Error((fsErr ?: error).message ?: "Failed to load synced documents"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudListState.Loading)

    private val foldersFlow: StateFlow<CloudListState<List<SharedFolder>>> =
        cloudRepository.observeSharedFolders()
            .map<List<SharedFolder>, CloudListState<List<SharedFolder>>> { CloudListState.Success(it) }
            .catch { error ->
                val fsErr = unwrapFirestoreError(error)
                if (fsErr == null && error is CancellationException) throw error
                emit(CloudListState.Error((fsErr ?: error).message ?: "Failed to load shared folders"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudListState.Loading)

    private val shareLinksFlow: StateFlow<CloudListState<List<ShareLink>>> =
        cloudRepository.observeMyShareLinks()
            .map<List<ShareLink>, CloudListState<List<ShareLink>>> { CloudListState.Success(it) }
            .catch { error ->
                val fsErr = unwrapFirestoreError(error)
                if (fsErr == null && error is CancellationException) throw error
                emit(CloudListState.Error((fsErr ?: error).message ?: "Failed to load share links"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudListState.Loading)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val folderEntriesFlow: StateFlow<CloudListState<List<SharedFolderEntry>>> =
        _selectedFolderId.flatMapLatest { folderId ->
            if (folderId.isNullOrBlank()) {
                flowOf(CloudListState.Success(emptyList()))
            } else {
                cloudRepository.observeFolderEntries(folderId)
                    .map<List<SharedFolderEntry>, CloudListState<List<SharedFolderEntry>>> {
                        CloudListState.Success(it)
                    }
                    .catch { error ->
                        val fsErr = unwrapFirestoreError(error)
                        if (fsErr == null && error is CancellationException) throw error
                        emit(CloudListState.Error((fsErr ?: error).message ?: "Failed to load folder entries"))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudListState.Success(emptyList()))

    val uiState: StateFlow<CloudWorkspaceUiState> = combine(
        syncedFlow,
        foldersFlow,
        shareLinksFlow,
        folderEntriesFlow,
        _selectedFolderId,
        documentRepository.allDocuments,
        _isSyncingNow,
        _unlockedLink,
        _status
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val synced = values[0] as CloudListState<List<SyncedDocument>>
        @Suppress("UNCHECKED_CAST")
        val folders = values[1] as CloudListState<List<SharedFolder>>
        @Suppress("UNCHECKED_CAST")
        val links = values[2] as CloudListState<List<ShareLink>>
        @Suppress("UNCHECKED_CAST")
        val entries = values[3] as CloudListState<List<SharedFolderEntry>>
        val selFolderId = values[4] as String?
        @Suppress("UNCHECKED_CAST")
        val localDocs = values[5] as List<DocumentWithPages>
        val syncing = values[6] as Boolean
        val unlocked = values[7] as ShareLink?
        val status = values[8] as String?

        val selectedFolder = (folders as? CloudListState.Success)?.data?.firstOrNull { it.id == selFolderId }

        CloudWorkspaceUiState(
            syncedState = synced,
            foldersState = folders,
            shareLinksState = links,
            activeFolderEntriesState = entries,
            selectedFolder = selectedFolder,
            localDocuments = localDocs,
            isSyncingNow = syncing,
            unlockedLink = unlocked,
            statusMessage = status
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudWorkspaceUiState())

    fun syncAllDocumentsNow() {
        viewModelScope.launch {
            _isSyncingNow.value = true
            try {
                val localDocs = documentRepository.getAllDocumentsOnce()
                if (localDocs.isEmpty()) {
                    _status.value = "No local Vault scans to sync yet."
                    return@launch
                }
                val foldersMap = documentRepository.folders.first().associateBy { it.id }
                var syncedCount = 0
                var lastErr: String? = null
                for (doc in localDocs) {
                    val folderName = doc.document.folderId?.let { foldersMap[it]?.name }
                    cloudRepository.syncLocalDocument(doc, folderName = folderName)
                        .onSuccess { cloudId ->
                            documentRepository.markDocumentSynced(doc.document.id, cloudId)
                            syncedCount++
                        }
                        .onFailure { err -> lastErr = err.localizedMessage }
                }
                _status.value = if (syncedCount > 0) {
                    "Synced $syncedCount document(s) to Firestore."
                } else {
                    lastErr ?: "Sync failed."
                }
            } finally {
                _isSyncingNow.value = false
            }
        }
    }

    fun enqueueBackgroundSync() {
        CloudSyncWorker.enqueueNow(context)
        _status.value = "Background cloud sync queued via WorkManager."
    }

    fun deleteSyncedDocument(cloudDocId: String) {
        viewModelScope.launch {
            cloudRepository.deleteSyncedDocument(cloudDocId)
                .onSuccess { _status.value = "Removed from cloud." }
                .onFailure { _status.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun createSharedFolder(name: String, permission: String, collaboratorUid: String, collaboratorEmail: String) {
        viewModelScope.launch {
            val uids = collaboratorUid.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val emails = collaboratorEmail.split(",").map { it.trim() }.filter { it.isNotBlank() }
            cloudRepository.createSharedFolder(name, permission, uids, emails)
                .onSuccess { _status.value = "Shared folder created." }
                .onFailure { _status.value = it.localizedMessage ?: "Could not create shared folder." }
        }
    }

    fun selectSharedFolder(folderId: String?) {
        _selectedFolderId.value = folderId
    }

    fun addCollaborator(folder: SharedFolder, uid: String, email: String) {
        viewModelScope.launch {
            cloudRepository.addCollaboratorToFolder(folder, uid, email)
                .onSuccess { _status.value = "Collaborator invited." }
                .onFailure { _status.value = it.localizedMessage ?: "Invite failed." }
        }
    }

    fun addFolderEntry(folder: SharedFolder, title: String, comment: String, pageCount: Int) {
        viewModelScope.launch {
            cloudRepository.addSharedFolderEntry(folder, title, comment, pageCount)
                .onSuccess { _status.value = "Shared entry posted." }
                .onFailure { _status.value = it.localizedMessage ?: "Could not post entry." }
        }
    }

    fun createShareLink(title: String, summary: String, passcode: String, ttlHours: Long) {
        viewModelScope.launch {
            cloudRepository.createShareLink(title, summary, passcode, ttlHours)
                .onSuccess { id -> _status.value = "Created expiring link ID: $id" }
                .onFailure { _status.value = it.localizedMessage ?: "Failed to create share link." }
        }
    }

    fun verifyShareLink(linkId: String, passcode: String) {
        viewModelScope.launch {
            cloudRepository.verifyShareLink(linkId, passcode)
                .onSuccess { link -> _unlockedLink.value = link }
                .onFailure { _status.value = it.localizedMessage ?: "Verification failed." }
        }
    }

    fun dismissUnlockedLink() {
        _unlockedLink.value = null
    }

    fun deleteShareLink(linkId: String) {
        viewModelScope.launch {
            cloudRepository.deleteShareLink(linkId)
                .onSuccess { _status.value = "Share link revoked." }
                .onFailure { _status.value = it.localizedMessage ?: "Could not revoke link." }
        }
    }

    fun clearStatus() {
        _status.value = null
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
}
