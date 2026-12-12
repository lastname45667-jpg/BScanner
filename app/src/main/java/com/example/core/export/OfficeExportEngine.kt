package com.example.core.export

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.FileProvider
import com.example.core.database.DocumentWithPages
import com.example.core.vision.BitmapLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PDF("PDF Document", "pdf", "application/pdf"),
    JPG("JPG Image", "jpg", "image/jpeg"),
    LONG_IMAGE("Long Stitched Image", "jpg", "image/jpeg"),
    DOCX("Word (.docx)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    XLSX("Excel (.xlsx)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    PPTX("PowerPoint (.pptx)", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    TXT("Plain Text (.txt)", "txt", "text/plain")
}

object OfficeExportEngine {

    suspend fun exportToTxt(document: DocumentWithPages, outFile: File): File = withContext(Dispatchers.IO) {
        outFile.parentFile?.mkdirs()
        val content = buildString {
            appendLine(document.document.title)
            appendLine("=".repeat(document.document.title.length.coerceIn(6, 40)))
            appendLine()
            document.pages.sortedBy { it.pageIndex }.forEachIndexed { idx, page ->
                appendLine("--- Page ${idx + 1} ---")
                val text = page.ocrText.ifBlank { "[No OCR text extracted yet for this page]" }
                appendLine(text)
                appendLine()
            }
        }
        outFile.writeText(content)
        outFile
    }

    suspend fun exportToLongStitchedImage(document: DocumentWithPages, outFile: File): File =
        withContext(Dispatchers.IO) {
            outFile.parentFile?.mkdirs()
            val pages = document.pages.sortedBy { it.pageIndex }
            require(pages.isNotEmpty()) { "Document has no pages" }

            val targetWidth = 1240
            val scaledBitmaps = mutableListOf<Bitmap>()
            try {
                var totalHeight = 0
                for (p in pages) {
                    val bmp = BitmapLoader.loadBitmapFromFile(p.processedImagePath) ?: continue
                    val scaledH = (bmp.height * (targetWidth.toFloat() / bmp.width.coerceAtLeast(1)))
                        .toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(bmp, targetWidth, scaledH, true)
                    bmp.recycle()
                    scaledBitmaps += scaled
                    totalHeight += scaledH + 16
                }
                require(scaledBitmaps.isNotEmpty()) { "Could not decode page bitmaps" }
                val stitched = Bitmap.createBitmap(
                    targetWidth,
                    totalHeight.coerceAtMost(14_000),
                    Bitmap.Config.ARGB_8888
                )
                val canvas = Canvas(stitched)
                canvas.drawColor(Color.WHITE)
                var y = 0f
                for (b in scaledBitmaps) {
                    if (y >= stitched.height) break
                    canvas.drawBitmap(b, 0f, y, null)
                    y += b.height + 16f
                }
                BitmapLoader.saveBitmapJpeg(stitched, outFile, quality = 90)
                stitched.recycle()
            } finally {
                scaledBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            }
            outFile
        }

    suspend fun exportToDocx(document: DocumentWithPages, outFile: File): File =
        withContext(Dispatchers.IO) {
            outFile.parentFile?.mkdirs()
            val pages = document.pages.sortedBy { it.pageIndex }
            val paragraphsXml = buildString {
                appendParagraph(document.document.title, bold = true)
                pages.forEachIndexed { idx, page ->
                    appendParagraph("Page ${idx + 1}", bold = true)
                    val body = page.ocrText.ifBlank { "Scanned page (${page.width}x${page.height}). Run OCR to populate text." }
                    body.lineSequence().forEach { line ->
                        appendParagraph(line, bold = false)
                    }
                }
            }
            val documentXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body>
                    $paragraphsXml
                    <w:sectPr/>
                  </w:body>
                </w:document>
            """.trimIndent()

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeZipEntry(
                    zip,
                    "[Content_Types].xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                    </Types>
                    """.trimIndent()
                )
                writeZipEntry(
                    zip,
                    "_rels/.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                    </Relationships>
                    """.trimIndent()
                )
                writeZipEntry(zip, "word/document.xml", documentXml)
            }
            outFile
        }

    suspend fun exportToXlsx(document: DocumentWithPages, outFile: File): File =
        withContext(Dispatchers.IO) {
            outFile.parentFile?.mkdirs()
            val pages = document.pages.sortedBy { it.pageIndex }
            val rows = mutableListOf<List<String>>()
            rows += listOf("Document", document.document.title)
            rows += listOf("Page", "Line", "Extracted Text")
            pages.forEachIndexed { pageIdx, page ->
                val lines = page.ocrText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                if (lines.isEmpty()) {
                    rows += listOf("Page ${pageIdx + 1}", "1", "[Scanned Image - No OCR text yet]")
                } else {
                    lines.forEachIndexed { lineIdx, line ->
                        // Split multi-space or tab separated columns cleanly
                        val cols = line.split(Regex("\\t|\\s{2,}")).filter { it.isNotBlank() }
                        rows += listOf("Page ${pageIdx + 1}", "${lineIdx + 1}") + cols
                    }
                }
            }

            val sheetRowsXml = buildString {
                rows.forEachIndexed { rowIdx, cells ->
                    val rNum = rowIdx + 1
                    append("<row r=\"$rNum\">")
                    cells.forEachIndexed { colIdx, text ->
                        val colRef = columnName(colIdx) + rNum
                        append("<c r=\"$colRef\" t=\"inlineStr\"><is><t>${escapeXml(text)}</t></is></c>")
                    }
                    append("</row>")
                }
            }

            val sheetXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>$sheetRowsXml</sheetData>
                </worksheet>
            """.trimIndent()

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeZipEntry(
                    zip,
                    "[Content_Types].xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    </Types>
                    """.trimIndent()
                )
                writeZipEntry(
                    zip,
                    "_rels/.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    </Relationships>
                    """.trimIndent()
                )
                writeZipEntry(
                    zip,
                    "xl/workbook.xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="ScanForgeOCR" sheetId="1" r:id="rId1"/>
                      </sheets>
                    </workbook>
                    """.trimIndent()
                )
                writeZipEntry(
                    zip,
                    "xl/_rels/workbook.xml.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                    </Relationships>
                    """.trimIndent()
                )
                writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheetXml)
            }
            outFile
        }

    suspend fun exportToPptx(document: DocumentWithPages, outFile: File): File =
        withContext(Dispatchers.IO) {
            outFile.parentFile?.mkdirs()
            val pages = document.pages.sortedBy { it.pageIndex }
            require(pages.isNotEmpty()) { "Document has no pages" }

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                val slideOverrides = pages.indices.joinToString("\n") { i ->
                    """<Override PartName="/ppt/slides/slide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
                }
                writeZipEntry(
                    zip,
                    "[Content_Types].xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
                      $slideOverrides
                    </Types>
                    """.trimIndent()
                )
                writeZipEntry(
                    zip,
                    "_rels/.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
                    </Relationships>
                    """.trimIndent()
                )
                val sldIdXml = pages.indices.joinToString("\n") { i ->
                    """<p:sldId id="${256 + i}" r:id="rId${i + 1}"/>"""
                }
                writeZipEntry(
                    zip,
                    "ppt/presentation.xml",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                      <p:sldIdLst>$sldIdXml</p:sldIdLst>
                      <p:sldSz cx="9144000" cy="6858000" type="screen4x3"/>
                      <p:notesSz cx="6858000" cy="9144000"/>
                    </p:presentation>
                    """.trimIndent()
                )
                val presRels = pages.indices.joinToString("\n") { i ->
                    """<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${i + 1}.xml"/>"""
                }
                writeZipEntry(
                    zip,
                    "ppt/_rels/presentation.xml.rels",
                    """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      $presRels
                    </Relationships>
                    """.trimIndent()
                )

                pages.forEachIndexed { idx, page ->
                    val slideTitle = "${document.document.title} — Page ${idx + 1}"
                    val bodyText = page.ocrText.ifBlank { "Scanned Page ${idx + 1} (${page.width}x${page.height})" }
                    val paras = bodyText.lineSequence().take(25).joinToString("") { line ->
                        "<a:p><a:r><a:t>${escapeXml(line)}</a:t></a:r></a:p>"
                    }
                    val slideXml = """
                        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                        <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                          <p:cSld>
                            <p:spTree>
                              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                              <p:grpSpPr/>
                              <p:sp>
                                <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                                <p:spPr><a:xfrm><a:off x="457200" y="274320"/><a:ext cx="8229600" cy="900000"/></a:xfrm></p:spPr>
                                <p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:t>${escapeXml(slideTitle)}</a:t></a:r></a:p></p:txBody>
                              </p:sp>
                              <p:sp>
                                <p:nvSpPr><p:cNvPr id="3" name="Content"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                                <p:spPr><a:xfrm><a:off x="457200" y="1300000"/><a:ext cx="8229600" cy="5000000"/></a:xfrm></p:spPr>
                                <p:txBody><a:bodyPr/><a:lstStyle/>$paras</p:txBody>
                              </p:sp>
                            </p:spTree>
                          </p:cSld>
                        </p:sld>
                    """.trimIndent()
                    writeZipEntry(zip, "ppt/slides/slide${idx + 1}.xml", slideXml)
                }
            }
            outFile
        }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }

    private fun StringBuilder.appendParagraph(text: String, bold: Boolean) {
        append("<w:p><w:r>")
        if (bold) append("<w:rPr><w:b/></w:rPr>")
        append("<w:t xml:space=\"preserve\">${escapeXml(text)}</w:t>")
        append("</w:r></w:p>")
    }

    private fun columnName(index: Int): String {
        var idx = index
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.append(('A'.code + (idx % 26)).toChar())
            idx = (idx / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
