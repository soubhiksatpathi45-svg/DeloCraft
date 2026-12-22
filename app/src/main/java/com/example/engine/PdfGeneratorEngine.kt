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
        customJpegQuality: Int? = null
    ): Long = withContext(Dispatchers.IO) {
        if (images.isEmpty()) return@withContext 0L
        val sampleCount = min(images.size, 3)
        var sampleBytes = 0L
        for (i in 0 until sampleCount) {
            val img = images[i]
            val pageTier = img.editConfig.compressionTierOverride ?: tier
            val quality = if (img.editConfig.compressionTierOverride != null) {
                pageTier.jpegQuality
            } else {
                (customJpegQuality ?: pageTier.jpegQuality).coerceIn(20, 100)
            }
            val bmp = imageEngine.processBitmapForExport(
                img.sourcePath,
                img.editConfig,
                min(pageTier.maxLongEdgePx, 1600)
            )
            if (bmp != null) {
                val compressed = imageEngine.compressBitmapToJpegBytes(bmp, quality)
                val baseW = bmp.width
                val baseH = bmp.height
                bmp.recycle()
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
        runCatching {
            require(images.isNotEmpty()) { "No images selected for PDF conversion." }
            val tempFile = storageHelper.createTempFile("gen_", ".pdf")

            val profile = performanceProfileProvider()
            val memorySetting = profile.createPdfBoxMemorySetting(storageHelper.tempDir)

            PDDocument(memorySetting).use { document ->
                val total = images.size
                for ((index, item) in images.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    onProgress(index + 1, total)

                    val pageTier = item.editConfig.compressionTierOverride ?: config.compressionTier
                    val effectiveMaxEdge = min(pageTier.maxLongEdgePx, profile.maxExportLongEdgeCapPx)
                    val effectiveQuality = if (item.editConfig.compressionTierOverride != null) {
                        pageTier.jpegQuality
                    } else {
                        (config.customJpegQuality ?: pageTier.jpegQuality).coerceIn(20, 100)
                    }

                    val bitmap = imageEngine.processBitmapForExport(
                        sourcePath = item.sourcePath,
                        editConfig = item.editConfig,
                        exportMaxLongEdge = effectiveMaxEdge,
                        preferRgb565 = profile.isBudgetTier
                    ) ?: continue

                    val imgW = bitmap.width.toFloat().coerceAtLeast(1f)
                    val imgH = bitmap.height.toFloat().coerceAtLeast(1f)
                    val jpegBytes = imageEngine.compressBitmapToJpegBytes(
                        bitmap,
                        effectiveQuality
                    )
                    bitmap.recycle()

                    val (pageW, pageH) = resolvePageDimensions(
                        preset = config.pageSize,
                        customWidthMm = config.customWidthMm,
                        customHeightMm = config.customHeightMm,
                        orientation = config.orientation,
                        imgW = imgW,
                        imgH = imgH
                    )

                    val page = PDPage(PDRectangle(pageW, pageH))
                    document.addPage(page)

                    val pdImage = ByteArrayInputStream(jpegBytes).use { input ->
                        JPEGFactory.createFromStream(document, input)
                    }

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

                    PDPageContentStream(document, page).use { cs ->
                        if (config.pageBackground != PageBackgroundOption.WHITE) {
                            cs.setNonStrokingColor(
                                config.pageBackground.r / 255f,
                                config.pageBackground.g / 255f,
                                config.pageBackground.b / 255f
                            )
                            cs.addRect(0f, 0f, pageW, pageH)
                            cs.fill()
                        }

                        if (config.scaling == ScalingOption.FILL_PAGE) {
                            cs.saveGraphicsState()
                            cs.addRect(margin, margin + footerReserve, availW, availH)
                            cs.clip()
                            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                            cs.restoreGraphicsState()
                        } else {
                            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                        }

                        if (config.addThinBorder) {
                            val borderX = if (config.scaling == ScalingOption.FILL_PAGE) margin else drawX
                            val borderY = if (config.scaling == ScalingOption.FILL_PAGE) margin + footerReserve else drawY
                            val borderW = if (config.scaling == ScalingOption.FILL_PAGE) availW else drawW
                            val borderH = if (config.scaling == ScalingOption.FILL_PAGE) availH else drawH
                            if (config.pageBackground == PageBackgroundOption.DARK) {
                                cs.setStrokingColor(0.38f, 0.42f, 0.50f)
                            } else {
                                cs.setStrokingColor(0.76f, 0.79f, 0.84f)
                            }
                            cs.setLineWidth(0.9f)
                            cs.addRect(borderX, borderY, borderW, borderH)
                            cs.stroke()
                        }

                        if (config.includePageNumbers) {
                            val label = "${index + 1} / $total"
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
                    }
                }

                require(document.numberOfPages > 0) { "Failed to decode any valid image pages." }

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
            tempFile.delete()

            GeneratedPdfResult(
                filePath = savedPath,
                contentUri = savedUri,
                displayName = finalName,
                fileSizeBytes = finalSize,
                pageCount = images.size,
                isPasswordProtected = !config.password.isNullOrEmpty()
            )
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
