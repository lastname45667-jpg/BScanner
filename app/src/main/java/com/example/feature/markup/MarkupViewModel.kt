package com.example.feature.markup

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.DocumentRepository
import com.example.core.database.DocumentPageEntity
import com.example.core.database.SignatureEntity
import com.example.core.vision.BitmapLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class MarkupUiState(
    val page: DocumentPageEntity? = null,
    val annotations: List<MarkupItem> = emptyList(),
    val redoStack: List<MarkupItem> = emptyList(),
    val savedSignatures: List<SignatureEntity> = emptyList(),
    val isSaving: Boolean = false,
    val statusMessage: String? = null
)

class MarkupViewModel(
    private val documentId: Long,
    private val pageId: Long,
    private val repository: DocumentRepository
) : ViewModel() {

    private val _annotations = MutableStateFlow<List<MarkupItem>>(emptyList())
    private val _redoStack = MutableStateFlow<List<MarkupItem>>(emptyList())
    private val _isSaving = MutableStateFlow(false)
    private val _status = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MarkupUiState> = combine(
        repository.observeDocument(documentId),
        repository.signatures,
        _annotations,
        _redoStack,
        _isSaving,
        _status
    ) { values ->
        val doc = values[0] as? com.example.core.database.DocumentWithPages
        @Suppress("UNCHECKED_CAST")
        val sigs = values[1] as List<SignatureEntity>
        @Suppress("UNCHECKED_CAST")
        val ann = values[2] as List<MarkupItem>
        @Suppress("UNCHECKED_CAST")
        val redo = values[3] as List<MarkupItem>
        val saving = values[4] as Boolean
        val status = values[5] as String?

        MarkupUiState(
            page = doc?.pages?.firstOrNull { it.id == pageId },
            annotations = ann,
            redoStack = redo,
            savedSignatures = sigs,
            isSaving = saving,
            statusMessage = status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MarkupUiState()
    )

    fun addAnnotation(item: MarkupItem) {
        _annotations.value = _annotations.value + item
        _redoStack.value = emptyList()
    }

    fun undo() {
        val current = _annotations.value
        if (current.isEmpty()) return
        val removed = current.last()
        _annotations.value = current.dropLast(1)
        _redoStack.value = _redoStack.value + removed
    }

    fun redo() {
        val redoList = _redoStack.value
        if (redoList.isEmpty()) return
        val restored = redoList.last()
        _redoStack.value = redoList.dropLast(1)
        _annotations.value = _annotations.value + restored
    }

    fun clearAll() {
        _annotations.value = emptyList()
        _redoStack.value = emptyList()
    }

    fun saveReusableSignature(name: String, bitmap: Bitmap, onSaved: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val saved = repository.saveSignature(name, bitmap)
                onSaved(saved.imagePath)
                _status.value = "Signature saved."
            } catch (e: Exception) {
                _status.value = e.localizedMessage ?: "Failed to save signature."
            }
        }
    }

    fun deleteSignature(signature: SignatureEntity) {
        viewModelScope.launch {
            repository.deleteSignature(signature)
        }
    }

    fun bakeAndSave(onSaved: () -> Unit) {
        val page = uiState.value.page ?: return
        val items = _annotations.value
        if (items.isEmpty()) {
            onSaved()
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            try {
                withContext(Dispatchers.IO) {
                    val base = BitmapLoader.loadBitmapFromFile(page.processedImagePath)
                        ?: return@withContext
                    val mutable = base.copy(Bitmap.Config.ARGB_8888, true)
                    base.recycle()
                    renderAnnotationsOntoBitmap(mutable, items)
                    repository.replacePageProcessedBitmap(page.id, mutable, alsoReplaceOriginal = false)
                    mutable.recycle()
                }
                onSaved()
            } catch (e: Exception) {
                _status.value = e.localizedMessage ?: "Failed to save markup."
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun clearStatus() {
        _status.value = null
    }

    private fun renderAnnotationsOntoBitmap(target: Bitmap, items: List<MarkupItem>) {
        val w = target.width.toFloat()
        val h = target.height.toFloat()
        val canvas = Canvas(target)

        for (item in items) {
            when (item) {
                is MarkupItem.Freehand -> {
                    if (item.points.size < 2) continue
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        color = item.colorArgb
                        alpha = if (item.isHighlighter) 105 else 255
                        strokeWidth = (item.strokeWidthNorm * w).coerceAtLeast(3f)
                    }
                    val path = Path().apply {
                        val first = item.points.first()
                        moveTo(first.x * w, first.y * h)
                        for (i in 1 until item.points.size) {
                            val pt = item.points[i]
                            lineTo(pt.x * w, pt.y * h)
                        }
                    }
                    canvas.drawPath(path, paint)
                }

                is MarkupItem.Shape -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        color = item.colorArgb
                        strokeWidth = (item.strokeWidthNorm * w).coerceAtLeast(4f)
                    }
                    val sx = item.start.x * w
                    val sy = item.start.y * h
                    val ex = item.end.x * w
                    val ey = item.end.y * h
                    when (item.tool) {
                        MarkupTool.RECTANGLE -> {
                            canvas.drawRect(minOf(sx, ex), minOf(sy, ey), maxOf(sx, ex), maxOf(sy, ey), paint)
                        }
                        MarkupTool.CIRCLE -> {
                            canvas.drawOval(RectF(minOf(sx, ex), minOf(sy, ey), maxOf(sx, ex), maxOf(sy, ey)), paint)
                        }
                        MarkupTool.ARROW -> {
                            canvas.drawLine(sx, sy, ex, ey, paint)
                            val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                            val headLen = (w * 0.032f).coerceIn(18f, 48f)
                            val a1 = angle - Math.PI / 6.0
                            val a2 = angle + Math.PI / 6.0
                            canvas.drawLine(ex, ey, ex - (headLen * cos(a1)).toFloat(), ey - (headLen * sin(a1)).toFloat(), paint)
                            canvas.drawLine(ex, ey, ex - (headLen * cos(a2)).toFloat(), ey - (headLen * sin(a2)).toFloat(), paint)
                        }
                        else -> {}
                    }
                }

                is MarkupItem.TextOverlay -> {
                    val textSize = (w * 0.042f * item.scale).coerceIn(22f, 92f)
                    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.argb(215, 255, 255, 255)
                        style = Paint.Style.FILL
                    }
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        this.textSize = textSize
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val tw = textPaint.measureText(item.text)
                    val cx = item.center.x * w
                    val cy = item.center.y * h
                    val pad = textSize * 0.35f
                    canvas.drawRoundRect(
                        RectF(cx - tw / 2f - pad, cy - textSize - pad * 0.4f, cx + tw / 2f + pad, cy + pad),
                        12f, 12f, bgPaint
                    )
                    canvas.drawText(item.text, cx - tw / 2f, cy, textPaint)
                }

                is MarkupItem.StampOverlay -> {
                    val cx = item.center.x * w
                    val cy = item.center.y * h
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        textSize = (w * 0.045f).coerceIn(24f, 64f)
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        textSize = (w * 0.024f).coerceIn(14f, 34f)
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                        textAlign = Paint.Align.CENTER
                    }
                    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = item.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = (w * 0.006f).coerceAtLeast(4f)
                        pathEffect = DashPathEffect(floatArrayOf(12f, 6f), 0f)
                    }
                    val boxW = maxOf(textPaint.measureText(item.label), datePaint.measureText(item.dateText)) + 48f
                    val boxH = textPaint.textSize + datePaint.textSize + 40f
                    canvas.save()
                    canvas.rotate(-12f, cx, cy)
                    canvas.drawRoundRect(
                        RectF(cx - boxW / 2f, cy - boxH / 2f, cx + boxW / 2f, cy + boxH / 2f),
                        16f, 16f, borderPaint
                    )
                    canvas.drawText(item.label, cx, cy - 4f, textPaint)
                    canvas.drawText(item.dateText, cx, cy + datePaint.textSize + 8f, datePaint)
                    canvas.restore()
                }

                is MarkupItem.SignatureOverlay -> {
                    val sigBmp = BitmapFactory.decodeFile(item.imagePath) ?: continue
                    val targetW = w * item.widthNorm
                    val targetH = targetW / (sigBmp.width.toFloat() / sigBmp.height.coerceAtLeast(1))
                    val cx = item.center.x * w
                    val cy = item.center.y * h
                    val dst = RectF(cx - targetW / 2f, cy - targetH / 2f, cx + targetW / 2f, cy + targetH / 2f)
                    canvas.drawBitmap(sigBmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    sigBmp.recycle()
                }
            }
        }
    }
}
