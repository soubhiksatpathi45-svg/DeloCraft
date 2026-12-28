package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.PageOrientationOption
import com.example.domain.model.PageSizePreset
import com.example.domain.model.PagesPerSheetConfig
import com.example.domain.model.PdfDocument
import com.example.domain.model.PdfPageStroke
import com.example.domain.model.PdfSignaturePlacement
import com.example.domain.model.PdfTextAnnotation
import com.example.domain.model.SheetOrderOption
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PdfEditorEngine(
    private val context: Context,
    private val storageHelper: StorageHelper,
    private val imageEngine: ImageProcessingEngine,
    private val performanceProfileProvider: () -> DevicePerformanceProfile = {
        DevicePerformanceProfile.detect(context)
    }
) {

    private fun memSetting() = performanceProfileProvider().createPdfBoxMemorySetting(storageHelper.tempDir)

    suspend fun verifyPasswordAndMaterializeUnlocked(
        doc: PdfDocument,
        password: String?
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val sourceTemp = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF file.")
            val unlockedTemp = storageHelper.createTempFile("unlocked_", ".pdf")
            try {
                PDDocument.load(sourceTemp, password ?: "", memSetting()).use { pd ->
                    if (pd.isEncrypted) {
                        pd.isAllSecurityToBeRemoved = true
                    }
                    pd.save(unlockedTemp)
                }
                unlockedTemp
            } catch (t: Throwable) {
                SecurityCryptoEngine.secureDelete(unlockedTemp)
                throw t
            } finally {
                if (storageHelper.isTempMaterializedFile(sourceTemp)) {
                    sourceTemp.delete()
                }
            }
        }
    }

    suspend fun burnAnnotations(
        doc: PdfDocument,
        password: String?,
        strokes: List<PdfPageStroke>,
        textAnnotations: List<PdfTextAnnotation>,
        signatures: List<PdfSignaturePlacement>,
        saveAsCopy: Boolean,
        copyName: String? = null
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF file.")
            val outTemp = storageHelper.createTempFile("annotated_", ".pdf")
            var wasLocked = doc.isPasswordProtected

            try {
                val pageCount: Int
                PDDocument.load(srcFile, password ?: "", memSetting()).use { pd ->
                wasLocked = pd.isEncrypted
                if (pd.isEncrypted) {
                    pd.isAllSecurityToBeRemoved = true
                }
                pageCount = pd.numberOfPages

                val strokesByPage = strokes.groupBy { it.pageIndex }
                val textsByPage = textAnnotations.groupBy { it.pageIndex }
                val sigsByPage = signatures.groupBy { it.pageIndex }

                for (pageIndex in 0 until pageCount) {
                    val page = pd.getPage(pageIndex)
                    val pageStrokes = strokesByPage[pageIndex].orEmpty()
                    val pageTexts = textsByPage[pageIndex].orEmpty()
                    val pageSigs = sigsByPage[pageIndex].orEmpty()
                    if (pageStrokes.isEmpty() && pageTexts.isEmpty() && pageSigs.isEmpty()) continue

                    val cropBox = page.cropBox ?: page.mediaBox
                    val rotation = ((page.rotation % 360) + 360) % 360
                    val visualW = if (rotation == 90 || rotation == 270) cropBox.height else cropBox.width
                    val visualH = if (rotation == 90 || rotation == 270) cropBox.width else cropBox.height

                    PDPageContentStream(
                        pd,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        // 1. Burn freehand strokes & highlighters
                        for (entry in pageStrokes) {
                            val d = entry.stroke
                            if (d.points.isEmpty()) continue
                            cs.saveGraphicsState()
                            if (d.alpha < 0.99f) {
                                val gs = PDExtendedGraphicsState().apply {
                                    strokingAlphaConstant = d.alpha.coerceIn(0.05f, 1f)
                                    nonStrokingAlphaConstant = d.alpha.coerceIn(0.05f, 1f)
                                }
                                cs.setGraphicsStateParameters(gs)
                            }
                            val argb = d.colorArgb.toInt()
                            cs.setStrokingColor(
                                android.graphics.Color.red(argb),
                                android.graphics.Color.green(argb),
                                android.graphics.Color.blue(argb)
                            )
                            val lineWidthPt = (d.strokeWidthNorm * min(visualW, visualH)).coerceAtLeast(1f)
                            cs.setLineWidth(lineWidthPt)
                            cs.setLineCapStyle(1) // Round cap
                            cs.setLineJoinStyle(1) // Round join

                            val first = mapNormToPdf(d.points.first().x, d.points.first().y, cropBox, rotation)
                            cs.moveTo(first.first, first.second)
                            if (d.points.size == 1) {
                                cs.lineTo(first.first + 0.5f, first.second + 0.5f)
                            } else {
                                for (i in 1 until d.points.size) {
                                    val pt = mapNormToPdf(d.points[i].x, d.points[i].y, cropBox, rotation)
                                    cs.lineTo(pt.first, pt.second)
                                }
                            }
                            cs.stroke()
                            cs.restoreGraphicsState()
                        }

                        // 2. Burn text boxes
                        for (txt in pageTexts) {
                            if (txt.text.isBlank()) continue
                            cs.saveGraphicsState()
                            val font = when {
                                txt.isBold && txt.isItalic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                                txt.isBold -> PDType1Font.HELVETICA_BOLD
                                txt.isItalic -> PDType1Font.HELVETICA_OBLIQUE
                                else -> PDType1Font.HELVETICA
                            }
                            val fontSizePt = (txt.fontSizeSp * (visualW / 400f)).coerceIn(8f, 64f)
                            val lines = txt.text.split("\n")
                            val lineHeight = fontSizePt * 1.25f
                            val maxLineWidth = lines.maxOfOrNull { line ->
                                runCatching { font.getStringWidth(line) / 1000f * fontSizePt }.getOrDefault(60f)
                            } ?: 60f
                            val boxW = max(maxLineWidth + 12f, txt.widthNorm * visualW)
                            val boxH = lines.size * lineHeight + 10f

                            val anchor = mapNormToPdf(txt.xNorm, txt.yNorm, cropBox, rotation)

                            if (txt.backgroundArgb != null) {
                                val bg = txt.backgroundArgb.toInt()
                                cs.setNonStrokingColor(
                                    android.graphics.Color.red(bg),
                                    android.graphics.Color.green(bg),
                                    android.graphics.Color.blue(bg)
                                )
                                cs.addRect(anchor.first, anchor.second - boxH, boxW, boxH)
                                cs.fill()
                            }

                            val fg = txt.colorArgb.toInt()
                            cs.setNonStrokingColor(
                                android.graphics.Color.red(fg),
                                android.graphics.Color.green(fg),
                                android.graphics.Color.blue(fg)
                            )
                            for ((lineIdx, rawLine) in lines.withIndex()) {
                                val safeLine = sanitizeWinAnsi(rawLine)
                                cs.beginText()
                                cs.setFont(font, fontSizePt)
                                cs.newLineAtOffset(
                                    anchor.first + 4f,
                                    anchor.second - (lineIdx + 1) * lineHeight + 2f
                                )
                                cs.showText(safeLine)
                                cs.endText()
                            }
                            cs.restoreGraphicsState()
                        }

                        // 3. Burn signature images
                        for (sig in pageSigs) {
                            val bmp = SecurityCryptoEngine.decodeProtectedBitmap(sig.imagePath) ?: continue
                            val pdImg = try {
                                LosslessFactory.createFromImage(pd, bmp)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                            val topLeft = mapNormToPdf(sig.xNorm, sig.yNorm, cropBox, rotation)
                            val botRight = mapNormToPdf(
                                sig.xNorm + sig.widthNorm,
                                sig.yNorm + sig.heightNorm,
                                cropBox,
                                rotation
                            )
                            val drawX = min(topLeft.first, botRight.first)
                            val drawY = min(topLeft.second, botRight.second)
                            val drawW = kotlin.math.abs(botRight.first - topLeft.first).coerceAtLeast(8f)
                            val drawH = kotlin.math.abs(botRight.second - topLeft.second).coerceAtLeast(8f)
                            cs.drawImage(pdImg, drawX, drawY, drawW, drawH)
                        }
                    }
                }

                if (wasLocked && !password.isNullOrEmpty()) {
                    val ap = AccessPermission()
                    val policy = SecurityCryptoEngine.createPdfProtectionPolicy(password, ap)
                    pd.protect(policy)
                }

                pd.save(outTemp)
            }

                if (saveAsCopy || !storageHelper.overwriteDestination(doc.filePath, doc.contentUri, outTemp)) {
                    val base = storageHelper.sanitizeFileName(copyName ?: (storageHelper.sanitizeFileName(doc.displayName) + "_edited"))
                    val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                    val size = outTemp.length()
                    GeneratedPdfResult(
                        filePath = path,
                        contentUri = uri,
                        displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                        fileSizeBytes = size,
                        pageCount = pageCount,
                        isPasswordProtected = wasLocked && !password.isNullOrEmpty()
                    )
                } else {
                    val size = outTemp.length()
                    GeneratedPdfResult(
                        filePath = doc.filePath,
                        contentUri = doc.contentUri,
                        displayName = doc.displayName,
                        fileSizeBytes = size,
                        pageCount = pageCount,
                        isPasswordProtected = doc.isPasswordProtected
                    )
                }
            } finally {
                if (storageHelper.isTempMaterializedFile(srcFile)) srcFile.delete()
                if (wasLocked || !password.isNullOrEmpty()) {
                    SecurityCryptoEngine.secureDelete(outTemp)
                } else {
                    outTemp.delete()
                }
            }
        }
    }

    suspend fun mergePdfs(
        documents: List<PdfDocument>,
        outputName: String
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            require(documents.size >= 2) { "Select at least 2 PDFs to merge." }
            val outTemp = storageHelper.createTempFile("merged_", ".pdf")
            val merger = PDFMergerUtility()
            merger.destinationFileName = outTemp.absolutePath
            val tempsToDelete = mutableListOf<File>()
            var totalPages = 0

            try {
                for (doc in documents) {
                    currentCoroutineContext().ensureActive()
                    val file = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                        ?: error("Could not read ${doc.displayName}")
                    tempsToDelete.add(file)
                    try {
                        PDDocument.load(file, memSetting()).use { pd ->
                            if (pd.isEncrypted) {
                                error("${doc.displayName} is password-protected. Unlock it before merging.")
                            }
                            totalPages += pd.numberOfPages
                        }
                    } catch (e: Exception) {
                        val msg = e.message.orEmpty()
                        if (msg.contains("password", ignoreCase = true) || msg.contains("decrypt", ignoreCase = true)) {
                            error("${doc.displayName} is password-protected. Unlock it before merging.")
                        }
                        throw e
                    }
                    merger.addSource(file)
                }
                merger.mergeDocuments(memSetting())

                val cleanBase = storageHelper.sanitizeFileName(outputName)
                val (savedPath, savedUri) = storageHelper.saveGeneratedPdf(outTemp, cleanBase)
                val size = outTemp.length()

                GeneratedPdfResult(
                    filePath = savedPath,
                    contentUri = savedUri,
                    displayName = if (!savedPath.startsWith("content://")) File(savedPath).name else "$cleanBase.pdf",
                    fileSizeBytes = size,
                    pageCount = totalPages,
                    isPasswordProtected = false
                )
            } finally {
                outTemp.delete()
                tempsToDelete.forEach { if (storageHelper.isTempMaterializedFile(it)) it.delete() }
            }
        }
    }

    suspend fun splitPdf(
        doc: PdfDocument,
        rangeSpec: String,
        splitAllSingle: Boolean,
        password: String? = null
    ): Result<List<GeneratedPdfResult>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val results = mutableListOf<GeneratedPdfResult>()
            val baseName = storageHelper.sanitizeFileName(doc.displayName)

            try {
                PDDocument.load(srcFile, password ?: "", memSetting()).use { sourceDoc ->
                    val total = sourceDoc.numberOfPages
                    val groups: List<List<Int>> = if (splitAllSingle) {
                        (1..total).map { listOf(it) }
                    } else {
                        val parsed = parsePageRanges(rangeSpec, total)
                        require(parsed.isNotEmpty()) { "Enter valid page numbers (e.g. 1-3, 5)." }
                        listOf(parsed)
                    }

                    for ((idx, pageNums) in groups.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        val outTemp = storageHelper.createTempFile("split_", ".pdf")
                        try {
                            PDDocument(memSetting()).use { partDoc ->
                                for (pageNum in pageNums) {
                                    partDoc.importPage(sourceDoc.getPage(pageNum - 1))
                                }
                                partDoc.save(outTemp)
                            }
                            val suffix = if (splitAllSingle) "_page_${pageNums.first()}" else "_split_${idx + 1}"
                            val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, "$baseName$suffix")
                            val size = outTemp.length()
                            results.add(
                                GeneratedPdfResult(
                                    filePath = path,
                                    contentUri = uri,
                                    displayName = if (!path.startsWith("content://")) File(path).name else "$baseName$suffix.pdf",
                                    fileSizeBytes = size,
                                    pageCount = pageNums.size,
                                    isPasswordProtected = false
                                )
                            )
                        } finally {
                            outTemp.delete()
                        }
                    }
                }
                results
            } finally {
                if (storageHelper.isTempMaterializedFile(srcFile)) srcFile.delete()
            }
        }
    }

    suspend fun compressExistingPdf(
        doc: PdfDocument,
        tier: CompressionTier,
        password: String? = null
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val unlocked = verifyPasswordAndMaterializeUnlocked(doc, password).getOrThrow()
            val outTemp = storageHelper.createTempFile("comp_", ".pdf")
            var pageCount = 0
            val shouldReEncrypt = doc.isPasswordProtected && !password.isNullOrEmpty()

            try {
                val profile = performanceProfileProvider()
                val edgeCap = min(tier.maxLongEdgePx, profile.maxExportLongEdgeCapPx)
                ParcelFileDescriptor.open(unlocked, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount
                        PDDocument(memSetting()).use { targetDoc ->
                            for (i in 0 until renderer.pageCount) {
                                currentCoroutineContext().ensureActive()
                                renderer.openPage(i).use { page ->
                                    val scale = when (tier) {
                                        CompressionTier.ORIGINAL -> if (profile.isBudgetTier) 1.5f else 2.0f
                                        CompressionTier.HIGH -> if (profile.isBudgetTier) 1.4f else 1.8f
                                        CompressionTier.MEDIUM -> 1.3f
                                        CompressionTier.LOW -> 0.95f
                                    }
                                    val targetLong = max(page.width, page.height) * scale
                                    val fitScale = (targetLong.coerceAtMost(edgeCap.toFloat()) / max(page.width, page.height).coerceAtLeast(1)).coerceAtLeast(0.1f)
                                    val w = (page.width * fitScale).roundToInt().coerceAtLeast(64)
                                    val h = (page.height * fitScale).roundToInt().coerceAtLeast(64)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    val bytes = try {
                                        bmp.eraseColor(android.graphics.Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                        imageEngine.compressBitmapToJpegBytes(bmp, tier.jpegQuality)
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }

                                    val pdPage = PDPage(PDRectangle(page.width.toFloat(), page.height.toFloat()))
                                    targetDoc.addPage(pdPage)
                                    val pdImg = ByteArrayInputStream(bytes).use {
                                        JPEGFactory.createFromStream(targetDoc, it)
                                    }
                                    PDPageContentStream(targetDoc, pdPage).use { cs ->
                                        cs.drawImage(pdImg, 0f, 0f, pdPage.mediaBox.width, pdPage.mediaBox.height)
                                    }
                                }
                            }
                            if (shouldReEncrypt) {
                                val policy = SecurityCryptoEngine.createPdfProtectionPolicy(password, AccessPermission())
                                targetDoc.protect(policy)
                            }
                            targetDoc.save(outTemp)
                        }
                    }
                }

                val base = storageHelper.sanitizeFileName(doc.displayName) + "_compressed"
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                val size = outTemp.length()

                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                    fileSizeBytes = size,
                    pageCount = pageCount,
                    isPasswordProtected = shouldReEncrypt
                )
            } finally {
                SecurityCryptoEngine.secureDelete(unlocked)
                if (shouldReEncrypt || !password.isNullOrEmpty()) {
                    SecurityCryptoEngine.secureDelete(outTemp)
                } else {
                    outTemp.delete()
                }
            }
        }
    }

    suspend fun lockOrUnlockPdf(
        doc: PdfDocument,
        currentPassword: String?,
        newPassword: String?
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val src = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val outTemp = storageHelper.createTempFile("sec_", ".pdf")
            var pageCount = 0

            try {
                PDDocument.load(src, currentPassword ?: "", memSetting()).use { pd ->
                    pageCount = pd.numberOfPages
                    if (newPassword.isNullOrEmpty()) {
                        pd.isAllSecurityToBeRemoved = true
                    } else {
                        val ap = AccessPermission()
                        val policy = SecurityCryptoEngine.createPdfProtectionPolicy(newPassword, ap)
                        pd.protect(policy)
                    }
                    pd.save(outTemp)
                }

                val overwritten = storageHelper.overwriteDestination(doc.filePath, doc.contentUri, outTemp)
                val size = outTemp.length()
                if (overwritten) {
                    GeneratedPdfResult(
                        filePath = doc.filePath,
                        contentUri = doc.contentUri,
                        displayName = doc.displayName,
                        fileSizeBytes = size,
                        pageCount = pageCount,
                        isPasswordProtected = !newPassword.isNullOrEmpty()
                    )
                } else {
                    val suffix = if (newPassword.isNullOrEmpty()) "_unlocked" else "_locked"
                    val base = storageHelper.sanitizeFileName(doc.displayName) + suffix
                    val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                    GeneratedPdfResult(
                        filePath = path,
                        contentUri = uri,
                        displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                        fileSizeBytes = size,
                        pageCount = pageCount,
                        isPasswordProtected = !newPassword.isNullOrEmpty()
                    )
                }
            } finally {
                if (storageHelper.isTempMaterializedFile(src)) src.delete()
                if (!currentPassword.isNullOrEmpty() || !newPassword.isNullOrEmpty()) {
                    SecurityCryptoEngine.secureDelete(outTemp)
                } else {
                    outTemp.delete()
                }
            }
        }
    }

    /**
     * Reorders, rotates, deletes, or appends new image pages to an existing PDF.
     */
    suspend fun managePagesAndAppend(
        doc: PdfDocument,
        password: String?,
        pageSpecs: List<PageManageSpec>
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            require(pageSpecs.isNotEmpty()) { "A PDF must keep at least 1 page." }
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val outTemp = storageHelper.createTempFile("managed_", ".pdf")
            var reEncrypted = false

            try {
                val profile = performanceProfileProvider()
                var generatedPageCount = 0
                PDDocument.load(srcFile, password ?: "", memSetting()).use { sourceDoc ->
                    val wasEncrypted = sourceDoc.isEncrypted
                    PDDocument(memSetting()).use { targetDoc ->
                        for (spec in pageSpecs) {
                            currentCoroutineContext().ensureActive()
                            if (spec.originalPageIndex != null) {
                                val imported = targetDoc.importPage(sourceDoc.getPage(spec.originalPageIndex))
                                imported.rotation = ((imported.rotation + spec.extraRotationDeg) % 360 + 360) % 360
                            } else if (spec.newImagePath != null) {
                                val bmp = imageEngine.decodeSampledBitmap(
                                    spec.newImagePath,
                                    min(2000, profile.maxExportLongEdgeCapPx),
                                    preferRgb565 = profile.isBudgetTier
                                ) ?: continue
                                var rotatedBmp: Bitmap = bmp
                                val bytes: ByteArray
                                val w = 595.28f
                                val h: Float
                                try {
                                    if (spec.extraRotationDeg != 0) {
                                        val m = android.graphics.Matrix().apply { postRotate(spec.extraRotationDeg.toFloat()) }
                                        val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                                        if (r !== bmp && !bmp.isRecycled) bmp.recycle()
                                        rotatedBmp = r
                                    }
                                    bytes = imageEngine.compressBitmapToJpegBytes(rotatedBmp, 85)
                                    h = w * (rotatedBmp.height.toFloat() / rotatedBmp.width.toFloat().coerceAtLeast(1f))
                                } finally {
                                    if (!rotatedBmp.isRecycled) rotatedBmp.recycle()
                                    if (rotatedBmp !== bmp && !bmp.isRecycled) bmp.recycle()
                                }
                                val page = PDPage(PDRectangle(w, h))
                                targetDoc.addPage(page)
                                val pdImg = ByteArrayInputStream(bytes).use { JPEGFactory.createFromStream(targetDoc, it) }
                                PDPageContentStream(targetDoc, page).use { cs ->
                                    cs.drawImage(pdImg, 0f, 0f, w, h)
                                }
                            }
                        }
                        require(targetDoc.numberOfPages > 0) { "Resulting PDF has no valid pages." }
                        generatedPageCount = targetDoc.numberOfPages
                        if (wasEncrypted && !password.isNullOrEmpty()) {
                            val policy = SecurityCryptoEngine.createPdfProtectionPolicy(password, AccessPermission())
                            targetDoc.protect(policy)
                            reEncrypted = true
                        }
                        targetDoc.save(outTemp)
                    }
                }

                val base = storageHelper.sanitizeFileName(doc.displayName) + "_updated"
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                val size = outTemp.length()
                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                    fileSizeBytes = size,
                    pageCount = generatedPageCount,
                    isPasswordProtected = reEncrypted
                )
            } finally {
                if (storageHelper.isTempMaterializedFile(srcFile)) srcFile.delete()
                if (reEncrypted || !password.isNullOrEmpty()) {
                    SecurityCryptoEngine.secureDelete(outTemp)
                } else {
                    outTemp.delete()
                }
            }
        }
    }

    suspend fun imposePagesPerSheet(
        doc: PdfDocument,
        config: PagesPerSheetConfig,
        password: String? = null,
        onProgress: (currentSheet: Int, totalSheets: Int) -> Unit = { _, _ -> }
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val outTemp = storageHelper.createTempFile("nup_", ".pdf")
            var reEncrypted = false

            try {

            val cols = config.effectiveCols.coerceIn(1, 6)
            val rows = config.effectiveRows.coerceIn(1, 6)
            val perSheet = (cols * rows).coerceAtLeast(1)
            val mmToPt = PdfGeneratorEngine.MM_TO_PT

            var outputSheetCount = 0
            PDDocument.load(srcFile, password ?: "", memSetting()).use { sourceDoc ->
                val wasEncrypted = sourceDoc.isEncrypted
                val totalSourcePages = sourceDoc.numberOfPages
                require(totalSourcePages > 0) { "Selected PDF has no pages." }

                val totalSheets = ((totalSourcePages + perSheet - 1) / perSheet).coerceAtLeast(1)
                outputSheetCount = totalSheets

                val baseW = when (config.pageSize) {
                    PageSizePreset.FIT_TO_IMAGE -> PageSizePreset.A4.widthPt
                    PageSizePreset.CUSTOM -> config.customWidthMm.coerceIn(30f, 1000f) * mmToPt
                    else -> config.pageSize.widthPt
                }
                val baseH = when (config.pageSize) {
                    PageSizePreset.FIT_TO_IMAGE -> PageSizePreset.A4.heightPt
                    PageSizePreset.CUSTOM -> config.customHeightMm.coerceIn(30f, 1000f) * mmToPt
                    else -> config.pageSize.heightPt
                }
                val (sheetW, sheetH) = when (config.orientation) {
                    PageOrientationOption.PORTRAIT -> min(baseW, baseH) to max(baseW, baseH)
                    PageOrientationOption.LANDSCAPE -> max(baseW, baseH) to min(baseW, baseH)
                    PageOrientationOption.AUTO -> if (cols > rows) max(baseW, baseH) to min(baseW, baseH) else min(baseW, baseH) to max(baseW, baseH)
                }

                val footerReserve = if (config.includeSheetNumbers) 20f else 0f
                val maxAllowedMargin = ((min(sheetW, sheetH) - footerReserve - 36f) / 2f).coerceAtLeast(0f)
                val margin = (config.marginMm.coerceIn(0f, 45f) * mmToPt).coerceIn(0f, maxAllowedMargin)
                val availW = (sheetW - margin * 2f).coerceAtLeast(36f)
                val availH = (sheetH - margin * 2f - footerReserve).coerceAtLeast(36f)

                val requestedGapPt = config.cellGapMm.coerceIn(0f, 20f) * mmToPt
                val maxGapW = if (cols > 1) (availW - 16f * cols) / (cols - 1) else 0f
                val maxGapH = if (rows > 1) (availH - 16f * rows) / (rows - 1) else 0f
                val gapW = if (cols > 1) requestedGapPt.coerceIn(0f, maxGapW.coerceAtLeast(0f)) else 0f
                val gapH = if (rows > 1) requestedGapPt.coerceIn(0f, maxGapH.coerceAtLeast(0f)) else 0f
                val cellW = ((availW - gapW * (cols - 1)) / cols).coerceAtLeast(16f)
                val cellH = ((availH - gapH * (rows - 1)) / rows).coerceAtLeast(16f)

                PDDocument(memSetting()).use { targetDoc ->
                    val layerUtility = LayerUtility(targetDoc)

                    for (sheetIdx in 0 until totalSheets) {
                        currentCoroutineContext().ensureActive()
                        onProgress(sheetIdx + 1, totalSheets)

                        val sheetPage = PDPage(PDRectangle(sheetW, sheetH))
                        targetDoc.addPage(sheetPage)

                        PDPageContentStream(targetDoc, sheetPage).use { cs ->
                            val startPage = sheetIdx * perSheet
                            val endPage = min(startPage + perSheet, totalSourcePages)

                            for (pageIdx in startPage until endPage) {
                                currentCoroutineContext().ensureActive()
                                val slotIdx = pageIdx - startPage
                                val (col, rowFromTop) = when (config.order) {
                                    SheetOrderOption.HORIZONTAL -> (slotIdx % cols) to (slotIdx / cols)
                                    SheetOrderOption.VERTICAL -> (slotIdx / rows) to (slotIdx % rows)
                                }
                                val cellX = margin + col * (cellW + gapW)
                                val cellY = margin + footerReserve + (rows - 1 - rowFromTop) * (cellH + gapH)

                                val srcPage = sourceDoc.getPage(pageIdx)
                                val bbox = srcPage.cropBox ?: srcPage.mediaBox
                                val rot = ((srcPage.rotation % 360) + 360) % 360
                                val visualW = (if (rot == 90 || rot == 270) bbox.height else bbox.width).coerceAtLeast(1f)
                                val visualH = (if (rot == 90 || rot == 270) bbox.width else bbox.height).coerceAtLeast(1f)

                                val scale = min(cellW / visualW, cellH / visualH)
                                val drawW = visualW * scale
                                val drawH = visualH * scale
                                val drawX = cellX + (cellW - drawW) / 2f
                                val drawY = cellY + (cellH - drawH) / 2f

                                val form = layerUtility.importPageAsForm(sourceDoc, srcPage)
                                cs.saveGraphicsState()
                                cs.addRect(cellX, cellY, cellW, cellH)
                                cs.clip()

                                val llx = bbox.lowerLeftX
                                val lly = bbox.lowerLeftY
                                val bw = bbox.width
                                val bh = bbox.height

                                val matrix = Matrix()
                                when (rot) {
                                    90 -> {
                                        matrix.translate(drawX - lly * scale, drawY + (llx + bw) * scale)
                                        matrix.scale(scale, scale)
                                        matrix.rotate(-Math.PI / 2.0)
                                    }
                                    180 -> {
                                        matrix.translate(drawX + (llx + bw) * scale, drawY + (lly + bh) * scale)
                                        matrix.scale(scale, scale)
                                        matrix.rotate(Math.PI)
                                    }
                                    270 -> {
                                        matrix.translate(drawX + (lly + bh) * scale, drawY - llx * scale)
                                        matrix.scale(scale, scale)
                                        matrix.rotate(Math.PI / 2.0)
                                    }
                                    else -> {
                                        matrix.translate(drawX - llx * scale, drawY - lly * scale)
                                        matrix.scale(scale, scale)
                                    }
                                }
                                cs.transform(matrix)
                                cs.drawForm(form)
                                cs.restoreGraphicsState()

                                if (config.drawCellBorders) {
                                    cs.setStrokingColor(0.76f, 0.79f, 0.84f)
                                    cs.setLineWidth(0.65f)
                                    cs.addRect(drawX, drawY, drawW, drawH)
                                    cs.stroke()
                                }
                            }

                            if (config.includeSheetNumbers) {
                                val label = "${sheetIdx + 1} / $totalSheets"
                                val font = PDType1Font.HELVETICA
                                val fontSize = 9.0f
                                val textW = font.getStringWidth(label) / 1000f * fontSize
                                cs.beginText()
                                cs.setFont(font, fontSize)
                                cs.setNonStrokingColor(0.40f, 0.43f, 0.48f)
                                cs.newLineAtOffset((sheetW - textW) / 2f, max(9f, margin * 0.45f))
                                cs.showText(label)
                                cs.endText()
                            }
                        }
                    }

                    if (wasEncrypted && !password.isNullOrEmpty()) {
                        val policy = SecurityCryptoEngine.createPdfProtectionPolicy(password, AccessPermission())
                        targetDoc.protect(policy)
                        reEncrypted = true
                    }
                    targetDoc.save(outTemp)
                }
            }

                val base = storageHelper.sanitizeFileName(doc.displayName) + "_${perSheet}perSheet"
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                val size = outTemp.length()
                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                    fileSizeBytes = size,
                    pageCount = outputSheetCount,
                    isPasswordProtected = reEncrypted
                )
            } finally {
                if (storageHelper.isTempMaterializedFile(srcFile)) srcFile.delete()
                if (reEncrypted || !password.isNullOrEmpty()) {
                    SecurityCryptoEngine.secureDelete(outTemp)
                } else {
                    outTemp.delete()
                }
            }
        }
    }

    suspend fun exportPdfToImages(
        doc: PdfDocument,
        asPng: Boolean,
        pageIndices: List<Int>?,
        password: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val unlocked = verifyPasswordAndMaterializeUnlocked(doc, password).getOrThrow()
            try {
                var exportedCount = 0
                val baseName = storageHelper.sanitizeFileName(doc.displayName)

                val profile = performanceProfileProvider()
                val maxW = if (profile.isBudgetTier) 1600 else 2400
                val maxH = if (profile.isBudgetTier) 2000 else 2800
                ParcelFileDescriptor.open(unlocked, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val indices = pageIndices?.filter { it in 0 until renderer.pageCount }
                            ?: (0 until renderer.pageCount).toList()
                        require(indices.isNotEmpty()) { "No valid pages selected for export." }
                        for (idx in indices) {
                            currentCoroutineContext().ensureActive()
                            renderer.openPage(idx).use { page ->
                                val scale = min(
                                    2f,
                                    min(maxW.toFloat() / page.width.coerceAtLeast(1), maxH.toFloat() / page.height.coerceAtLeast(1))
                                )
                                val w = (page.width * scale).roundToInt().coerceAtLeast(64)
                                val h = (page.height * scale).roundToInt().coerceAtLeast(64)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                try {
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    saveImageToGallery(bmp, "${baseName}_page_${idx + 1}", asPng)
                                } finally {
                                    if (!bmp.isRecycled) bmp.recycle()
                                }
                                exportedCount++
                            }
                        }
                    }
                }
                exportedCount
            } finally {
                SecurityCryptoEngine.secureDelete(unlocked)
            }
        }
    }

    private fun saveImageToGallery(bitmap: Bitmap, name: String, asPng: Boolean) {
        val ext = if (asPng) "png" else "jpg"
        val mime = if (asPng) "image/png" else "image/jpeg"
        val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.$ext")
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/DeloCraft")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                try {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: error("Unable to open gallery output stream.")
                    out.use { stream ->
                        check(bitmap.compress(format, 94, stream)) { "Failed to encode image." }
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    return
                } catch (t: Throwable) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    throw t
                }
            }
        }
        val fallbackDir = File(storageHelper.internalCreatedDir, "ExportedImages").apply { mkdirs() }
        FileOutputStream(File(fallbackDir, "$name.$ext")).use { out ->
            check(bitmap.compress(format, 94, out)) { "Failed to encode image." }
        }
    }

    private fun mapNormToPdf(
        xNorm: Float,
        yNorm: Float,
        cropBox: PDRectangle,
        rotation: Int
    ): Pair<Float, Float> {
        val x = xNorm.coerceIn(0f, 1f)
        val y = yNorm.coerceIn(0f, 1f)
        return when (rotation) {
            90 -> (cropBox.lowerLeftX + y * cropBox.width) to (cropBox.lowerLeftY + x * cropBox.height)
            180 -> (cropBox.lowerLeftX + (1f - x) * cropBox.width) to (cropBox.lowerLeftY + y * cropBox.height)
            270 -> (cropBox.lowerLeftX + (1f - y) * cropBox.width) to (cropBox.lowerLeftY + (1f - x) * cropBox.height)
            else -> (cropBox.lowerLeftX + x * cropBox.width) to (cropBox.lowerLeftY + (1f - y) * cropBox.height)
        }
    }

    private fun sanitizeWinAnsi(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(if (ch.code in 32..126 || ch.code in 160..255) ch else '?')
        }
        return sb.toString()
    }

    companion object {
        fun parsePageRanges(spec: String, maxPages: Int): List<Int> {
            if (maxPages <= 0) return emptyList()
            val result = linkedSetOf<Int>()
            for (token in spec.split(",")) {
                val trimmed = token.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.contains("-")) {
                    val parts = trimmed.split("-")
                    if (parts.size == 2) {
                        val start = parts[0].trim().toIntOrNull() ?: continue
                        val end = parts[1].trim().toIntOrNull() ?: continue
                        val rawLo = min(start, end)
                        val rawHi = max(start, end)
                        if (rawHi < 1 || rawLo > maxPages) continue
                        val lo = rawLo.coerceIn(1, maxPages)
                        val hi = rawHi.coerceIn(1, maxPages)
                        for (p in lo..hi) result.add(p)
                    }
                } else {
                    val p = trimmed.toIntOrNull()
                    if (p != null && p in 1..maxPages) result.add(p)
                }
            }
            return result.toList()
        }
    }
}

data class PageManageSpec(
    val id: String,
    val originalPageIndex: Int?,
    val newImagePath: String?,
    val extraRotationDeg: Int = 0
)
