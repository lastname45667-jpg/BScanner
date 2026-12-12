package com.example.feature.markup

import androidx.compose.ui.geometry.Offset
import com.example.core.model.NormalizedPoint

enum class MarkupTool(val label: String) {
    PEN("Pen"),
    HIGHLIGHTER("Highlighter"),
    RECTANGLE("Box"),
    CIRCLE("Circle"),
    ARROW("Arrow"),
    TEXT("Text"),
    STAMP("Stamp"),
    SIGNATURE("Signature")
}

sealed interface MarkupItem {
    data class Freehand(
        val points: List<NormalizedPoint>,
        val colorArgb: Int,
        val strokeWidthNorm: Float,
        val isHighlighter: Boolean
    ) : MarkupItem

    data class Shape(
        val tool: MarkupTool,
        val start: NormalizedPoint,
        val end: NormalizedPoint,
        val colorArgb: Int,
        val strokeWidthNorm: Float
    ) : MarkupItem

    data class TextOverlay(
        val text: String,
        val center: NormalizedPoint,
        val colorArgb: Int,
        val scale: Float = 1f
    ) : MarkupItem

    data class StampOverlay(
        val label: String,
        val dateText: String,
        val center: NormalizedPoint,
        val colorArgb: Int
    ) : MarkupItem

    data class SignatureOverlay(
        val imagePath: String,
        val center: NormalizedPoint,
        val widthNorm: Float = 0.34f,
        val aspectRatio: Float = 2.4f
    ) : MarkupItem
}

fun Offset.toNormalized(width: Float, height: Float): NormalizedPoint {
    if (width <= 1f || height <= 1f) return NormalizedPoint(0.5f, 0.5f)
    return NormalizedPoint(
        x = (x / width).coerceIn(0f, 1f),
        y = (y / height).coerceIn(0f, 1f)
    )
}
