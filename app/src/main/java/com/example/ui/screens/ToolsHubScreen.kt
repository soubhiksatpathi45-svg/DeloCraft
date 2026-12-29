package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.AppContainer
import com.example.ui.components.DeloToolId
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.ToolArtworkIcon
import com.example.ui.components.rememberDeloAdaptiveLayout
import com.example.ui.theme.DeloMotion
import com.example.ui.theme.LocalDeloDarkTheme
import com.example.ui.theme.LocalDeloMotionProfile

private val ConvertTools = listOf(
    DeloToolId.IMAGE_TO_PDF,
    DeloToolId.DOCX_TO_PDF,
    DeloToolId.PPT_TO_PDF,
    DeloToolId.PDF_TO_JPG,
    DeloToolId.PDF_TO_WORD,
    DeloToolId.PDF_TO_PPT
)

private val SmartOfflineTools = listOf(
    DeloToolId.OCR_TEXT,
    DeloToolId.TRANSLATE_DOC,
    DeloToolId.CAMERA_TRANSLATE,
    DeloToolId.HANDWRITING
)

private val PopularTools = listOf(
    DeloToolId.SMART_SCAN,
    DeloToolId.SCAN_ID_CARD,
    DeloToolId.IMPORT_PDF,
    DeloToolId.PRINT_PDF
)

private val EditTools = listOf(
    DeloToolId.PAGES_PER_SHEET,
    DeloToolId.MERGE_PDF,
    DeloToolId.COMPRESS,
    DeloToolId.DOODLE,
    DeloToolId.ADD_TEXT,
    DeloToolId.SIGNATURE,
    DeloToolId.LOCK_PDF,
    DeloToolId.UNLOCK_PDF,
    DeloToolId.MANAGE_PAGES,
    DeloToolId.SPLIT_PDF
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsHubScreen(
    container: AppContainer,
    homeViewModel: HomeViewModel,
    onBack: () -> Unit,
    onNavigateToGallery: () -> Unit,
    onNavigateToCamera: (startInIdCardMode: Boolean) -> Unit,
    onNavigateToReader: (Long) -> Unit,
    onNavigateToAnnotator: (docId: Long, initialToolName: String?) -> Unit,
    onNavigateToTools: (toolIndex: Int, preselectedDocId: Long, preferUnlock: Boolean) -> Unit,
    onNavigateToCameraTranslate: () -> Unit = {},
    onNavigateToHandwriting: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val controller = rememberToolActionController(
        container = container,
        homeViewModel = homeViewModel,
        snackbarHostState = snackbarHostState,
        onNavigateToGallery = onNavigateToGallery,
        onNavigateToCamera = onNavigateToCamera,
        onNavigateToReader = onNavigateToReader,
        onNavigateToAnnotator = onNavigateToAnnotator,
        onNavigateToTools = onNavigateToTools,
        onNavigateToToolsHub = {},
        onNavigateToCameraTranslate = onNavigateToCameraTranslate,
        onNavigateToHandwriting = onNavigateToHandwriting
    )

    LiquidGlassBackdrop {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "All Tools",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("tools_hub_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                val adaptive = rememberDeloAdaptiveLayout(maxWidth, maxHeight)
                val columns = adaptive.toolGridColumns
                val smartRows = remember(columns) { SmartOfflineTools.chunked(columns) }
                val convertRows = remember(columns) { ConvertTools.chunked(columns) }
                val popularRows = remember(columns) { PopularTools.chunked(columns) }
                val editRows = remember(columns) { EditTools.chunked(columns) }

                val revealedRowKeys = remember { mutableStateOf(emptySet<String>()) }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 1160.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = adaptive.overscanHorizontalPadding,
                        vertical = 10.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "header_smart") {
                        ToolSectionHeader("On-Device AI (Offline)")
                    }
                    items(smartRows.size, key = { "smart_row_$it" }) { rowIdx ->
                        val rowKey = "smart_row_$rowIdx"
                        ToolGridRow(
                            tools = smartRows[rowIdx],
                            columns = columns,
                            playEntrance = rowKey !in revealedRowKeys.value,
                            onEntrancePlayed = { revealedRowKeys.value = revealedRowKeys.value + rowKey },
                            onSelect = controller.launchTool
                        )
                    }

                    item(key = "spacer_smart") { Spacer(modifier = Modifier.height(8.dp)) }

                    item(key = "header_convert") {
                        ToolSectionHeader("Convert")
                    }
                    items(convertRows.size, key = { "conv_row_$it" }) { rowIdx ->
                        val rowKey = "conv_row_$rowIdx"
                        ToolGridRow(
                            tools = convertRows[rowIdx],
                            columns = columns,
                            playEntrance = rowKey !in revealedRowKeys.value,
                            onEntrancePlayed = { revealedRowKeys.value = revealedRowKeys.value + rowKey },
                            onSelect = controller.launchTool
                        )
                    }

                    item(key = "spacer_1") { Spacer(modifier = Modifier.height(8.dp)) }

                    item(key = "header_popular") {
                        ToolSectionHeader("Popular")
                    }
                    items(popularRows.size, key = { "pop_row_$it" }) { rowIdx ->
                        val rowKey = "pop_row_$rowIdx"
                        ToolGridRow(
                            tools = popularRows[rowIdx],
                            columns = columns,
                            playEntrance = rowKey !in revealedRowKeys.value,
                            onEntrancePlayed = { revealedRowKeys.value = revealedRowKeys.value + rowKey },
                            onSelect = controller.launchTool
                        )
                    }

                    item(key = "spacer_2") { Spacer(modifier = Modifier.height(8.dp)) }

                    item(key = "header_edit") {
                        ToolSectionHeader("Edit")
                    }
                    items(editRows.size, key = { "edit_row_$it" }) { rowIdx ->
                        val rowKey = "edit_row_$rowIdx"
                        ToolGridRow(
                            tools = editRows[rowIdx],
                            columns = columns,
                            playEntrance = rowKey !in revealedRowKeys.value,
                            onEntrancePlayed = { revealedRowKeys.value = revealedRowKeys.value + rowKey },
                            onSelect = controller.launchTool
                        )
                    }

                    item(key = "bottom_pad") { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ToolSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun ToolGridRow(
    tools: List<DeloToolId>,
    columns: Int,
    playEntrance: Boolean,
    onEntrancePlayed: () -> Unit,
    onSelect: (DeloToolId) -> Unit
) {
    val motion = LocalDeloMotionProfile.current
    val reveal = remember { Animatable(if (playEntrance) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (playEntrance && reveal.value < 1f) {
            onEntrancePlayed()
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = motion.liquidSpring()
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val v = reveal.value.coerceIn(0f, 1f)
                val eased = v * v * (3f - 2f * v)
                alpha = eased
                val s = 0.95f + 0.05f * eased
                scaleX = s
                scaleY = s
                translationY = (1f - eased) * 10f * density
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        for (i in 0 until columns) {
            val tool = tools.getOrNull(i)
            if (tool != null) {
                LiquidGlassToolTile(
                    tool = tool,
                    onClick = { onSelect(tool) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LiquidGlassToolTile(
    tool: DeloToolId,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDeloDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    LiquidGlassCard(
        modifier = modifier
            .aspectRatio(1f)
            .testTag("hub_tool_${tool.name.lowercase()}"),
        shape = RoundedCornerShape(18.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .background(
                        color = if (isDark) {
                            scheme.surfaceVariant.copy(alpha = 0.65f)
                        } else {
                            scheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        shape = CircleShape
                    )
                    .border(
                        width = 0.5.dp,
                        color = if (isDark) {
                            Color.White.copy(alpha = 0.08f)
                        } else {
                            scheme.outlineVariant.copy(alpha = 0.75f)
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                ToolArtworkIcon(toolId = tool, size = 28.dp)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = tool.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
