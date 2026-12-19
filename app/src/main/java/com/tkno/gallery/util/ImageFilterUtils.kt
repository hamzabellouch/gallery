package com.tkno.gallery.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter as AndroidColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

enum class AdjustmentType(val displayName: String, val minVal: Float = -100f, val maxVal: Float = 100f) {
    BRIGHTNESS("Brightness"),
    EXPOSURE("Exposure"),
    CONTRAST("Contrast"),
    HIGHLIGHTS("Highlights"),
    SHADOWS("Shadows"),
    SATURATION("Saturation"),
    TINT("Tint"),
    TEMPERATURE("Temperature")
}

data class ToneAdjustments(
    val brightness: Float = 0f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 0f,
    val tint: Float = 0f,
    val temperature: Float = 0f
) {
    fun isDefault(): Boolean =
        brightness == 0f && exposure == 0f && contrast == 0f &&
        highlights == 0f && shadows == 0f && saturation == 0f &&
        tint == 0f && temperature == 0f

    fun getValue(type: AdjustmentType): Float = when (type) {
        AdjustmentType.BRIGHTNESS -> brightness
        AdjustmentType.EXPOSURE -> exposure
        AdjustmentType.CONTRAST -> contrast
        AdjustmentType.HIGHLIGHTS -> highlights
        AdjustmentType.SHADOWS -> shadows
        AdjustmentType.SATURATION -> saturation
        AdjustmentType.TINT -> tint
        AdjustmentType.TEMPERATURE -> temperature
    }

    fun withValue(type: AdjustmentType, value: Float): ToneAdjustments = when (type) {
        AdjustmentType.BRIGHTNESS -> copy(brightness = value)
        AdjustmentType.EXPOSURE -> copy(exposure = value)
        AdjustmentType.CONTRAST -> copy(contrast = value)
        AdjustmentType.HIGHLIGHTS -> copy(highlights = value)
        AdjustmentType.SHADOWS -> copy(shadows = value)
        AdjustmentType.SATURATION -> copy(saturation = value)
        AdjustmentType.TINT -> copy(tint = value)
        AdjustmentType.TEMPERATURE -> copy(temperature = value)
    }
}

enum class PenType {
    PENCIL,
    MARKER,
    MOSAIC,
    ERASER
}

data class DrawPoint(val x: Float, val y: Float)

data class DrawStroke(
    val points: List<DrawPoint>,
    val color: Long, // ARGB value
    val strokeWidth: Float,
    val opacity: Float = 1f,
    val penType: PenType = PenType.PENCIL
)

data class TextItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val color: Long = 0xFFFFFFFFL,
    val fontSizeSp: Float = 26f,
    val isBold: Boolean = false,
    val textAlign: Int = 1, // 0 = Left, 1 = Center, 2 = Right
    val hasBackground: Boolean = false,
    val positionXNormalized: Float = 0.5f,
    val positionYNormalized: Float = 0.5f
)

enum class FilterType(val displayName: String) {
    NONE("None"),
    VIVID("Vivid"),
    PLAYA("Playa"),
    HONEY("Honey"),
    ISLA("Isla"),
    DESERT("Desert"),
    MONO("Mono"),
    METRO("Metro");

    fun getComposeColorMatrix(): ComposeColorMatrix? {
        val array = getMatrixArray() ?: return null
        return ComposeColorMatrix(array)
    }

    fun getAndroidColorMatrix(): AndroidColorMatrix? {
        val array = getMatrixArray() ?: return null
        return AndroidColorMatrix(array)
    }

    private fun getMatrixArray(): FloatArray? {
        return when (this) {
            NONE -> null
            VIVID -> floatArrayOf(
                1.25f, 0f, 0f, 0f, 0f,
                0f, 1.25f, 0f, 0f, 0f,
                0f, 0f, 1.25f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
            PLAYA -> floatArrayOf(
                1.2f, 0f, 0f, 0f, 10f,
                0f, 1.08f, 0f, 0f, 5f,
                0f, 0f, 0.88f, 0f, -10f,
                0f, 0f, 0f, 1f, 0f
            )
            HONEY -> floatArrayOf(
                1.3f, 0f, 0f, 0f, 15f,
                0f, 1.15f, 0f, 0f, 10f,
                0f, 0f, 0.72f, 0f, -20f,
                0f, 0f, 0f, 1f, 0f
            )
            ISLA -> floatArrayOf(
                0.88f, 0f, 0f, 0f, -5f,
                0f, 1.12f, 0f, 0f, 10f,
                0f, 0f, 1.28f, 0f, 20f,
                0f, 0f, 0f, 1f, 0f
            )
            DESERT -> floatArrayOf(
                1.22f, 0f, 0f, 0f, 12f,
                0f, 1.05f, 0f, 0f, 4f,
                0f, 0f, 0.82f, 0f, -15f,
                0f, 0f, 0f, 1f, 0f
            )
            MONO -> floatArrayOf(
                0.33f, 0.59f, 0.11f, 0f, 0f,
                0.33f, 0.59f, 0.11f, 0f, 0f,
                0.33f, 0.59f, 0.11f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
            METRO -> floatArrayOf(
                1.15f, 0f, 0f, 0f, -10f,
                0f, 1.15f, 0f, 0f, -10f,
                0f, 0f, 1.35f, 0f, 5f,
                0f, 0f, 0f, 1f, 0f
            )
        }
    }
}

object ImageFilterUtils {

    suspend fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        reqWidth: Int = 1200,
        reqHeight: Int = 1200,
        fallbackPath: String? = null
    ): Bitmap? = withContext(Dispatchers.IO) {
        // Tier 1: Try modern Android ImageDecoder (API 28+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (w > reqWidth || h > reqHeight) {
                        val scale = maxOf(w.toFloat() / reqWidth, h.toFloat() / reqHeight)
                        val targetW = (w / scale).toInt().coerceAtLeast(1)
                        val targetH = (h / scale).toInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
                if (bmp.width > 0 && bmp.height > 0) {
                    return@withContext bmp
                }
            } catch (_: Throwable) {
                // Fall through to Tier 2
            }
        }

        // Tier 2: Try ParcelFileDescriptor with BitmapFactory
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val fd = pfd.fileDescriptor
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(fd, null, options)
                if (options.outWidth > 0 && options.outHeight > 0) {
                    options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
                    options.inJustDecodeBounds = false
                    options.inPreferredConfig = Bitmap.Config.ARGB_8888
                    var bitmap = BitmapFactory.decodeFileDescriptor(fd, null, options)
                    if (bitmap == null) {
                        // Low-memory fallback: step down to RGB_565 and double sample size
                        options.inPreferredConfig = Bitmap.Config.RGB_565
                        options.inSampleSize = (options.inSampleSize * 2).coerceAtLeast(1)
                        bitmap = BitmapFactory.decodeFileDescriptor(fd, null, options)
                    }
                    if (bitmap != null) {
                        val orientation = getExifOrientation(context, uri)
                        return@withContext applyExifOrientation(bitmap, orientation)
                    }
                }
            }
        } catch (_: Throwable) {}

        // Tier 3: Try openInputStream byte buffer (safe against multiple stream reads)
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null && bytes.isNotEmpty()) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (options.outWidth > 0 && options.outHeight > 0) {
                    options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
                    options.inJustDecodeBounds = false
                    options.inPreferredConfig = Bitmap.Config.ARGB_8888
                    var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    if (bitmap == null) {
                        options.inPreferredConfig = Bitmap.Config.RGB_565
                        options.inSampleSize = (options.inSampleSize * 2).coerceAtLeast(1)
                        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    }
                    if (bitmap != null) {
                        val orientation = getExifOrientation(context, uri)
                        return@withContext applyExifOrientation(bitmap, orientation)
                    }
                }
            }
        } catch (_: Throwable) {}

        // Tier 4: Fallback to direct File path if URI grant was missing or restricted
        if (!fallbackPath.isNullOrBlank()) {
            try {
                val file = File(fallbackPath)
                if (file.exists() && file.canRead()) {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, options)
                    if (options.outWidth > 0 && options.outHeight > 0) {
                        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
                        options.inJustDecodeBounds = false
                        options.inPreferredConfig = Bitmap.Config.ARGB_8888
                        var bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
                        if (bitmap == null) {
                            options.inPreferredConfig = Bitmap.Config.RGB_565
                            options.inSampleSize = (options.inSampleSize * 2).coerceAtLeast(1)
                            bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
                        }
                        if (bitmap != null) {
                            val orientation = getExifOrientation(context, Uri.fromFile(file))
                            return@withContext applyExifOrientation(bitmap, orientation)
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        null
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        if (orientation == 0) return bitmap
        return try {
            val matrix = Matrix().apply { postRotate(orientation.toFloat()) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) {
                bitmap.recycle()
                rotated
            } else {
                bitmap
            }
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        if (height <= 0 || width <= 0) return 1
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            var halfHeight = height / 2
            var halfWidth = width / 2

            while (halfHeight >= reqHeight || halfWidth >= reqWidth) {
                inSampleSize *= 2
                halfHeight /= 2
                halfWidth /= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun getExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val rotationDegrees = exif.rotationDegrees
                if (rotationDegrees != 0) {
                    rotationDegrees
                } else {
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                }
            } ?: 0
        } catch (e: Exception) {
            0
        }
    }

    fun getCombinedAndroidColorMatrix(
        filterType: FilterType,
        toneAdjustments: ToneAdjustments
    ): AndroidColorMatrix? {
        val hasFilter = filterType != FilterType.NONE
        val hasTones = !toneAdjustments.isDefault()
        if (!hasFilter && !hasTones) return null

        val matrix = AndroidColorMatrix()
        if (hasFilter) {
            val fMat = filterType.getAndroidColorMatrix()
            if (fMat != null) {
                matrix.set(fMat)
            }
        }

        if (hasTones) {
            // 1. Exposure (multiplicative scaling)
            val exp = toneAdjustments.exposure
            if (exp != 0f) {
                val factor = if (exp >= 0) 1f + (exp / 100f) * 1.25f else 1f / (1f + (-exp / 100f) * 1.25f)
                val expMat = AndroidColorMatrix(floatArrayOf(
                    factor, 0f, 0f, 0f, 0f,
                    0f, factor, 0f, 0f, 0f,
                    0f, 0f, factor, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
                matrix.postConcat(expMat)
            }

            // 2. Contrast
            val contrast = toneAdjustments.contrast
            if (contrast != 0f) {
                val scale = if (contrast >= 0) 1f + (contrast / 100f) * 1.5f else 1f + (contrast / 100f) * 0.7f
                val offset = 128f * (1f - scale)
                val contrastMat = AndroidColorMatrix(floatArrayOf(
                    scale, 0f, 0f, 0f, offset,
                    0f, scale, 0f, 0f, offset,
                    0f, 0f, scale, 0f, offset,
                    0f, 0f, 0f, 1f, 0f
                ))
                matrix.postConcat(contrastMat)
            }

            // 3. Brightness
            val brightness = toneAdjustments.brightness
            if (brightness != 0f) {
                val bOffset = (brightness / 100f) * 90f
                val brightMat = AndroidColorMatrix(floatArrayOf(
                    1f, 0f, 0f, 0f, bOffset,
                    0f, 1f, 0f, 0f, bOffset,
                    0f, 0f, 1f, 0f, bOffset,
                    0f, 0f, 0f, 1f, 0f
                ))
                matrix.postConcat(brightMat)
            }

            // 4. Highlights & Shadows
            val hl = toneAdjustments.highlights
            val sh = toneAdjustments.shadows
            if (hl != 0f || sh != 0f) {
                val hlScale = 1f + (hl / 100f) * 0.25f
                val shOffset = (sh / 100f) * 35f
                val hsMat = AndroidColorMatrix(floatArrayOf(
                    hlScale, 0f, 0f, 0f, shOffset,
                    0f, hlScale, 0f, 0f, shOffset,
                    0f, 0f, hlScale, 0f, shOffset,
                    0f, 0f, 0f, 1f, 0f
                ))
                matrix.postConcat(hsMat)
            }

            // 5. Saturation
            val sat = toneAdjustments.saturation
            if (sat != 0f) {
                val satFactor = if (sat >= 0) 1f + (sat / 100f) * 1.5f else (1f + (sat / 100f)).coerceAtLeast(0f)
                val satMat = AndroidColorMatrix().apply { setSaturation(satFactor) }
                matrix.postConcat(satMat)
            }

            // 6. Temperature (Warm vs Cool)
            val temp = toneAdjustments.temperature
            if (temp != 0f) {
                val t = temp / 100f
                val rScale = 1f + t * 0.22f
                val bScale = 1f - t * 0.22f
                val tempMat = AndroidColorMatrix(floatArrayOf(
                    rScale, 0f, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, bScale, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
                matrix.postConcat(tempMat)
            }

            // 7. Tint (Magenta vs Green)
            val tint = toneAdjustments.tint
            if (tint != 0f) {
                val tNorm = tint / 100f
                val gScale = 1f - tNorm * 0.2f
                val rbScale = 1f + tNorm * 0.12f
                val tintMat = AndroidColorMatrix(floatArrayOf(
                    rbScale, 0f, 0f, 0f, 0f,
                    0f, gScale, 0f, 0f, 0f,
                    0f, 0f, rbScale, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
                matrix.postConcat(tintMat)
            }
        }

        return matrix
    }

    fun getCombinedComposeColorMatrix(
        filterType: FilterType,
        toneAdjustments: ToneAdjustments
    ): ComposeColorMatrix? {
        val aMat = getCombinedAndroidColorMatrix(filterType, toneAdjustments) ?: return null
        return ComposeColorMatrix(aMat.array)
    }

    fun calculateAutoScaleFactor(
        fineAngleDegrees: Float,
        width: Float,
        height: Float
    ): Float {
        if (kotlin.math.abs(fineAngleDegrees) < 0.01f || width <= 0f || height <= 0f) return 1f
        val rad = Math.toRadians(kotlin.math.abs(fineAngleDegrees).toDouble())
        val aspect = width / height
        val maxAspect = kotlin.math.max(aspect, 1f / aspect)
        return (kotlin.math.cos(rad) + maxAspect * kotlin.math.sin(rad)).toFloat().coerceAtLeast(1f)
    }

    fun createCroppedBitmap(
        sourceBitmap: Bitmap,
        rotationAngle: Float,
        fineRotationAngle: Float = 0f,
        isFlippedHorizontally: Boolean = false,
        cropRectNormalized: RectF? = null
    ): Bitmap {
        val rawWidth = sourceBitmap.width
        val rawHeight = sourceBitmap.height

        val rot90 = (((rotationAngle) % 360f) + 360f) % 360f
        val is90or270 = rot90 == 90f || rot90 == 270f
        val orientedW = if (is90or270) rawHeight.toFloat() else rawWidth.toFloat()
        val orientedH = if (is90or270) rawWidth.toFloat() else rawHeight.toFloat()
        val autoScale = calculateAutoScaleFactor(fineRotationAngle, orientedW, orientedH)
        val totalRotation = (((rotationAngle + fineRotationAngle) % 360f) + 360f) % 360f

        val crop = cropRectNormalized ?: RectF(0f, 0f, 1f, 1f)
        val cropW = (crop.width() * orientedW).roundToInt().coerceIn(1, orientedW.roundToInt())
        val cropH = (crop.height() * orientedH).roundToInt().coerceIn(1, orientedH.roundToInt())

        val cropCenterOffsetX = -orientedW / 2f + crop.left * orientedW
        val cropCenterOffsetY = -orientedH / 2f + crop.top * orientedH

        val destBitmap = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(destBitmap)

        val matrix = Matrix().apply {
            postTranslate(-rawWidth / 2f, -rawHeight / 2f)
            if (autoScale != 1f) {
                postScale(autoScale, autoScale)
            }
            if (totalRotation != 0f) {
                postRotate(totalRotation)
            }
            if (isFlippedHorizontally) {
                postScale(-1f, 1f)
            }
            postTranslate(-cropCenterOffsetX, -cropCenterOffsetY)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(sourceBitmap, matrix, paint)
        return destBitmap
    }

    suspend fun saveEditedImage(
        context: Context,
        originalUri: Uri,
        originalName: String,
        rotationAngle: Float,
        cropRectNormalized: RectF?,
        filterType: FilterType,
        toneAdjustments: ToneAdjustments = ToneAdjustments(),
        strokes: List<DrawStroke> = emptyList(),
        textItems: List<TextItem> = emptyList(),
        isFlippedHorizontally: Boolean = false,
        fineRotationAngle: Float = 0f
    ): Uri? = withContext(Dispatchers.IO) {
        var sourceBitmap: Bitmap? = null
        var finalBitmap: Bitmap? = null
        try {
            // 1. Decode source bitmap with full resolution
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            sourceBitmap = context.contentResolver.openInputStream(originalUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            } ?: return@withContext null

            // 2. Compute combined orientation and user rotation
            val exifOrientation = getExifOrientation(context, originalUri)
            val totalRotation = (((exifOrientation + rotationAngle + fineRotationAngle) % 360f) + 360f) % 360f

            val rawWidth = sourceBitmap.width
            val rawHeight = sourceBitmap.height

            val rot90 = (((exifOrientation + rotationAngle) % 360f) + 360f) % 360f
            val is90or270 = ((rot90.toInt() % 180 + 180) % 180) != 0
            val orientedW = if (is90or270) rawHeight.toFloat() else rawWidth.toFloat()
            val orientedH = if (is90or270) rawWidth.toFloat() else rawHeight.toFloat()
            val autoScale = calculateAutoScaleFactor(fineRotationAngle, orientedW, orientedH)

            val crop = cropRectNormalized ?: RectF(0f, 0f, 1f, 1f)
            val isCropValid = crop.left > 0.0001f || crop.top > 0.0001f ||
                    crop.right < 0.9999f || crop.bottom < 0.9999f

            val cropW = (crop.width() * orientedW).roundToInt().coerceIn(1, orientedW.roundToInt())
            val cropH = (crop.height() * orientedH).roundToInt().coerceIn(1, orientedH.roundToInt())
            val cropWidth = cropW
            val cropHeight = cropH

            val cropCenterOffsetX = -orientedW / 2f + crop.left * orientedW
            val cropCenterOffsetY = -orientedH / 2f + crop.top * orientedH

            val androidColorMatrix = getCombinedAndroidColorMatrix(filterType, toneAdjustments)
            val hasOverlays = strokes.isNotEmpty() || textItems.isNotEmpty()
            val needsTransform = totalRotation != 0f || autoScale != 1f || isFlippedHorizontally || isCropValid || androidColorMatrix != null || hasOverlays

            if (!needsTransform) {
                finalBitmap = sourceBitmap
                sourceBitmap = null
            } else {
                // 3. Single-pass unified transformation pipeline: Rotation + Flip + Translation + Crop + ColorMatrix
                val destBitmap = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(destBitmap)

                val transformMatrix = Matrix().apply {
                    postTranslate(-rawWidth / 2f, -rawHeight / 2f)
                    if (autoScale != 1f) {
                        postScale(autoScale, autoScale)
                    }
                    if (totalRotation != 0f) {
                        postRotate(totalRotation)
                    }
                    if (isFlippedHorizontally) {
                        postScale(-1f, 1f)
                    }
                    postTranslate(-cropCenterOffsetX, -cropCenterOffsetY)
                }

                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                if (androidColorMatrix != null) {
                    paint.colorFilter = AndroidColorMatrixColorFilter(androidColorMatrix)
                }

                canvas.drawBitmap(sourceBitmap, transformMatrix, paint)

                // Immediately recycle sourceBitmap to free memory
                sourceBitmap.recycle()
                sourceBitmap = null

                // 4. Render Draw Strokes onto canvas if any
                if (strokes.isNotEmpty()) {
                    val scaleFactor = (cropWidth / 1000f).coerceAtLeast(1f)
                    for (stroke in strokes) {
                        if (stroke.points.size < 2) continue
                        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeCap = if (stroke.penType == PenType.MARKER) Paint.Cap.SQUARE else Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            strokeWidth = stroke.strokeWidth * scaleFactor
                            if (stroke.penType == PenType.ERASER) {
                                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                            } else {
                                val argb = stroke.color.toInt()
                                val baseAlpha = (argb ushr 24) and 0xFF
                                val finalAlpha = ((baseAlpha / 255f) * stroke.opacity * 255f).roundToInt().coerceIn(0, 255)
                                color = (argb and 0x00FFFFFF) or (finalAlpha shl 24)
                            }
                        }

                        val path = android.graphics.Path()
                        val p0 = stroke.points[0]
                        path.moveTo(p0.x * cropWidth, p0.y * cropHeight)
                        for (i in 1 until stroke.points.size) {
                            val p = stroke.points[i]
                            path.lineTo(p.x * cropWidth, p.y * cropHeight)
                        }
                        canvas.drawPath(path, strokePaint)
                    }
                }

                // 5. Render Text Overlays onto canvas if any
                if (textItems.isNotEmpty()) {
                    val textScaleFactor = (cropWidth / 400f).coerceAtLeast(1f)
                    for (item in textItems) {
                        if (item.text.isBlank()) continue
                        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = item.color.toInt()
                            textSize = item.fontSizeSp * textScaleFactor
                            typeface = if (item.isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            textAlign = when (item.textAlign) {
                                0 -> Paint.Align.LEFT
                                2 -> Paint.Align.RIGHT
                                else -> Paint.Align.CENTER
                            }
                        }

                        val posX = item.positionXNormalized * cropWidth
                        val posY = item.positionYNormalized * cropHeight

                        if (item.hasBackground) {
                            val textBounds = android.graphics.Rect()
                            textPaint.getTextBounds(item.text, 0, item.text.length, textBounds)
                            val padX = 16f * textScaleFactor
                            val padY = 8f * textScaleFactor
                            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.argb(160, 0, 0, 0)
                                style = Paint.Style.FILL
                            }
                            val bgRect = RectF(
                                posX - (textBounds.width() / 2f) - padX,
                                posY - textBounds.height() - padY,
                                posX + (textBounds.width() / 2f) + padX,
                                posY + padY
                            )
                            canvas.drawRoundRect(bgRect, 12f * textScaleFactor, 12f * textScaleFactor, bgPaint)
                        }

                        canvas.drawText(item.text, posX, posY, textPaint)
                    }
                }

                finalBitmap = destBitmap
            }

            // 6. Save to MediaStore
            val baseName = originalName.substringBeforeLast(".")
            val newFileName = "${baseName}_edited_${System.currentTimeMillis()}.jpg"

            val nowMs = System.currentTimeMillis()
            val nowSec = nowMs / 1000L
            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, newFileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_ADDED, nowSec)
                put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Gallery")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resultUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)

            if (resultUri != null) {
                context.contentResolver.openOutputStream(resultUri)?.use { outputStream ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(resultUri, contentValues, null, null)
                }

                try {
                    var filePath: String? = null
                    context.contentResolver.query(resultUri, arrayOf(MediaStore.Images.Media.DATA), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                            if (dataIdx != -1) {
                                filePath = cursor.getString(dataIdx)
                            }
                        }
                    }
                    if (!filePath.isNullOrBlank()) {
                        android.media.MediaScannerConnection.scanFile(
                            context.applicationContext,
                            arrayOf(filePath),
                            arrayOf("image/jpeg"),
                            null
                        )
                    }
                } catch (_: Exception) {}
            }

            resultUri
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            try {
                sourceBitmap?.recycle()
            } catch (_: Exception) {}
            try {
                finalBitmap?.recycle()
            } catch (_: Exception) {}
        }
    }
}
