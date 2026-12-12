package com.example.core.firebase

import android.graphics.Bitmap
import android.util.Log
import com.example.core.ocr.OcrBlockBox
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class CountCamPin(
    val label: String,
    val xNorm: Float,
    val yNorm: Float
)

data class CountCamResult(
    val totalCount: Int,
    val category: String,
    val notes: String,
    val pins: List<CountCamPin>
)

data class TamperReport(
    val verdict: String,
    val confidencePercent: Int,
    val summary: String,
    val anomalies: List<String>
)

class GeminiAiRepository {

    companion object {
        private const val TAG = "GeminiAiRepository"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted", "quota",
            "rate limit", "too many requests", "deadline exceeded"
        )
    }

    private val translationSchema = Schema.obj(
        properties = mapOf(
            "detectedSourceLanguage" to Schema.string(description = "Detected source language"),
            "translations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "index" to Schema.integer(description = "Original block index"),
                        "translatedText" to Schema.string(description = "Translated text for that block")
                    )
                ),
                description = "Translated text blocks matching input indices"
            )
        )
    )

    private val countCamSchema = Schema.obj(
        properties = mapOf(
            "totalCount" to Schema.integer(description = "Exact total number of counted repetitive objects"),
            "category" to Schema.string(description = "Short name of the repetitive objects counted"),
            "notes" to Schema.string(description = "Concise observation about the items"),
            "pins" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Pin number or item label"),
                        "xNorm" to Schema.double(description = "Normalized horizontal center 0.0 to 1.0"),
                        "yNorm" to Schema.double(description = "Normalized vertical center 0.0 to 1.0")
                    )
                ),
                description = "Center coordinate pins for counted objects"
            )
        )
    )

    private val tamperSchema = Schema.obj(
        properties = mapOf(
            "verdict" to Schema.enumeration(
                values = listOf("Authentic", "Suspicious", "Likely Tampered"),
                description = "Overall document authenticity verdict"
            ),
            "confidencePercent" to Schema.integer(description = "Confidence score 0-100"),
            "summary" to Schema.string(description = "Concise forensic conclusion"),
            "anomalies" to Schema.array(
                items = Schema.string(),
                description = "Specific visual, ELA, or typography anomalies observed"
            )
        )
    )

    private fun jsonModel(modelName: String, level: ThinkingLevel, schema: Schema): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryTranslateModel by lazy {
        jsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, translationSchema)
    }
    private val fallbackTranslateModel by lazy {
        jsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, translationSchema)
    }

    private val primaryCountModel by lazy {
        jsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, countCamSchema)
    }
    private val fallbackCountModel by lazy {
        jsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, countCamSchema)
    }

    private val primaryTamperModel by lazy {
        jsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, tamperSchema)
    }
    private val fallbackTamperModel by lazy {
        jsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, tamperSchema)
    }

    private val imageEditModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    suspend fun translateOcrBlocks(
        blocks: List<OcrBlockBox>,
        targetLanguage: String
    ): Pair<String, Map<Int, String>> {
        if (blocks.isEmpty()) return "Unknown" to emptyMap()
        val payload = blocks.joinToString("\n") { "[${it.index}] ${it.text.replace("\n", " ")}" }
        val prompt = """
            Translate each numbered document text block below into $targetLanguage.
            Preserve the exact block index number for every item. Keep translations concise and natural.

            Blocks:
            $payload
        """.trimIndent()

        val rawJson = runWithFallback(primaryTranslateModel, fallbackTranslateModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (rawJson.isBlank()) throw IllegalStateException("Translation model returned an empty response.")

        val obj = JSONObject(rawJson)
        val detectedLang = obj.optString("detectedSourceLanguage", "Auto")
        val arr = obj.getJSONArray("translations")
        val map = mutableMapOf<Int, String>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            map[item.getInt("index")] = item.getString("translatedText")
        }
        return detectedLang to map
    }

    suspend fun countObjectsInImage(bitmap: Bitmap): CountCamResult {
        val scaled = scaleForAi(bitmap, maxDim = 1280)
        try {
            val promptContent = content {
                image(scaled)
                text(
                    "Count all repetitive countable objects (such as pipes, boxes, bottles, screws, bricks, logs, or inventory items) in this photo. " +
                        "Return exact totalCount, category name, short notes, and normalized pin centers (xNorm, yNorm in 0.0..1.0) for each item."
                )
            }
            val rawJson = runWithFallback(primaryCountModel, fallbackCountModel) { model ->
                val buf = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    buf.append(chunk.text.orEmpty())
                }
                buf.toString()
            }
            if (rawJson.isBlank()) throw IllegalStateException("CountCam model returned an empty response.")

            val obj = JSONObject(rawJson)
            val pinsArr = obj.getJSONArray("pins")
            val pins = (0 until pinsArr.length()).map { i ->
                val p = pinsArr.getJSONObject(i)
                CountCamPin(
                    label = p.optString("label", "${i + 1}"),
                    xNorm = p.optDouble("xNorm", 0.5).toFloat().coerceIn(0f, 1f),
                    yNorm = p.optDouble("yNorm", 0.5).toFloat().coerceIn(0f, 1f)
                )
            }
            return CountCamResult(
                totalCount = obj.optInt("totalCount", pins.size),
                category = obj.optString("category", "Items"),
                notes = obj.optString("notes", ""),
                pins = pins
            )
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    suspend fun analyzeDocumentTampering(
        original: Bitmap,
        elaHeatmap: Bitmap,
        exifSummary: String
    ): TamperReport {
        val scaledOrig = scaleForAi(original, maxDim = 1280)
        val scaledEla = scaleForAi(elaHeatmap, maxDim = 1280)
        try {
            val promptContent = content {
                text(
                    "You are a forensic document authenticity analyst. Compare the original scanned document image " +
                        "with its Error Level Analysis (ELA) heatmap and EXIF summary below. Identify signs of copy-paste splicing, " +
                        "font/alignment inconsistencies, digital text overlay, or compression disparities.\n\nEXIF: $exifSummary"
                )
                image(scaledOrig)
                image(scaledEla)
            }
            val rawJson = runWithFallback(primaryTamperModel, fallbackTamperModel) { model ->
                val buf = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    buf.append(chunk.text.orEmpty())
                }
                buf.toString()
            }
            if (rawJson.isBlank()) throw IllegalStateException("Tamper analysis model returned an empty response.")

            val obj = JSONObject(rawJson)
            val anomaliesArr = obj.getJSONArray("anomalies")
            val anomalies = (0 until anomaliesArr.length()).map { anomaliesArr.getString(it) }
            return TamperReport(
                verdict = obj.optString("verdict", "Authentic"),
                confidencePercent = obj.optInt("confidencePercent", 75).coerceIn(0, 100),
                summary = obj.optString("summary", ""),
                anomalies = anomalies
            )
        } finally {
            if (scaledOrig !== original) scaledOrig.recycle()
            if (scaledEla !== elaHeatmap) scaledEla.recycle()
        }
    }

    suspend fun editDocumentImageWithAi(input: Bitmap, instruction: String): Bitmap {
        val scaled = scaleForAi(input, maxDim = 1400)
        try {
            val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
                imageEditModel.generateContent(
                    content {
                        image(scaled)
                        text(instruction)
                    }
                )
            }
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            return imagePart?.image
                ?: throw IllegalStateException("AI image editor returned no image output.")
        } finally {
            if (scaled !== input) scaled.recycle()
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private fun scaleForAi(src: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
