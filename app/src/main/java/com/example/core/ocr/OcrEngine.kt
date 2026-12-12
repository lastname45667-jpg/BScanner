package com.example.core.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrBlockBox(
    val index: Int,
    val text: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

data class OcrPageResult(
    val fullText: String,
    val blocks: List<OcrBlockBox>
)

object OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): OcrPageResult = withContext(Dispatchers.Default) {
        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        val inputImage = InputImage.fromBitmap(bitmap, 0)

        val visionText = suspendCancellableCoroutine { cont ->
            recognizer.process(inputImage)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }

        val blocks = visionText.textBlocks.mapIndexedNotNull { idx, block ->
            val rect: Rect = block.boundingBox ?: return@mapIndexedNotNull null
            val clean = block.text.trim()
            if (clean.isEmpty()) return@mapIndexedNotNull null
            OcrBlockBox(
                index = idx,
                text = clean,
                leftNorm = (rect.left / w).coerceIn(0f, 1f),
                topNorm = (rect.top / h).coerceIn(0f, 1f),
                rightNorm = (rect.right / w).coerceIn(0f, 1f),
                bottomNorm = (rect.bottom / h).coerceIn(0f, 1f)
            )
        }
        OcrPageResult(
            fullText = visionText.text.trim(),
            blocks = blocks
        )
    }

    /**
     * Inpaint background color around a bounding box by sampling its border pixels,
     * then render replacement text matching estimated font size & foreground ink contrast.
     */
    fun inpaintAndRenderTextBlocks(
        source: Bitmap,
        replacements: List<Pair<OcrBlockBox, String>>,
        drawBadgeBorder: Boolean = false
    ): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        for ((box, newText) in replacements) {
            if (newText.isBlank()) continue
            val left = (box.leftNorm * w).toInt().coerceIn(0, out.width - 1)
            val top = (box.topNorm * h).toInt().coerceIn(0, out.height - 1)
            val right = (box.rightNorm * w).toInt().coerceIn(left + 4, out.width)
            val bottom = (box.bottomNorm * h).toInt().coerceIn(top + 4, out.height)

            val bgColor = sampleBorderMedianColor(out, left, top, right, bottom)
            val luma = (Color.red(bgColor) * 0.299 + Color.green(bgColor) * 0.587 + Color.blue(bgColor) * 0.114)
            val textColor = if (luma > 135) Color.rgb(18, 24, 38) else Color.WHITE

            val pad = 4f
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bgColor
                style = Paint.Style.FILL
            }
            canvas.drawRect(
                RectF(
                    (left - pad).coerceAtLeast(0f),
                    (top - pad).coerceAtLeast(0f),
                    (right + pad).coerceAtMost(w),
                    (bottom + pad).coerceAtMost(h)
                ),
                bgPaint
            )

            if (drawBadgeBorder) {
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(120, 6, 182, 212)
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }
                canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), borderPaint)
            }

            val boxWidth = (right - left).toFloat().coerceAtLeast(24f)
            val boxHeight = (bottom - top).toFloat().coerceAtLeast(18f)
            val lines = newText.split("\n").flatMap { wrapLineToWidth(it, boxWidth, boxHeight) }
            val lineCount = lines.size.coerceAtLeast(1)
            val targetSize = ((boxHeight / lineCount) * 0.78f).coerceIn(14f, 64f)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                textSize = targetSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            // Shrink font further if widest line exceeds box width
            val maxMeasured = lines.maxOfOrNull { textPaint.measureText(it) } ?: boxWidth
            if (maxMeasured > boxWidth && maxMeasured > 1f) {
                textPaint.textSize = (textPaint.textSize * (boxWidth / maxMeasured) * 0.96f).coerceAtLeast(11f)
            }

            val step = textPaint.textSize * 1.18f
            var y = top + textPaint.textSize + 2f
            for (line in lines) {
                if (y > bottom + step * 0.4f) break
                canvas.drawText(line, left + 2f, y, textPaint)
                y += step
            }
        }
        return out
    }

    private fun wrapLineToWidth(line: String, boxWidth: Float, boxHeight: Float): List<String> {
        val approxCharsPerLine = ((boxWidth / (boxHeight * 0.42f).coerceAtLeast(10f)) * 1.3f).toInt().coerceIn(10, 80)
        if (line.length <= approxCharsPerLine) return listOf(line)
        val words = line.split(" ")
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        for (word in words) {
            if (cur.length + word.length + 1 > approxCharsPerLine && cur.isNotEmpty()) {
                result += cur.toString().trim()
                cur.clear()
            }
            cur.append(word).append(' ')
        }
        if (cur.isNotEmpty()) result += cur.toString().trim()
        return result
    }

    private fun sampleBorderMedianColor(bmp: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        val samples = mutableListOf<Int>()
        val sx1 = (left - 2).coerceIn(0, bmp.width - 1)
        val sx2 = (right + 1).coerceIn(0, bmp.width - 1)
        val sy1 = (top - 2).coerceIn(0, bmp.height - 1)
        val sy2 = (bottom + 1).coerceIn(0, bmp.height - 1)
        val stepX = ((right - left) / 6).coerceAtLeast(1)
        val stepY = ((bottom - top) / 4).coerceAtLeast(1)
        var x = left
        while (x < right) {
            samples += bmp.getPixel(x.coerceIn(0, bmp.width - 1), sy1)
            samples += bmp.getPixel(x.coerceIn(0, bmp.width - 1), sy2)
            x += stepX
        }
        var y = top
        while (y < bottom) {
            samples += bmp.getPixel(sx1, y.coerceIn(0, bmp.height - 1))
            samples += bmp.getPixel(sx2, y.coerceIn(0, bmp.height - 1))
            y += stepY
        }
        if (samples.isEmpty()) return Color.WHITE
        val rs = samples.map { Color.red(it) }.sorted()
        val gs = samples.map { Color.green(it) }.sorted()
        val bs = samples.map { Color.blue(it) }.sorted()
        val mid = samples.size / 2
        return Color.rgb(rs[mid], gs[mid], bs[mid])
    }
}
