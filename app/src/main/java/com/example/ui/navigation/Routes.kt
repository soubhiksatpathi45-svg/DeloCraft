package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface DeloRoute {
    @Serializable
    data object Splash : DeloRoute

    @Serializable
    data object PermissionGate : DeloRoute

    @Serializable
    data object Home : DeloRoute

    @Serializable
    data object ToolsHub : DeloRoute

    @Serializable
    data class GalleryPicker(val appendMode: Boolean = false) : DeloRoute

    @Serializable
    data class CameraScanner(
        val appendMode: Boolean = false,
        val startInIdCardMode: Boolean = false
    ) : DeloRoute

    @Serializable
    data object Workspace : DeloRoute

    @Serializable
    data class ImageEditor(val initialIndex: Int = 0) : DeloRoute

    @Serializable
    data class ConversionSuccess(val documentId: Long) : DeloRoute

    @Serializable
    data class PdfReader(val documentId: Long) : DeloRoute

    @Serializable
    data class PdfAnnotator(
        val documentId: Long,
        val initialToolName: String? = null
    ) : DeloRoute

    @Serializable
    data class PdfTools(
        val initialToolIndex: Int = 0,
        val preselectedDocId: Long = -1L,
        val preferUnlock: Boolean = false,
        val initialText: String = ""
    ) : DeloRoute

    @Serializable
    data object CameraTranslate : DeloRoute

    @Serializable
    data object HandwritingPad : DeloRoute

    @Serializable
    data class Settings(val initialTab: Int = 0) : DeloRoute
}
