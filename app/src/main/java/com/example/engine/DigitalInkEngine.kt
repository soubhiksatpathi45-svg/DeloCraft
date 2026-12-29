package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.example.data.local.StorageHelper
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot

data class InkStrokePoint(
    val x: Float,
    val y: Float,
    val timeMs: Long
)

data class InkStrokeData(
    val points: List<InkStrokePoint>,
    val strokeWidthPx: Float = 6f
)

data class InkLanguageOption(
    val tag: String,
    val displayName: String,
    val nativeHint: String
)

data class InkRecognitionResult(
    val topText: String,
    val alternatives: List<String>,
    val languageTag: String
)

/**
 * 100% free, keyless, offline on-device handwriting recognition engine powered by
 * Google ML Kit Digital Ink Recognition (`com.google.mlkit:digital-ink-recognition`).
 *
 * Budget-device (4 GB RAM) optimizations:
 * - Processes lightweight (x, y, t) stroke points instead of bitmaps.
 * - Downsamples micro-jitter points closer than 2.5px to keep memory tiny during rapid writing.
 * - Closes each [com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer]
 *   immediately in `finally` after recognition completes.
 */
class DigitalInkEngine(
    private val context: Context,
    private val storageHelper: StorageHelper,
    private val performanceProfileProvider: () -> DevicePerformanceProfile = {
        DevicePerformanceProfile.detect(context)
    }
) {
    private val modelManager: RemoteModelManager
        get() = RemoteModelManager.getInstance()

    suspend fun getDownloadedModelTags(): Set<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val models = awaitTask {
                modelManager.getDownloadedModels(DigitalInkRecognitionModel::class.java)
            }
            models.map { it.modelIdentifier.languageTag }.toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun isModelDownloaded(languageTag: String): Boolean = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag)
                ?: return@runCatchingCancellable false
            val model = DigitalInkRecognitionModel.builder(id).build()
            awaitTask { modelManager.isModelDownloaded(model) }
        }.getOrDefault(false)
    }

    suspend fun downloadModel(
        languageTag: String,
        requireWifi: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag)
                ?: error("Unsupported handwriting language tag: $languageTag")
            val model = DigitalInkRecognitionModel.builder(id).build()
            val conditions = DownloadConditions.Builder().apply {
                if (requireWifi) requireWifi()
            }.build()
            awaitTask { modelManager.download(model, conditions) }
            Unit
        }
    }

    suspend fun deleteModel(languageTag: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag)
                ?: return@runCatchingCancellable Unit
            val model = DigitalInkRecognitionModel.builder(id).build()
            awaitTask { modelManager.deleteDownloadedModel(model) }
            Unit
        }
    }

    /**
     * Recognizes handwritten [strokes] into typed text + up to 5 alternative candidates.
     */
    suspend fun recognize(
        strokes: List<InkStrokeData>,
        languageTag: String,
        writingWidthPx: Float,
        writingHeightPx: Float,
        preContextText: String = "",
        requireWifiForDownload: Boolean = false
    ): Result<InkRecognitionResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val nonEmpty = strokes.filter { it.points.isNotEmpty() }
            require(nonEmpty.isNotEmpty()) { "Write something on the pad first." }

            val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag)
                ?: error("Unsupported handwriting language: $languageTag")
            val model = DigitalInkRecognitionModel.builder(id).build()
            val downloaded = awaitTask { modelManager.isModelDownloaded(model) }
            if (!downloaded) {
                downloadModel(languageTag, requireWifiForDownload).getOrThrow()
            }

            val simplified = simplifyStrokes(nonEmpty, minDistancePx = 2.0f)
            val ink = buildMlKitInk(simplified)

            val options = DigitalInkRecognizerOptions.builder(model).build()
            val recognizer = DigitalInkRecognition.getClient(options)
            try {
                val recContext = RecognitionContext.builder()
                    .setPreContext(preContextText.takeLast(20))
                    .setWritingArea(
                        WritingArea(
                            writingWidthPx.coerceAtLeast(1f),
                            writingHeightPx.coerceAtLeast(1f)
                        )
                    )
                    .build()
                val res = awaitTask { recognizer.recognize(ink, recContext) }
                val candidates = res.candidates.map { it.text.trim() }.filter { it.isNotEmpty() }.distinct()
                val top = candidates.firstOrNull().orEmpty()
                InkRecognitionResult(
                    topText = top,
                    alternatives = candidates.drop(1).take(5),
                    languageTag = languageTag
                )
            } finally {
                runCatching { recognizer.close() }
            }
        }
    }

    /**
     * Exports a handwritten note (typed recognized text + optional sketch snapshot) to a clean PDF.
     */
    suspend fun saveHandwritingNoteAsPdf(
        title: String,
        recognizedText: String,
        strokes: List<InkStrokeData>,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        includeSketchImage: Boolean
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val cleanText = recognizedText.trim()
            require(cleanText.isNotEmpty() || (includeSketchImage && strokes.isNotEmpty())) {
                "Nothing to save yet."
            }
            val profile = performanceProfileProvider()
            val pageW = if (profile.isBudgetTier) 1080 else 1240
            val pageH = (pageW * 1.414f).toInt()
            val margin = (pageW * 0.07f).toInt()
            val contentW = pageW - margin * 2
            val outTemp = storageHelper.createTempFile("handwriting_", ".pdf")
            val memSetting = profile.createPdfBoxMemorySetting(storageHelper.tempDir)

            try {
                var pages = 0
                PDDocument(memSetting).use { pd ->
                    val bmp = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
                    try {
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        var cursorY = margin.toFloat()

                        val titlePaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(34, 40, 56)
                            textSize = pageW * 0.030f
                            isFakeBoldText = true
                        }
                        canvas.drawText(title.ifBlank { "Handwritten Note" }, margin.toFloat(), cursorY + titlePaint.textSize, titlePaint)
                        cursorY += titlePaint.textSize + 24f

                        if (includeSketchImage && strokes.isNotEmpty() && canvasWidthPx > 1f && canvasHeightPx > 1f) {
                            val maxSketchH = pageH * 0.34f
                            val scale = minOf(contentW / canvasWidthPx, maxSketchH / canvasHeightPx)
                            val boxW = canvasWidthPx * scale
                            val boxH = canvasHeightPx * scale
                            val boxLeft = margin + (contentW - boxW) * 0.5f

                            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.rgb(246, 247, 250)
                                style = Paint.Style.FILL
                            }
                            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.rgb(210, 214, 224)
                                style = Paint.Style.STROKE
                                strokeWidth = 2f
                            }
                            canvas.drawRoundRect(boxLeft, cursorY, boxLeft + boxW, cursorY + boxH, 16f, 16f, framePaint)
                            canvas.drawRoundRect(boxLeft, cursorY, boxLeft + boxW, cursorY + boxH, 16f, 16f, borderPaint)

                            val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.rgb(24, 28, 40)
                                style = Paint.Style.STROKE
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                            }
                            for (stroke in strokes) {
                                if (stroke.points.isEmpty()) continue
                                inkPaint.strokeWidth = (stroke.strokeWidthPx * scale).coerceAtLeast(2.2f)
                                if (stroke.points.size == 1) {
                                    val p = stroke.points.first()
                                    canvas.drawCircle(boxLeft + p.x * scale, cursorY + p.y * scale, inkPaint.strokeWidth * 0.5f, inkPaint)
                                } else {
                                    val path = Path()
                                    stroke.points.forEachIndexed { i, pt ->
                                        val px = boxLeft + pt.x * scale
                                        val py = cursorY + pt.y * scale
                                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                    }
                                    canvas.drawPath(path, inkPaint)
                                }
                            }
                            cursorY += boxH + 34f
                        }

                        if (cleanText.isNotEmpty()) {
                            val bodyPaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                                color = Color.rgb(24, 28, 36)
                                textSize = pageW * 0.026f
                            }
                            val layout = StaticLayout.Builder
                                .obtain(cleanText, 0, cleanText.length, bodyPaint, contentW)
                                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                                .setLineSpacing(6f, 1.35f)
                                .build()
                            canvas.save()
                            canvas.translate(margin.toFloat(), cursorY)
                            layout.draw(canvas)
                            canvas.restore()
                        }

                        val pdImage = JPEGFactory.createFromImage(pd, bmp, 0.88f)
                        val pdPage = PDPage(PDRectangle.A4)
                        pd.addPage(pdPage)
                        PDPageContentStream(pd, pdPage).use { cs ->
                            cs.drawImage(pdImage, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                        }
                        pages = 1
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                    pd.save(outTemp)
                }

                val cleanBase = storageHelper.sanitizeFileName(title.ifBlank { "Handwriting_Note" })
                val (path, uri) = storageHelper.saveGeneratedPdf(outTemp, cleanBase)
                GeneratedPdfResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$cleanBase.pdf",
                    fileSizeBytes = outTemp.length(),
                    pageCount = pages.coerceAtLeast(1),
                    isPasswordProtected = false
                )
            } finally {
                outTemp.delete()
            }
        }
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
        const val APPROX_PACK_SIZE_MB = 15

        val SUPPORTED_LANGUAGES: List<InkLanguageOption> = listOf(
            InkLanguageOption("en-US", "English (US)", "Latin"),
            InkLanguageOption("en-GB", "English (UK)", "Latin"),
            InkLanguageOption("hi", "Hindi", "देवनागरी"),
            InkLanguageOption("bn", "Bengali", "বাংলা"),
            InkLanguageOption("ta", "Tamil", "தமிழ்"),
            InkLanguageOption("te", "Telugu", "తెలుగు"),
            InkLanguageOption("mr", "Marathi", "मराठी"),
            InkLanguageOption("es", "Spanish", "Español"),
            InkLanguageOption("fr", "French", "Français"),
            InkLanguageOption("de", "German", "Deutsch"),
            InkLanguageOption("pt", "Portuguese", "Português"),
            InkLanguageOption("it", "Italian", "Italiano"),
            InkLanguageOption("ru", "Russian", "Русский"),
            InkLanguageOption("ar", "Arabic", "العربية"),
            InkLanguageOption("zh-Hani-CN", "Chinese", "中文"),
            InkLanguageOption("ja", "Japanese", "日本語"),
            InkLanguageOption("ko", "Korean", "한국어")
        )

        fun languageLabel(tag: String): String {
            return SUPPORTED_LANGUAGES.firstOrNull { it.tag == tag }?.displayName ?: tag
        }

        /**
         * Downsamples redundant micro-movements to keep memory footprint tiny on 4 GB RAM devices
         * while preserving stroke endpoints and sharp corners.
         */
        internal fun simplifyStrokes(
            strokes: List<InkStrokeData>,
            minDistancePx: Float = 2.0f
        ): List<InkStrokeData> {
            return strokes.mapNotNull { stroke ->
                val pts = stroke.points
                if (pts.isEmpty()) return@mapNotNull null
                if (pts.size <= 2) return@mapNotNull stroke
                val kept = ArrayList<InkStrokePoint>(pts.size)
                kept.add(pts.first())
                var last = pts.first()
                for (i in 1 until pts.lastIndex) {
                    val cur = pts[i]
                    if (hypot(cur.x - last.x, cur.y - last.y) >= minDistancePx) {
                        kept.add(cur)
                        last = cur
                    }
                }
                kept.add(pts.last())
                stroke.copy(points = kept)
            }
        }

        internal fun buildMlKitInk(strokes: List<InkStrokeData>): Ink {
            val inkBuilder = Ink.builder()
            for (stroke in strokes) {
                if (stroke.points.isEmpty()) continue
                val strokeBuilder = Ink.Stroke.builder()
                for (pt in stroke.points) {
                    strokeBuilder.addPoint(Ink.Point.create(pt.x, pt.y, pt.timeMs))
                }
                inkBuilder.addStroke(strokeBuilder.build())
            }
            return inkBuilder.build()
        }
    }
}
