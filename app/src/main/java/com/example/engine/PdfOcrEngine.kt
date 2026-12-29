package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.local.StorageHelper
import com.example.domain.model.PdfDocument
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.min
import kotlin.math.roundToInt

data class OcrPageResult(
    val pageIndex: Int,
    val text: String,
    val blockCount: Int,
    val wordCount: Int
)

data class OcrDocumentResult(
    val documentName: String,
    val pages: List<OcrPageResult>,
    val fullText: String,
    val totalWords: Int,
    val totalCharacters: Int
)

/**
 * Normalized bounding box (0f..1f) and extracted text for a single recognized block.
 */
data class OcrBlockBounds(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class OcrImageBlocksResult(
    val blocks: List<OcrBlockBounds>,
    val fullText: String
)

/**
 * 100% free, keyless, on-device OCR engine powered by the bundled Google ML Kit
 * Text Recognition module (`com.google.mlkit:text-recognition`).
 * Works completely offline with zero network calls or cloud uploads.
 */
class PdfOcrEngine(
    private val context: Context,
    private val storageHelper: StorageHelper,
    private val pdfEditorEngine: PdfEditorEngine,
    private val performanceProfileProvider: () -> DevicePerformanceProfile = {
        DevicePerformanceProfile.detect(context)
    }
) {

    /**
     * Parses a 1-based page specification like "1-3, 5, 8" into sorted unique 0-based indices.
     */
    fun parsePageSelection(spec: String, pageCount: Int): List<Int> {
        if (pageCount <= 0) return emptyList()
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return emptyList()
        val out = linkedSetOf<Int>()
        for (rawPart in trimmed.split(',')) {
            val part = rawPart.trim()
            if (part.isEmpty()) continue
            if (part.contains('-')) {
                val pieces = part.split('-', limit = 2).map { it.trim() }
                val start = pieces.getOrNull(0)?.toIntOrNull() ?: continue
                val end = pieces.getOrNull(1)?.toIntOrNull() ?: continue
                val lo = minOf(start, end).coerceIn(1, pageCount)
                val hi = maxOf(start, end).coerceIn(1, pageCount)
                for (p in lo..hi) {
                    out.add(p - 1)
                }
            } else {
                val page = part.toIntOrNull() ?: continue
                if (page in 1..pageCount) {
                    out.add(page - 1)
                }
            }
        }
        return out.toList().sorted()
    }

    /**
     * Extracts text from a single [Bitmap] on-device.
     */
    suspend fun recognizeBitmap(bitmap: Bitmap): Result<OcrPageResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                recognizeBitmapWithClient(recognizer, bitmap, pageIndex = 0)
            } finally {
                runCatching { recognizer.close() }
            }
        }
    }

    /**
     * Extracts text blocks with normalized coordinates (0f..1f) from a [Bitmap] for
     * live or snap-and-read Camera Translation overlays.
     */
    suspend fun recognizeBitmapBlocks(
        bitmap: Bitmap,
        rotationDegrees: Int = 0
    ): Result<OcrImageBlocksResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                recognizeInputImageBlocks(
                    recognizer = recognizer,
                    input = InputImage.fromBitmap(bitmap, rotationDegrees),
                    uprightWidth = if (rotationDegrees == 90 || rotationDegrees == 270) bitmap.height else bitmap.width,
                    uprightHeight = if (rotationDegrees == 90 || rotationDegrees == 270) bitmap.width else bitmap.height
                )
            } finally {
                runCatching { recognizer.close() }
            }
        }
    }

    /**
     * Reusable block-recognition helper that accepts a caller-owned [TextRecognizer]
     * so live CameraX translation avoids creating/destroying native clients every frame.
     */
    suspend fun recognizeInputImageBlocks(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        input: InputImage,
        uprightWidth: Int,
        uprightHeight: Int
    ): OcrImageBlocksResult = suspendCancellableCoroutine { cont ->
        val safeW = uprightWidth.coerceAtLeast(1).toFloat()
        val safeH = uprightHeight.coerceAtLeast(1).toFloat()
        recognizer.process(input)
            .addOnSuccessListener { visionText ->
                val blocks = visionText.textBlocks.mapNotNull { block ->
                    val cleaned = block.text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
                    val rect = block.boundingBox ?: return@mapNotNull null
                    if (cleaned.isEmpty()) return@mapNotNull null
                    OcrBlockBounds(
                        text = cleaned,
                        left = (rect.left / safeW).coerceIn(0f, 1f),
                        top = (rect.top / safeH).coerceIn(0f, 1f),
                        right = (rect.right / safeW).coerceIn(0f, 1f),
                        bottom = (rect.bottom / safeH).coerceIn(0f, 1f)
                    )
                }
                val combined = blocks.joinToString("\n\n") { it.text }
                if (cont.isActive) {
                    cont.resume(OcrImageBlocksResult(blocks = blocks, fullText = combined))
                }
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
    }

    /**
     * Runs on-device ML Kit OCR across all pages (or a selected subset) of [doc].
     * Password-protected PDFs are unlocked temporarily via [pdfEditorEngine] and securely
     * zero-wiped before returning.
     */
    suspend fun recognizePdf(
        doc: PdfDocument,
        password: String? = null,
        pageIndices: List<Int>? = null,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<OcrDocumentResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val unlocked = pdfEditorEngine.verifyPasswordAndMaterializeUnlocked(doc, password).getOrThrow()
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val profile = performanceProfileProvider()
            val maxEdgePx = if (profile.isBudgetTier) 1200 else 1850

            try {
                val pagesOut = mutableListOf<OcrPageResult>()
                ParcelFileDescriptor.open(unlocked, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount
                        require(count > 0) { "This PDF has no pages to scan." }
                        val targets = (pageIndices?.filter { it in 0 until count }?.distinct()?.sorted()
                            ?.takeIf { it.isNotEmpty() }) ?: (0 until count).toList()

                        targets.forEachIndexed { stepIdx, pageIdx ->
                            currentCoroutineContext().ensureActive()
                            onProgress(stepIdx + 1, targets.size)

                            val bmp = renderer.openPage(pageIdx).use { page ->
                                val pw = page.width.toFloat().coerceAtLeast(1f)
                                val ph = page.height.toFloat().coerceAtLeast(1f)
                                val scale = min(maxEdgePx / pw, maxEdgePx / ph).coerceIn(0.5f, 3.0f)
                                val w = (pw * scale).roundToInt().coerceIn(240, maxEdgePx)
                                val h = (ph * scale).roundToInt().coerceIn(240, maxEdgePx)
                                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { created ->
                                    created.eraseColor(Color.WHITE)
                                    page.render(created, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }

                            val pageResult = try {
                                recognizeBitmapWithClient(recognizer, bmp, pageIdx)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                            pagesOut.add(pageResult)
                        }
                    }
                }

                buildDocumentResult(doc.displayName, pagesOut)
            } finally {
                runCatching { recognizer.close() }
                SecurityCryptoEngine.secureDelete(unlocked)
            }
        }
    }

    /**
     * Generates a clean, selectable text-only PDF from OCR results and saves it to DeloCraft storage.
     */
    suspend fun saveOcrAsSearchablePdf(
        baseName: String,
        ocrResult: OcrDocumentResult
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            require(ocrResult.fullText.isNotBlank()) { "No extracted text to save." }
            val outTemp = storageHelper.createTempFile("ocr_text_", ".pdf")
            val profile = performanceProfileProvider()
            val memSetting = profile.createPdfBoxMemorySetting(storageHelper.tempDir)
            try {
                val pageRect = PDRectangle.A4
                val margin = 48f
                val maxLineWidth = pageRect.width - margin * 2f
                val font = PDType1Font.HELVETICA
                val headerFont = PDType1Font.HELVETICA_BOLD
                val fontSize = 10.5f
                val leading = fontSize * 1.42f
                var totalOutPages = 0

                PDDocument(memSetting).use { pd ->
                    for (pageData in ocrResult.pages) {
                        currentCoroutineContext().ensureActive()
                        val rawLines = sanitizeForPdfFont(pageData.text).split('\n')
                        val wrapped = wrapLines(rawLines, font, fontSize, maxLineWidth)
                        val contentLines = if (wrapped.isEmpty()) listOf("(No readable text detected on this page)") else wrapped

                        var lineCursor = 0
                        var chunkIndex = 0
                        while (lineCursor < contentLines.size) {
                            val pdPage = PDPage(pageRect)
                            pd.addPage(pdPage)
                            totalOutPages++
                            var y = pageRect.height - margin

                            PDPageContentStream(pd, pdPage).use { cs ->
                                // Subtle page heading
                                val heading = if (chunkIndex == 0) {
                                    "Page ${pageData.pageIndex + 1} - Extracted Text"
                                } else {
                                    "Page ${pageData.pageIndex + 1} (cont.)"
                                }
                                cs.beginText()
                                cs.setFont(headerFont, 11f)
                                cs.setNonStrokingColor(0.24f, 0.28f, 0.36f)
                                cs.newLineAtOffset(margin, y)
                                cs.showText(heading)
                                cs.endText()
                                y -= leading * 1.6f

                                cs.setNonStrokingColor(0.10f, 0.12f, 0.16f)
                                cs.beginText()
                                cs.setFont(font, fontSize)
                                cs.newLineAtOffset(margin, y)
                                while (lineCursor < contentLines.size && y >= margin + leading) {
                                    cs.showText(contentLines[lineCursor])
                                    cs.newLineAtOffset(0f, -leading)
                                    y -= leading
                                    lineCursor++
                                }
                                cs.endText()
                            }
                            chunkIndex++
                        }
                    }
                    pd.save(outTemp)
                }

                val cleanBase = storageHelper.sanitizeFileName(baseName) + "_OCR"
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, cleanBase)
                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$cleanBase.pdf",
                    fileSizeBytes = outTemp.length(),
                    pageCount = totalOutPages.coerceAtLeast(1),
                    isPasswordProtected = false
                )
            } finally {
                outTemp.delete()
            }
        }
    }

    /**
     * Saves extracted OCR text as a local `.txt` file inside DeloCraft's cache folder for sharing/export.
     */
    suspend fun createShareableTextFile(
        baseName: String,
        text: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val clean = storageHelper.sanitizeFileName(baseName)
            val file = storageHelper.createTempFile("${clean}_ocr_", ".txt")
            file.writeText(text, Charsets.UTF_8)
            file
        }
    }

    private suspend fun recognizeBitmapWithClient(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        bitmap: Bitmap,
        pageIndex: Int
    ): OcrPageResult = suspendCancellableCoroutine { cont ->
        val input = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(input)
            .addOnSuccessListener { visionText ->
                val formatted = buildString {
                    visionText.textBlocks.forEachIndexed { idx, block ->
                        if (idx > 0) append("\n\n")
                        append(block.text.trim())
                    }
                }.trim()
                val words = countWords(formatted)
                if (cont.isActive) {
                    cont.resume(
                        OcrPageResult(
                            pageIndex = pageIndex,
                            text = formatted,
                            blockCount = visionText.textBlocks.size,
                            wordCount = words
                        )
                    )
                }
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
    }

    internal fun buildDocumentResult(documentName: String, pages: List<OcrPageResult>): OcrDocumentResult {
        val combined = buildString {
            pages.forEachIndexed { idx, page ->
                if (idx > 0) append("\n\n")
                if (pages.size > 1) {
                    append("— Page ").append(page.pageIndex + 1).append(" —\n")
                }
                append(page.text.ifBlank { "(No text detected)" })
            }
        }.trim()
        val totalWords = pages.sumOf { it.wordCount }
        val totalChars = pages.sumOf { it.text.length }
        return OcrDocumentResult(
            documentName = documentName,
            pages = pages,
            fullText = combined,
            totalWords = totalWords,
            totalCharacters = totalChars
        )
    }

    internal fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).count { it.isNotEmpty() }
    }

    private fun sanitizeForPdfFont(input: String): String {
        val normalized = input
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u2014', '-')
            .replace('\u2013', '-')
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2026', '.')
            .replace('\u00A0', ' ')
            .replace('\t', ' ')
        val sb = StringBuilder(normalized.length)
        for (ch in normalized) {
            when {
                ch == '\n' -> sb.append(ch)
                ch.code in 0x20..0x7E -> sb.append(ch)
                ch.code in 0xA0..0xFF -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString()
    }

    private fun wrapLines(
        rawLines: List<String>,
        font: PDType1Font,
        fontSize: Float,
        maxWidth: Float
    ): List<String> {
        val out = mutableListOf<String>()
        for (raw in rawLines) {
            val trimmed = raw.trimEnd()
            if (trimmed.isEmpty()) {
                out.add("")
                continue
            }
            val words = trimmed.split(Regex("\\s+"))
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                val w = runCatching { font.getStringWidth(candidate) / 1000f * fontSize }.getOrDefault(0f)
                if (w <= maxWidth || current.isEmpty()) {
                    current = StringBuilder(candidate)
                } else {
                    out.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) out.add(current.toString())
        }
        return out
    }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
