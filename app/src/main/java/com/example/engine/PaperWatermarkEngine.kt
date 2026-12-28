package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.example.data.local.StorageHelper
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.WatermarkBgRemoveMode
import com.example.domain.model.WatermarkPlacement
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 100% offline logo processing & PDF watermark layer renderer.
 * - Materializes picked URIs once into temp storage so transient/cloud providers work reliably.
 * - Decodes PNG, JPG, WebP, GIF, BMP, HEIC, HEIF, AVIF, etc. via ImageDecoder (API 28+) with
 *   BitmapFactory + EXIF fallback, always producing a software ARGB_8888 bitmap.
 * - Uses border-connected BFS flood-fill to remove only connected outer white backgrounds while
 *   preserving interior white details and colored/dark/photo logos.
 * - Bakes exact opacity directly into the PDF image alpha channel (/SMask) so every PDF viewer
 *   and printer renders the watermark consistently.
 */
class PaperWatermarkEngine(
    private val context: Context,
    private val storageHelper: StorageHelper
) {
    companion object {
        private const val TAG = "PaperWatermarkEngine"
        private const val MAX_STORED_LOGO_EDGE_PX = 1024
        private const val MAX_INPUT_FILE_BYTES = 50L * 1024L * 1024L
        private const val WHITE_HARD_THRESHOLD = 242
        private const val WHITE_SOFT_THRESHOLD = 205
        private const val BORDER_WHITE_MIN_THRESHOLD = 210
        private const val CHROMA_HARD_THRESHOLD = 20
        private const val CHROMA_SOFT_THRESHOLD = 32
        private const val PERIMETER_TRANSPARENT_RATIO = 0.50f
        private const val PERIMETER_WHITE_RATIO = 0.65f
    }

    @Volatile
    private var cachedPreviewKey: String? = null
    @Volatile
    private var cachedPreviewBitmap: Bitmap? = null
    private val previewLock = Any()

    data class LogoProcessResult(
        val processedPath: String,
        val originalPath: String,
        val statusNote: String? = null
    )

    suspend fun importLogoFromUri(uri: Uri, previousLogoPath: String? = null): Result<String> =
        importLogoWithMode(
            uri = uri,
            mode = WatermarkBgRemoveMode.AUTO_WHITE,
            tolerance = PaperWatermarkConfig.DEFAULT_BG_TOLERANCE,
            previousLogoPath = previousLogoPath,
            previousOriginalPath = null
        ).map { it.processedPath }

    suspend fun importLogoWithMode(
        uri: Uri,
        mode: WatermarkBgRemoveMode,
        tolerance: Int,
        previousLogoPath: String? = null,
        previousOriginalPath: String? = null
    ): Result<LogoProcessResult> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val tempInput = copyUriToTempFile(uri)
                try {
                    if (isLikelySvg(uri, tempInput)) {
                        error("SVG vector files aren't supported yet. Please pick a PNG, JPG, WebP, GIF, BMP, HEIC, or AVIF image.")
                    }
                    val decoded = decodeUniversalFile(tempInput, MAX_STORED_LOGO_EDGE_PX)
                        ?: error("Unable to decode the selected image. Please try another image file.")

                    val ts = System.currentTimeMillis()
                    val dir = storageHelper.watermarkDir
                    val origFile = File(dir, "wm_orig_$ts.png")
                    val finalFile = File(dir, "wm_logo_$ts.png")
                    var note: String? = null

                    try {
                        saveBitmapAtomicPng(decoded, origFile)
                        val (cleaned, processNote) = processBitmapForMode(decoded, mode, tolerance)
                        note = processNote
                        try {
                            saveBitmapAtomicPng(cleaned, finalFile)
                        } finally {
                            if (cleaned !== decoded && !cleaned.isRecycled) cleaned.recycle()
                        }
                    } finally {
                        if (!decoded.isRecycled) decoded.recycle()
                    }

                    // Keep only the active processed & original logo files inside watermarkDir
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile &&
                            file.absolutePath != finalFile.absolutePath &&
                            file.absolutePath != origFile.absolutePath
                        ) {
                            runCatching { file.delete() }
                        }
                    }
                    if (previousLogoPath != null &&
                        previousLogoPath != finalFile.absolutePath &&
                        previousLogoPath != origFile.absolutePath
                    ) {
                        deleteLogoFile(previousLogoPath)
                    }
                    if (previousOriginalPath != null &&
                        previousOriginalPath != origFile.absolutePath &&
                        previousOriginalPath != finalFile.absolutePath
                    ) {
                        deleteLogoFile(previousOriginalPath)
                    }
                    clearPreviewCache()
                    LogoProcessResult(
                        processedPath = finalFile.absolutePath,
                        originalPath = origFile.absolutePath,
                        statusNote = note
                    )
                } finally {
                    runCatching { tempInput.delete() }
                }
            }
        }

    /**
     * Re-applies background removal mode/tolerance non-destructively from the saved original logo.
     */
    suspend fun reprocessExistingLogo(
        originalPath: String?,
        fallbackCurrentPath: String?,
        mode: WatermarkBgRemoveMode,
        tolerance: Int
    ): Result<LogoProcessResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val sourcePath = listOfNotNull(originalPath, fallbackCurrentPath)
                .firstOrNull { isLogoFileReadable(it) }
                ?: error("Original logo file is unavailable — please upload your logo again.")

            val sourceFile = File(sourcePath)
            val decoded = decodeUniversalFile(sourceFile, MAX_STORED_LOGO_EDGE_PX)
                ?: error("Unable to read the saved logo image.")

            val ts = System.currentTimeMillis()
            val dir = storageHelper.watermarkDir
            val keptOriginalFile = if (originalPath != null && isLogoFileReadable(originalPath)) {
                File(originalPath)
            } else {
                File(dir, "wm_orig_$ts.png").also { saveBitmapAtomicPng(decoded, it) }
            }
            val finalFile = File(dir, "wm_logo_$ts.png")
            var note: String? = null

            try {
                val (cleaned, processNote) = processBitmapForMode(decoded, mode, tolerance)
                note = processNote
                try {
                    saveBitmapAtomicPng(cleaned, finalFile)
                } finally {
                    if (cleaned !== decoded && !cleaned.isRecycled) cleaned.recycle()
                }
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }

            dir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.absolutePath != finalFile.absolutePath &&
                    file.absolutePath != keptOriginalFile.canonicalPath &&
                    file.absolutePath != keptOriginalFile.absolutePath
                ) {
                    runCatching { file.delete() }
                }
            }
            clearPreviewCache()
            LogoProcessResult(
                processedPath = finalFile.absolutePath,
                originalPath = keptOriginalFile.absolutePath,
                statusNote = note
            )
        }
    }

    private suspend fun processBitmapForMode(
        source: Bitmap,
        mode: WatermarkBgRemoveMode,
        tolerance: Int
    ): Pair<Bitmap, String?> {
        return when (mode) {
            WatermarkBgRemoveMode.NONE -> {
                val copy = source.copy(Bitmap.Config.ARGB_8888, false) ?: source
                trimTransparentBorders(copy) to "Original background restored"
            }

            WatermarkBgRemoveMode.AUTO_WHITE -> {
                removeWhiteBackgroundAndTrim(source) to "Outer white background removed"
            }

            WatermarkBgRemoveMode.SOLID_COLOR -> {
                removeSmartColorBackgroundAndTrim(source, tolerance) to "Background color removed (tolerance $tolerance)"
            }

            WatermarkBgRemoveMode.SMART_AI -> {
                val aiCutout = runMlKitSubjectSegmentation(source)
                if (aiCutout != null) {
                    val trimmed = trimTransparentBorders(aiCutout)
                    val before = max(1, source.width * source.height)
                    val kept = countVisiblePixelsBitmap(trimmed)
                    if (kept >= max(1, (before * 0.015f).roundToInt())) {
                        return trimmed to "Background removed on-device with AI Cutout"
                    }
                    if (!trimmed.isRecycled) trimmed.recycle()
                }
                val fallback = removeSmartColorBackgroundAndTrim(source, tolerance)
                fallback to "AI model unavailable offline — used Smart Color cutout"
            }
        }
    }

    private suspend fun runMlKitSubjectSegmentation(source: Bitmap): Bitmap? {
        return try {
            val software = ensureSoftwareArgb8888(source)
            val recycleSoftware = software !== source
            try {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    val options = SubjectSegmenterOptions.Builder()
                        .enableForegroundBitmap()
                        .build()
                    val segmenter = SubjectSegmentation.getClient(options)
                    cont.invokeOnCancellation { runCatching { segmenter.close() } }
                    val image = InputImage.fromBitmap(software, 0)
                    segmenter.process(image)
                        .addOnSuccessListener { result ->
                            val fg = result.foregroundBitmap
                            val copy = fg?.let { ensureSoftwareArgb8888(it).copy(Bitmap.Config.ARGB_8888, false) }
                            runCatching { segmenter.close() }
                            if (cont.isActive) cont.resume(copy)
                        }
                        .addOnFailureListener {
                            runCatching { segmenter.close() }
                            if (cont.isActive) cont.resume(null)
                        }
                }
            } finally {
                if (recycleSoftware && !software.isRecycled) software.recycle()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun saveBitmapAtomicPng(bitmap: Bitmap, finalFile: File) {
        val dir = finalFile.parentFile ?: error("Missing watermark directory.")
        if (!dir.exists()) dir.mkdirs()
        val tmpFile = File(dir, "${finalFile.name}.tmp")
        try {
            FileOutputStream(tmpFile, false).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    error("Failed to save processed logo PNG.")
                }
                out.flush()
            }
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
        } finally {
            if (tmpFile.exists()) tmpFile.delete()
        }
    }

    fun isLogoFileReadable(logoPath: String?): Boolean {
        val path = logoPath?.takeIf { it.isNotBlank() } ?: return false
        return runCatching {
            val file = File(path)
            file.exists() && file.isFile && file.canRead() && file.length() > 0L
        }.getOrDefault(false)
    }

    fun deleteLogoFile(logoPath: String?) {
        clearPreviewCache()
        val path = logoPath?.takeIf { it.isNotBlank() } ?: return
        val dir = storageHelper.watermarkDir.canonicalFile
        runCatching {
            val target = File(path).canonicalFile
            if (target.parentFile == dir && target.exists()) {
                target.delete()
            }
        }
    }

    suspend fun loadPreviewBitmap(
        logoPath: String?,
        grayscaleWashout: Boolean,
        maxEdgePx: Int = 512
    ): Bitmap? = withContext(Dispatchers.IO) {
        val path = logoPath?.takeIf { it.isNotBlank() } ?: return@withContext null
        val file = File(path)
        if (!file.exists() || !file.isFile || !file.canRead() || file.length() <= 0L) {
            return@withContext null
        }

        val key = "$path|${file.lastModified()}|$grayscaleWashout|$maxEdgePx"
        synchronized(previewLock) {
            val hit = cachedPreviewBitmap
            if (cachedPreviewKey == key && hit != null && !hit.isRecycled) {
                return@withContext hit
            }
        }

        val decoded = try {
            decodeUniversalFile(file, maxEdgePx) ?: return@withContext null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode watermark preview: $path", t)
            return@withContext null
        }

        val result = if (grayscaleWashout) {
            try {
                applyPaperPressGrayscale(decoded)
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } else {
            decoded
        }

        synchronized(previewLock) {
            cachedPreviewKey = key
            cachedPreviewBitmap = result
        }
        result
    }

    fun clearPreviewCache() {
        synchronized(previewLock) {
            cachedPreviewKey = null
            cachedPreviewBitmap = null
        }
    }

    data class WatermarkRect(
        val x: Float,
        val yFromBottom: Float,
        val width: Float,
        val height: Float
    )

    /**
     * Marks a PDF page with an explicit RGB Transparency Group if needed by callers.
     */
    fun preparePageForTransparency(page: PDPage) {
        val cos = page.cosObject
        if (cos.containsKey(COSName.GROUP)) return
        val group = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.GROUP)
            setItem(COSName.S, COSName.TRANSPARENCY)
            setItem(COSName.CS, COSName.DEVICERGB)
        }
        cos.setItem(COSName.GROUP, group)
    }

    /**
     * Computes exact PDF page-space placement rectangles (origin bottom-left, in points) shared
     * between PDF background drawing and image-bitmap compositing so margins and page content
     * align with zero seams.
     */
    fun computeWatermarkPlacements(
        pageW: Float,
        pageH: Float,
        logoW: Float,
        logoH: Float,
        config: PaperWatermarkConfig
    ): List<WatermarkRect> {
        val clean = config.sanitized()
        if (pageW <= 0f || pageH <= 0f) return emptyList()
        val aspect = logoH.coerceAtLeast(1f) / logoW.coerceAtLeast(1f)
        return when (clean.placement) {
            WatermarkPlacement.CENTER -> {
                val (drawW, drawH) = fitLogoSize(
                    targetWidth = pageW * (clean.sizePercent / 100f),
                    maxHeight = pageH * 0.80f,
                    aspect = aspect
                )
                listOf(
                    WatermarkRect(
                        x = (pageW - drawW) / 2f,
                        yFromBottom = (pageH - drawH) / 2f,
                        width = drawW,
                        height = drawH
                    )
                )
            }

            WatermarkPlacement.TOP_CENTER -> {
                val (drawW, drawH) = fitLogoSize(
                    targetWidth = pageW * (clean.sizePercent / 100f),
                    maxHeight = pageH * 0.42f,
                    aspect = aspect
                )
                val topMargin = pageH * 0.08f
                listOf(
                    WatermarkRect(
                        x = (pageW - drawW) / 2f,
                        yFromBottom = (pageH - drawH - topMargin).coerceAtLeast(0f),
                        width = drawW,
                        height = drawH
                    )
                )
            }

            WatermarkPlacement.TILED -> {
                val tileWidthPref = (pageW * (clean.sizePercent / 100f) * 0.58f)
                    .coerceIn(pageW * 0.14f, pageW * 0.34f)
                val (tileW, tileH) = fitLogoSize(
                    targetWidth = tileWidthPref,
                    maxHeight = pageH * 0.24f,
                    aspect = aspect
                )
                val stepX = (tileW * 1.48f).coerceAtLeast(16f)
                val stepY = (tileH * 1.65f).coerceAtLeast(16f)
                val rects = mutableListOf<WatermarkRect>()
                var rowIdx = 0
                var y = pageH - tileH * 1.1f
                while (y + tileH > 0f) {
                    val rowOffsetX = if (rowIdx % 2 == 1) stepX * 0.5f else 0f
                    var x = -tileW * 0.25f + rowOffsetX
                    while (x < pageW + tileW * 0.25f) {
                        rects.add(WatermarkRect(x = x, yFromBottom = y, width = tileW, height = tileH))
                        x += stepX
                    }
                    y -= stepY
                    rowIdx++
                }
                rects
            }
        }
    }

    /**
     * Decodes and styles the watermark logo bitmap once per PDF export job.
     * Caller owns the returned bitmap and must recycle it when finished.
     */
    fun loadStyledWatermarkBitmap(
        config: PaperWatermarkConfig,
        invertGrayscaleForDarkPaper: Boolean = false
    ): Bitmap? {
        val clean = config.sanitized()
        if (!clean.isActive) return null
        val path = clean.logoPath ?: return null
        val file = File(path)
        if (!file.exists() || !file.isFile || !file.canRead() || file.length() <= 0L) {
            Log.w(TAG, "Watermark logo file missing or unreadable: $path")
            return null
        }

        val base = try {
            decodeUniversalFile(file, MAX_STORED_LOGO_EDGE_PX) ?: run {
                Log.w(TAG, "Failed to decode watermark logo bitmap: $path")
                return null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode watermark logo for PDF: $path", t)
            return null
        }

        return if (clean.grayscaleWashout) {
            try {
                applyPaperPressGrayscale(base, invertForDarkBackground = invertGrayscaleForDarkPaper)
            } finally {
                if (!base.isRecycled) base.recycle()
            }
        } else {
            base
        }
    }

    /**
     * Creates a pure opaque DeviceRGB [PDImageXObject] flattened against [backgroundColor] with
     * zero /SMask alpha channel so 100% of PDF viewers, WhatsApp, Drive, Android PdfRenderer,
     * PrintManager, and physical printers render it reliably.
     */
    fun createFlatPdfWatermarkImage(
        document: PDDocument,
        styledLogo: Bitmap,
        config: PaperWatermarkConfig,
        backgroundColor: Int = Color.WHITE
    ): PDImageXObject? {
        val clean = config.sanitized()
        val alphaScale = (clean.opacityPercent / 100f).coerceIn(0.05f, 0.40f)
        val flat = flattenOnColor(styledLogo, backgroundColor, alphaScale)
        return try {
            LosslessFactory.createFromImage(document, flat)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to embed flattened watermark XObject in PDF", t)
            null
        } finally {
            if (!flat.isRecycled) flat.recycle()
        }
    }

    /**
     * Flattens [source] onto a solid opaque [backgroundColor] at [alphaScale], explicitly marking
     * `hasAlpha = false` so PDFBox writes a pure opaque DeviceRGB stream with NO /SMask.
     */
    fun flattenOnColor(source: Bitmap, backgroundColor: Int, alphaScale: Float): Bitmap {
        val safeScale = alphaScale.coerceIn(0f, 1f)
        val software = ensureSoftwareArgb8888(source)
        val shouldRecycleSoftware = software !== source
        try {
            val w = software.width
            val h = software.height
            val bgR = Color.red(backgroundColor).toFloat()
            val bgG = Color.green(backgroundColor).toFloat()
            val bgB = Color.blue(backgroundColor).toFloat()
            val pixels = IntArray(w * h)
            software.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val c = pixels[i]
                val a = (Color.alpha(c) / 255f) * safeScale
                if (a <= 0.001f) {
                    pixels[i] = Color.rgb(bgR.roundToInt(), bgG.roundToInt(), bgB.roundToInt())
                } else {
                    val outR = (bgR + (Color.red(c) - bgR) * a).roundToInt().coerceIn(0, 255)
                    val outG = (bgG + (Color.green(c) - bgG) * a).roundToInt().coerceIn(0, 255)
                    val outB = (bgB + (Color.blue(c) - bgB) * a).roundToInt().coerceIn(0, 255)
                    pixels[i] = Color.rgb(outR, outG, outB)
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            out.setHasAlpha(false)
            return out
        } finally {
            if (shouldRecycleSoftware && !software.isRecycled) software.recycle()
        }
    }

    /**
     * Composites the page-aligned slice of the watermark directly onto [pageBitmap] before JPEG
     * compression so the watermark prints and displays identically across every PDF viewer and
     * physical printer even if PDF blend modes (/BM /Multiply) or /SMask are ignored.
     *
     * - On light paper backgrounds: uses exact Multiply blending against the white-flattened logo
     *   so white paper shows the faint watermark tint while black text stays 100% sharp black.
     * - On dark backgrounds: uses subtle normal alpha blending so the logo remains visible.
     *
     * Returns either [pageBitmap] (mutated in-place when already mutable ARGB_8888) or a new
     * mutable ARGB_8888 copy.
     */
    fun compositeWatermarkOntoBitmap(
        pageBitmap: Bitmap,
        styledLogo: Bitmap,
        pageW: Float,
        pageH: Float,
        drawX: Float,
        drawYFromBottom: Float,
        drawW: Float,
        drawH: Float,
        config: PaperWatermarkConfig,
        isDarkBackground: Boolean = false
    ): Bitmap {
        val clean = config.sanitized()
        if (drawW <= 0f || drawH <= 0f || pageBitmap.width <= 0 || pageBitmap.height <= 0) {
            return pageBitmap
        }
        val placements = computeWatermarkPlacements(
            pageW = pageW,
            pageH = pageH,
            logoW = styledLogo.width.toFloat(),
            logoH = styledLogo.height.toFloat(),
            config = clean
        )
        if (placements.isEmpty()) return pageBitmap

        val bmpW = pageBitmap.width
        val bmpH = pageBitmap.height
        val scaleX = bmpW.toFloat() / drawW
        val scaleY = bmpH.toFloat() / drawH
        val imgTopFromBottom = drawYFromBottom + drawH

        // Pre-check overlap before copying/allocating anything
        val overlappingRects = placements.mapNotNull { rect ->
            val dstLeft = (rect.x - drawX) * scaleX
            val dstRight = dstLeft + rect.width * scaleX
            val dstTop = (imgTopFromBottom - (rect.yFromBottom + rect.height)) * scaleY
            val dstBottom = dstTop + rect.height * scaleY
            val x0 = kotlin.math.floor(dstLeft).toInt().coerceIn(0, bmpW)
            val x1 = kotlin.math.ceil(dstRight).toInt().coerceIn(0, bmpW)
            val y0 = kotlin.math.floor(dstTop).toInt().coerceIn(0, bmpH)
            val y1 = kotlin.math.ceil(dstBottom).toInt().coerceIn(0, bmpH)
            if (x1 > x0 && y1 > y0) {
                OverlapRegion(dstLeft, dstTop, dstRight - dstLeft, dstBottom - dstTop, x0, y0, x1, y1)
            } else {
                null
            }
        }
        if (overlappingRects.isEmpty()) return pageBitmap

        val target = if (pageBitmap.isMutable && pageBitmap.config == Bitmap.Config.ARGB_8888) {
            pageBitmap
        } else {
            ensureSoftwareArgb8888(pageBitmap).let { sw ->
                if (sw.isMutable) sw else sw.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (sw !== pageBitmap && !sw.isRecycled) sw.recycle()
                }
            } ?: return pageBitmap
        }

        val logoSoft = ensureSoftwareArgb8888(styledLogo)
        val recycleLogoSoft = logoSoft !== styledLogo
        try {
            val lw = logoSoft.width
            val lh = logoSoft.height
            if (lw <= 0 || lh <= 0) return target
            val logoPixels = IntArray(lw * lh)
            logoSoft.getPixels(logoPixels, 0, lw, 0, 0, lw, lh)

            val alphaScale = (clean.opacityPercent / 100f).coerceIn(0.05f, 0.40f)
            val maxU = (lw - 1).coerceAtLeast(0).toFloat()
            val maxV = (lh - 1).coerceAtLeast(0).toFloat()

            for (region in overlappingRects) {
                val rw = region.x1 - region.x0
                val rh = region.y1 - region.y0
                val boxPixels = IntArray(rw * rh)
                target.getPixels(boxPixels, 0, rw, region.x0, region.y0, rw, rh)
                val invW = 1f / region.fullW.coerceAtLeast(1f)
                val invH = 1f / region.fullH.coerceAtLeast(1f)

                for (py in 0 until rh) {
                    val v = (((region.y0 + py + 0.5f) - region.fullTop) * invH).coerceIn(0f, 1f) * maxV
                    val v0 = v.toInt()
                    val v1 = (v0 + 1).coerceAtMost(lh - 1)
                    val fy = v - v0
                    val rowDst = py * rw
                    val rowL0 = v0 * lw
                    val rowL1 = v1 * lw

                    for (px in 0 until rw) {
                        val u = (((region.x0 + px + 0.5f) - region.fullLeft) * invW).coerceIn(0f, 1f) * maxU
                        val u0 = u.toInt()
                        val u1 = (u0 + 1).coerceAtMost(lw - 1)
                        val fx = u - u0

                        val c00 = logoPixels[rowL0 + u0]
                        val c10 = logoPixels[rowL0 + u1]
                        val c01 = logoPixels[rowL1 + u0]
                        val c11 = logoPixels[rowL1 + u1]

                        val w00 = (1f - fx) * (1f - fy)
                        val w10 = fx * (1f - fy)
                        val w01 = (1f - fx) * fy
                        val w11 = fx * fy

                        val sa = Color.alpha(c00) * w00 + Color.alpha(c10) * w10 +
                            Color.alpha(c01) * w01 + Color.alpha(c11) * w11
                        val wmA = (sa / 255f) * alphaScale
                        if (wmA <= 0.001f) continue

                        val sr = Color.red(c00) * w00 + Color.red(c10) * w10 +
                            Color.red(c01) * w01 + Color.red(c11) * w11
                        val sg = Color.green(c00) * w00 + Color.green(c10) * w10 +
                            Color.green(c01) * w01 + Color.green(c11) * w11
                        val sb = Color.blue(c00) * w00 + Color.blue(c10) * w10 +
                            Color.blue(c01) * w01 + Color.blue(c11) * w11

                        val dst = boxPixels[rowDst + px]
                        val dr = Color.red(dst)
                        val dg = Color.green(dst)
                        val db = Color.blue(dst)

                        val outR: Int
                        val outG: Int
                        val outB: Int
                        if (isDarkBackground) {
                            val invA = 1f - wmA
                            outR = (dr * invA + sr * wmA).roundToInt().coerceIn(0, 255)
                            outG = (dg * invA + sg * wmA).roundToInt().coerceIn(0, 255)
                            outB = (db * invA + sb * wmA).roundToInt().coerceIn(0, 255)
                        } else {
                            val wmR = 255f + (sr - 255f) * wmA
                            val wmG = 255f + (sg - 255f) * wmA
                            val wmB = 255f + (sb - 255f) * wmA
                            outR = (dr * wmR / 255f).roundToInt().coerceIn(0, 255)
                            outG = (dg * wmG / 255f).roundToInt().coerceIn(0, 255)
                            outB = (db * wmB / 255f).roundToInt().coerceIn(0, 255)
                        }
                        boxPixels[rowDst + px] = Color.argb(Color.alpha(dst), outR, outG, outB)
                    }
                }
                target.setPixels(boxPixels, 0, rw, region.x0, region.y0, rw, rh)
            }
            return target
        } finally {
            if (recycleLogoSoft && !logoSoft.isRecycled) logoSoft.recycle()
        }
    }

    private data class OverlapRegion(
        val fullLeft: Float,
        val fullTop: Float,
        val fullW: Float,
        val fullH: Float,
        val x0: Int,
        val y0: Int,
        val x1: Int,
        val y1: Int
    )

    /**
     * Creates a single reusable opaque DeviceRGB [PDImageXObject] flattened against [backgroundColor]
     * (default pure white) with NO /SMask alpha channel so every PDF viewer and physical printer
     * renders the watermark reliably behind text and borders.
     */
    fun createPdfWatermarkImage(
        document: PDDocument,
        config: PaperWatermarkConfig,
        backgroundColor: Int = Color.WHITE
    ): PDImageXObject? {
        val bgLum = 0.299f * Color.red(backgroundColor) +
            0.587f * Color.green(backgroundColor) +
            0.114f * Color.blue(backgroundColor)
        val styled = loadStyledWatermarkBitmap(
            config = config,
            invertGrayscaleForDarkPaper = bgLum < 90f
        ) ?: return null
        return try {
            createFlatPdfWatermarkImage(document, styled, config, backgroundColor)
        } finally {
            if (!styled.isRecycled) styled.recycle()
        }
    }

    /**
     * Draws the pre-flattened watermark layer onto the active PDF page content stream using the
     * exact same placement geometry as [compositeWatermarkOntoBitmap].
     */
    fun drawWatermarkLayer(
        cs: PDPageContentStream,
        watermarkImage: PDImageXObject,
        pageW: Float,
        pageH: Float,
        config: PaperWatermarkConfig
    ) {
        val placements = computeWatermarkPlacements(
            pageW = pageW,
            pageH = pageH,
            logoW = watermarkImage.width.toFloat(),
            logoH = watermarkImage.height.toFloat(),
            config = config
        )
        if (placements.isEmpty()) return

        cs.saveGraphicsState()
        try {
            for (rect in placements) {
                cs.drawImage(watermarkImage, rect.x, rect.yFromBottom, rect.width, rect.height)
            }
        } finally {
            cs.restoreGraphicsState()
        }
    }

    private fun fitLogoSize(targetWidth: Float, maxHeight: Float, aspect: Float): Pair<Float, Float> {
        var w = targetWidth.coerceAtLeast(16f)
        var h = w * aspect
        if (h > maxHeight && h > 0f) {
            val scale = maxHeight / h
            w *= scale
            h = maxHeight
        }
        return w to h
    }

    /**
     * Multiplies every pixel's alpha channel by [alphaScale] while preserving RGB colors.
     * Guarantees consistent transparency across PDFium, Acrobat, Preview, and printers.
     */
    fun applyOpacityToAlpha(source: Bitmap, alphaScale: Float): Bitmap {
        val safeScale = alphaScale.coerceIn(0f, 1f)
        val software = ensureSoftwareArgb8888(source)
        val shouldRecycleSoftware = software !== source
        try {
            val w = software.width
            val h = software.height
            val pixels = IntArray(w * h)
            software.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val c = pixels[i]
                val a = Color.alpha(c)
                if (a == 0) continue
                val scaledA = (a * safeScale).roundToInt().coerceIn(0, 255)
                pixels[i] = if (scaledA == 0) {
                    Color.TRANSPARENT
                } else {
                    Color.argb(scaledA, Color.red(c), Color.green(c), Color.blue(c))
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        } finally {
            if (shouldRecycleSoftware && !software.isRecycled) software.recycle()
        }
    }

    /**
     * Removes only outer white/near-white backgrounds connected to the image edges via BFS
     * flood-fill so interior white lettering/details stay intact. Preserves existing alpha when
     * the image is already transparent, leaves colored/dark/photo backgrounds intact, and guards
     * against erasing an almost-all-white logo.
     */
    fun removeWhiteBackgroundAndTrim(source: Bitmap): Bitmap {
        val software = ensureSoftwareArgb8888(source)
        val shouldRecycleSoftware = software !== source
        try {
            val w = software.width
            val h = software.height
            if (w <= 0 || h <= 0) return software.copy(Bitmap.Config.ARGB_8888, false)

            val originalPixels = IntArray(w * h)
            software.getPixels(originalPixels, 0, w, 0, 0, w, h)
            val workingPixels = originalPixels.copyOf()

            val alreadyTransparent = hasTransparentPerimeter(workingPixels, w, h)
            if (!alreadyTransparent && hasWhiteNeutralPerimeter(workingPixels, w, h)) {
                val beforeVisible = countVisiblePixels(originalPixels)
                stripBorderConnectedWhite(workingPixels, w, h)
                val afterVisible = countVisiblePixels(workingPixels)
                val minKeep = max(1, (beforeVisible * 0.02f).roundToInt())
                if (beforeVisible > 0 && afterVisible < minKeep) {
                    // Safety guard: never turn a mostly-white/light logo completely blank
                    System.arraycopy(originalPixels, 0, workingPixels, 0, originalPixels.size)
                }
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(workingPixels, 0, w, 0, 0, w, h)
            return trimTransparentBorders(out)
        } finally {
            if (shouldRecycleSoftware && !software.isRecycled) software.recycle()
        }
    }

    /**
     * Multi-color border-connected background remover. Automatically samples the dominant
     * perimeter color(s) (white, black, blue, green, gray, cream, etc.) and strips matching
     * outer regions with smooth anti-aliased feathering so logos, stamps, and colored badges
     * export cleanly with transparent borders.
     */
    fun removeSmartColorBackgroundAndTrim(
        source: Bitmap,
        tolerance: Int = PaperWatermarkConfig.DEFAULT_BG_TOLERANCE
    ): Bitmap {
        val software = ensureSoftwareArgb8888(source)
        val shouldRecycleSoftware = software !== source
        try {
            val w = software.width
            val h = software.height
            if (w <= 0 || h <= 0) return software.copy(Bitmap.Config.ARGB_8888, false)

            val originalPixels = IntArray(w * h)
            software.getPixels(originalPixels, 0, w, 0, 0, w, h)
            val workingPixels = originalPixels.copyOf()

            if (!hasTransparentPerimeter(workingPixels, w, h)) {
                val seedColor = sampleDominantBorderColor(workingPixels, w, h)
                val hardDist = tolerance.coerceIn(
                    PaperWatermarkConfig.MIN_BG_TOLERANCE,
                    PaperWatermarkConfig.MAX_BG_TOLERANCE
                ).toFloat() * 1.35f
                val softDist = hardDist * 1.65f
                val beforeVisible = countVisiblePixels(originalPixels)
                stripBorderConnectedColor(workingPixels, w, h, seedColor, hardDist, softDist)
                val afterVisible = countVisiblePixels(workingPixels)
                val minKeep = max(1, (beforeVisible * 0.02f).roundToInt())
                if (beforeVisible > 0 && afterVisible < minKeep) {
                    System.arraycopy(originalPixels, 0, workingPixels, 0, originalPixels.size)
                }
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(workingPixels, 0, w, 0, 0, w, h)
            return trimTransparentBorders(out)
        } finally {
            if (shouldRecycleSoftware && !software.isRecycled) software.recycle()
        }
    }

    private fun sampleDominantBorderColor(pixels: IntArray, w: Int, h: Int): Int {
        val corners = listOf(
            pixels[0],
            pixels[w - 1],
            pixels[(h - 1) * w],
            pixels[(h - 1) * w + (w - 1)]
        )
        var bestColor = corners[0]
        var bestScore = -1
        for (candidate in corners) {
            var score = 0
            val cr = Color.red(candidate)
            val cg = Color.green(candidate)
            val cb = Color.blue(candidate)
            // Count how many border pixels roughly match this corner color
            val stepX = max(1, w / 24)
            val stepY = max(1, h / 24)
            var x = 0
            while (x < w) {
                if (colorDist(pixels[x], cr, cg, cb) < 42f) score++
                if (h > 1 && colorDist(pixels[(h - 1) * w + x], cr, cg, cb) < 42f) score++
                x += stepX
            }
            var y = 0
            while (y < h) {
                if (colorDist(pixels[y * w], cr, cg, cb) < 42f) score++
                if (w > 1 && colorDist(pixels[y * w + (w - 1)], cr, cg, cb) < 42f) score++
                y += stepY
            }
            if (score > bestScore) {
                bestScore = score
                bestColor = candidate
            }
        }
        return bestColor
    }

    private fun colorDist(color: Int, refR: Int, refG: Int, refB: Int): Float {
        val dr = (Color.red(color) - refR).toFloat()
        val dg = (Color.green(color) - refG).toFloat()
        val db = (Color.blue(color) - refB).toFloat()
        // Weighted perceptual RGB distance
        return sqrt(0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db)
    }

    private fun stripBorderConnectedColor(
        pixels: IntArray,
        w: Int,
        h: Int,
        seedColor: Int,
        hardDist: Float,
        softDist: Float
    ) {
        val refR = Color.red(seedColor)
        val refG = Color.green(seedColor)
        val refB = Color.blue(seedColor)
        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun enqueueIfCandidate(idx: Int) {
            if (visited[idx]) return
            val c = pixels[idx]
            val a = Color.alpha(c)
            if (a == 0 || colorDist(c, refR, refG, refB) <= softDist) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        for (x in 0 until w) {
            enqueueIfCandidate(x)
            if (h > 1) enqueueIfCandidate((h - 1) * w + x)
        }
        for (y in 1 until h - 1) {
            enqueueIfCandidate(y * w)
            if (w > 1) enqueueIfCandidate(y * w + (w - 1))
        }

        val range = (softDist - hardDist).coerceAtLeast(1f)
        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            val c = pixels[idx]
            val a = Color.alpha(c)
            if (a != 0) {
                val d = colorDist(c, refR, refG, refB)
                if (d <= hardDist) {
                    pixels[idx] = Color.TRANSPARENT
                } else {
                    val keepRatio = ((d - hardDist) / range).coerceIn(0f, 1f)
                    val newA = (a * keepRatio).roundToInt().coerceIn(0, 255)
                    pixels[idx] = if (newA <= 4) {
                        Color.TRANSPARENT
                    } else {
                        Color.argb(newA, Color.red(c), Color.green(c), Color.blue(c))
                    }
                }
            }
            if (x > 0) enqueueIfCandidate(idx - 1)
            if (x < w - 1) enqueueIfCandidate(idx + 1)
            if (y > 0) enqueueIfCandidate(idx - w)
            if (y < h - 1) enqueueIfCandidate(idx + w)
        }
    }

    private fun trimTransparentBorders(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                if (Color.alpha(pixels[rowOffset + x]) > 10) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return source
        val contentW = maxX - minX + 1
        val contentH = maxY - minY + 1
        val pad = (max(contentW, contentH) * 0.02f).roundToInt().coerceAtLeast(2)
        val cropLeft = (minX - pad).coerceAtLeast(0)
        val cropTop = (minY - pad).coerceAtLeast(0)
        val cropRight = (maxX + pad + 1).coerceAtMost(w)
        val cropBottom = (maxY + pad + 1).coerceAtMost(h)
        val cropW = (cropRight - cropLeft).coerceAtLeast(1)
        val cropH = (cropBottom - cropTop).coerceAtLeast(1)
        if (cropW == w && cropH == h) return source
        val trimmed = Bitmap.createBitmap(source, cropLeft, cropTop, cropW, cropH)
        if (trimmed !== source && !source.isRecycled) source.recycle()
        return trimmed
    }

    private fun countVisiblePixelsBitmap(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return countVisiblePixels(pixels)
    }

    private fun stripBorderConnectedWhite(pixels: IntArray, w: Int, h: Int) {
        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun enqueueIfCandidate(idx: Int) {
            if (visited[idx]) return
            val c = pixels[idx]
            val a = Color.alpha(c)
            if (a == 0) {
                visited[idx] = true
                queue[tail++] = idx
                return
            }
            if (isWhiteNeutralCandidate(c, WHITE_SOFT_THRESHOLD, CHROMA_SOFT_THRESHOLD)) {
                visited[idx] = true
                queue[tail++] = idx
            }
        }

        // Seed BFS from all four outer borders
        for (x in 0 until w) {
            enqueueIfCandidate(x)
            if (h > 1) enqueueIfCandidate((h - 1) * w + x)
        }
        for (y in 1 until h - 1) {
            enqueueIfCandidate(y * w)
            if (w > 1) enqueueIfCandidate(y * w + (w - 1))
        }

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            val c = pixels[idx]
            val a = Color.alpha(c)

            if (a != 0) {
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val maxCh = max(r, max(g, b))
                val minCh = min(r, min(g, b))
                val chroma = maxCh - minCh

                if (minCh >= WHITE_HARD_THRESHOLD && chroma <= CHROMA_HARD_THRESHOLD) {
                    pixels[idx] = Color.TRANSPARENT
                } else {
                    val lumFactor = (WHITE_HARD_THRESHOLD - minCh).toFloat() /
                        (WHITE_HARD_THRESHOLD - WHITE_SOFT_THRESHOLD).toFloat()
                    val chromaBoost = (chroma.toFloat() / CHROMA_SOFT_THRESHOLD.toFloat()).coerceIn(0f, 1f)
                    val keepRatio = max(lumFactor, chromaBoost * 0.85f).coerceIn(0f, 1f)
                    val newA = (a * keepRatio).roundToInt().coerceIn(0, 255)
                    pixels[idx] = if (newA <= 2) {
                        Color.TRANSPARENT
                    } else {
                        Color.argb(newA, r, g, b)
                    }
                }
            }

            if (x > 0) enqueueIfCandidate(idx - 1)
            if (x < w - 1) enqueueIfCandidate(idx + 1)
            if (y > 0) enqueueIfCandidate(idx - w)
            if (y < h - 1) enqueueIfCandidate(idx + w)
        }
    }

    /**
     * Converts a coloured logo to a clean, print-friendly monochrome washout suitable for
     * authentic paper-press watermarks in both digital PDFs and B&W printers.
     */
    fun applyPaperPressGrayscale(
        source: Bitmap,
        invertForDarkBackground: Boolean = false
    ): Bitmap {
        val software = ensureSoftwareArgb8888(source)
        val shouldRecycleSoftware = software !== source
        try {
            val w = software.width
            val h = software.height
            val pixels = IntArray(w * h)
            software.getPixels(pixels, 0, w, 0, 0, w, h)

            for (i in pixels.indices) {
                val c = pixels[i]
                val a = Color.alpha(c)
                if (a == 0) continue

                val lum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                // Keep darks crisp and midtones balanced so watermarks remain visible at ~12% opacity;
                // on dark canvas sheets, lift ink toward light gray so the logo stays legible.
                val pressTone = if (invertForDarkBackground) {
                    (255f - lum * 0.65f).roundToInt().coerceIn(90, 245)
                } else {
                    (lum * 0.85f).roundToInt().coerceIn(0, 218)
                }
                pixels[i] = Color.argb(a, pressTone, pressTone, pressTone)
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        } finally {
            if (shouldRecycleSoftware && !software.isRecycled) software.recycle()
        }
    }

    private fun countVisiblePixels(pixels: IntArray): Int {
        var count = 0
        for (c in pixels) {
            if (Color.alpha(c) > 10) count++
        }
        return count
    }

    private fun isWhiteNeutralCandidate(color: Int, minBright: Int, maxChroma: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val maxCh = max(r, max(g, b))
        val minCh = min(r, min(g, b))
        return minCh >= minBright && (maxCh - minCh) <= maxChroma
    }

    private fun hasTransparentPerimeter(pixels: IntArray, w: Int, h: Int): Boolean {
        var total = 0
        var transparent = 0
        for (x in 0 until w) {
            total++
            if (Color.alpha(pixels[x]) < 40) transparent++
            if (h > 1) {
                total++
                if (Color.alpha(pixels[(h - 1) * w + x]) < 40) transparent++
            }
        }
        for (y in 1 until h - 1) {
            total++
            if (Color.alpha(pixels[y * w]) < 40) transparent++
            if (w > 1) {
                total++
                if (Color.alpha(pixels[y * w + (w - 1)]) < 40) transparent++
            }
        }
        return total > 0 && (transparent.toFloat() / total.toFloat()) >= PERIMETER_TRANSPARENT_RATIO
    }

    private fun hasWhiteNeutralPerimeter(pixels: IntArray, w: Int, h: Int): Boolean {
        var total = 0
        var whiteLike = 0
        for (x in 0 until w) {
            total++
            val top = pixels[x]
            if (Color.alpha(top) >= 40 && isWhiteNeutralCandidate(top, BORDER_WHITE_MIN_THRESHOLD, CHROMA_SOFT_THRESHOLD)) {
                whiteLike++
            }
            if (h > 1) {
                total++
                val bot = pixels[(h - 1) * w + x]
                if (Color.alpha(bot) >= 40 && isWhiteNeutralCandidate(bot, BORDER_WHITE_MIN_THRESHOLD, CHROMA_SOFT_THRESHOLD)) {
                    whiteLike++
                }
            }
        }
        for (y in 1 until h - 1) {
            total++
            val left = pixels[y * w]
            if (Color.alpha(left) >= 40 && isWhiteNeutralCandidate(left, BORDER_WHITE_MIN_THRESHOLD, CHROMA_SOFT_THRESHOLD)) {
                whiteLike++
            }
            if (w > 1) {
                total++
                val right = pixels[y * w + (w - 1)]
                if (Color.alpha(right) >= 40 && isWhiteNeutralCandidate(right, BORDER_WHITE_MIN_THRESHOLD, CHROMA_SOFT_THRESHOLD)) {
                    whiteLike++
                }
            }
        }
        return total > 0 && (whiteLike.toFloat() / total.toFloat()) >= PERIMETER_WHITE_RATIO
    }

    private fun copyUriToTempFile(uri: Uri): File {
        val tempFile = storageHelper.createTempFile("wm_in_", ".img")
        var copiedTotal = 0L
        val opened = context.contentResolver.openInputStream(uri)
            ?: run {
                tempFile.delete()
                error("Unable to open the selected image.")
            }
        try {
            opened.use { input ->
                FileOutputStream(tempFile, false).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        copiedTotal += read
                        if (copiedTotal > MAX_INPUT_FILE_BYTES) {
                            error("Selected image is too large (max 50 MB).")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (copiedTotal <= 0L) {
                error("Selected image file is empty.")
            }
            return tempFile
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    private fun isLikelySvg(uri: Uri, file: File): Boolean {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (mime.equals("image/svg+xml", ignoreCase = true)) return true
        return runCatching {
            val header = ByteArray(min(256L, file.length()).toInt())
            file.inputStream().use { it.read(header) }
            val text = String(header, Charsets.UTF_8).trimStart().lowercase()
            text.startsWith("<svg") || (text.startsWith("<?xml") && text.contains("<svg"))
        }.getOrDefault(false)
    }

    private fun decodeUniversalFile(file: File, maxEdgePx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val imageDecoderResult = try {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                    val srcW = info.size.width
                    val srcH = info.size.height
                    val longEdge = max(srcW, srcH)
                    if (longEdge > maxEdgePx && srcW > 0 && srcH > 0) {
                        val scale = maxEdgePx.toFloat() / longEdge.toFloat()
                        val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                        val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.d(TAG, "ImageDecoder failed, falling back to BitmapFactory: ${file.name}", t)
                null
            }
            if (imageDecoderResult != null) {
                val software = ensureSoftwareArgb8888(imageDecoderResult)
                if (software !== imageDecoderResult && !imageDecoderResult.isRecycled) {
                    imageDecoderResult.recycle()
                }
                return downscaleIfNeeded(software, maxEdgePx)
            }
        }

        // Fallback for API 24–27, quirky headers, or Robolectric environments
        val decoded = decodeBoundedFileFallback(file, maxEdgePx) ?: return null
        val software = ensureSoftwareArgb8888(decoded)
        if (software !== decoded && !decoded.isRecycled) decoded.recycle()
        val oriented = applyExifOrientationFromFile(file, software)
        if (oriented !== software && !software.isRecycled) software.recycle()
        return downscaleIfNeeded(oriented, maxEdgePx)
    }

    private fun decodeBoundedFileFallback(file: File, maxEdgePx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        val sampleSize = computeInSampleSize(srcW, srcH, maxEdgePx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun ensureSoftwareArgb8888(bitmap: Bitmap): Bitmap {
        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        if (!isHardware && bitmap.config == Bitmap.Config.ARGB_8888) {
            return bitmap
        }
        return bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: bitmap
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val longEdge = max(bitmap.width, bitmap.height)
        if (longEdge <= maxEdgePx) return bitmap
        val scale = maxEdgePx.toFloat() / longEdge.toFloat()
        val newW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        if (scaled !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return scaled
    }

    private fun computeInSampleSize(width: Int, height: Int, maxEdgePx: Int): Int {
        var sample = 1
        var curMax = max(width, height)
        while (curMax / 2 >= maxEdgePx) {
            sample *= 2
            curMax /= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun applyExifOrientationFromFile(file: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}
