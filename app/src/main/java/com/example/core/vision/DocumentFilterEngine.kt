package com.example.core.vision

import android.graphics.Bitmap
import com.example.core.model.DocumentFilterType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

object DocumentFilterEngine {

    fun applyFilter(
        source: Bitmap,
        filter: DocumentFilterType,
        brightnessOffset: Float = 0f,
        contrastScale: Float = 1f
    ): Bitmap {
        val w = source.width
        val h = source.height
        val count = w * h
        val pixels = IntArray(count)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val output = when (filter) {
            DocumentFilterType.ORIGINAL -> {
                if (brightnessOffset == 0f && contrastScale == 1f) {
                    return source.copy(Bitmap.Config.ARGB_8888, false)
                }
                applyBrightnessContrast(pixels, brightnessOffset, contrastScale)
            }
            DocumentFilterType.MAGIC_COLOR -> applyMagicColor(pixels, w, h, brightnessOffset, contrastScale)
            DocumentFilterType.LIGHTEN -> applyLighten(pixels, brightnessOffset, contrastScale)
            DocumentFilterType.GRAYSCALE -> applyGrayscale(pixels, brightnessOffset, contrastScale)
            DocumentFilterType.BW_ADAPTIVE -> applyAdaptiveThreshold(pixels, w, h, brightnessOffset)
        }

        return Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyBrightnessContrast(
        pixels: IntArray,
        brightnessOffset: Float,
        contrastScale: Float
    ): IntArray {
        val out = IntArray(pixels.size)
        val bShift = brightnessOffset * 90f
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (((((p shr 16) and 0xFF) - 128f) * contrastScale + 128f) + bShift).roundToInt().coerceIn(0, 255)
            val g = (((((p shr 8) and 0xFF) - 128f) * contrastScale + 128f) + bShift).roundToInt().coerceIn(0, 255)
            val b = ((((p and 0xFF) - 128f) * contrastScale + 128f) + bShift).roundToInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    private fun applyMagicColor(
        pixels: IntArray,
        w: Int,
        h: Int,
        brightnessOffset: Float,
        contrastScale: Float
    ): IntArray {
        // Estimate paper white point via 90th-percentile luminance sampling
        val hist = IntArray(256)
        val step = max(1, pixels.size / 12_000)
        var samples = 0
        var i = 0
        while (i < pixels.size) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = (r * 77 + g * 150 + b * 29) shr 8
            hist[lum]++
            samples++
            i += step
        }
        val targetCount = (samples * 0.90f).toInt()
        var acc = 0
        var whitePoint = 230
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= targetCount) {
                whitePoint = v.coerceIn(155, 252)
                break
            }
        }
        val gain = 252f / whitePoint
        val effContrast = 1.24f * contrastScale
        val bShift = brightnessOffset * 80f + 6f

        val toned = IntArray(pixels.size)
        for (idx in pixels.indices) {
            val p = pixels[idx]
            var r = ((p shr 16) and 0xFF) * gain
            var g = ((p shr 8) and 0xFF) * gain
            var b = (p and 0xFF) * gain

            // Saturation boost around luminance
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val sat = 1.22f
            r = lum + (r - lum) * sat
            g = lum + (g - lum) * sat
            b = lum + (b - lum) * sat

            val nr = (((r - 128f) * effContrast + 128f) + bShift).roundToInt().coerceIn(0, 255)
            val ng = (((g - 128f) * effContrast + 128f) + bShift).roundToInt().coerceIn(0, 255)
            val nb = (((b - 128f) * effContrast + 128f) + bShift).roundToInt().coerceIn(0, 255)
            toned[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }

        // Subtle crisp unsharp pass on interior pixels
        val sharpened = toned.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = toned[row + x]
                val u = toned[row - w + x]
                val d = toned[row + w + x]
                val l = toned[row + x - 1]
                val r = toned[row + x + 1]

                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                val lapR = cr * 4 - ((u shr 16) and 0xFF) - ((d shr 16) and 0xFF) - ((l shr 16) and 0xFF) - ((r shr 16) and 0xFF)
                val lapG = cg * 4 - ((u shr 8) and 0xFF) - ((d shr 8) and 0xFF) - ((l shr 8) and 0xFF) - ((r shr 8) and 0xFF)
                val lapB = cb * 4 - (u and 0xFF) - (d and 0xFF) - (l and 0xFF) - (r and 0xFF)

                val nr = (cr + (lapR * 0.28f).roundToInt()).coerceIn(0, 255)
                val ng = (cg + (lapG * 0.28f).roundToInt()).coerceIn(0, 255)
                val nb = (cb + (lapB * 0.28f).roundToInt()).coerceIn(0, 255)
                sharpened[row + x] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return sharpened
    }

    private fun applyLighten(
        pixels: IntArray,
        brightnessOffset: Float,
        contrastScale: Float
    ): IntArray {
        val lut = IntArray(256) { v ->
            val gamma = ((v / 255f).pow(0.68f) * 255f)
            val shifted = ((gamma - 128f) * (1.10f * contrastScale) + 128f) + (brightnessOffset * 80f) + 12f
            shifted.roundToInt().coerceIn(0, 255)
        }
        return IntArray(pixels.size) { i ->
            val p = pixels[i]
            val r = lut[(p shr 16) and 0xFF]
            val g = lut[(p shr 8) and 0xFF]
            val b = lut[p and 0xFF]
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun applyGrayscale(
        pixels: IntArray,
        brightnessOffset: Float,
        contrastScale: Float
    ): IntArray {
        val effContrast = 1.15f * contrastScale
        val bShift = brightnessOffset * 85f
        return IntArray(pixels.size) { i ->
            val p = pixels[i]
            val lum = ((p shr 16) and 0xFF) * 0.299f +
                ((p shr 8) and 0xFF) * 0.587f +
                (p and 0xFF) * 0.114f
            val v = (((lum - 128f) * effContrast + 128f) + bShift).roundToInt().coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    private fun applyAdaptiveThreshold(
        pixels: IntArray,
        w: Int,
        h: Int,
        brightnessOffset: Float
    ): IntArray {
        // Bradley-Roth Integral Image Adaptive Thresholding (O(W*H))
        val luma = IntArray(pixels.size) { i ->
            val p = pixels[i]
            ((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29 shr 8
        }

        val integral = LongArray(w * h)
        for (y in 0 until h) {
            var rowSum = 0L
            val rowOffset = y * w
            for (x in 0 until w) {
                rowSum += luma[rowOffset + x]
                integral[rowOffset + x] = rowSum + if (y > 0) integral[(y - 1) * w + x] else 0L
            }
        }

        val radius = max(10, min(w, h) / 26)
        // Adjust threshold sensitivity with brightnessOffset (-0.5..0.5)
        val tFactor = (0.13f - brightnessOffset * 0.12f).coerceIn(0.04f, 0.26f)
        val out = IntArray(pixels.size)

        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val rowOffset = y * w
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)

                var sum = integral[y2 * w + x2]
                if (y1 > 0) sum -= integral[(y1 - 1) * w + x2]
                if (x1 > 0) sum -= integral[y2 * w + (x1 - 1)]
                if (y1 > 0 && x1 > 0) sum += integral[(y1 - 1) * w + (x1 - 1)]

                val pixelVal = luma[rowOffset + x]
                out[rowOffset + x] = if (pixelVal * area < sum * (1f - tFactor)) {
                    0xFF0F172A.toInt() // Crisp deep ink
                } else {
                    0xFFFFFFFF.toInt() // Pure white sheet
                }
            }
        }
        return out
    }
}
