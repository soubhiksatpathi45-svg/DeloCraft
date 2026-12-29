package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.example.data.local.StorageHelper
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TranslationLanguageOption(
    val code: String,
    val displayName: String,
    val nativeHint: String
)

data class TranslatedDocumentResult(
    val sourceLanguageCode: String,
    val targetLanguageCode: String,
    val autoDetectedSource: Boolean,
    val originalText: String,
    val translatedText: String,
    val chunkCount: Int
)

data class TranslatedBlockItem(
    val original: String,
    val translated: String,
    val bounds: OcrBlockBounds
)

/**
 * 100% free, keyless, on-device offline translation engine backed by Google ML Kit
 * Translate (`com.google.mlkit:translate`) and bundled Language ID (`com.google.mlkit:language-id`).
 *
 * Budget-device (4 GB RAM) optimizations:
 * - Only one active native [Translator] instance is kept open at a time (closed immediately
 *   when idle or switching language pairs).
 * - Long documents are chunked into small paragraph slices (450 chars on budget devices,
 *   800 chars otherwise) so memory stays flat and progress updates smoothly.
 * - Exported PDFs use selectable WinAnsi text for Latin scripts and per-page recycled
 *   Unicode [StaticLayout] bitmaps for Devanagari, Bengali, Arabic (RTL), CJK, etc.
 */
class OfflineTranslationEngine(
    private val context: Context,
    private val storageHelper: StorageHelper,
    private val performanceProfileProvider: () -> DevicePerformanceProfile = {
        DevicePerformanceProfile.detect(context)
    }
) {
    private val translatorMutex = Mutex()
    private var activeTranslator: Translator? = null
    private var activeSourceCode: String? = null
    private var activeTargetCode: String? = null

    val modelManager: RemoteModelManager
        get() = RemoteModelManager.getInstance()

    /**
     * Detects the BCP-47 language code of [sampleText] using the bundled ~900 KB offline
     * ML Kit Language ID model. Maps unsupported or undetermined text to [TranslateLanguage.ENGLISH].
     */
    suspend fun detectLanguageCode(sampleText: String): String = withContext(Dispatchers.IO) {
        val snippet = sampleText.trim().take(400)
        if (snippet.length < 3) return@withContext TranslateLanguage.ENGLISH
        val identifier = LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.45f)
                .build()
        )
        try {
            val tag = identifyWithClient(identifier, snippet)
            val normalized = normalizeToTranslateLanguage(tag)
            normalized ?: TranslateLanguage.ENGLISH
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            TranslateLanguage.ENGLISH
        } finally {
            runCatching { identifier.close() }
        }
    }

    /**
     * Returns the set of ML Kit Translate language codes currently cached on disk.
     */
    suspend fun getDownloadedLanguageCodes(): Set<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val models = awaitTask { modelManager.getDownloadedModels(TranslateRemoteModel::class.java) }
            models.map { it.language }.toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun isModelDownloaded(languageCode: String): Boolean = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val model = TranslateRemoteModel.Builder(languageCode).build()
            awaitTask { modelManager.isModelDownloaded(model) }
        }.getOrDefault(false)
    }

    suspend fun downloadModel(
        languageCode: String,
        requireWifi: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val model = TranslateRemoteModel.Builder(languageCode).build()
            val conditions = DownloadConditions.Builder().apply {
                if (requireWifi) requireWifi()
            }.build()
            awaitTask { modelManager.download(model, conditions) }
            Unit
        }
    }

    suspend fun deleteModel(languageCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            translatorMutex.withLock {
                if (activeSourceCode == languageCode || activeTargetCode == languageCode) {
                    closeActiveTranslatorLocked()
                }
            }
            val model = TranslateRemoteModel.Builder(languageCode).build()
            awaitTask { modelManager.deleteDownloadedModel(model) }
            Unit
        }
    }

    /**
     * Ensures both source and target models are downloaded (handles English pivot internally).
     */
    suspend fun ensurePairDownloaded(
        sourceCode: String,
        targetCode: String,
        requireWifi: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val needed = linkedSetOf<String>()
            if (sourceCode != TranslateLanguage.ENGLISH) needed.add(sourceCode)
            if (targetCode != TranslateLanguage.ENGLISH) needed.add(targetCode)
            needed.add(sourceCode)
            needed.add(targetCode)
            for (code in needed) {
                currentCoroutineContext().ensureActive()
                if (!isModelDownloaded(code)) {
                    downloadModel(code, requireWifi).getOrThrow()
                }
            }
        }
    }

    /**
     * Translates a full text block or multi-page document chunk by chunk on-device.
     * Closes the native [Translator] cleanly when finished to release RAM on budget phones.
     */
    suspend fun translateDocumentText(
        text: String,
        sourceCode: String,
        targetCode: String,
        requireWifiForDownload: Boolean = false,
        releaseAfter: Boolean = true,
        onStatus: (String) -> Unit = {},
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<TranslatedDocumentResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val cleaned = text.trim()
            require(cleaned.isNotEmpty()) { "No text to translate." }

            val autoDetected = sourceCode == AUTO_DETECT_CODE
            val resolvedSource = if (autoDetected) {
                onStatus("Detecting language…")
                detectLanguageCode(cleaned)
            } else {
                sourceCode
            }

            if (resolvedSource == targetCode) {
                return@runCatchingCancellable TranslatedDocumentResult(
                    sourceLanguageCode = resolvedSource,
                    targetLanguageCode = targetCode,
                    autoDetectedSource = autoDetected,
                    originalText = cleaned,
                    translatedText = cleaned,
                    chunkCount = 1
                )
            }

            val profile = performanceProfileProvider()
            val maxChunkChars = if (profile.isBudgetTier) 450 else 800
            val chunks = splitIntoTranslationChunks(cleaned, maxChunkChars)

            onStatus("Checking offline language pack…")
            ensurePairDownloaded(resolvedSource, targetCode, requireWifiForDownload).getOrThrow()

            val translatedChunks = ArrayList<String>(chunks.size)
            translatorMutex.withLock {
                val translator = getOrCreateTranslatorLocked(resolvedSource, targetCode)
                try {
                    onStatus("Translating offline…")
                    chunks.forEachIndexed { idx, chunk ->
                        currentCoroutineContext().ensureActive()
                        onProgress(idx + 1, chunks.size)
                        val out = if (isTranslatableChunk(chunk)) {
                            awaitTask { translator.translate(chunk) }
                        } else {
                            chunk
                        }
                        translatedChunks.add(out)
                    }
                } finally {
                    if (releaseAfter) {
                        closeActiveTranslatorLocked()
                    }
                }
            }

            TranslatedDocumentResult(
                sourceLanguageCode = resolvedSource,
                targetLanguageCode = targetCode,
                autoDetectedSource = autoDetected,
                originalText = cleaned,
                translatedText = translatedChunks.joinToString("\n\n").trim(),
                chunkCount = chunks.size
            )
        }
    }

    /**
     * Translates recognized OCR overlay blocks for Camera Translation while keeping
     * the single native [Translator] warm across consecutive camera frames for speed.
     */
    suspend fun translateBlocks(
        blocks: List<OcrBlockBounds>,
        sourceCode: String,
        targetCode: String,
        requireWifiForDownload: Boolean = false
    ): Result<Pair<String, List<TranslatedBlockItem>>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            if (blocks.isEmpty()) return@runCatchingCancellable (sourceCode to emptyList())
            val joined = blocks.joinToString(" ") { it.text }
            val resolvedSource = if (sourceCode == AUTO_DETECT_CODE) {
                detectLanguageCode(joined)
            } else {
                sourceCode
            }
            if (resolvedSource == targetCode) {
                return@runCatchingCancellable resolvedSource to blocks.map {
                    TranslatedBlockItem(original = it.text, translated = it.text, bounds = it)
                }
            }
            val profile = performanceProfileProvider()
            val maxBlocks = if (profile.isBudgetTier) 10 else 18
            val limited = blocks.take(maxBlocks)

            ensurePairDownloaded(resolvedSource, targetCode, requireWifiForDownload).getOrThrow()

            val items = ArrayList<TranslatedBlockItem>(limited.size)
            translatorMutex.withLock {
                val translator = getOrCreateTranslatorLocked(resolvedSource, targetCode)
                for (b in limited) {
                    currentCoroutineContext().ensureActive()
                    val translated = if (isTranslatableChunk(b.text)) {
                        awaitTask { translator.translate(b.text) }
                    } else {
                        b.text
                    }
                    items.add(TranslatedBlockItem(original = b.text, translated = translated, bounds = b))
                }
            }
            resolvedSource to items
        }
    }

    /**
     * Releases any warm native [Translator] client immediately (e.g. when leaving Camera Translate).
     */
    suspend fun releaseActiveTranslator() = withContext(Dispatchers.IO) {
        translatorMutex.withLock {
            closeActiveTranslatorLocked()
        }
    }

    /**
     * Saves translated text as a clean PDF inside DeloCraft storage.
     * - Latin-1 (WinAnsi) scripts use lightweight selectable PDF text.
     * - Non-Latin scripts (Devanagari, Bengali, Arabic RTL, CJK, Korean, etc.) render via
     *   Android [StaticLayout] so every character appears crisp and readable with zero missing glyphs.
     */
    suspend fun saveTranslatedTextAsPdf(
        baseName: String,
        sourceCode: String,
        targetCode: String,
        translatedText: String
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val body = translatedText.trim()
            require(body.isNotEmpty()) { "No translated text to save." }
            val header = "Translated (${languageLabel(sourceCode)} -> ${languageLabel(targetCode)})"
            val outTemp = storageHelper.createTempFile("translated_", ".pdf")
            val profile = performanceProfileProvider()
            val memSetting = profile.createPdfBoxMemorySetting(storageHelper.tempDir)
            try {
                val pageCount = if (isWinAnsiCompatible(header + "\n" + body)) {
                    writeSelectableLatinPdf(outTemp, header, body, memSetting)
                } else {
                    writeUnicodeRenderedPdf(outTemp, header, body, profile.isBudgetTier, memSetting)
                }
                val cleanBase = storageHelper.sanitizeFileName(baseName) + "_${targetCode.uppercase()}"
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, cleanBase)
                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$cleanBase.pdf",
                    fileSizeBytes = outTemp.length(),
                    pageCount = pageCount.coerceAtLeast(1),
                    isPasswordProtected = false
                )
            } finally {
                outTemp.delete()
            }
        }
    }

    private fun writeSelectableLatinPdf(
        outTemp: File,
        header: String,
        body: String,
        memSetting: com.tom_roush.pdfbox.io.MemoryUsageSetting
    ): Int {
        val pageRect = PDRectangle.A4
        val margin = 48f
        val maxLineWidth = pageRect.width - margin * 2f
        val font = PDType1Font.HELVETICA
        val headerFont = PDType1Font.HELVETICA_BOLD
        val fontSize = 10.5f
        val leading = fontSize * 1.44f
        val lines = wrapPdfLines(sanitizeWinAnsi(body).split('\n'), font, fontSize, maxLineWidth)
        var cursor = 0
        var pages = 0

        PDDocument(memSetting).use { pd ->
            while (cursor < lines.size || pages == 0) {
                val page = PDPage(pageRect)
                pd.addPage(page)
                pages++
                var y = pageRect.height - margin
                PDPageContentStream(pd, page).use { cs ->
                    cs.beginText()
                    cs.setFont(headerFont, 10.5f)
                    cs.setNonStrokingColor(0.24f, 0.28f, 0.36f)
                    cs.newLineAtOffset(margin, y)
                    cs.showText(if (pages == 1) sanitizeWinAnsi(header) else "${sanitizeWinAnsi(header)} (cont.)")
                    cs.endText()
                    y -= leading * 1.7f

                    cs.setNonStrokingColor(0.10f, 0.12f, 0.16f)
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.newLineAtOffset(margin, y)
                    while (cursor < lines.size && y >= margin + leading) {
                        cs.showText(lines[cursor])
                        cs.newLineAtOffset(0f, -leading)
                        y -= leading
                        cursor++
                    }
                    cs.endText()
                }
            }
            pd.save(outTemp)
        }
        return pages
    }

    private fun writeUnicodeRenderedPdf(
        outTemp: File,
        header: String,
        body: String,
        isBudgetTier: Boolean,
        memSetting: com.tom_roush.pdfbox.io.MemoryUsageSetting
    ): Int {
        val pageWidthPx = if (isBudgetTier) 1080 else 1240
        val pageHeightPx = (pageWidthPx * 1.414f).toInt()
        val marginPx = (pageWidthPx * 0.075f).toInt()
        val contentWidthPx = pageWidthPx - marginPx * 2
        val headerHeightPx = (pageWidthPx * 0.055f).toInt()
        val contentBottomPx = pageHeightPx - marginPx

        val headerPaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(62, 72, 92)
            textSize = pageWidthPx * 0.022f
            isFakeBoldText = true
        }
        val bodyPaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 36)
            textSize = pageWidthPx * 0.024f
        }

        val fullLayout = StaticLayout.Builder
            .obtain(body, 0, body.length, bodyPaint, contentWidthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setLineSpacing(6f, 1.32f)
            .build()

        val maxBodyHeightPerPage = (contentBottomPx - marginPx - headerHeightPx).coerceAtLeast(100)
        var startLine = 0
        var pages = 0

        PDDocument(memSetting).use { pd ->
            while (startLine < fullLayout.lineCount || pages == 0) {
                val pageTopY = if (startLine < fullLayout.lineCount) fullLayout.getLineTop(startLine) else 0
                var endLine = startLine
                while (endLine < fullLayout.lineCount) {
                    val lineBottom = fullLayout.getLineBottom(endLine) - pageTopY
                    if (lineBottom > maxBodyHeightPerPage && endLine > startLine) break
                    endLine++
                }
                val sliceHeight = if (endLine > startLine) {
                    (fullLayout.getLineBottom(endLine - 1) - pageTopY).coerceAtLeast(1)
                } else 0

                val bmp = Bitmap.createBitmap(pageWidthPx, pageHeightPx, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    val titleText = if (pages == 0) header else "$header (cont.)"
                    canvas.drawText(titleText, marginPx.toFloat(), marginPx + headerPaint.textSize, headerPaint)
                    if (sliceHeight > 0) {
                        canvas.save()
                        canvas.translate(marginPx.toFloat(), (marginPx + headerHeightPx - pageTopY).toFloat())
                        canvas.clipRect(0, pageTopY, contentWidthPx, pageTopY + sliceHeight)
                        fullLayout.draw(canvas)
                        canvas.restore()
                    }
                    val pdImage = JPEGFactory.createFromImage(pd, bmp, 0.86f)
                    val pdPage = PDPage(PDRectangle.A4)
                    pd.addPage(pdPage)
                    PDPageContentStream(pd, pdPage).use { cs ->
                        cs.drawImage(pdImage, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                    }
                    pages++
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                if (endLine <= startLine) break
                startLine = endLine
            }
            pd.save(outTemp)
        }
        return pages
    }

    private fun getOrCreateTranslatorLocked(source: String, target: String): Translator {
        val existing = activeTranslator
        if (existing != null && activeSourceCode == source && activeTargetCode == target) {
            return existing
        }
        closeActiveTranslatorLocked()
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(source)
            .setTargetLanguage(target)
            .build()
        return Translation.getClient(options).also {
            activeTranslator = it
            activeSourceCode = source
            activeTargetCode = target
        }
    }

    private fun closeActiveTranslatorLocked() {
        runCatching { activeTranslator?.close() }
        activeTranslator = null
        activeSourceCode = null
        activeTargetCode = null
    }

    private suspend fun identifyWithClient(
        identifier: LanguageIdentifier,
        text: String
    ): String = suspendCancellableCoroutine { cont ->
        identifier.identifyLanguage(text)
            .addOnSuccessListener { code -> if (cont.isActive) cont.resume(code) }
            .addOnFailureListener { err -> if (cont.isActive) cont.resumeWithException(err) }
    }

    private suspend fun <T> awaitTask(block: () -> com.google.android.gms.tasks.Task<T>): T =
        suspendCancellableCoroutine { cont ->
            block()
                .addOnSuccessListener { res -> if (cont.isActive) cont.resume(res) }
                .addOnFailureListener { err -> if (cont.isActive) cont.resumeWithException(err) }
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

    companion object {
        const val AUTO_DETECT_CODE = "auto"
        const val APPROX_PACK_SIZE_MB = 30

        val SUPPORTED_LANGUAGES: List<TranslationLanguageOption> = listOf(
            TranslationLanguageOption(TranslateLanguage.ENGLISH, "English", "English"),
            TranslationLanguageOption(TranslateLanguage.HINDI, "Hindi", "हिन्दी"),
            TranslationLanguageOption(TranslateLanguage.BENGALI, "Bengali", "বাংলা"),
            TranslationLanguageOption(TranslateLanguage.SPANISH, "Spanish", "Español"),
            TranslationLanguageOption(TranslateLanguage.FRENCH, "French", "Français"),
            TranslationLanguageOption(TranslateLanguage.GERMAN, "German", "Deutsch"),
            TranslationLanguageOption(TranslateLanguage.TAMIL, "Tamil", "தமிழ்"),
            TranslationLanguageOption(TranslateLanguage.TELUGU, "Telugu", "తెలుగు"),
            TranslationLanguageOption(TranslateLanguage.MARATHI, "Marathi", "मराठी"),
            TranslationLanguageOption(TranslateLanguage.GUJARATI, "Gujarati", "ગુજરાતી"),
            TranslationLanguageOption(TranslateLanguage.KANNADA, "Kannada", "ಕನ್ನಡ"),
            TranslationLanguageOption(TranslateLanguage.ARABIC, "Arabic", "العربية"),
            TranslationLanguageOption(TranslateLanguage.CHINESE, "Chinese", "中文"),
            TranslationLanguageOption(TranslateLanguage.JAPANESE, "Japanese", "日本語"),
            TranslationLanguageOption(TranslateLanguage.KOREAN, "Korean", "한국어"),
            TranslationLanguageOption(TranslateLanguage.PORTUGUESE, "Portuguese", "Português"),
            TranslationLanguageOption(TranslateLanguage.RUSSIAN, "Russian", "Русский"),
            TranslationLanguageOption(TranslateLanguage.ITALIAN, "Italian", "Italiano"),
            TranslationLanguageOption(TranslateLanguage.DUTCH, "Dutch", "Nederlands"),
            TranslationLanguageOption(TranslateLanguage.TURKISH, "Turkish", "Türkçe"),
            TranslationLanguageOption(TranslateLanguage.INDONESIAN, "Indonesian", "Bahasa"),
            TranslationLanguageOption(TranslateLanguage.VIETNAMESE, "Vietnamese", "Tiếng Việt"),
            TranslationLanguageOption(TranslateLanguage.THAI, "Thai", "ไทย"),
            TranslationLanguageOption(TranslateLanguage.POLISH, "Polish", "Polski"),
            TranslationLanguageOption(TranslateLanguage.UKRAINIAN, "Ukrainian", "Українська")
        )

        fun languageLabel(code: String): String {
            if (code == AUTO_DETECT_CODE) return "Auto-Detect"
            return SUPPORTED_LANGUAGES.firstOrNull { it.code == code }?.displayName
                ?: code.uppercase()
        }

        internal fun normalizeToTranslateLanguage(bcp47: String?): String? {
            if (bcp47.isNullOrBlank() || bcp47 == "und") return null
            val lower = bcp47.lowercase()
            TranslateLanguage.fromLanguageTag(lower)?.let { return it }
            val primary = lower.substringBefore('-')
            return TranslateLanguage.fromLanguageTag(primary)
        }

        internal fun isTranslatableChunk(chunk: String): Boolean {
            return chunk.any { it.isLetter() }
        }

        internal fun splitIntoTranslationChunks(text: String, maxChars: Int): List<String> {
            val safeMax = maxChars.coerceAtLeast(120)
            val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
            if (normalized.isEmpty()) return emptyList()
            val paragraphs = normalized.split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
            val out = mutableListOf<String>()
            for (para in paragraphs) {
                if (para.length <= safeMax) {
                    out.add(para)
                } else {
                    val sentences = para.split(Regex("(?<=[.!?।\\n])\\s+"))
                    val buf = StringBuilder()
                    for (s in sentences) {
                        if (s.isEmpty()) continue
                        if (buf.isNotEmpty() && buf.length + 1 + s.length > safeMax) {
                            out.add(buf.toString().trim())
                            buf.clear()
                        }
                        if (s.length > safeMax) {
                            var i = 0
                            while (i < s.length) {
                                val end = (i + safeMax).coerceAtMost(s.length)
                                out.add(s.substring(i, end).trim())
                                i = end
                            }
                        } else {
                            if (buf.isNotEmpty()) buf.append(' ')
                            buf.append(s)
                        }
                    }
                    if (buf.isNotEmpty()) out.add(buf.toString().trim())
                }
            }
            return out.filter { it.isNotEmpty() }
        }

        internal fun isWinAnsiCompatible(text: String): Boolean {
            for (ch in text) {
                val ok = ch == '\n' || ch == '\r' || ch == '\t' ||
                    ch.code in 0x20..0x7E ||
                    ch.code in 0xA0..0xFF ||
                    ch in "\u2013\u2014\u2018\u2019\u201C\u201D\u2026"
                if (!ok) return false
            }
            return true
        }

        private fun sanitizeWinAnsi(input: String): String {
            return input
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
        }

        private fun wrapPdfLines(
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
    }
}
