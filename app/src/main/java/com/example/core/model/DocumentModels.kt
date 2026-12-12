package com.example.core.model

import androidx.annotation.StringRes
import com.example.R
import kotlinx.serialization.Serializable

enum class DocumentFilterType(
    @StringRes val labelRes: Int
) {
    ORIGINAL(R.string.filter_original),
    MAGIC_COLOR(R.string.filter_magic_color),
    LIGHTEN(R.string.filter_lighten),
    GRAYSCALE(R.string.filter_grayscale),
    BW_ADAPTIVE(R.string.filter_bw_adaptive);

    companion object {
        fun fromName(value: String?): DocumentFilterType =
            entries.firstOrNull { it.name == value } ?: MAGIC_COLOR
    }
}

@Serializable
data class NormalizedPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class DocumentQuad(
    val topLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.08f),
    val topRight: NormalizedPoint = NormalizedPoint(0.92f, 0.08f),
    val bottomRight: NormalizedPoint = NormalizedPoint(0.92f, 0.92f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.92f)
) {
    fun asList(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    companion object {
        val DEFAULT = DocumentQuad()

        fun fromList(points: List<NormalizedPoint>): DocumentQuad {
            if (points.size != 4) return DEFAULT
            return DocumentQuad(points[0], points[1], points[2], points[3])
        }
    }
}
