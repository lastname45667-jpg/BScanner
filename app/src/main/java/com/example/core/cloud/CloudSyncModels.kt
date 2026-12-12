package com.example.core.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class SyncedDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localDocId: Long = 0L,
    val title: String = "",
    val pageCount: Int = 1,
    val folderName: String? = null,
    val tags: List<String> = emptyList(),
    val ocrPreview: String? = null,
    val totalSizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedFolder(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val memberUids: List<String> = emptyList(),
    val memberEmails: List<String> = emptyList(),
    val permission: String = "comment",
    val documentCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedFolderEntry(
    @DocumentId val id: String = "",
    val folderId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val commentText: String = "",
    val pageCount: Int = 1,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShareLink(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val documentTitle: String = "",
    val summaryText: String = "",
    val passcodeHash: String = "",
    val expiresAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
