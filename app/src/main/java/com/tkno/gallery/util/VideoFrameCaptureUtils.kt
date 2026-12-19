package com.tkno.gallery.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.OutputStream
import kotlin.coroutines.resume

object VideoFrameCaptureUtils {

    suspend fun captureFrame(
        context: Context,
        surfaceView: View?,
        videoUri: Uri,
        currentPositionMs: Long,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ): Bitmap? {
        // Priority 1: Fast capture from active TextureView or SurfaceView (instant, zero decoder conflict)
        if (surfaceView is TextureView && surfaceView.isAvailable && surfaceView.width > 0 && surfaceView.height > 0) {
            val w = if (videoWidth > 0) videoWidth else surfaceView.width
            val h = if (videoHeight > 0) videoHeight else surfaceView.height
            val textureBitmap = try {
                surfaceView.getBitmap(w, h)
            } catch (_: Exception) {
                null
            }
            if (textureBitmap != null) {
                return textureBitmap
            }
        } else if (surfaceView is SurfaceView && surfaceView.holder.surface.isValid && surfaceView.width > 0 && surfaceView.height > 0) {
            val surfaceBitmap = captureFromSurface(surfaceView, videoWidth, videoHeight)
            if (surfaceBitmap != null) {
                return surfaceBitmap
            }
        }

        // Priority 2: Fallback to MediaMetadataRetriever on Dispatchers.IO
        return withContext(Dispatchers.IO) {
            var retriever: MediaMetadataRetriever? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, videoUri)
                val timeUs = currentPositionMs.coerceAtLeast(0L) * 1000L

                var bitmap = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                if (bitmap == null) {
                    bitmap = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                bitmap
            } catch (e: Exception) {
                e.printStackTrace()
                null
            } finally {
                try {
                    retriever?.release()
                } catch (_: Exception) {}
            }
        }
    }

    private suspend fun captureFromSurface(
        surfaceView: SurfaceView,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? = suspendCancellableCoroutine { cont ->
        try {
            val w = if (targetWidth > 0) targetWidth else surfaceView.width
            val h = if (targetHeight > 0) targetHeight else surfaceView.height
            if (w <= 0 || h <= 0) {
                cont.resume(null)
                return@suspendCancellableCoroutine
            }
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            PixelCopy.request(
                surfaceView,
                bitmap,
                { copyResult ->
                    if (copyResult == PixelCopy.SUCCESS) {
                        cont.resume(bitmap)
                    } else {
                        try { bitmap.recycle() } catch (_: Exception) {}
                        cont.resume(null)
                    }
                },
                Handler(Looper.getMainLooper())
            )
        } catch (e: Exception) {
            e.printStackTrace()
            cont.resume(null)
        }
    }

    suspend fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap
    ): Boolean = withContext(Dispatchers.IO) {
        var outputStream: OutputStream? = null
        var imageUri: Uri? = null
        val resolver = context.contentResolver
        try {
            val nowMs = System.currentTimeMillis()
            val nowSec = nowMs / 1000L
            val filename = "FRAME_${nowMs}.jpg"

            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_ADDED, nowSec)
                put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Gallery")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: return@withContext false

            outputStream = resolver.openOutputStream(imageUri) ?: return@withContext false
            val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
            outputStream.flush()
            outputStream.close()
            outputStream = null

            if (!compressed) {
                try { resolver.delete(imageUri, null, null) } catch (_: Exception) {}
                return@withContext false
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(imageUri, contentValues, null, null)
            }

            // Immediately trigger MediaScanner so that MediaStore indexes the new image and assigns MEDIA_TYPE
            try {
                var filePath: String? = null
                resolver.query(imageUri, arrayOf(MediaStore.Images.Media.DATA), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                        if (dataIdx != -1) {
                            filePath = cursor.getString(dataIdx)
                        }
                    }
                }
                if (!filePath.isNullOrBlank()) {
                    MediaScannerConnection.scanFile(
                        context.applicationContext,
                        arrayOf(filePath),
                        arrayOf("image/jpeg"),
                        null
                    )
                }
            } catch (_: Exception) {}

            true
        } catch (e: Exception) {
            e.printStackTrace()
            if (imageUri != null) {
                try {
                    resolver.delete(imageUri, null, null)
                } catch (_: Exception) {}
            }
            false
        } finally {
            try {
                outputStream?.close()
            } catch (_: Exception) {}
        }
    }

    suspend fun captureAndSave(
        context: Context,
        videoUri: Uri,
        currentPositionMs: Long,
        surfaceView: View? = null,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ): Boolean {
        val bitmap = captureFrame(context, surfaceView, videoUri, currentPositionMs, videoWidth, videoHeight)
            ?: return false
        try {
            return saveBitmapToGallery(context, bitmap)
        } finally {
            try {
                bitmap.recycle()
            } catch (_: Exception) {}
        }
    }
}
