package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.data.local.StorageHelper
import com.example.domain.model.PdfDocument
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class ShareAndPrintHelper(
    private val context: Context,
    private val storageHelper: StorageHelper
) {

    fun sharePdf(doc: PdfDocument) {
        val uri = resolveShareUri(doc) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${doc.displayName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun openWithExternalApp(doc: PdfDocument) {
        val uri = resolveShareUri(doc) ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Open ${doc.displayName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun shareToWhatsApp(doc: PdfDocument) {
        val uri = resolveShareUri(doc) ?: return
        val waIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.displayName)
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(waIntent)
            true
        }.getOrDefault(false)
        if (!opened) {
            sharePdf(doc)
        }
    }

    fun shareMultiplePdfs(docs: List<PdfDocument>) {
        val resolved = docs.mapNotNull { doc -> resolveShareUri(doc)?.let { uri -> doc to uri } }
        if (resolved.isEmpty()) return
        if (resolved.size == 1) {
            sharePdf(resolved.first().first)
            return
        }
        val uris = ArrayList(resolved.map { it.second })
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/pdf"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${uris.size} PDFs").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun shareDocument(
        filePath: String,
        contentUri: String?,
        displayName: String,
        mimeType: String
    ) {
        val uri = if (!filePath.startsWith("content://")) {
            val file = File(filePath)
            if (file.exists()) storageHelper.getShareableUri(file) else null
        } else {
            null
        } ?: contentUri?.let { Uri.parse(it) }
            ?: (if (filePath.startsWith("content://")) Uri.parse(filePath) else null)
            ?: return

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share $displayName").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun printPdf(activityContext: Context, doc: PdfDocument) {
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(doc.displayName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(doc.pageCount.takeIf { it > 0 } ?: PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                val input = openStream(doc)
                if (input == null) {
                    callback.onWriteFailed("Unable to read PDF file")
                    return
                }
                try {
                    input.use { src ->
                        FileOutputStream(destination.fileDescriptor).use { dst ->
                            val buf = ByteArray(8192)
                            var read: Int
                            while (src.read(buf).also { read = it } > 0) {
                                if (cancellationSignal?.isCanceled == true) {
                                    callback.onWriteCancelled()
                                    return
                                }
                                dst.write(buf, 0, read)
                            }
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message ?: "Print failed")
                }
            }
        }
        printManager.print(doc.displayName, adapter, PrintAttributes.Builder().build())
    }

    private fun resolveShareUri(doc: PdfDocument): Uri? {
        if (!doc.filePath.startsWith("content://")) {
            val file = File(doc.filePath)
            if (file.exists()) {
                storageHelper.getShareableUri(file)?.let { return it }
            }
        }
        return doc.contentUri?.let { Uri.parse(it) }
            ?: if (doc.filePath.startsWith("content://")) Uri.parse(doc.filePath) else null
    }

    private fun openStream(doc: PdfDocument) = runCatching {
        if (!doc.filePath.startsWith("content://") && File(doc.filePath).canRead()) {
            FileInputStream(File(doc.filePath))
        } else {
            val uri = doc.contentUri?.let { Uri.parse(it) } ?: Uri.parse(doc.filePath)
            context.contentResolver.openInputStream(uri)
        }
    }.getOrNull()
}
