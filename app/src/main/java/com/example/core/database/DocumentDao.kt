package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {

    @Transaction
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeAllDocumentsWithPages(): Flow<List<DocumentWithPages>>

    @Transaction
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    suspend fun getAllDocumentsWithPagesOnce(): List<DocumentWithPages>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :documentId")
    fun observeDocumentWithPages(documentId: Long): Flow<DocumentWithPages?>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :documentId")
    suspend fun getDocumentWithPages(documentId: Long): DocumentWithPages?

    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM signatures ORDER BY createdAt DESC")
    fun observeSignatures(): Flow<List<SignatureEntity>>

    @Query("SELECT rowid FROM document_fts WHERE document_fts MATCH :ftsQuery")
    fun searchDocumentIdsFts(ftsQuery: String): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity): Long

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET folderId = :folderId, updatedAt = :updatedAt WHERE id = :documentId")
    suspend fun updateDocumentFolder(documentId: Long, folderId: Long?, updatedAt: Long)

    @Query("UPDATE documents SET cloudDocId = :cloudDocId, lastSyncedAt = :lastSyncedAt WHERE id = :documentId")
    suspend fun updateDocumentSyncStatus(documentId: Long, cloudDocId: String?, lastSyncedAt: Long?)

    @Query("DELETE FROM documents WHERE id = :documentId")
    suspend fun deleteDocumentById(documentId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<DocumentPageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPage(page: DocumentPageEntity): Long

    @Update
    suspend fun updatePage(page: DocumentPageEntity)

    @Update
    suspend fun updatePages(pages: List<DocumentPageEntity>)

    @Query("SELECT * FROM document_pages WHERE id = :pageId")
    suspend fun getPageById(pageId: Long): DocumentPageEntity?

    @Query("SELECT * FROM document_pages WHERE documentId = :documentId ORDER BY pageIndex ASC")
    suspend fun getPagesForDocument(documentId: Long): List<DocumentPageEntity>

    @Query("DELETE FROM document_pages WHERE id = :pageId")
    suspend fun deletePageById(pageId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("UPDATE documents SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderFromDocuments(folderId: Long)

    @Query("UPDATE folders SET parentId = NULL WHERE parentId = :folderId")
    suspend fun clearParentFromChildFolders(folderId: Long)

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: Long)

    @Query("SELECT * FROM tags WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getTagByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: TagEntity): Long

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTagById(tagId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDocumentTagCrossRef(crossRef: DocumentTagCrossRef)

    @Query("DELETE FROM document_tag_cross_ref WHERE documentId = :documentId AND tagId = :tagId")
    suspend fun deleteDocumentTagCrossRef(documentId: Long, tagId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignature(signature: SignatureEntity): Long

    @Query("DELETE FROM signatures WHERE id = :signatureId")
    suspend fun deleteSignatureById(signatureId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFts(fts: DocumentFtsEntity)

    @Query("DELETE FROM document_fts WHERE rowid = :docId")
    suspend fun deleteFtsByDocId(docId: Long)

    @Transaction
    suspend fun syncDocumentFts(docId: Long, title: String, tagsText: String, ocrText: String) {
        deleteFtsByDocId(docId)
        insertFts(
            DocumentFtsEntity(
                docId = docId,
                title = title,
                tagsText = tagsText,
                ocrText = ocrText
            )
        )
    }
}
