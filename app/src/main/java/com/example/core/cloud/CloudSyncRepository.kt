package com.example.core.cloud

import android.content.Context
import com.example.R
import com.example.core.database.DocumentWithPages
import com.example.core.security.AppLockManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CloudSyncRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must sign in with Google before accessing Firestore.")

    fun observeSyncedDocuments(): Flow<List<SyncedDocument>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/synced_documents"
        emitAll(
            db.collection("users").document(uid).collection("synced_documents")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SyncedDocument::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = extractFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw fsErr ?: error
                }
        )
    }

    fun observeSharedFolders(): Flow<List<SharedFolder>> = flow {
        val uid = requireUserId()
        val path = "shared_folders"
        emitAll(
            db.collection("shared_folders")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SharedFolder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = extractFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw fsErr ?: error
                }
        )
    }

    fun observeFolderEntries(folderId: String): Flow<List<SharedFolderEntry>> = flow {
        val uid = requireUserId()
        val path = "shared_folders/$folderId/entries"
        emitAll(
            db.collection("shared_folders").document(folderId).collection("entries")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SharedFolderEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = extractFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw fsErr ?: error
                }
        )
    }

    fun observeMyShareLinks(): Flow<List<ShareLink>> = flow {
        val uid = requireUserId()
        val path = "share_links"
        emitAll(
            db.collection("share_links")
                .whereEqualTo("ownerId", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ShareLink::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = extractFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw fsErr ?: error
                }
        )
    }

    suspend fun syncLocalDocument(
        doc: DocumentWithPages,
        folderName: String?
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/synced_documents"
        return try {
            val uid = requireUserId()
            val docId = doc.document.cloudDocId?.takeIf { it.isNotBlank() } ?: "doc_${doc.document.id}"
            val docRef = db.collection("users").document(uid).collection("synced_documents").document(docId)
            path = docRef.path

            val safeTitle = doc.document.title.trim().ifBlank { "Scan ${doc.document.id}" }.take(160)
            val safeTags = doc.tags.map { it.name.take(32) }.take(10)
            val ocrText = doc.pages.sortedBy { it.pageIndex }
                .joinToString("\n") { it.ocrText }
                .trim()
                .take(4000)
                .ifBlank { null }
            val safeFolder = folderName?.trim()?.take(80)?.ifBlank { null }
            val pageCount = doc.pages.size.coerceIn(1, 500)
            val totalSize = doc.document.totalSizeBytes.coerceAtLeast(0L)

            val exists = docRef.get().await().exists()
            if (exists) {
                val updates = mapOf(
                    "title" to safeTitle,
                    "pageCount" to pageCount,
                    "folderName" to safeFolder,
                    "tags" to safeTags,
                    "ocrPreview" to ocrText,
                    "totalSizeBytes" to totalSize,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "localDocId" to doc.document.id,
                    "title" to safeTitle,
                    "pageCount" to pageCount,
                    "folderName" to safeFolder,
                    "tags" to safeTags,
                    "ocrPreview" to ocrText,
                    "totalSizeBytes" to totalSize,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSyncedDocument(cloudDocId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/synced_documents/$cloudDocId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("synced_documents").document(cloudDocId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createSharedFolder(
        name: String,
        permission: String,
        collaboratorUids: List<String>,
        collaboratorEmails: List<String>
    ): Result<String> {
        var path = "shared_folders"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(100)
            require(cleanName.isNotEmpty()) { "Folder name is required" }
            val perm = if (permission == "view") "view" else "comment"
            val members = (listOf(uid) + collaboratorUids.map { it.trim() }.filter { it.isNotBlank() })
                .distinct()
                .take(20)
            val myEmail = auth.currentUser?.email.orEmpty()
            val emails = (listOfNotNull(myEmail.takeIf { it.isNotBlank() }) + collaboratorEmails.map { it.trim() }.filter { it.isNotBlank() })
                .distinct()
                .take(20)

            val docRef = db.collection("shared_folders").document()
            path = docRef.path
            val payload = mapOf(
                "ownerId" to uid,
                "name" to cleanName,
                "memberUids" to members,
                "memberEmails" to emails,
                "permission" to perm,
                "documentCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addCollaboratorToFolder(
        folder: SharedFolder,
        newMemberUid: String,
        newMemberEmail: String?
    ): Result<Unit> {
        val path = "shared_folders/${folder.id}"
        return try {
            requireUserId()
            val cleanUid = newMemberUid.trim()
            require(cleanUid.isNotEmpty()) { "Collaborator UID is required" }
            val updatedUids = (folder.memberUids + cleanUid).distinct().take(20)
            val updatedEmails = if (!newMemberEmail.isNullOrBlank()) {
                (folder.memberEmails + newMemberEmail.trim()).distinct().take(20)
            } else {
                folder.memberEmails
            }
            db.collection("shared_folders").document(folder.id).update(
                mapOf(
                    "memberUids" to updatedUids,
                    "memberEmails" to updatedEmails,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addSharedFolderEntry(
        folder: SharedFolder,
        title: String,
        commentText: String,
        pageCount: Int
    ): Result<Unit> {
        var path = "shared_folders/${folder.id}/entries"
        return try {
            val uid = requireUserId()
            val authorName = auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
                ?: auth.currentUser?.email
                ?: "ScanForge User"
            val entryRef = db.collection("shared_folders").document(folder.id).collection("entries").document()
            path = entryRef.path

            val payload = mapOf(
                "folderId" to folder.id,
                "authorId" to uid,
                "authorName" to authorName.take(100),
                "memberUids" to folder.memberUids,
                "title" to title.trim().ifBlank { "Shared Scan" }.take(160),
                "commentText" to commentText.trim().ifBlank { "Shared from ScanForge" }.take(1500),
                "pageCount" to pageCount.coerceIn(1, 500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            entryRef.set(payload).await()

            // Increment documentCount cleanly per rule lines 115-119
            db.collection("shared_folders").document(folder.id).update(
                mapOf(
                    "documentCount" to (folder.documentCount + 1).coerceAtMost(10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createShareLink(
        documentTitle: String,
        summaryText: String,
        passcode: String,
        ttlHours: Long
    ): Result<String> {
        val linkId = "sf_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "share_links/$linkId"
        return try {
            val uid = requireUserId()
            require(passcode.length >= 4) { "Passcode must be at least 4 characters" }
            val hash = AppLockManager.sha256Hex(passcode)
            val expiresAt = System.currentTimeMillis() + (ttlHours.coerceAtLeast(1L) * 3_600_000L)

            val payload = mapOf(
                "ownerId" to uid,
                "documentTitle" to documentTitle.trim().ifBlank { "Shared Document" }.take(160),
                "summaryText" to summaryText.trim().ifBlank { "Encrypted ScanForge document" }.take(4000),
                "passcodeHash" to hash,
                "expiresAtEpochMs" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("share_links").document(linkId).set(payload).await()
            Result.success(linkId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun verifyShareLink(linkId: String, passcode: String): Result<ShareLink> {
        val cleanId = linkId.trim()
        val path = "share_links/$cleanId"
        return try {
            requireUserId()
            require(cleanId.isNotEmpty()) { "Enter a valid Share Link ID" }
            val snap = db.collection("share_links").document(cleanId).get().await()
            val link = snap.toObject(ShareLink::class.java)
                ?: throw IllegalStateException("Share link not found.")
            if (link.expiresAtEpochMs <= System.currentTimeMillis()) {
                throw IllegalStateException("This share link has expired.")
            }
            if (AppLockManager.sha256Hex(passcode) != link.passcodeHash) {
                throw IllegalArgumentException("Incorrect share link passcode.")
            }
            Result.success(link)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun deleteShareLink(linkId: String): Result<Unit> {
        val path = "share_links/$linkId"
        return try {
            requireUserId()
            db.collection("share_links").document(linkId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun extractFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
}
