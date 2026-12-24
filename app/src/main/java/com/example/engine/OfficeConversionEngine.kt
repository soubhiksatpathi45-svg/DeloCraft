package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Xml
import com.example.data.local.StorageHelper
import com.example.domain.model.PaperWatermarkConfig
import com.example.domain.model.PdfDocument
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

data class OfficeExportResult(
    val filePath: String,
    val contentUri: String?,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageOrSlideCount: Int,
    val mimeType: String
)

class OfficeConversionEngine(
    private val context: Context,
    private val storageHelper: StorageHelper,
    private val pdfEditorEngine: PdfEditorEngine,
    private val imageEngine: ImageProcessingEngine,
    private val watermarkEngine: PaperWatermarkEngine? = null,
    private val performanceProfileProvider: () -> DevicePerformanceProfile = {
        DevicePerformanceProfile.detect(context)
    }
) {

    private fun memSetting() = performanceProfileProvider().createPdfBoxMemorySetting(storageHelper.tempDir)

    suspend fun docxToPdf(
        sourceUriOrPath: String,
        outputBaseName: String,
        watermark: PaperWatermarkConfig = PaperWatermarkConfig()
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val localFile = storageHelper.materializeToTempFile(sourceUriOrPath, ".docx")
                ?: error("Unable to open selected document.")
            val outTemp = storageHelper.createTempFile("docx_pdf_", ".pdf")
            try {
                val paragraphs = extractDocxParagraphs(localFile)
                    .ifEmpty { listOf(DocParagraph("(Document contains no extractable text)")) }

                var pageCount = 0

                PDDocument(memSetting()).use { document ->
                    val pageW = PDRectangle.A4.width
                    val pageH = PDRectangle.A4.height
                    val margin = 52f
                    val maxWidth = pageW - margin * 2f

                    val watermarkXObject = if (watermark.isActive) {
                        watermarkEngine?.createPdfWatermarkImage(document, watermark)
                    } else {
                        null
                    }
                    var page = PDPage(PDRectangle.A4)
                    document.addPage(page)
                    pageCount = 1
                    var cs: PDPageContentStream? = PDPageContentStream(document, page).also { stream ->
                        if (watermarkXObject != null && watermarkEngine != null && watermark.shouldApplyToPage(0)) {
                            watermarkEngine.drawWatermarkLayer(stream, watermarkXObject, pageW, pageH, watermark)
                        }
                    }
                    var cursorY = pageH - margin

                    try {
                        for (para in paragraphs) {
                            currentCoroutineContext().ensureActive()
                            val isHeading = para.isHeading
                            val font = if (isHeading) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                            val fontSize = if (isHeading) 15f else 11.5f
                            val lineHeight = fontSize * 1.4f
                            val lines = wrapText(sanitizeWinAnsi(para.text), font, fontSize, maxWidth)

                            if (lines.isEmpty()) {
                                cursorY -= lineHeight * 0.6f
                                continue
                            }

                            for (line in lines) {
                                currentCoroutineContext().ensureActive()
                                if (cursorY < margin + lineHeight) {
                                    cs?.close()
                                    cs = null
                                    page = PDPage(PDRectangle.A4)
                                    document.addPage(page)
                                    val pageIdx = pageCount
                                    pageCount++
                                    cs = PDPageContentStream(document, page).also { stream ->
                                        if (watermarkXObject != null && watermarkEngine != null && watermark.shouldApplyToPage(pageIdx)) {
                                            watermarkEngine.drawWatermarkLayer(stream, watermarkXObject, pageW, pageH, watermark)
                                        }
                                    }
                                    cursorY = pageH - margin
                                }
                                val stream = cs ?: error("Content stream unavailable")
                                stream.beginText()
                                stream.setFont(font, fontSize)
                                stream.setNonStrokingColor(26, 28, 30)
                                stream.newLineAtOffset(margin, cursorY)
                                stream.showText(line)
                                stream.endText()
                                cursorY -= lineHeight
                            }
                            cursorY -= 6f
                        }
                        cs?.close()
                        cs = null
                    } finally {
                        cs?.let { stream -> runCatching { stream.close() } }
                    }
                    document.save(outTemp)
                }

                val cleanBase = storageHelper.sanitizeFileName(outputBaseName)
                val (savedPath, savedUri) = storageHelper.saveGeneratedPdf(outTemp, cleanBase)
                val size = outTemp.length()

                GeneratedPdfResult(
                    filePath = savedPath,
                    contentUri = savedUri,
                    displayName = if (!savedPath.startsWith("content://")) File(savedPath).name else "$cleanBase.pdf",
                    fileSizeBytes = size,
                    pageCount = pageCount,
                    isPasswordProtected = false
                )
            } finally {
                if (storageHelper.isTempMaterializedFile(localFile)) localFile.delete()
                outTemp.delete()
            }
        }
    }

    suspend fun pptToPdf(
        sourceUriOrPath: String,
        outputBaseName: String,
        watermark: PaperWatermarkConfig = PaperWatermarkConfig()
    ): Result<GeneratedPdfResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val localFile = storageHelper.materializeToTempFile(sourceUriOrPath, ".pptx")
                ?: error("Unable to open selected presentation.")
            val outTemp = storageHelper.createTempFile("ppt_pdf_", ".pdf")
            try {
                val slides = extractPptxSlides(localFile)
                require(slides.isNotEmpty()) { "No readable slides found in this .pptx file." }

                val slideW = 960f
                val slideH = 540f

                PDDocument(memSetting()).use { document ->
                    val watermarkXObject = if (watermark.isActive) {
                        watermarkEngine?.createPdfWatermarkImage(document, watermark)
                    } else {
                        null
                    }
                    for ((idx, slideLines) in slides.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        val page = PDPage(PDRectangle(slideW, slideH))
                        document.addPage(page)
                        PDPageContentStream(document, page).use { cs ->
                            if (watermarkXObject != null && watermarkEngine != null && watermark.shouldApplyToPage(idx)) {
                                watermarkEngine.drawWatermarkLayer(cs, watermarkXObject, slideW, slideH, watermark)
                            }
                            // Subtle top accent bar
                            cs.setNonStrokingColor(30, 36, 43)
                            cs.addRect(0f, slideH - 46f, slideW, 46f)
                            cs.fill()

                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA_BOLD, 13f)
                            cs.setNonStrokingColor(255, 255, 255)
                            cs.newLineAtOffset(36f, slideH - 29f)
                            cs.showText("Slide ${idx + 1} / ${slides.size}")
                            cs.endText()

                            var cursorY = slideH - 90f
                            val contentLines = slideLines.ifEmpty { listOf("(Slide ${idx + 1})") }
                            for ((lineIdx, raw) in contentLines.withIndex()) {
                                val font = if (lineIdx == 0) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                                val size = if (lineIdx == 0) 22f else 15f
                                val wrapped = wrapText(sanitizeWinAnsi(raw), font, size, slideW - 80f)
                                for (wLine in wrapped) {
                                    if (cursorY < 36f) break
                                    cs.beginText()
                                    cs.setFont(font, size)
                                    cs.setNonStrokingColor(26, 28, 30)
                                    cs.newLineAtOffset(40f, cursorY)
                                    cs.showText(wLine)
                                    cs.endText()
                                    cursorY -= size * 1.45f
                                }
                                cursorY -= 8f
                            }
                        }
                    }
                    document.save(outTemp)
                }

                val cleanBase = storageHelper.sanitizeFileName(outputBaseName)
                val (savedPath, savedUri) = storageHelper.saveGeneratedPdf(outTemp, cleanBase)
                val size = outTemp.length()

                GeneratedPdfResult(
                    filePath = savedPath,
                    contentUri = savedUri,
                    displayName = if (!savedPath.startsWith("content://")) File(savedPath).name else "$cleanBase.pdf",
                    fileSizeBytes = size,
                    pageCount = slides.size,
                    isPasswordProtected = false
                )
            } finally {
                if (storageHelper.isTempMaterializedFile(localFile)) localFile.delete()
                outTemp.delete()
            }
        }
    }

    suspend fun pdfToWord(
        doc: PdfDocument,
        password: String? = null
    ): Result<OfficeExportResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val src = storageHelper.materializeToTempFile(doc.contentUri ?: doc.filePath)
                ?: error("Unable to read PDF.")
            val tempDocx = storageHelper.createTempFile("pdf2word_", ".docx")
            try {
                val pagesText = mutableListOf<List<String>>()

                PDDocument.load(src, password ?: "", memSetting()).use { pd ->
                    val stripper = PDFTextStripper()
                    for (p in 1..pd.numberOfPages) {
                        currentCoroutineContext().ensureActive()
                        stripper.startPage = p
                        stripper.endPage = p
                        val raw = stripper.getText(pd).orEmpty()
                        val lines = raw.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
                        pagesText.add(lines)
                    }
                }

                writeDocxZip(tempDocx, pagesText)

                val base = storageHelper.sanitizeFileName(doc.displayName)
                val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                val (path, uri) = storageHelper.saveGeneratedDocument(tempDocx, base, "docx", mime)
                val size = tempDocx.length()

                OfficeExportResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$base.docx",
                    fileSizeBytes = size,
                    pageOrSlideCount = pagesText.size,
                    mimeType = mime
                )
            } finally {
                if (storageHelper.isTempMaterializedFile(src)) src.delete()
                tempDocx.delete()
            }
        }
    }

    suspend fun pdfToPpt(
        doc: PdfDocument,
        password: String? = null
    ): Result<OfficeExportResult> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val unlocked = pdfEditorEngine.verifyPasswordAndMaterializeUnlocked(doc, password).getOrThrow()
            val tempPptx = storageHelper.createTempFile("pdf2ppt_", ".pptx")
            try {
                val slideImages = mutableListOf<ByteArray>()

                val profile = performanceProfileProvider()
                val slideMaxW = if (profile.isBudgetTier) 1200 else 1600
                val slideMaxH = if (profile.isBudgetTier) 1350 else 1800
                try {
                    ParcelFileDescriptor.open(unlocked, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            for (i in 0 until renderer.pageCount) {
                                currentCoroutineContext().ensureActive()
                                renderer.openPage(i).use { page ->
                                    val w = (page.width * 1.5f).roundToInt().coerceIn(640, slideMaxW)
                                    val h = (page.height * 1.5f).roundToInt().coerceIn(480, slideMaxH)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    try {
                                        bmp.eraseColor(Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        slideImages.add(imageEngine.compressBitmapToJpegBytes(bmp, if (profile.isBudgetTier) 78 else 85))
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                }
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    slideImages.clear()
                }

                if (slideImages.isEmpty()) {
                    PDDocument.load(unlocked, memSetting()).use { pd ->
                        val stripper = PDFTextStripper()
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.DKGRAY
                            textSize = 28f
                        }
                        for (p in 1..pd.numberOfPages) {
                            currentCoroutineContext().ensureActive()
                            stripper.startPage = p
                            stripper.endPage = p
                            val lines = stripper.getText(pd).orEmpty().lines().filter { it.isNotBlank() }.take(18)
                            val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
                            try {
                                val canvas = android.graphics.Canvas(bmp)
                                canvas.drawColor(Color.WHITE)
                                var y = 80f
                                for (line in lines.ifEmpty { listOf("Page $p") }) {
                                    canvas.drawText(line.take(72), 60f, y, paint)
                                    y += 34f
                                }
                                slideImages.add(imageEngine.compressBitmapToJpegBytes(bmp, 85))
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }

                require(slideImages.isNotEmpty()) { "PDF contains no renderable pages." }

                writePptxZip(tempPptx, slideImages)

                val base = storageHelper.sanitizeFileName(doc.displayName)
                val mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                val (path, uri) = storageHelper.saveGeneratedDocument(tempPptx, base, "pptx", mime)
                val size = tempPptx.length()

                OfficeExportResult(
                    filePath = path,
                    contentUri = uri,
                    displayName = if (!path.startsWith("content://")) File(path).name else "$base.pptx",
                    fileSizeBytes = size,
                    pageOrSlideCount = slideImages.size,
                    mimeType = mime
                )
            } finally {
                unlocked.delete()
                tempPptx.delete()
            }
        }
    }

    private data class DocParagraph(val text: String, val isHeading: Boolean = false)

    private fun readZipEntryBounded(zis: ZipInputStream, maxBytes: Int = 16 * 1024 * 1024): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) error("Document XML exceeds safe memory limit.")
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun extractDocxParagraphs(file: File): List<DocParagraph> {
        var documentXml: ByteArray? = null
        runCatching {
            ZipInputStream(file.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        documentXml = readZipEntryBounded(zis)
                        break
                    }
                    entry = zis.nextEntry
                }
            }
        }
        val xmlBytes = documentXml
            ?: error("Selected file is not a valid Word (.docx) document.")

        val result = mutableListOf<DocParagraph>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        }

        var inParagraph = false
        var inText = false
        var isHeading = false
        val paraBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name
                    when {
                        tag.endsWith(":p") || tag == "p" -> {
                            inParagraph = true
                            isHeading = false
                            paraBuilder.clear()
                        }
                        tag.endsWith(":pStyle") || tag == "pStyle" -> {
                            val style = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val")
                            if (style != null && style.contains("Heading", ignoreCase = true)) {
                                isHeading = true
                            }
                        }
                        tag.endsWith(":t") || tag == "t" -> {
                            if (inParagraph) inText = true
                        }
                        tag.endsWith(":br") || tag == "br" -> {
                            if (inParagraph) paraBuilder.append('\n')
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) paraBuilder.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name
                    when {
                        tag.endsWith(":t") || tag == "t" -> inText = false
                        tag.endsWith(":p") || tag == "p" -> {
                            val txt = paraBuilder.toString().trim()
                            if (txt.isNotEmpty()) {
                                result.add(DocParagraph(txt, isHeading))
                            }
                            inParagraph = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun extractPptxSlides(file: File): List<List<String>> {
        val slideXmlMap = sortedMapOf<Int, ByteArray>()
        val slideRegex = Regex("ppt/slides/slide(\\d+)\\.xml")
        ZipInputStream(file.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val match = slideRegex.matchEntire(entry.name)
                if (match != null) {
                    val num = match.groupValues[1].toIntOrNull() ?: 0
                    slideXmlMap[num] = readZipEntryBounded(zis)
                }
                entry = zis.nextEntry
            }
        }
        return slideXmlMap.values.map { xmlBytes ->
            parseSlideParagraphs(xmlBytes)
        }
    }

    private fun parseSlideParagraphs(xmlBytes: ByteArray): List<String> {
        val lines = mutableListOf<String>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        }
        var inParagraph = false
        var inText = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name
                    if (tag.endsWith(":p") || tag == "p") {
                        inParagraph = true
                        sb.clear()
                    } else if ((tag.endsWith(":t") || tag == "t") && inParagraph) {
                        inText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) sb.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name
                    if (tag.endsWith(":t") || tag == "t") {
                        inText = false
                    } else if (tag.endsWith(":p") || tag == "p") {
                        val txt = sb.toString().trim()
                        if (txt.isNotEmpty()) lines.add(txt)
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return lines
    }

    private fun writeDocxZip(outFile: File, pagesText: List<List<String>>) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val bodyBuilder = StringBuilder()
        bodyBuilder.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        bodyBuilder.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")

        for ((pageIdx, lines) in pagesText.withIndex()) {
            if (lines.isEmpty()) {
                bodyBuilder.append("<w:p><w:r><w:t></w:t></w:r></w:p>")
            } else {
                for (line in lines) {
                    bodyBuilder.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                    bodyBuilder.append(escapeXml(line))
                    bodyBuilder.append("</w:t></w:r></w:p>")
                }
            }
            if (pageIdx < pagesText.lastIndex) {
                bodyBuilder.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            }
        }
        bodyBuilder.append("<w:sectPr/></w:body></w:document>")

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            writeZipTextEntry(zos, "[Content_Types].xml", contentTypes)
            writeZipTextEntry(zos, "_rels/.rels", rootRels)
            writeZipTextEntry(zos, "word/document.xml", bodyBuilder.toString())
        }
    }

    private fun writePptxZip(outFile: File, slideImages: List<ByteArray>) {
        val slideCx = 12192000L // 13.333 in (16:9)
        val slideCy = 6858000L  // 7.5 in

        val ctOverrides = buildString {
            for (i in 1..slideImages.size) {
                append("""<Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
            }
        }
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  $ctOverrides
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

        val presRels = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            for (i in 1..slideImages.size) {
                append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$i.xml"/>""")
            }
            append("</Relationships>")
        }

        val slideIdsXml = buildString {
            for (i in 1..slideImages.size) {
                append("""<p:sldId id="${255 + i}" r:id="rId$i"/>""")
            }
        }
        val presentationXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldIdLst>$slideIdsXml</p:sldIdLst>
  <p:sldSz cx="$slideCx" cy="$slideCy" type="screen16x9"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            writeZipTextEntry(zos, "[Content_Types].xml", contentTypes)
            writeZipTextEntry(zos, "_rels/.rels", rootRels)
            writeZipTextEntry(zos, "ppt/_rels/presentation.xml.rels", presRels)
            writeZipTextEntry(zos, "ppt/presentation.xml", presentationXml)

            for ((idx, imgBytes) in slideImages.withIndex()) {
                val n = idx + 1
                zos.putNextEntry(ZipEntry("ppt/media/image$n.jpg"))
                zos.write(imgBytes)
                zos.closeEntry()

                val slideRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/image$n.jpg"/>
</Relationships>"""
                writeZipTextEntry(zos, "ppt/slides/_rels/slide$n.xml.rels", slideRels)

                val slideXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
      <p:pic>
        <p:nvPicPr><p:cNvPr id="2" name="Page$n"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>
        <p:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>
        <p:spPr>
          <a:xfrm><a:off x="0" y="0"/><a:ext cx="$slideCx" cy="$slideCy"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
        </p:spPr>
      </p:pic>
    </p:spTree>
  </p:cSld>
</p:sld>"""
                writeZipTextEntry(zos, "ppt/slides/slide$n.xml", slideXml)
            }
        }
    }

    private fun writeZipTextEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun wrapText(
        text: String,
        font: PDType1Font,
        fontSize: Float,
        maxWidth: Float
    ): List<String> {
        val result = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            val words = rawLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "${current} $word"
                val w = runCatching { font.getStringWidth(candidate) / 1000f * fontSize }.getOrDefault(maxWidth)
                if (w <= maxWidth || current.isEmpty()) {
                    current = StringBuilder(candidate)
                } else {
                    result.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) result.add(current.toString())
        }
        return result
    }

    private fun sanitizeWinAnsi(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(if (ch.code in 32..126 || ch.code in 160..255) ch else ' ')
        }
        return sb.toString()
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
