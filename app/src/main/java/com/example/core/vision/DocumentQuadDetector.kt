package com.example.core.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.core.model.DocumentQuad
import com.example.core.model.NormalizedPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object DocumentQuadDetector {

    fun detectDocumentQuad(bitmap: Bitmap): DocumentQuad {
        val targetW = 160
        val scale = targetW.toFloat() / max(1, bitmap.width)
        val targetH = max(60, (bitmap.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaled != bitmap) scaled.recycle()

        val luma = IntArray(targetW * targetH) { i ->
            val p = pixels[i]
            (Color.red(p) * 77 + Color.green(p) * 150 + Color.blue(p) * 29) shr 8
        }
        return detectFromLuminanceGrid(luma, targetW, targetH) ?: DocumentQuad.DEFAULT
    }

    fun detectFromYPlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        rotationDegrees: Int
    ): DocumentQuad? {
        if (width < 32 || height < 32) return null
        val gridW = 128
        val gridH = max(64, (height * gridW) / width)
        val stepX = max(1, width / gridW)
        val stepY = max(1, height / gridH)
        val sampleW = width / stepX
        val sampleH = height / stepY
        if (sampleW < 24 || sampleH < 24) return null

        val rawLuma = IntArray(sampleW * sampleH)
        for (gy in 0 until sampleH) {
            val rowStart = (gy * stepY) * rowStride
            for (gx in 0 until sampleW) {
                val idx = rowStart + (gx * stepX)
                rawLuma[gy * sampleW + gx] = if (idx in yBytes.indices) (yBytes[idx].toInt() and 0xFF) else 0
            }
        }

        val (rotLuma, rotW, rotH) = rotateGrid(rawLuma, sampleW, sampleH, rotationDegrees)
        return detectFromLuminanceGrid(rotLuma, rotW, rotH)
    }

    private fun rotateGrid(
        src: IntArray,
        w: Int,
        h: Int,
        rotationDegrees: Int
    ): Triple<IntArray, Int, Int> {
        return when (((rotationDegrees % 360) + 360) % 360) {
            90 -> {
                val dst = IntArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val nx = h - 1 - y
                        val ny = x
                        dst[ny * h + nx] = src[y * w + x]
                    }
                }
                Triple(dst, h, w)
            }
            180 -> {
                val dst = IntArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        dst[(h - 1 - y) * w + (w - 1 - x)] = src[y * w + x]
                    }
                }
                Triple(dst, w, h)
            }
            270 -> {
                val dst = IntArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val nx = y
                        val ny = w - 1 - x
                        dst[ny * h + nx] = src[y * w + x]
                    }
                }
                Triple(dst, h, w)
            }
            else -> Triple(src, w, h)
        }
    }

    private fun detectFromLuminanceGrid(luma: IntArray, w: Int, h: Int): DocumentQuad? {
        if (w < 20 || h < 20) return null

        // Light 3x3 box blur to suppress sensor noise
        val blurred = IntArray(w * h)
        for (y in 1 until h - 1) {
            val rPrev = (y - 1) * w
            val rCurr = y * w
            val rNext = (y + 1) * w
            for (x in 1 until w - 1) {
                val sum = luma[rPrev + x - 1] + luma[rPrev + x] + luma[rPrev + x + 1] +
                    luma[rCurr + x - 1] + luma[rCurr + x] + luma[rCurr + x + 1] +
                    luma[rNext + x - 1] + luma[rNext + x] + luma[rNext + x + 1]
                blurred[rCurr + x] = sum / 9
            }
        }

        // Sobel gradient magnitudes
        val grad = IntArray(w * h)
        var sumGrad = 0L
        var countGrad = 0
        val marginX = max(2, (w * 0.03f).toInt())
        val marginY = max(2, (h * 0.03f).toInt())

        for (y in marginY until h - marginY) {
            val rPrev = (y - 1) * w
            val rCurr = y * w
            val rNext = (y + 1) * w
            for (x in marginX until w - marginX) {
                val gx = -blurred[rPrev + x - 1] + blurred[rPrev + x + 1] -
                    2 * blurred[rCurr + x - 1] + 2 * blurred[rCurr + x + 1] -
                    blurred[rNext + x - 1] + blurred[rNext + x + 1]
                val gy = -blurred[rPrev + x - 1] - 2 * blurred[rPrev + x] - blurred[rPrev + x + 1] +
                    blurred[rNext + x - 1] + 2 * blurred[rNext + x] + blurred[rNext + x + 1]
                val mag = abs(gx) + abs(gy)
                grad[rCurr + x] = mag
                sumGrad += mag
                countGrad++
            }
        }
        if (countGrad == 0) return null

        val mean = sumGrad.toFloat() / countGrad
        var varSum = 0.0
        for (y in marginY until h - marginY) {
            val rCurr = y * w
            for (x in marginX until w - marginX) {
                val diff = grad[rCurr + x] - mean
                varSum += diff * diff
            }
        }
        val stdDev = sqrt(varSum / countGrad).toFloat()
        val threshold = max(65f, mean + 1.45f * stdDev)

        // Collect strong connected edge pixels (requiring >= 2 edge neighbors)
        var tlX = w - 1; var tlY = h - 1; var minSum = Int.MAX_VALUE
        var brX = 0; var brY = 0; var maxSum = Int.MIN_VALUE
        var trX = w - 1; var trY = h - 1; var maxDiff = Int.MIN_VALUE
        var blX = 0; var blY = 0; var minDiff = Int.MAX_VALUE
        var edgeHits = 0

        for (y in marginY + 1 until h - marginY - 1) {
            val rCurr = y * w
            for (x in marginX + 1 until w - marginX - 1) {
                if (grad[rCurr + x] >= threshold) {
                    var neighbors = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            if (grad[(y + dy) * w + (x + dx)] >= threshold * 0.8f) neighbors++
                        }
                    }
                    if (neighbors >= 2) {
                        edgeHits++
                        val s = x + y
                        val d = x - y
                        if (s < minSum) { minSum = s; tlX = x; tlY = y }
                        if (s > maxSum) { maxSum = s; brX = x; brY = y }
                        if (d > maxDiff) { maxDiff = d; trX = x; trY = y }
                        if (d < minDiff) { minDiff = d; blX = x; blY = y }
                    }
                }
            }
        }

        if (edgeHits < 28) return null

        val tl = NormalizedPoint((tlX.toFloat() / w).coerceIn(0.02f, 0.98f), (tlY.toFloat() / h).coerceIn(0.02f, 0.98f))
        val tr = NormalizedPoint((trX.toFloat() / w).coerceIn(0.02f, 0.98f), (trY.toFloat() / h).coerceIn(0.02f, 0.98f))
        val br = NormalizedPoint((brX.toFloat() / w).coerceIn(0.02f, 0.98f), (brY.toFloat() / h).coerceIn(0.02f, 0.98f))
        val bl = NormalizedPoint((blX.toFloat() / w).coerceIn(0.02f, 0.98f), (blY.toFloat() / h).coerceIn(0.02f, 0.98f))

        // Validate geometry: non-collapsed, convex ordering, meaningful area
        if (tr.x - tl.x < 0.18f || br.x - bl.x < 0.18f) return null
        if (bl.y - tl.y < 0.18f || br.y - tr.y < 0.18f) return null

        val area = polygonArea(listOf(tl, tr, br, bl))
        if (area < 0.14f || area > 0.93f) return null

        return DocumentQuad(tl, tr, br, bl)
    }

    private fun polygonArea(pts: List<NormalizedPoint>): Float {
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y) - (b.x * a.y)
        }
        return abs(sum) * 0.5f
    }
}

class QuadSmoother(private val alpha: Float = 0.28f) {
    private var current: DocumentQuad? = null
    private var missCount = 0

    fun update(detected: DocumentQuad?): DocumentQuad? {
        if (detected == null) {
            missCount++
            if (missCount > 5) {
                current = null
            }
            return current
        }
        missCount = 0
        val prev = current
        current = if (prev == null) {
            detected
        } else {
            DocumentQuad(
                topLeft = lerp(prev.topLeft, detected.topLeft),
                topRight = lerp(prev.topRight, detected.topRight),
                bottomRight = lerp(prev.bottomRight, detected.bottomRight),
                bottomLeft = lerp(prev.bottomLeft, detected.bottomLeft)
            )
        }
        return current
    }

    private fun lerp(a: NormalizedPoint, b: NormalizedPoint): NormalizedPoint =
        NormalizedPoint(
            x = a.x + (b.x - a.x) * alpha,
            y = a.y + (b.y - a.y) * alpha
        )
}
