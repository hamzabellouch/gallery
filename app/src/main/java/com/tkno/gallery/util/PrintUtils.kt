package com.tkno.gallery.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.widget.Toast
import com.tkno.gallery.R
import com.tkno.gallery.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.FileOutputStream

object PrintUtils {

    fun printImages(context: Context, items: List<MediaItem>) {
        val nonVideoItems = items.filter { !it.isVideo }
        if (nonVideoItems.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.print_failed), Toast.LENGTH_SHORT).show()
            return
        }

        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, context.getString(R.string.print_not_supported), Toast.LENGTH_SHORT).show()
            return
        }

        val jobName = if (nonVideoItems.size == 1) {
            "Gallery - ${nonVideoItems.first().name.ifEmpty { "Photo" }}"
        } else {
            "Gallery - ${nonVideoItems.size} Photos"
        }

        try {
            val adapter = ImagesPrintDocumentAdapter(
                context = context,
                imageUris = nonVideoItems.map { it.uri },
                jobName = jobName
            )
            val printAttributes = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()

            printManager.print(jobName, adapter, printAttributes)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, context.getString(R.string.print_failed), Toast.LENGTH_SHORT).show()
        }
    }
}

private class ImagesPrintDocumentAdapter(
    private val context: Context,
    private val imageUris: List<Uri>,
    private val jobName: String
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null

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

        pdfDocument = PrintedPdfDocument(context, newAttributes)

        val info = PrintDocumentInfo.Builder("$jobName.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(imageUris.size)
            .build()

        callback.onLayoutFinished(info, newAttributes != oldAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val pdf = pdfDocument
        if (pdf == null) {
            callback.onWriteFailed("PDF document is null")
            return
        }

        try {
            for (i in imageUris.indices) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }

                val isPageRequested = pages.any { range ->
                    i in range.start..range.end
                }
                if (!isPageRequested) continue

                val page = pdf.startPage(i)
                val canvas: Canvas = page.canvas
                val pageWidth = canvas.width
                val pageHeight = canvas.height

                val uri = imageUris[i]
                val bitmap = runBlocking(Dispatchers.IO) {
                    ImageFilterUtils.decodeSampledBitmapFromUri(context, uri, pageWidth, pageHeight)
                }

                if (bitmap != null) {
                    val scale = minOf(
                        pageWidth.toFloat() / bitmap.width.toFloat(),
                        pageHeight.toFloat() / bitmap.height.toFloat()
                    )
                    val destW = bitmap.width * scale
                    val destH = bitmap.height * scale
                    val left = (pageWidth - destW) / 2f
                    val top = (pageHeight - destH) / 2f
                    val destRect = RectF(left, top, left + destW, top + destH)
                    val srcRect = Rect(0, 0, bitmap.width, bitmap.height)

                    canvas.drawBitmap(bitmap, srcRect, destRect, Paint(Paint.FILTER_BITMAP_FLAG))
                }

                pdf.finishPage(page)
            }

            FileOutputStream(destination.fileDescriptor).use { outputStream ->
                pdf.writeTo(outputStream)
            }
            callback.onWriteFinished(pages)
        } catch (e: Exception) {
            e.printStackTrace()
            callback.onWriteFailed(e.message)
        } finally {
            pdf.close()
            pdfDocument = null
        }
    }
}
