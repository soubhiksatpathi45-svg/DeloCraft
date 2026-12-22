package com.example.ui.components

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class DeloFormFactor {
    COMPACT,
    MEDIUM,
    EXPANDED
}

data class DeloAdaptiveLayout(
    val formFactor: DeloFormFactor,
    val isTelevision: Boolean,
    val useNavigationRail: Boolean,
    val overscanHorizontalPadding: Dp,
    val contentMaxWidth: Dp,
    val pdfListColumns: Int,
    val pdfGridColumns: Int,
    val toolGridColumns: Int,
    val workspaceColumns: Int,
    val galleryColumns: Int,
    val quickActionColumns: Int
)

@Composable
fun rememberDeloAdaptiveLayout(
    maxWidth: Dp,
    maxHeight: Dp
): DeloAdaptiveLayout {
    val configuration = LocalConfiguration.current
    val isTv = (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION

    return remember(maxWidth, maxHeight, isTv) {
        val formFactor = when {
            maxWidth >= 840.dp || isTv -> DeloFormFactor.EXPANDED
            maxWidth >= 600.dp -> DeloFormFactor.MEDIUM
            else -> DeloFormFactor.COMPACT
        }
        val useRail = maxWidth >= 600.dp || isTv
        val overscanPad = when {
            isTv -> 32.dp
            maxWidth >= 840.dp -> 24.dp
            maxWidth >= 600.dp -> 20.dp
            else -> 16.dp
        }
        val maxContent = when {
            maxWidth >= 1200.dp -> 1240.dp
            maxWidth >= 840.dp -> 1120.dp
            maxWidth >= 600.dp -> 840.dp
            else -> Dp.Unspecified
        }
        val pdfListCols = when {
            maxWidth >= 1120.dp -> 3
            maxWidth >= 840.dp -> 2
            else -> 1
        }
        val pdfGridCols = when {
            maxWidth >= 1120.dp -> 5
            maxWidth >= 840.dp -> 4
            maxWidth >= 560.dp -> 3
            else -> 2
        }
        val toolCols = when {
            maxWidth >= 1040.dp -> 6
            maxWidth >= 740.dp -> 5
            maxWidth >= 520.dp -> 4
            else -> 3
        }
        val workspaceCols = when {
            maxWidth >= 1120.dp -> 5
            maxWidth >= 840.dp -> 4
            maxWidth >= 560.dp -> 3
            else -> 2
        }
        val galleryCols = when {
            maxWidth >= 1120.dp -> 6
            maxWidth >= 840.dp -> 5
            maxWidth >= 560.dp -> 4
            else -> 3
        }
        val quickCols = if (maxWidth >= 620.dp || isTv) 8 else 4

        DeloAdaptiveLayout(
            formFactor = formFactor,
            isTelevision = isTv,
            useNavigationRail = useRail,
            overscanHorizontalPadding = overscanPad,
            contentMaxWidth = maxContent,
            pdfListColumns = pdfListCols,
            pdfGridColumns = pdfGridCols,
            toolGridColumns = toolCols,
            workspaceColumns = workspaceCols,
            galleryColumns = galleryCols,
            quickActionColumns = quickCols
        )
    }
}
