package com.example.engine

import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.ConversionConfig
import com.example.domain.model.PageBackgroundOption
import com.example.domain.model.PageOrientationOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.ScalingOption
import com.example.domain.model.WorkspaceImage
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import android.graphics.Color
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

data class GeneratedPdfResult(
    val filePath: String,
    val contentUri: String?,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val isPasswordProtected: Boolean
)

class PdfGeneratorEngine(
    private val imageEngine: ImageProcessingEngine,
    private val storageHelper: StorageHelper,
    private val watermarkEngine: PaperWatermarkEngine? = null,
    private val performanceProfileProvider: () -> DevicePerformanceProfile = {
        DevicePerformanceProfile.fromMetrics(
            mode = com.example.domain.model.PerformanceMode.AUTO,
            isLowRamDevice = false,
            memoryClassMb = 256,
            cpuCores = 4,
            autoBudget = false
        )
    }
) {

    companion object {
        const val MM_TO_PT = 72f / 25.4f
    }

    suspend fun estimateOutputSizeBytes(
        images: List<WorkspaceImage>,
        tier: CompressionTier,
        customJpegQuality: Int? = null,
        reduceSizeFurther: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        if (images.isEmpty()) return@withContext 0L
        val sampleCount = min(images.size, 3)
        var sampleBytes = 0L
        for (i in 0 until sampleCount) {
            currentCoroutineContext().ensureActive()
            val img = images[i]
            val pageTier = img.editConfig.compressionTierOverride ?: tier
            val baseQuality = if (img.editConfig.compressionTierOverride != null) {
                pageTier.jpegQuality
            } else {
                (customJpegQuality ?: pageTier.jpegQuality).coerceIn(20, 100)
            }
            val quality = if (reduceSizeFurther) (baseQuality - 12).coerceAtLeast(22) else baseQuality
            val rawEdge = min(pageTier.maxLongEdgePx, 1600)
            val estEdge = if (reduceSizeFurther) (rawEdge * 0.78f).toInt().coerceAtLeast(720) else rawEdge
            val bmp = imageEngine.processBitmapForExport(
                img.sourcePath,
                img.editConfig,
                estEdge
            )
            if (bmp != null) {
                val (compressed, baseW, baseH) = try {
                    Triple(
                        imageEngine.compressBitmapToJpegBytes(bmp, quality),
                        bmp.width,
                        bmp.height
                    )
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                // Scale factor if ORIGINAL or HIGH is capped above 1600px
                val (origW, origH) = imageEngine.decodeImageDimensions(img.sourcePath)
                val actualLong = max(origW, origH).coerceAtLeast(1)
                val targetLong = min(actualLong, pageTier.maxLongEdgePx)
                val sampledLong = max(baseW, baseH).coerceAtLeast(1)
                val areaRatio = (targetLong.toFloat() / sampledLong.toFloat()).let { it * it }
                    .coerceIn(1f, 8f)
                sampleBytes += (compressed.size * areaRatio).toLong() + 1800L
            } else {
                sampleBytes += (img.sizeBytes * (quality / 100f)).toLong().coerceAtLeast(35_000L)
            }
        }
        val avgPerPage = (sampleBytes / sampleCount.coerceAtLeast(1)).coerceAtLeast(25_000L)
        avgPerPage * images.size + 4096L
    }

    suspend fun generatePdf(
        images: List<WorkspaceImage>,
        config: ConversionConfig,
        onProgress: (currentPage: Int, totalPages: Int) -> Unit
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            require(images.isNotEmpty()) { "No images selected for PDF conversion." }
            val tempFile = storageHelper.createTempFile("gen_", ".pdf")
            try {
                val profile = performanceProfileProvider()
                val memorySetting = profile.createPdfBoxMemorySetting(storageHelper.tempDir)

                val cols = config.effectiveCols.coerceIn(1, 6)
                val rows = config.effectiveRows.coerceIn(1, 6)
                val perSheet = (cols * rows).coerceAtLeast(1)
                var actualPageCount = 0

                PDDocument(memorySetting).use { document ->
                val isDarkBg = config.pageBackground == PageBackgroundOption.DARK
                val bgColorInt = Color.rgb(
                    config.pageBackground.r,
                    config.pageBackground.g,
                    config.pageBackground.b
                )
                val styledWatermarkBitmap = if (config.watermark.isActive && watermarkEngine != null) {
                    watermarkEngine.loadStyledWatermarkBitmap(
                        config = config.watermark,
                        invertGrayscaleForDarkPaper = isDarkBg
                    )
                } else {
                    null
                }
                val watermarkXObject = if (styledWatermarkBitmap != null && watermarkEngine != null) {
                    watermarkEngine.createFlatPdfWatermarkImage(
                        document = document,
                        styledLogo = styledWatermarkBitmap,
                        config = config.watermark,
                        backgroundColor = bgColorInt
                    )
                } else {
                    null
                }
                try {
                val totalImages = images.size
                if (perSheet == 1) {
                    for ((index, item) in images.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        onProgress(index + 1, totalImages)

                        val pageTier = item.editConfig.compressionTierOverride ?: config.compressionTier
                        val baseMaxEdge = min(pageTier.maxLongEdgePx, profile.maxExportLongEdgeCapPx)
                        val effectiveMaxEdge = if (config.reduceSizeFurther && baseMaxEdge != Int.MAX_VALUE) {
                            (baseMaxEdge * 0.78f).toInt().coerceAtLeast(720)
                        } else if (config.reduceSizeFurther) {
                            1600
                        } else {
                            baseMaxEdge
                        }
                        val baseQuality = if (item.editConfig.compressionTierOverride != null) {
                            pageTier.jpegQuality
                        } else {
                            (config.customJpegQuality ?: pageTier.jpegQuality).coerceIn(20, 100)
                        }
                        val effectiveQuality = if (config.reduceSizeFurther) {
                            (baseQuality - 12).coerceAtLeast(22)
                        } else {
                            baseQuality
                        }

                        val rawBitmap = imageEngine.processBitmapForExport(
                            sourcePath = item.sourcePath,
                            editConfig = item.editConfig,
                            exportMaxLongEdge = effectiveMaxEdge,
                            preferRgb565 = profile.isBudgetTier && styledWatermarkBitmap == null
                        ) ?: continue

                        val imgW = rawBitmap.width.toFloat().coerceAtLeast(1f)
                        val imgH = rawBitmap.height.toFloat().coerceAtLeast(1f)

                        val (pageW, pageH) = resolvePageDimensions(
                            preset = config.pageSize,
                            customWidthMm = config.customWidthMm,
                            customHeightMm = config.customHeightMm,
                            orientation = config.orientation,
                            imgW = imgW,
                            imgH = imgH
                        )

                        val requestedMargin = config.customMarginMm?.let {
                            it.coerceIn(0f, 45f) * MM_TO_PT
                        } ?: config.margin.marginPt
                        val footerReserve = if (config.includePageNumbers) 22f else 0f
                        val maxAllowedMargin = ((min(pageW, pageH) - footerReserve - 24f) / 2f).coerceAtLeast(0f)
                        val margin = requestedMargin.coerceIn(0f, maxAllowedMargin)
                        val availW = (pageW - margin * 2f).coerceAtLeast(24f)
                        val availH = (pageH - margin * 2f - footerReserve).coerceAtLeast(24f)

                        val scale = when (config.scaling) {
                            ScalingOption.FIT_INSIDE -> min(availW / imgW, availH / imgH)
                            ScalingOption.FILL_PAGE -> max(availW / imgW, availH / imgH)
                        }
                        val drawW = imgW * scale
                        val drawH = imgH * scale
                        val drawX = margin + (availW - drawW) / 2f
                        val drawY = margin + footerReserve + (availH - drawH) / 2f

                        val actualPageIndex = document.numberOfPages
                        val applyWatermark = watermarkXObject != null &&
                            styledWatermarkBitmap != null &&
                            watermarkEngine != null &&
                            config.watermark.shouldApplyToPage(actualPageIndex)

                        val jpegBytes = try {
                            val exportBitmap = if (applyWatermark && styledWatermarkBitmap != null && watermarkEngine != null) {
                                watermarkEngine.compositeWatermarkOntoBitmap(
                                    pageBitmap = rawBitmap,
                                    styledLogo = styledWatermarkBitmap,
                                    pageW = pageW,
                                    pageH = pageH,
                                    drawX = drawX,
                                    drawYFromBottom = drawY,
                                    drawW = drawW,
                                    drawH = drawH,
                                    config = config.watermark,
                                    isDarkBackground = isDarkBg
                                )
                            } else {
                                rawBitmap
                            }
                            try {
                                imageEngine.compressBitmapToJpegBytes(exportBitmap, effectiveQuality)
                            } finally {
                                if (exportBitmap !== rawBitmap && !exportBitmap.isRecycled) {
                                    exportBitmap.recycle()
                                }
                            }
                        } finally {
                            if (!rawBitmap.isRecycled) rawBitmap.recycle()
                        }

                        val page = PDPage(PDRectangle(pageW, pageH))
                        document.addPage(page)

                        val pdImage = ByteArrayInputStream(jpegBytes).use { input ->
                            JPEGFactory.createFromStream(document, input)
                        }

                        PDPageContentStream(document, page).use { cs ->
                            drawBackgroundIfNeeded(cs, config, pageW, pageH)
                            if (applyWatermark && watermarkXObject != null && watermarkEngine != null) {
                                watermarkEngine.drawWatermarkLayer(cs, watermarkXObject, pageW, pageH, config.watermark)
                            }
                            drawImageIntoRect(
                                cs = cs,
                                pdImage = pdImage,
                                clipX = margin,
                                clipY = margin + footerReserve,
                                clipW = availW,
                                clipH = availH,
                                drawX = drawX,
                                drawY = drawY,
                                drawW = drawW,
                                drawH = drawH,
                                config = config
                            )
                            if (config.includePageNumbers) {
                                drawFooterLabel(cs, "${actualPageIndex + 1} / $totalImages", pageW, margin, config)
                            }
                        }
                    }
                } else {
                    val chunks = images.chunked(perSheet)
                    val totalSheets = chunks.size
                    val (sheetW, sheetH) = resolveSheetDimensions(
                        preset = config.pageSize,
                        customWidthMm = config.customWidthMm,
                        customHeightMm = config.customHeightMm,
                        orientation = config.orientation,
                        cols = cols,
                        rows = rows
                    )
                    val requestedMargin = config.customMarginMm?.let {
                        it.coerceIn(0f, 45f) * MM_TO_PT
                    } ?: config.margin.marginPt
                    val footerReserve = if (config.includePageNumbers) 22f else 0f
                    val maxAllowedMargin = ((min(sheetW, sheetH) - footerReserve - 36f) / 2f).coerceAtLeast(0f)
                    val margin = requestedMargin.coerceIn(0f, maxAllowedMargin)
                    val availW = (sheetW - margin * 2f).coerceAtLeast(36f)
                    val availH = (sheetH - margin * 2f - footerReserve).coerceAtLeast(36f)

                    val requestedGapPt = config.cellGapMm.coerceIn(0f, 20f) * MM_TO_PT
                    val maxGapW = if (cols > 1) (availW - 16f * cols) / (cols - 1) else 0f
                    val maxGapH = if (rows > 1) (availH - 16f * rows) / (rows - 1) else 0f
                    val gapW = if (cols > 1) requestedGapPt.coerceIn(0f, maxGapW.coerceAtLeast(0f)) else 0f
                    val gapH = if (rows > 1) requestedGapPt.coerceIn(0f, maxGapH.coerceAtLeast(0f)) else 0f
                    val cellW = ((availW - gapW * (cols - 1)) / cols).coerceAtLeast(16f)
                    val cellH = ((availH - gapH * (rows - 1)) / rows).coerceAtLeast(16f)

                    // Scale max edge per cell to avoid wasting RAM when placing 4–16 pages per sheet
                    val gridEdgeCap = when {
                        perSheet >= 9 -> 900
                        perSheet >= 4 -> 1250
                        else -> 1800
                    }

                    var processedCount = 0
                    val validChunks = chunks.withIndex()
                    var sheetCount = 0
                    for ((_, chunk) in validChunks) {
                        currentCoroutineContext().ensureActive()
                        var page: PDPage? = null
                        var cs: PDPageContentStream? = null
                        var sheetIndex = sheetCount
                        var sheetAppliedWatermark = false
                        try {
                            for ((slotIdx, item) in chunk.withIndex()) {
                                currentCoroutineContext().ensureActive()
                                processedCount++
                                onProgress(processedCount, totalImages)

                                val pageTier = item.editConfig.compressionTierOverride ?: config.compressionTier
                                val baseMaxEdge = min(
                                    min(pageTier.maxLongEdgePx, profile.maxExportLongEdgeCapPx),
                                    gridEdgeCap
                                )
                                val effectiveMaxEdge = if (config.reduceSizeFurther) {
                                    (baseMaxEdge * 0.78f).toInt().coerceAtLeast(560)
                                } else {
                                    baseMaxEdge
                                }
                                val baseQuality = if (item.editConfig.compressionTierOverride != null) {
                                    pageTier.jpegQuality
                                } else {
                                    (config.customJpegQuality ?: pageTier.jpegQuality).coerceIn(20, 100)
                                }
                                val effectiveQuality = if (config.reduceSizeFurther) {
                                    (baseQuality - 12).coerceAtLeast(22)
                                } else {
                                    baseQuality
                                }

                                val rawBitmap = imageEngine.processBitmapForExport(
                                    sourcePath = item.sourcePath,
                                    editConfig = item.editConfig,
                                    exportMaxLongEdge = effectiveMaxEdge,
                                    preferRgb565 = profile.isBudgetTier && styledWatermarkBitmap == null
                                ) ?: continue

                                val imgW = rawBitmap.width.toFloat().coerceAtLeast(1f)
                                val imgH = rawBitmap.height.toFloat().coerceAtLeast(1f)

                                val (col, rowFromTop) = when (config.sheetOrder) {
                                    com.example.domain.model.SheetOrderOption.HORIZONTAL -> (slotIdx % cols) to (slotIdx / cols)
                                    com.example.domain.model.SheetOrderOption.VERTICAL -> (slotIdx / rows) to (slotIdx % rows)
                                }
                                val cellX = margin + col * (cellW + gapW)
                                val cellY = margin + footerReserve + (rows - 1 - rowFromTop) * (cellH + gapH)

                                val scale = when (config.scaling) {
                                    ScalingOption.FIT_INSIDE -> min(cellW / imgW, cellH / imgH)
                                    ScalingOption.FILL_PAGE -> max(cellW / imgW, cellH / imgH)
                                }
                                val drawW = imgW * scale
                                val drawH = imgH * scale
                                val drawX = cellX + (cellW - drawW) / 2f
                                val drawY = cellY + (cellH - drawH) / 2f

                                if (page == null) {
                                    val newPage = PDPage(PDRectangle(sheetW, sheetH))
                                    document.addPage(newPage)
                                    sheetIndex = sheetCount
                                    sheetCount++
                                    sheetAppliedWatermark = watermarkXObject != null &&
                                        styledWatermarkBitmap != null &&
                                        watermarkEngine != null &&
                                        config.watermark.shouldApplyToPage(sheetIndex)
                                    val newStream = PDPageContentStream(document, newPage)
                                    page = newPage
                                    cs = newStream
                                    drawBackgroundIfNeeded(newStream, config, sheetW, sheetH)
                                    if (sheetAppliedWatermark && watermarkXObject != null && watermarkEngine != null) {
                                        watermarkEngine.drawWatermarkLayer(
                                            newStream,
                                            watermarkXObject,
                                            sheetW,
                                            sheetH,
                                            config.watermark
                                        )
                                    }
                                }
                                val activeStream = cs ?: run {
                                    if (!rawBitmap.isRecycled) rawBitmap.recycle()
                                    continue
                                }

                                val jpegBytes = try {
                                    val exportBitmap = if (sheetAppliedWatermark && styledWatermarkBitmap != null && watermarkEngine != null) {
                                        watermarkEngine.compositeWatermarkOntoBitmap(
                                            pageBitmap = rawBitmap,
                                            styledLogo = styledWatermarkBitmap,
                                            pageW = sheetW,
                                            pageH = sheetH,
                                            drawX = drawX,
                                            drawYFromBottom = drawY,
                                            drawW = drawW,
                                            drawH = drawH,
                                            config = config.watermark,
                                            isDarkBackground = isDarkBg
                                        )
                                    } else {
                                        rawBitmap
                                    }
                                    try {
                                        imageEngine.compressBitmapToJpegBytes(exportBitmap, effectiveQuality)
                                    } finally {
                                        if (exportBitmap !== rawBitmap && !exportBitmap.isRecycled) {
                                            exportBitmap.recycle()
                                        }
                                    }
                                } finally {
                                    if (!rawBitmap.isRecycled) rawBitmap.recycle()
                                }

                                val pdImage = ByteArrayInputStream(jpegBytes).use { input ->
                                    JPEGFactory.createFromStream(document, input)
                                }

                                drawImageIntoRect(
                                    cs = activeStream,
                                    pdImage = pdImage,
                                    clipX = cellX,
                                    clipY = cellY,
                                    clipW = cellW,
                                    clipH = cellH,
                                    drawX = drawX,
                                    drawY = drawY,
                                    drawW = drawW,
                                    drawH = drawH,
                                    config = config
                                )
                            }

                            val activeStream = cs
                            if (activeStream != null && config.includePageNumbers) {
                                drawFooterLabel(
                                    activeStream,
                                    "Sheet $sheetCount / $totalSheets",
                                    sheetW,
                                    margin,
                                    config
                                )
                            }
                        } finally {
                            cs?.close()
                        }
                    }
                }

                require(document.numberOfPages > 0) { "Failed to decode any valid image pages." }
                actualPageCount = document.numberOfPages
                } finally {
                    if (styledWatermarkBitmap != null && !styledWatermarkBitmap.isRecycled) {
                        styledWatermarkBitmap.recycle()
                    }
                }

                val pwd = config.password?.takeIf { it.isNotEmpty() }
                if (pwd != null) {
                    val ap = AccessPermission().apply {
                        setCanPrint(true)
                        setCanModify(false)
                    }
                    val policy = StandardProtectionPolicy(pwd, pwd, ap).apply {
                        encryptionKeyLength = 128
                        isPreferAES = true
                    }
                    document.protect(policy)
                }

                document.save(tempFile)
            }

                val cleanBase = storageHelper.sanitizeFileName(config.fileName)
                val (savedPath, savedUri) = storageHelper.saveGeneratedPdf(tempFile, cleanBase)
                val finalSize = tempFile.length()
                val finalName = if (!savedPath.startsWith("content://")) {
                    File(savedPath).name
                } else {
                    "$cleanBase.pdf"
                }

                GeneratedPdfResult(
                    filePath = savedPath,
                    contentUri = savedUri,
                    displayName = finalName,
                    fileSizeBytes = finalSize,
                    pageCount = actualPageCount,
                    isPasswordProtected = !config.password.isNullOrEmpty()
                )
            } finally {
                tempFile.delete()
            }
        }
    }

    private fun drawBackgroundIfNeeded(
        cs: PDPageContentStream,
        config: ConversionConfig,
        pageW: Float,
        pageH: Float
    ) {
        if (config.pageBackground != PageBackgroundOption.WHITE) {
            cs.setNonStrokingColor(
                config.pageBackground.r / 255f,
                config.pageBackground.g / 255f,
                config.pageBackground.b / 255f
            )
            cs.addRect(0f, 0f, pageW, pageH)
            cs.fill()
        }
    }

    private fun drawImageIntoRect(
        cs: PDPageContentStream,
        pdImage: com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject,
        clipX: Float,
        clipY: Float,
        clipW: Float,
        clipH: Float,
        drawX: Float,
        drawY: Float,
        drawW: Float,
        drawH: Float,
        config: ConversionConfig
    ) {
        if (config.scaling == ScalingOption.FILL_PAGE) {
            cs.saveGraphicsState()
            cs.addRect(clipX, clipY, clipW, clipH)
            cs.clip()
            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
            cs.restoreGraphicsState()
        } else {
            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
        }

        if (config.addThinBorder) {
            val borderX = if (config.scaling == ScalingOption.FILL_PAGE) clipX else drawX
            val borderY = if (config.scaling == ScalingOption.FILL_PAGE) clipY else drawY
            val borderW = if (config.scaling == ScalingOption.FILL_PAGE) clipW else drawW
            val borderH = if (config.scaling == ScalingOption.FILL_PAGE) clipH else drawH
            if (config.pageBackground == PageBackgroundOption.DARK) {
                cs.setStrokingColor(0.38f, 0.42f, 0.50f)
            } else {
                cs.setStrokingColor(0.76f, 0.79f, 0.84f)
            }
            cs.setLineWidth(0.85f)
            cs.addRect(borderX, borderY, borderW, borderH)
            cs.stroke()
        }
    }

    private fun drawFooterLabel(
        cs: PDPageContentStream,
        label: String,
        pageW: Float,
        margin: Float,
        config: ConversionConfig
    ) {
        val font = PDType1Font.HELVETICA
        val fontSize = 9.5f
        val textW = font.getStringWidth(label) / 1000f * fontSize
        cs.beginText()
        cs.setFont(font, fontSize)
        if (config.pageBackground == PageBackgroundOption.DARK) {
            cs.setNonStrokingColor(0.76f, 0.80f, 0.88f)
        } else {
            cs.setNonStrokingColor(0.37f, 0.39f, 0.41f)
        }
        cs.newLineAtOffset((pageW - textW) / 2f, max(10f, margin * 0.45f))
        cs.showText(label)
        cs.endText()
    }

    private fun resolveSheetDimensions(
        preset: PageSizePreset,
        customWidthMm: Float,
        customHeightMm: Float,
        orientation: PageOrientationOption,
        cols: Int,
        rows: Int
    ): Pair<Float, Float> {
        val w = when (preset) {
            PageSizePreset.FIT_TO_IMAGE -> PageSizePreset.A4.widthPt
            PageSizePreset.CUSTOM -> customWidthMm.coerceIn(30f, 1000f) * MM_TO_PT
            else -> preset.widthPt
        }
        val h = when (preset) {
            PageSizePreset.FIT_TO_IMAGE -> PageSizePreset.A4.heightPt
            PageSizePreset.CUSTOM -> customHeightMm.coerceIn(30f, 1000f) * MM_TO_PT
            else -> preset.heightPt
        }
        return when (orientation) {
            PageOrientationOption.PORTRAIT -> min(w, h) to max(w, h)
            PageOrientationOption.LANDSCAPE -> max(w, h) to min(w, h)
            PageOrientationOption.AUTO -> if (cols > rows) max(w, h) to min(w, h) else min(w, h) to max(w, h)
        }
    }

    private fun resolvePageDimensions(
        preset: PageSizePreset,
        customWidthMm: Float,
        customHeightMm: Float,
        orientation: PageOrientationOption,
        imgW: Float,
        imgH: Float
    ): Pair<Float, Float> {
        if (preset == PageSizePreset.FIT_TO_IMAGE) {
            // Normalize to 72pt per ~150px so pages remain crisp standard PDF dimensions
            val ratio = imgW / imgH
            val baseHeight = 841.89f
            val baseWidth = baseHeight * ratio
            return when (orientation) {
                PageOrientationOption.PORTRAIT -> min(baseWidth, baseHeight) to max(baseWidth, baseHeight)
                PageOrientationOption.LANDSCAPE -> max(baseWidth, baseHeight) to min(baseWidth, baseHeight)
                PageOrientationOption.AUTO -> baseWidth to baseHeight
            }
        }

        val w = if (preset == PageSizePreset.CUSTOM) {
            customWidthMm.coerceIn(30f, 1000f) * MM_TO_PT
        } else {
            preset.widthPt
        }
        val h = if (preset == PageSizePreset.CUSTOM) {
            customHeightMm.coerceIn(30f, 1000f) * MM_TO_PT
        } else {
            preset.heightPt
        }
        val isLandscapeImg = imgW > imgH
        return when (orientation) {
            PageOrientationOption.PORTRAIT -> min(w, h) to max(w, h)
            PageOrientationOption.LANDSCAPE -> max(w, h) to min(w, h)
            PageOrientationOption.AUTO -> if (isLandscapeImg) max(w, h) to min(w, h) else min(w, h) to max(w, h)
        }
    }
}
