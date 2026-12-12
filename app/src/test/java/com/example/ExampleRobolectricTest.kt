package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.DocumentRepository
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentPageEntity
import com.example.core.database.ScanForgeDatabase
import com.example.core.export.OfficeExportEngine
import com.example.core.model.DocumentFilterType
import com.example.core.model.DocumentQuad
import com.example.core.model.NormalizedPoint
import com.example.core.pdf.PdfCompressionPreset
import com.example.core.pdf.PdfEngine
import com.example.core.pdf.WatermarkConfig
import com.example.core.security.AppLockManager
import com.example.core.vision.DocumentFilterEngine
import com.example.core.vision.DocumentQuadDetector
import com.example.core.vision.PerspectiveWarper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ScanForge", appName)
    }

    @Test
    fun `room fts4 inserts and searches documents`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ScanForgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.documentDao()
            val docId = dao.insertDocument(
                DocumentEntity(title = "Acme Invoice 2026", pageCount = 1)
            )
            dao.insertPages(
                listOf(
                    DocumentPageEntity(
                        documentId = docId,
                        pageIndex = 0,
                        originalImagePath = "/tmp/orig.jpg",
                        processedImagePath = "/tmp/proc.jpg",
                        ocrText = "Total due 450 dollars"
                    )
                )
            )
            dao.syncDocumentFts(
                docId = docId,
                title = "Acme Invoice 2026",
                tagsText = "finance tax",
                ocrText = "Total due 450 dollars"
            )

            val matchedByTitle = dao.searchDocumentIdsFts("Acme*").first()
            assertEquals(listOf(docId), matchedByTitle)

            val matchedByOcr = dao.searchDocumentIdsFts("dollars*").first()
            assertEquals(listOf(docId), matchedByOcr)
        } finally {
            db.close()
        }
    }

    @Test
    fun `vision detector warper and all filters execute cleanly`() {
        val src = createSamplePageBitmap()

        val quad = DocumentQuadDetector.detectDocumentQuad(src)
        assertTrue(quad.topLeft.x in 0.02f..0.4f)
        assertTrue(quad.bottomRight.x in 0.6f..0.98f)

        val customQuad = DocumentQuad(
            topLeft = NormalizedPoint(0.15f, 0.14f),
            topRight = NormalizedPoint(0.85f, 0.14f),
            bottomRight = NormalizedPoint(0.85f, 0.86f),
            bottomLeft = NormalizedPoint(0.15f, 0.86f)
        )
        val warped = PerspectiveWarper.warpDocument(src, customQuad, rotationDegrees = 0)
        assertTrue(warped.width >= 200)
        assertTrue(warped.height >= 200)

        for (filter in DocumentFilterType.entries) {
            val filtered = DocumentFilterEngine.applyFilter(warped, filter)
            assertEquals(warped.width, filtered.width)
            assertEquals(warped.height, filtered.height)
            filtered.recycle()
        }
        warped.recycle()
        src.recycle()
    }

    @Test
    fun `fileprovider resolves URIs and shares files from non-activity context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val authority = "${context.packageName}.fileprovider"

        val dirs = listOf(
            File(context.cacheDir, "exports"),
            File(context.cacheDir, "mode_captures"),
            File(context.cacheDir, "temp_scans"),
            File(context.filesDir, "scans"),
            File(context.filesDir, "signatures")
        )

        dirs.forEachIndexed { idx, dir ->
            dir.mkdirs()
            val probe = File(dir, "probe_$idx.jpg").apply { writeText("ok") }
            val uri = FileProvider.getUriForFile(context, authority, probe)
            assertNotNull(uri)
            assertTrue(uri.toString().contains(authority))
            if (dir.name == "exports") {
                OfficeExportEngine.shareFile(context, probe, "image/jpeg", "Share Probe")
            }
            probe.delete()
        }
    }

    @Test
    fun `repository updates processed path uniquely and returns signature entity`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ScanForgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = DocumentRepository(context, db.documentDao())
            val bmp = createSamplePageBitmap()
            val draft = repo.prepareDraftFromBitmap(bmp)
            assertTrue(File(draft.originalPath).exists())
            assertTrue(File(draft.processedPath).exists())

            val docId = repo.saveDraftSession("Contract Scan", listOf(draft))
            // Temp draft files should be cleaned up after saving
            assertFalse(File(draft.originalPath).exists())
            assertFalse(File(draft.processedPath).exists())

            val savedDoc = repo.getDocumentOnce(docId)!!
            val page = savedDoc.pages.first()
            val initialPath = page.processedImagePath
            assertTrue(File(initialPath).exists())

            // Rotate page -> writes unique path and removes old file
            Thread.sleep(5)
            repo.rotatePage(page.id, 90)
            val afterRotate = repo.getDocumentOnce(docId)!!
            val rotatedPath = afterRotate.pages.first().processedImagePath
            assertNotEquals(initialPath, rotatedPath)
            assertTrue(File(rotatedPath).exists())
            assertFalse(File(initialPath).exists())
            assertEquals(rotatedPath, afterRotate.document.thumbnailPath)

            // Replace bitmap -> writes unique path
            Thread.sleep(5)
            repo.replacePageProcessedBitmap(page.id, bmp, alsoReplaceOriginal = false)
            val afterReplace = repo.getDocumentOnce(docId)!!
            val replacedPath = afterReplace.pages.first().processedImagePath
            assertNotEquals(rotatedPath, replacedPath)
            assertTrue(File(replacedPath).exists())

            // Save signature -> returns SignatureEntity immediately with valid PNG
            val sigBmp = Bitmap.createBitmap(120, 40, Bitmap.Config.ARGB_8888)
            val sigEntity = repo.saveSignature("Primary", sigBmp)
            assertTrue(sigEntity.id > 0L)
            assertTrue(File(sigEntity.imagePath).exists())

            sigBmp.recycle()
            bmp.recycle()
            repo.deleteDocument(docId)
            repo.deleteSignature(sigEntity)
        } finally {
            db.close()
        }
    }

    @Test
    fun `office exports and encrypted pdf export produce valid non-empty files`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ScanForgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = DocumentRepository(context, db.documentDao())
            val bmp = createSamplePageBitmap()
            val docId = repo.saveProcessedBitmapsAsDocument("Quarterly Report", listOf(bmp))
            val doc = repo.getDocumentOnce(docId)!!
            val pageId = doc.pages.first().id
            repo.updatePageOcrText(pageId, "Revenue\t12000\nMargin\t34%")
            val updatedDoc = repo.getDocumentOnce(docId)!!

            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val txt = OfficeExportEngine.exportToTxt(updatedDoc, File(exportDir, "test.txt"))
            assertTrue(txt.readText().contains("Quarterly Report"))

            val docx = OfficeExportEngine.exportToDocx(updatedDoc, File(exportDir, "test.docx"))
            ZipFile(docx).use { z -> assertNotNull(z.getEntry("word/document.xml")) }

            val xlsx = OfficeExportEngine.exportToXlsx(updatedDoc, File(exportDir, "test.xlsx"))
            ZipFile(xlsx).use { z -> assertNotNull(z.getEntry("xl/worksheets/sheet1.xml")) }

            val pptx = OfficeExportEngine.exportToPptx(updatedDoc, File(exportDir, "test.pptx"))
            ZipFile(pptx).use { z -> assertNotNull(z.getEntry("ppt/slides/slide1.xml")) }

            val stitched = OfficeExportEngine.exportToLongStitchedImage(updatedDoc, File(exportDir, "stitched.jpg"))
            assertTrue(stitched.length() > 500L)

            val pdfEngine = PdfEngine(context)
            val pdfFile = pdfEngine.exportDocumentToPdf(
                document = updatedDoc,
                outputFile = File(exportDir, "test.pdf"),
                preset = PdfCompressionPreset.MEDIUM,
                watermark = WatermarkConfig("CONFIDENTIAL"),
                password = "secret",
                includeOcrLayer = true
            )
            assertTrue(pdfFile.exists() && pdfFile.length() > 500L)
            val header = pdfFile.inputStream().use { s -> ByteArray(5).also { s.read(it) } }.decodeToString()
            assertEquals("%PDF-", header)

            bmp.recycle()
            repo.deleteDocument(docId)
        } finally {
            db.close()
        }
    }

    @Test
    fun `app lock manager hashes and verifies pin accurately`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = AppLockManager(context)
        manager.savePin("4829")
        val settings = manager.settingsFlow.first()
        assertTrue(settings.appLockEnabled)
        assertTrue(settings.hasPinSet)
        assertTrue(manager.verifyPin("4829", settings.pinHash))
        assertFalse(manager.verifyPin("1111", settings.pinHash))
        manager.setAppLockEnabled(false)
    }

    private fun createSamplePageBitmap(): Bitmap {
        val src = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        canvas.drawColor(Color.DKGRAY)
        val sheetPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(36f, 44f, 204f, 276f, sheetPaint)
        return src
    }
}
