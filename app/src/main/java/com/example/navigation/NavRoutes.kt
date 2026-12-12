package com.example.navigation

import kotlinx.serialization.Serializable

sealed interface ScanForgeRoute {
    @Serializable
    data object Vault : ScanForgeRoute

    @Serializable
    data object Camera : ScanForgeRoute

    @Serializable
    data object Crop : ScanForgeRoute

    @Serializable
    data object Enhance : ScanForgeRoute

    @Serializable
    data class Viewer(val documentId: Long) : ScanForgeRoute

    @Serializable
    data class Markup(val documentId: Long, val pageId: Long) : ScanForgeRoute

    @Serializable
    data class Ocr(val documentId: Long, val pageId: Long) : ScanForgeRoute

    @Serializable
    data class SmartCapture(val modeName: String) : ScanForgeRoute

    @Serializable
    data object IdPhotoMaker : ScanForgeRoute

    @Serializable
    data object CountCam : ScanForgeRoute

    @Serializable
    data class QrStudio(val prefillPayload: String = "") : ScanForgeRoute

    @Serializable
    data class AiLab(
        val modeName: String,
        val initialImagePath: String = "",
        val sourcePageId: Long = -1L
    ) : ScanForgeRoute
}
