package com.example.core.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.core.database.DocumentDao
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentPageEntity
import com.example.core.database.DocumentTagCrossRef
import com.example.core.database.DocumentWithPages
import com.example.core.database.FolderEntity
import com.example.core.database.SignatureEntity
import com.example.core.database.TagEntity
import com.example.core.model.DocumentFilterType
import com.example.core.model.DocumentQuad
import com.example.core.vision.BitmapLoader
import com.example.core.vision.DocumentFilterEngine
import com.example.core.vision.DocumentQuadDetector
import com.example.core.vision.PerspectiveWarper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class DraftScanPage(
    val id: String = UUID.randomUUID().toString(),
    val originalPath: String,
    val processedPath: String,
    val quad: DocumentQuad = DocumentQuad.DEFAULT,
    val rotationDegrees: Int = 0,
    val filter: DocumentFilterType = DocumentFilterType.MAGIC_COLOR,
    val brightnessOffset: Float = 0f,
    val contrastScale: Float = 1f,
    val width: Int = 0,
    val height: Int = 0
)

class DocumentRepository(
    private val context: Context,
    private val dao: DocumentDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    val allDocuments: Flow<List<DocumentWithPages>> = dao.observeAllDocumentsWithPages()
    val folders: Flow<List<FolderEntity>> = dao.observeFolders()
    val tags: Flow<List<TagEntity>> = dao.observeTags()
    val signatures: Flow<List<SignatureEntity>> = dao.observeSignatures()

    fun observeDocument(documentId: Long): Flow<DocumentWithPages?> =
        dao.observeDocumentWithPages(documentId)

    suspend fun getDocumentOnce(documentId: Long): DocumentWithPages? = withContext(Dispatchers.IO) {
        dao.getDocumentWithPages(documentId)
    }

    suspend fun getAllDocumentsOnce(): List<DocumentWithPages> = withContext(Dispatchers.IO) {
        dao.getAllDocumentsWithPagesOnce()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun searchDocuments(queryFlow: Flow<String>): Flow<List<DocumentWithPages>> {
        return queryFlow.flatMapLatest { rawQuery ->
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) {
                dao.observeAllDocumentsWithPages()
            } else {
                val ftsQuery = buildSafeFtsPrefixQuery(trimmed)
                val ftsIdsFlow = if (ftsQuery.isNotBlank()) {
                    dao.searchDocumentIdsFts(ftsQuery)
                } else {
                    flowOf(emptyList())
                }
                combine(dao.observeAllDocumentsWithPages(), ftsIdsFlow) { allDocs, matchedIds ->
                    val idSet = matchedIds.toHashSet()
                    val lower = trimmed.lowercase()
                    allDocs.filter { doc ->
                        doc.document.id in idSet ||
                            doc.document.title.lowercase().contains(lower) ||
                            doc.tags.any { it.name.lowercase().contains(lower) } ||
                            doc.pages.any { it.ocrText.lowercase().contains(lower) }
                    }
                }
            }
        }
    }

    suspend fun prepareDraftFromUri(uri: Uri): DraftScanPage? = withContext(Dispatchers.IO) {
        val bitmap = BitmapLoader.loadBitmapWithExif(context, uri) ?: return@withContext null
        try {
            prepareDraftFromBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun prepareDraftFromFile(rawFile: File): DraftScanPage? = withContext(Dispatchers.IO) {
        val bitmap = BitmapLoader.loadBitmapFromFile(rawFile.absolutePath) ?: return@withContext null
        try {
            prepareDraftFromBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun prepareDraftFromBitmap(bitmap: Bitmap): DraftScanPage = withContext(Dispatchers.IO) {
        val sessionDir = File(context.cacheDir, "temp_scans").apply { mkdirs() }
        val pageId = UUID.randomUUID().toString()
        val originalFile = File(sessionDir, "orig_$pageId.jpg")
        BitmapLoader.saveBitmapJpeg(bitmap, originalFile, quality = 94)

        val detectedQuad = DocumentQuadDetector.detectDocumentQuad(bitmap)
        val warped = PerspectiveWarper.warpDocument(bitmap, detectedQuad, rotationDegrees = 0)
        val filtered = DocumentFilterEngine.applyFilter(warped, DocumentFilterType.MAGIC_COLOR)
        val processedFile = File(sessionDir, "proc_$pageId.jpg")
        BitmapLoader.saveBitmapJpeg(filtered, processedFile, quality = 90)

        val w = filtered.width
        val h = filtered.height
        warped.recycle()
        filtered.recycle()

        DraftScanPage(
            id = pageId,
            originalPath = originalFile.absolutePath,
            processedPath = processedFile.absolutePath,
            quad = detectedQuad,
            rotationDegrees = 0,
            filter = DocumentFilterType.MAGIC_COLOR,
            width = w,
            height = h
        )
    }

    suspend fun reprocessDraft(
        draft: DraftScanPage,
        quad: DocumentQuad = draft.quad,
        rotationDegrees: Int = draft.rotationDegrees,
        filter: DocumentFilterType = draft.filter,
        brightnessOffset: Float = draft.brightnessOffset,
        contrastScale: Float = draft.contrastScale
    ): DraftScanPage = withContext(Dispatchers.IO) {
        val source = BitmapLoader.loadBitmapFromFile(draft.originalPath)
            ?: return@withContext draft
        val warped = PerspectiveWarper.warpDocument(source, quad, rotationDegrees)
        val filtered = DocumentFilterEngine.applyFilter(
            warped,
            filter,
            brightnessOffset = brightnessOffset,
            contrastScale = contrastScale
        )
        val sessionDir = File(context.cacheDir, "temp_scans").apply { mkdirs() }
        val outFile = File(sessionDir, "proc_${draft.id}_${System.currentTimeMillis()}.jpg")
        BitmapLoader.saveBitmapJpeg(filtered, outFile, quality = 90)
        val oldProc = File(draft.processedPath)
        if (oldProc.exists() && oldProc.absolutePath.startsWith(sessionDir.absolutePath)) {
            oldProc.delete()
        }
        val w = filtered.width
        val h = filtered.height
        source.recycle()
        warped.recycle()
        filtered.recycle()

        draft.copy(
            processedPath = outFile.absolutePath,
            quad = quad,
            rotationDegrees = ((rotationDegrees % 360) + 360) % 360,
            filter = filter,
            brightnessOffset = brightnessOffset,
            contrastScale = contrastScale,
            width = w,
            height = h
        )
    }

    suspend fun saveDraftSession(
        title: String,
        pages: List<DraftScanPage>,
        folderId: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "Cannot save empty document" }
        val now = System.currentTimeMillis()
        val finalTitle = title.ifBlank { "Scan ${now % 10000}" }
        val docId = dao.insertDocument(
            DocumentEntity(
                title = finalTitle,
                folderId = folderId,
                createdAt = now,
                updatedAt = now,
                pageCount = pages.size
            )
        )

        val permanentDir = File(context.filesDir, "scans/doc_$docId").apply { mkdirs() }
        var totalSize = 0L
        var thumbPath = ""

        val pageEntities = pages.mapIndexed { idx, draft ->
            val origTarget = File(permanentDir, "page_${idx}_orig.jpg")
            val procTarget = File(permanentDir, "page_${idx}_proc.jpg")
            File(draft.originalPath).copyTo(origTarget, overwrite = true)
            File(draft.processedPath).copyTo(procTarget, overwrite = true)

            totalSize += procTarget.length()
            if (idx == 0) thumbPath = procTarget.absolutePath

            DocumentPageEntity(
                documentId = docId,
                pageIndex = idx,
                originalImagePath = origTarget.absolutePath,
                processedImagePath = procTarget.absolutePath,
                filterType = draft.filter.name,
                quadPointsJson = json.encodeToString(draft.quad),
                rotationDegrees = draft.rotationDegrees,
                ocrText = "",
                width = draft.width,
                height = draft.height,
                createdAt = now
            )
        }

        dao.insertPages(pageEntities)
        dao.updateDocument(
            DocumentEntity(
                id = docId,
                title = finalTitle,
                folderId = folderId,
                createdAt = now,
                updatedAt = now,
                pageCount = pageEntities.size,
                thumbnailPath = thumbPath,
                totalSizeBytes = totalSize
            )
        )
        dao.syncDocumentFts(
            docId = docId,
            title = finalTitle,
            tagsText = "",
            ocrText = ""
        )
        val tempScansDir = File(context.cacheDir, "temp_scans").absolutePath
        pages.forEach { draft ->
            listOf(draft.originalPath, draft.processedPath).forEach { p ->
                val f = File(p)
                if (f.exists() && f.absolutePath.startsWith(tempScansDir)) {
                    runCatching { f.delete() }
                }
            }
        }
        docId
    }

    suspend fun saveProcessedBitmapsAsDocument(
        title: String,
        bitmaps: List<Bitmap>,
        filter: DocumentFilterType = DocumentFilterType.ORIGINAL,
        folderId: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        require(bitmaps.isNotEmpty()) { "Cannot save empty bitmap list" }
        val now = System.currentTimeMillis()
        val finalTitle = title.ifBlank { "Scan ${now % 10000}" }
        val docId = dao.insertDocument(
            DocumentEntity(
                title = finalTitle,
                folderId = folderId,
                createdAt = now,
                updatedAt = now,
                pageCount = bitmaps.size
            )
        )
        val permanentDir = File(context.filesDir, "scans/doc_$docId").apply { mkdirs() }
        var totalSize = 0L
        var thumbPath = ""

        val pageEntities = bitmaps.mapIndexed { idx, bmp ->
            val origTarget = File(permanentDir, "page_${idx}_orig_${now}.jpg")
            val procTarget = File(permanentDir, "page_${idx}_proc_${now}.jpg")
            BitmapLoader.saveBitmapJpeg(bmp, origTarget, quality = 94)
            val filtered = DocumentFilterEngine.applyFilter(bmp, filter)
            BitmapLoader.saveBitmapJpeg(filtered, procTarget, quality = 92)
            val w = filtered.width
            val h = filtered.height
            filtered.recycle()

            totalSize += procTarget.length()
            if (idx == 0) thumbPath = procTarget.absolutePath

            DocumentPageEntity(
                documentId = docId,
                pageIndex = idx,
                originalImagePath = origTarget.absolutePath,
                processedImagePath = procTarget.absolutePath,
                filterType = filter.name,
                quadPointsJson = json.encodeToString(DocumentQuad.DEFAULT),
                rotationDegrees = 0,
                ocrText = "",
                width = w,
                height = h,
                createdAt = now
            )
        }
        dao.insertPages(pageEntities)
        dao.updateDocument(
            DocumentEntity(
                id = docId,
                title = finalTitle,
                folderId = folderId,
                createdAt = now,
                updatedAt = now,
                pageCount = pageEntities.size,
                thumbnailPath = thumbPath,
                totalSizeBytes = totalSize
            )
        )
        dao.syncDocumentFts(docId, finalTitle, "", "")
        docId
    }

    suspend fun updatePageFilter(
        pageId: Long,
        newFilter: DocumentFilterType
    ) = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext
        val orig = BitmapLoader.loadBitmapFromFile(page.originalImagePath) ?: return@withContext
        val quad = runCatching {
            if (page.quadPointsJson.isNotBlank()) json.decodeFromString<DocumentQuad>(page.quadPointsJson)
            else DocumentQuad.DEFAULT
        }.getOrDefault(DocumentQuad.DEFAULT)

        val warped = PerspectiveWarper.warpDocument(orig, quad, page.rotationDegrees)
        val filtered = DocumentFilterEngine.applyFilter(warped, newFilter)
        val permanentDir = File(context.filesDir, "scans/doc_${page.documentId}").apply { mkdirs() }
        val target = File(permanentDir, "page_${page.pageIndex}_proc_${System.currentTimeMillis()}.jpg")
        BitmapLoader.saveBitmapJpeg(filtered, target, quality = 90)
        val oldProc = File(page.processedImagePath)
        val w = filtered.width
        val h = filtered.height
        orig.recycle()
        warped.recycle()
        filtered.recycle()

        dao.updatePage(
            page.copy(
                processedImagePath = target.absolutePath,
                filterType = newFilter.name,
                width = w,
                height = h
            )
        )
        if (oldProc.exists() && oldProc.absolutePath != target.absolutePath) {
            runCatching { oldProc.delete() }
        }
        refreshDocumentStats(page.documentId)
    }

    suspend fun replacePageProcessedBitmap(
        pageId: Long,
        newBitmap: Bitmap,
        alsoReplaceOriginal: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext
        val permanentDir = File(context.filesDir, "scans/doc_${page.documentId}").apply { mkdirs() }
        val newProcFile = File(permanentDir, "page_${page.pageIndex}_proc_${System.currentTimeMillis()}.jpg")
        BitmapLoader.saveBitmapJpeg(newBitmap, newProcFile, quality = 92)
        val oldProc = File(page.processedImagePath)
        if (alsoReplaceOriginal) {
            val origFile = File(page.originalImagePath)
            BitmapLoader.saveBitmapJpeg(newBitmap, origFile, quality = 94)
        }
        dao.updatePage(
            page.copy(
                processedImagePath = newProcFile.absolutePath,
                width = newBitmap.width,
                height = newBitmap.height
            )
        )
        if (oldProc.exists() && oldProc.absolutePath != newProcFile.absolutePath) {
            runCatching { oldProc.delete() }
        }
        refreshDocumentStats(page.documentId)
    }

    suspend fun appendBitmapPageToDocument(documentId: Long, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val existing = dao.getPagesForDocument(documentId)
        val nextIdx = (existing.maxOfOrNull { it.pageIndex } ?: -1) + 1
        val now = System.currentTimeMillis()
        val permanentDir = File(context.filesDir, "scans/doc_$documentId").apply { mkdirs() }
        val origTarget = File(permanentDir, "page_${nextIdx}_orig_$now.jpg")
        val procTarget = File(permanentDir, "page_${nextIdx}_proc_$now.jpg")
        BitmapLoader.saveBitmapJpeg(bitmap, origTarget, quality = 94)
        BitmapLoader.saveBitmapJpeg(bitmap, procTarget, quality = 92)
        dao.insertPage(
            DocumentPageEntity(
                documentId = documentId,
                pageIndex = nextIdx,
                originalImagePath = origTarget.absolutePath,
                processedImagePath = procTarget.absolutePath,
                filterType = DocumentFilterType.ORIGINAL.name,
                quadPointsJson = json.encodeToString(DocumentQuad.DEFAULT),
                width = bitmap.width,
                height = bitmap.height,
                createdAt = now
            )
        )
        refreshDocumentStats(documentId)
    }

    suspend fun rotatePage(pageId: Long, deltaDegrees: Int = 90) = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext
        val proc = BitmapLoader.loadBitmapFromFile(page.processedImagePath) ?: return@withContext
        val matrix = android.graphics.Matrix().apply { postRotate(deltaDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(proc, 0, 0, proc.width, proc.height, matrix, true)
        val permanentDir = File(context.filesDir, "scans/doc_${page.documentId}").apply { mkdirs() }
        val newProcFile = File(permanentDir, "page_${page.pageIndex}_proc_${System.currentTimeMillis()}.jpg")
        BitmapLoader.saveBitmapJpeg(rotated, newProcFile, quality = 92)
        val oldProc = File(page.processedImagePath)
        val newRot = ((page.rotationDegrees + deltaDegrees) % 360 + 360) % 360
        dao.updatePage(
            page.copy(
                processedImagePath = newProcFile.absolutePath,
                rotationDegrees = newRot,
                width = rotated.width,
                height = rotated.height
            )
        )
        proc.recycle()
        rotated.recycle()
        if (oldProc.exists() && oldProc.absolutePath != newProcFile.absolutePath) {
            runCatching { oldProc.delete() }
        }
        refreshDocumentStats(page.documentId)
    }

    suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = withContext(Dispatchers.IO) {
        val pages = dao.getPagesForDocument(documentId).associateBy { it.id }
        val updated = orderedPageIds.mapIndexedNotNull { newIdx, id ->
            pages[id]?.copy(pageIndex = newIdx)
        }
        if (updated.isNotEmpty()) {
            dao.updatePages(updated)
            refreshDocumentStats(documentId)
        }
    }

    suspend fun deletePageFromDocument(pageId: Long): Boolean = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext false
        val remaining = dao.getPagesForDocument(page.documentId).filter { it.id != pageId }
        if (remaining.isEmpty()) {
            return@withContext false // Keep at least 1 page; caller deletes entire document instead
        }
        dao.deletePageById(pageId)
        runCatching { File(page.processedImagePath).delete() }
        runCatching { File(page.originalImagePath).delete() }
        val reindexed = remaining.sortedBy { it.pageIndex }.mapIndexed { index, entity ->
            entity.copy(pageIndex = index)
        }
        dao.updatePages(reindexed)
        refreshDocumentStats(page.documentId)
        true
    }

    suspend fun extractPagesAsNewDocument(
        sourceDocId: Long,
        selectedPageIds: Set<Long>,
        newTitle: String
    ): Long? = withContext(Dispatchers.IO) {
        val source = dao.getDocumentWithPages(sourceDocId) ?: return@withContext null
        val chosen = source.pages.filter { it.id in selectedPageIds }.sortedBy { it.pageIndex }
        if (chosen.isEmpty()) return@withContext null
        val now = System.currentTimeMillis()
        val finalTitle = newTitle.ifBlank { "${source.document.title} (Extract)" }
        val newDocId = dao.insertDocument(
            DocumentEntity(
                title = finalTitle,
                folderId = source.document.folderId,
                createdAt = now,
                updatedAt = now,
                pageCount = chosen.size
            )
        )
        val permanentDir = File(context.filesDir, "scans/doc_$newDocId").apply { mkdirs() }
        var totalSize = 0L
        var thumb = ""
        val copied = chosen.mapIndexed { idx, srcPage ->
            val origDst = File(permanentDir, "page_${idx}_orig_$now.jpg")
            val procDst = File(permanentDir, "page_${idx}_proc_$now.jpg")
            File(srcPage.originalImagePath).takeIf { it.exists() }?.copyTo(origDst, overwrite = true)
            File(srcPage.processedImagePath).takeIf { it.exists() }?.copyTo(procDst, overwrite = true)
            totalSize += procDst.length()
            if (idx == 0) thumb = procDst.absolutePath
            DocumentPageEntity(
                documentId = newDocId,
                pageIndex = idx,
                originalImagePath = origDst.absolutePath,
                processedImagePath = procDst.absolutePath,
                filterType = srcPage.filterType,
                quadPointsJson = srcPage.quadPointsJson,
                rotationDegrees = srcPage.rotationDegrees,
                ocrText = srcPage.ocrText,
                width = srcPage.width,
                height = srcPage.height,
                createdAt = now
            )
        }
        dao.insertPages(copied)
        dao.updateDocument(
            DocumentEntity(
                id = newDocId,
                title = finalTitle,
                folderId = source.document.folderId,
                createdAt = now,
                updatedAt = now,
                pageCount = copied.size,
                thumbnailPath = thumb,
                totalSizeBytes = totalSize
            )
        )
        dao.syncDocumentFts(
            newDocId,
            finalTitle,
            "",
            copied.joinToString("\n") { it.ocrText }
        )
        newDocId
    }

    suspend fun mergeDocuments(documentIds: List<Long>, mergedTitle: String): Long? = withContext(Dispatchers.IO) {
        val docs = documentIds.mapNotNull { dao.getDocumentWithPages(it) }
        val allPages = docs.flatMap { it.pages.sortedBy { p -> p.pageIndex } }
        if (allPages.isEmpty()) return@withContext null

        val now = System.currentTimeMillis()
        val title = mergedTitle.ifBlank { "Merged Document (${docs.size})" }
        val newDocId = dao.insertDocument(
            DocumentEntity(
                title = title,
                createdAt = now,
                updatedAt = now,
                pageCount = allPages.size
            )
        )
        val permanentDir = File(context.filesDir, "scans/doc_$newDocId").apply { mkdirs() }
        var totalSize = 0L
        var thumb = ""

        val mergedPages = allPages.mapIndexed { idx, srcPage ->
            val origDst = File(permanentDir, "page_${idx}_orig_$now.jpg")
            val procDst = File(permanentDir, "page_${idx}_proc_$now.jpg")
            File(srcPage.originalImagePath).takeIf { it.exists() }?.copyTo(origDst, overwrite = true)
            File(srcPage.processedImagePath).takeIf { it.exists() }?.copyTo(procDst, overwrite = true)
            totalSize += procDst.length()
            if (idx == 0) thumb = procDst.absolutePath
            DocumentPageEntity(
                documentId = newDocId,
                pageIndex = idx,
                originalImagePath = origDst.absolutePath,
                processedImagePath = procDst.absolutePath,
                filterType = srcPage.filterType,
                quadPointsJson = srcPage.quadPointsJson,
                rotationDegrees = srcPage.rotationDegrees,
                ocrText = srcPage.ocrText,
                width = srcPage.width,
                height = srcPage.height,
                createdAt = now
            )
        }
        dao.insertPages(mergedPages)
        dao.updateDocument(
            DocumentEntity(
                id = newDocId,
                title = title,
                createdAt = now,
                updatedAt = now,
                pageCount = mergedPages.size,
                thumbnailPath = thumb,
                totalSizeBytes = totalSize
            )
        )
        dao.syncDocumentFts(
            newDocId,
            title,
            "",
            mergedPages.joinToString("\n") { it.ocrText }
        )
        newDocId
    }

    suspend fun updatePageOcrText(pageId: Long, ocrText: String) = withContext(Dispatchers.IO) {
        val page = dao.getPageById(pageId) ?: return@withContext
        dao.updatePage(page.copy(ocrText = ocrText))
        syncFtsForDocument(page.documentId)
    }

    suspend fun createFolder(name: String, parentId: Long? = null, colorHex: String = "#1D4ED8"): Long =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            require(clean.isNotEmpty()) { "Folder name cannot be empty" }
            dao.insertFolder(
                FolderEntity(
                    name = clean,
                    parentId = parentId,
                    colorHex = colorHex
                )
            )
        }

    suspend fun deleteFolder(folderId: Long) = withContext(Dispatchers.IO) {
        dao.clearFolderFromDocuments(folderId)
        dao.clearParentFromChildFolders(folderId)
        dao.deleteFolderById(folderId)
    }

    suspend fun moveDocumentToFolder(documentId: Long, folderId: Long?) = withContext(Dispatchers.IO) {
        dao.updateDocumentFolder(documentId, folderId, System.currentTimeMillis())
    }

    suspend fun createOrGetTag(name: String, colorHex: String = "#06B6D4"): TagEntity =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            val existing = dao.getTagByName(clean)
            if (existing != null) return@withContext existing
            val id = dao.insertTag(TagEntity(name = clean, colorHex = colorHex))
            TagEntity(id = id, name = clean, colorHex = colorHex)
        }

    suspend fun addTagToDocument(documentId: Long, tagName: String) = withContext(Dispatchers.IO) {
        val clean = tagName.trim()
        if (clean.isEmpty()) return@withContext
        val tag = createOrGetTag(clean)
        dao.insertDocumentTagCrossRef(DocumentTagCrossRef(documentId = documentId, tagId = tag.id))
        syncFtsForDocument(documentId)
    }

    suspend fun removeTagFromDocument(documentId: Long, tagId: Long) = withContext(Dispatchers.IO) {
        dao.deleteDocumentTagCrossRef(documentId, tagId)
        syncFtsForDocument(documentId)
    }

    suspend fun saveSignature(name: String, bitmap: Bitmap): SignatureEntity = withContext(Dispatchers.IO) {
        val sigDir = File(context.filesDir, "signatures").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val file = File(sigDir, "sig_$now.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val entity = SignatureEntity(
            name = name.ifBlank { "Signature ${now % 1000}" },
            imagePath = file.absolutePath,
            createdAt = now
        )
        val id = dao.insertSignature(entity)
        entity.copy(id = id)
    }

    suspend fun deleteSignature(signature: SignatureEntity) = withContext(Dispatchers.IO) {
        dao.deleteSignatureById(signature.id)
        runCatching { File(signature.imagePath).delete() }
    }

    suspend fun markDocumentSynced(documentId: Long, cloudDocId: String) = withContext(Dispatchers.IO) {
        dao.updateDocumentSyncStatus(documentId, cloudDocId, System.currentTimeMillis())
    }

    suspend fun renameDocument(documentId: Long, newTitle: String) = withContext(Dispatchers.IO) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return@withContext
        val doc = dao.getDocumentWithPages(documentId) ?: return@withContext
        dao.updateDocument(
            doc.document.copy(
                title = clean,
                updatedAt = System.currentTimeMillis()
            )
        )
        val tagsText = doc.tags.joinToString(" ") { it.name }
        val ocrText = doc.pages.joinToString("\n") { it.ocrText }
        dao.syncDocumentFts(documentId, clean, tagsText, ocrText)
    }

    suspend fun deleteDocument(documentId: Long) = withContext(Dispatchers.IO) {
        dao.deleteFtsByDocId(documentId)
        dao.deleteDocumentById(documentId)
        val dir = File(context.filesDir, "scans/doc_$documentId")
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    private suspend fun refreshDocumentStats(documentId: Long) {
        val docWithPages = dao.getDocumentWithPages(documentId) ?: return
        val ordered = docWithPages.pages.sortedBy { it.pageIndex }
        val totalSize = ordered.sumOf { File(it.processedImagePath).length() }
        val thumb = ordered.firstOrNull()?.processedImagePath.orEmpty()
        dao.updateDocument(
            docWithPages.document.copy(
                pageCount = ordered.size.coerceAtLeast(1),
                thumbnailPath = thumb,
                updatedAt = System.currentTimeMillis(),
                totalSizeBytes = totalSize
            )
        )
        val tagsText = docWithPages.tags.joinToString(" ") { it.name }
        val ocrText = ordered.joinToString("\n") { it.ocrText }
        dao.syncDocumentFts(documentId, docWithPages.document.title, tagsText, ocrText)
    }

    private suspend fun syncFtsForDocument(documentId: Long) {
        val docWithPages = dao.getDocumentWithPages(documentId) ?: return
        val tagsText = docWithPages.tags.joinToString(" ") { it.name }
        val ocrText = docWithPages.pages.sortedBy { it.pageIndex }.joinToString("\n") { it.ocrText }
        dao.syncDocumentFts(documentId, docWithPages.document.title, tagsText, ocrText)
    }

    private fun buildSafeFtsPrefixQuery(raw: String): String {
        val tokens = raw
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        return tokens.joinToString(" ") { "$it*" }
    }
}
