package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.PdfDocument
import com.example.domain.model.PdfPageStroke
import com.example.domain.model.PdfSignaturePlacement
import com.example.domain.model.PdfTextAnnotation
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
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
        runCatching {
            val sourceTemp = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF file.")
            val unlockedTemp = storageHelper.createTempFile("unlocked_", ".pdf")
            PDDocument.load(sourceTemp, password ?: "", memSetting()).use { pd ->
                if (pd.isEncrypted) {
                    pd.isAllSecurityToBeRemoved = true
                }
                pd.save(unlockedTemp)
            }
            unlockedTemp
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
        runCatching {
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF file.")
            val outTemp = storageHelper.createTempFile("annotated_", ".pdf")

            val pageCount: Int
            val wasLocked: Boolean
            PDDocument.load(srcFile, password ?: "", memSetting()).use { pd ->
                wasLocked = pd.isEncrypted
                if (pd.isEncrypted) {
                    pd.isAllSecurityToBeRemoved = true
                }
                pageCount = pd.numberOfPages

                for (pageIndex in 0 until pageCount) {
                    val page = pd.getPage(pageIndex)
                    val pageStrokes = strokes.filter { it.pageIndex == pageIndex }
                    val pageTexts = textAnnotations.filter { it.pageIndex == pageIndex }
                    val pageSigs = signatures.filter { it.pageIndex == pageIndex }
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
                            val bmp = BitmapFactory.decodeFile(sig.imagePath) ?: continue
                            val pdImg = LosslessFactory.createFromImage(pd, bmp)
                            bmp.recycle()
                            val sigW = sig.widthNorm * visualW
                            val sigH = sig.heightNorm * visualH
                            val topLeft = mapNormToPdf(sig.xNorm, sig.yNorm, cropBox, rotation)
                            val botRight = mapNormToPdf(
                                sig.xNorm + sig.widthNorm,
                                sig.yNorm + sig.heightNorm,
                                cropBox,
                                rotation
                            )
                            val drawX = min(topLeft.first, botRight.first)
                            val drawY = min(topLeft.second, botRight.second)
                            cs.drawImage(pdImg, drawX, drawY, sigW, sigH)
                        }
                    }
                }

                if (wasLocked && !password.isNullOrEmpty()) {
                    val ap = AccessPermission()
                    val policy = StandardProtectionPolicy(password, password, ap).apply {
                        encryptionKeyLength = 128
                        isPreferAES = true
                    }
                    pd.protect(policy)
                }

                pd.save(outTemp)
            }

            if (saveAsCopy || !storageHelper.overwriteDestination(doc.filePath, doc.contentUri, outTemp)) {
                val base = copyName ?: (doc.displayName.removeSuffix(".pdf") + "_edited")
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                val size = outTemp.length()
                outTemp.delete()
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
                outTemp.delete()
                GeneratedPdfResult(
                    filePath = doc.filePath,
                    contentUri = doc.contentUri,
                    displayName = doc.displayName,
                    fileSizeBytes = size,
                    pageCount = pageCount,
                    isPasswordProtected = doc.isPasswordProtected
                )
            }
        }
    }

    suspend fun mergePdfs(
        documents: List<PdfDocument>,
        outputName: String
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(documents.size >= 2) { "Select at least 2 PDFs to merge." }
            val outTemp = storageHelper.createTempFile("merged_", ".pdf")
            val merger = PDFMergerUtility()
            merger.destinationFileName = outTemp.absolutePath
            val tempsToDelete = mutableListOf<File>()
            var totalPages = 0

            for (doc in documents) {
                currentCoroutineContext().ensureActive()
                val file = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                    ?: error("Could not read ${doc.displayName}")
                tempsToDelete.add(file)
                PDDocument.load(file, memSetting()).use { totalPages += it.numberOfPages }
                merger.addSource(file)
            }
            merger.mergeDocuments(memSetting())

            val (savedPath, savedUri) = storageHelper.saveGeneratedPdf(outTemp, outputName)
            val size = outTemp.length()
            outTemp.delete()
            tempsToDelete.forEach { if (it.parentFile == storageHelper.tempDir) it.delete() }

            GeneratedPdfResult(
                filePath = savedPath,
                contentUri = savedUri,
                displayName = if (!savedPath.startsWith("content://")) File(savedPath).name else "$outputName.pdf",
                fileSizeBytes = size,
                pageCount = totalPages,
                isPasswordProtected = false
            )
        }
    }

    suspend fun splitPdf(
        doc: PdfDocument,
        rangeSpec: String,
        splitAllSingle: Boolean,
        password: String? = null
    ): Result<List<GeneratedPdfResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val results = mutableListOf<GeneratedPdfResult>()
            val baseName = storageHelper.sanitizeFileName(doc.displayName.removeSuffix(".pdf"))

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
                    PDDocument(memSetting()).use { partDoc ->
                        for (pageNum in pageNums) {
                            partDoc.importPage(sourceDoc.getPage(pageNum - 1))
                        }
                        partDoc.save(outTemp)
                    }
                    val suffix = if (splitAllSingle) "_page_${pageNums.first()}" else "_split_${idx + 1}"
                    val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, "$baseName$suffix")
                    val size = outTemp.length()
                    outTemp.delete()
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
                }
            }
            results
        }
    }

    suspend fun compressExistingPdf(
        doc: PdfDocument,
        tier: CompressionTier,
        password: String? = null
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatching {
            val unlocked = verifyPasswordAndMaterializeUnlocked(doc, password).getOrThrow()
            val outTemp = storageHelper.createTempFile("comp_", ".pdf")
            var pageCount = 0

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
                                val w = (page.width * scale).roundToInt().coerceIn(320, edgeCap)
                                val h = (page.height * scale).roundToInt().coerceIn(320, edgeCap)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val bytes = imageEngine.compressBitmapToJpegBytes(bmp, tier.jpegQuality)
                                bmp.recycle()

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
                        targetDoc.save(outTemp)
                    }
                }
            }
            unlocked.delete()

            val base = storageHelper.sanitizeFileName(doc.displayName.removeSuffix(".pdf")) + "_compressed"
            val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
            val size = outTemp.length()
            outTemp.delete()

            GeneratedPdfResult(
                filePath = path,
                contentUri = uri,
                displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                fileSizeBytes = size,
                pageCount = pageCount,
                isPasswordProtected = false
            )
        }
    }

    suspend fun lockOrUnlockPdf(
        doc: PdfDocument,
        currentPassword: String?,
        newPassword: String?
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatching {
            val src = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val outTemp = storageHelper.createTempFile("sec_", ".pdf")
            var pageCount = 0

            PDDocument.load(src, currentPassword ?: "", memSetting()).use { pd ->
                pageCount = pd.numberOfPages
                if (newPassword.isNullOrEmpty()) {
                    pd.isAllSecurityToBeRemoved = true
                } else {
                    val ap = AccessPermission()
                    val policy = StandardProtectionPolicy(newPassword, newPassword, ap).apply {
                        encryptionKeyLength = 128
                        isPreferAES = true
                    }
                    pd.protect(policy)
                }
                pd.save(outTemp)
            }

            val overwritten = storageHelper.overwriteDestination(doc.filePath, doc.contentUri, outTemp)
            val size = outTemp.length()
            val result = if (overwritten) {
                outTemp.delete()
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
                val base = storageHelper.sanitizeFileName(doc.displayName.removeSuffix(".pdf")) + suffix
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
                outTemp.delete()
                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                    fileSizeBytes = size,
                    pageCount = pageCount,
                    isPasswordProtected = !newPassword.isNullOrEmpty()
                )
            }
            result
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
        runCatching {
            require(pageSpecs.isNotEmpty()) { "A PDF must keep at least 1 page." }
            val srcFile = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val outTemp = storageHelper.createTempFile("managed_", ".pdf")

            val profile = performanceProfileProvider()
            PDDocument.load(srcFile, password ?: "", memSetting()).use { sourceDoc ->
                PDDocument(memSetting()).use { targetDoc ->
                    for (spec in pageSpecs) {
                        currentCoroutineContext().ensureActive()
                        if (spec.originalPageIndex != null) {
                            val imported = targetDoc.importPage(sourceDoc.getPage(spec.originalPageIndex))
                            imported.rotation = (imported.rotation + spec.extraRotationDeg) % 360
                        } else if (spec.newImagePath != null) {
                            val bmp = imageEngine.decodeSampledBitmap(
                                spec.newImagePath,
                                min(2000, profile.maxExportLongEdgeCapPx),
                                preferRgb565 = profile.isBudgetTier
                            ) ?: continue
                            val rotatedBmp = if (spec.extraRotationDeg != 0) {
                                val m = android.graphics.Matrix().apply { postRotate(spec.extraRotationDeg.toFloat()) }
                                val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                                bmp.recycle()
                                r
                            } else bmp
                            val bytes = imageEngine.compressBitmapToJpegBytes(rotatedBmp, 85)
                            val w = 595.28f
                            val h = w * (rotatedBmp.height.toFloat() / rotatedBmp.width.toFloat().coerceAtLeast(1f))
                            rotatedBmp.recycle()
                            val page = PDPage(PDRectangle(w, h))
                            targetDoc.addPage(page)
                            val pdImg = ByteArrayInputStream(bytes).use { JPEGFactory.createFromStream(targetDoc, it) }
                            PDPageContentStream(targetDoc, page).use { cs ->
                                cs.drawImage(pdImg, 0f, 0f, w, h)
                            }
                        }
                    }
                    targetDoc.save(outTemp)
                }
            }

            val base = storageHelper.sanitizeFileName(doc.displayName.removeSuffix(".pdf")) + "_updated"
            val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, base)
            val size = outTemp.length()
            outTemp.delete()
            GeneratedPdfResult(
                filePath = path,
                contentUri = uri,
                displayName = if (!path.startsWith("content://")) File(path).name else "$base.pdf",
                fileSizeBytes = size,
                pageCount = pageSpecs.size,
                isPasswordProtected = false
            )
        }
    }

    suspend fun exportPdfToImages(
        doc: PdfDocument,
        asPng: Boolean,
        pageIndices: List<Int>?,
        password: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val unlocked = verifyPasswordAndMaterializeUnlocked(doc, password).getOrThrow()
            var exportedCount = 0
            val baseName = storageHelper.sanitizeFileName(doc.displayName.removeSuffix(".pdf"))

            val profile = performanceProfileProvider()
            val maxW = if (profile.isBudgetTier) 1600 else 2400
            val maxH = if (profile.isBudgetTier) 2000 else 2800
            ParcelFileDescriptor.open(unlocked, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val indices = pageIndices?.filter { it in 0 until renderer.pageCount }
                        ?: (0 until renderer.pageCount).toList()
                    for (idx in indices) {
                        currentCoroutineContext().ensureActive()
                        renderer.openPage(idx).use { page ->
                            val w = (page.width * 2).coerceIn(600, maxW)
                            val h = (page.height * 2).coerceIn(600, maxH)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            saveImageToGallery(bmp, "${baseName}_page_${idx + 1}", asPng)
                            bmp.recycle()
                            exportedCount++
                        }
                    }
                }
            }
            unlocked.delete()
            exportedCount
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
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(format, 94, out)
                }
                return
            }
        }
        val fallbackDir = File(storageHelper.internalCreatedDir, "ExportedImages").apply { mkdirs() }
        FileOutputStream(File(fallbackDir, "$name.$ext")).use { out ->
            bitmap.compress(format, 94, out)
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
            val result = linkedSetOf<Int>()
            for (token in spec.split(",")) {
                val trimmed = token.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.contains("-")) {
                    val parts = trimmed.split("-")
                    if (parts.size == 2) {
                        val start = parts[0].trim().toIntOrNull() ?: continue
                        val end = parts[1].trim().toIntOrNull() ?: continue
                        val lo = min(start, end).coerceIn(1, maxPages)
                        val hi = max(start, end).coerceIn(1, maxPages)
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
