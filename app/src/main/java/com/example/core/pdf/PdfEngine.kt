package com.example.core.pdf

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.core.database.DocumentPageEntity
import com.example.core.database.DocumentWithPages
import com.example.core.vision.BitmapLoader
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.min

enum class PdfCompressionPreset(
    val label: String,
    val maxDimensionPx: Int,
    val jpegQuality: Int,
    val estimateMultiplier: Float
) {
    ORIGINAL("Original", 4000, 95, 1.04f),
    HIGH("High (Balanced)", 2200, 82, 0.58f),
    MEDIUM("Medium (Email)", 1600, 68, 0.36f),
    LOW("Low (Smallest)", 1100, 50, 0.20f)
}

data class WatermarkConfig(
    val text: String,
    val opacity: Float = 0.22f,
    val colorArgb: Int = 0xFF1D4ED8.toInt(),
    val fontSizePt: Float = 26f
)

class PdfEngine(private val context: Context) {

    @Volatile
    private var initialized = false

    private fun ensureInit() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    initialized = true
                }
            }
        }
    }

    fun estimateCompressedPdfBytes(
        pages: List<DocumentPageEntity>,
        preset: PdfCompressionPreset
    ): Long {
        val rawTotal = pages.sumOf { File(it.processedImagePath).length().coerceAtLeast(16_000L) }
        val estimated = (rawTotal * preset.estimateMultiplier).toLong() + (pages.size * 2048L)
        return estimated.coerceAtLeast(4096L)
    }

    suspend fun exportDocumentToPdf(
        document: DocumentWithPages,
        outputFile: File,
        preset: PdfCompressionPreset = PdfCompressionPreset.HIGH,
        watermark: WatermarkConfig? = null,
        password: String? = null,
        includeOcrLayer: Boolean = true,
        selectedPageIds: Set<Long>? = null
    ): File = withContext(Dispatchers.IO) {
        ensureInit()
        outputFile.parentFile?.mkdirs()

        val orderedPages = document.pages
            .sortedBy { it.pageIndex }
            .filter { selectedPageIds == null || it.id in selectedPageIds }
        require(orderedPages.isNotEmpty()) { "No pages selected for PDF export" }

        PDDocument().use { pdDoc ->
            for (pageEntity in orderedPages) {
                val rawBmp = BitmapLoader.loadBitmapFromFile(pageEntity.processedImagePath) ?: continue
                val scaledBmp = downscaleIfNeeded(rawBmp, preset.maxDimensionPx)
                if (scaledBmp !== rawBmp) rawBmp.recycle()

                val jpgBytes = ByteArrayOutputStream().use { bos ->
                    scaledBmp.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, bos)
                    bos.toByteArray()
                }
                val imgW = scaledBmp.width.toFloat().coerceAtLeast(1f)
                val imgH = scaledBmp.height.toFloat().coerceAtLeast(1f)
                scaledBmp.recycle()

                // Fit nicely into A4 width (595pt) preserving aspect ratio
                val pageWidthPt = PDRectangle.A4.width
                val pageHeightPt = (pageWidthPt * (imgH / imgW)).coerceIn(320f, 1200f)
                val pdPage = PDPage(PDRectangle(pageWidthPt, pageHeightPt))
                pdDoc.addPage(pdPage)

                val pdImage = ByteArrayInputStream(jpgBytes).use { input ->
                    JPEGFactory.createFromStream(pdDoc, input)
                }

                PDPageContentStream(pdDoc, pdPage).use { cs ->
                    // 1. Draw scanned document bitmap filling the page
                    cs.drawImage(pdImage, 0f, 0f, pageWidthPt, pageHeightPt)

                    // 2. Invisible searchable OCR text layer
                    if (includeOcrLayer && pageEntity.ocrText.isNotBlank()) {
                        drawInvisibleOcrLayer(cs, pageEntity.ocrText, pageWidthPt, pageHeightPt)
                    }

                    // 3. Optional diagonal tiled watermark
                    if (watermark != null && watermark.text.isNotBlank()) {
                        drawDiagonalWatermark(cs, watermark, pageWidthPt, pageHeightPt)
                    }
                }
            }

            if (!password.isNullOrBlank()) {
                val ap = AccessPermission()
                val spp = StandardProtectionPolicy(password, password, ap).apply {
                    encryptionKeyLength = 256
                    permissions = ap
                }
                pdDoc.protect(spp)
            }

            pdDoc.save(outputFile)
        }
        outputFile
    }

    suspend fun mergePdfFiles(inputs: List<File>, outputFile: File): File = withContext(Dispatchers.IO) {
        ensureInit()
        outputFile.parentFile?.mkdirs()
        val merger = PDFMergerUtility().apply {
            destinationFileName = outputFile.absolutePath
            inputs.filter { it.exists() }.forEach { addSource(it) }
        }
        merger.mergeDocuments(null)
        outputFile
    }

    fun printPdfFile(activity: Activity, documentTitle: String, pdfFile: File) {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(
                    "${documentTitle.ifBlank { "ScanForge" }}.pdf"
                )
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Destination descriptor unavailable")
                    return
                }
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.localizedMessage ?: "Print write failed")
                }
            }
        }
        printManager.print("ScanForge - $documentTitle", adapter, null)
    }

    private fun downscaleIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun drawInvisibleOcrLayer(
        cs: PDPageContentStream,
        rawText: String,
        pageW: Float,
        pageH: Float
    ) {
        val lines = rawText
            .lineSequence()
            .map { sanitizePdfFontText(it) }
            .filter { it.isNotBlank() }
            .take(80)
            .toList()
        if (lines.isEmpty()) return

        val fontSize = 10f
        val lineStep = ((pageH - 40f) / lines.size.coerceAtLeast(1)).coerceIn(11f, 24f)
        cs.saveGraphicsState()
        cs.setRenderingMode(RenderingMode.NEITHER)
        cs.setFont(PDType1Font.HELVETICA, fontSize)
        var y = pageH - 28f
        for (line in lines) {
            if (y < 16f) break
            cs.beginText()
            cs.newLineAtOffset(24f, min(y, pageH - 20f))
            cs.showText(line.take(140))
            cs.endText()
            y -= lineStep
        }
        cs.restoreGraphicsState()
    }

    private fun drawDiagonalWatermark(
        cs: PDPageContentStream,
        watermark: WatermarkConfig,
        pageW: Float,
        pageH: Float
    ) {
        val safeText = sanitizePdfFontText(watermark.text).take(40)
        if (safeText.isBlank()) return

        val r = (watermark.colorArgb ushr 16) and 0xFF
        val g = (watermark.colorArgb ushr 8) and 0xFF
        val b = watermark.colorArgb and 0xFF

        cs.saveGraphicsState()
        val gs = PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = watermark.opacity.coerceIn(0.05f, 0.85f)
        }
        cs.setGraphicsStateParameters(gs)
        cs.setNonStrokingColor(r, g, b)
        cs.setFont(PDType1Font.HELVETICA_BOLD, watermark.fontSizePt.coerceIn(12f, 54f))

        val stepX = 210f
        val stepY = 180f
        var x = 40f
        while (x < pageW) {
            var y = 60f
            while (y < pageH) {
                cs.beginText()
                val matrix = Matrix.getRotateInstance(Math.toRadians(35.0), x, y)
                cs.setTextMatrix(matrix)
                cs.showText(safeText)
                cs.endText()
                y += stepY
            }
            x += stepX
        }
        cs.restoreGraphicsState()
    }

    private fun sanitizePdfFontText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch.code in 32..126) {
                sb.append(ch)
            } else if (ch == '\t') {
                sb.append(' ')
            }
        }
        return sb.toString().trim()
    }
}
