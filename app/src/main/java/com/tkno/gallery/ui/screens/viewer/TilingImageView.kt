package com.tkno.gallery.ui.screens.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.exifinterface.media.ExifInterface
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import com.tkno.gallery.util.MemoryManager
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Tile descriptor for 4K / 8K / 16K region subsampling
 */
private data class TileKey(
    val col: Int,
    val row: Int,
    val sampleSize: Int
)

/**
 * Decoded Tile entity with cached ImageBitmap and display-space bounds
 */
private class Tile(
    val key: TileKey,
    val rect: Rect,
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap = bitmap.asImageBitmap()
)

private data class TileGridRange(
    val startCol: Int,
    val endCol: Int,
    val startRow: Int,
    val endRow: Int,
    val sampleSize: Int
)

/**
 * Full EXIF orientation descriptor covering all 8 EXIF orientation cases
 */
private data class ExifTransform(
    val rawOrientation: Int = ExifInterface.ORIENTATION_NORMAL
) {
    val swapsDimensions: Boolean
        get() = rawOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            rawOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            rawOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            rawOrientation == ExifInterface.ORIENTATION_TRANSVERSE

    val isIdentity: Boolean
        get() = rawOrientation == ExifInterface.ORIENTATION_NORMAL ||
            rawOrientation == ExifInterface.ORIENTATION_UNDEFINED

    fun toMatrix(): Matrix = Matrix().apply {
        when (rawOrientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postScale(-1f, 1f)
                postRotate(270f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postScale(-1f, 1f)
                postRotate(90f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        }
    }

    /**
     * Maps a rect in display coordinate space back to raw BitmapRegionDecoder space
     */
    fun mapDisplayRectToRaw(rect: Rect, rawW: Int, rawH: Int): Rect {
        return when (rawOrientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Rect(
                rawW - rect.right,
                rect.top,
                rawW - rect.left,
                rect.bottom
            )
            ExifInterface.ORIENTATION_ROTATE_180 -> Rect(
                rawW - rect.right,
                rawH - rect.bottom,
                rawW - rect.left,
                rawH - rect.top
            )
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> Rect(
                rect.left,
                rawH - rect.bottom,
                rect.right,
                rawH - rect.top
            )
            ExifInterface.ORIENTATION_ROTATE_90 -> Rect(
                rect.top,
                rawH - rect.right,
                rect.bottom,
                rawH - rect.left
            )
            ExifInterface.ORIENTATION_ROTATE_270 -> Rect(
                rawW - rect.bottom,
                rect.left,
                rawW - rect.top,
                rect.right
            )
            ExifInterface.ORIENTATION_TRANSPOSE -> Rect(
                rect.top,
                rect.left,
                rect.bottom,
                rect.right
            )
            ExifInterface.ORIENTATION_TRANSVERSE -> Rect(
                rawW - rect.bottom,
                rawH - rect.right,
                rawW - rect.top,
                rawH - rect.left
            )
            else -> Rect(rect.left, rect.top, rect.right, rect.bottom)
        }
    }
}

private const val TILE_SIZE = 512
private const val MAX_TILE_CACHE_BYTES = 32 * 1024 * 1024 // 32 MB byte-budgeted cache per active page

/**
 * Ultra-High-Performance Progressive & Subsampling Tiling Image Engine:
 *
 * 1. True 0ms Memory Bridge: Uses a 384px Coil request that hits MediaStoreThumbnailFetcher L1 cache
 *    with zero redundant full-screen decoding.
 * 2. Header Probe & Full EXIF Support: Reads dimensions and all 8 EXIF orientations (rotation + flip) in < 1ms.
 * 3. Memory-Safe ARGB_8888 Base Preview: Crisp 32-bit color (no RGB_565 banding), capped safely by both GPU
 *    texture limits and device RAM pixel budget.
 * 4. True Pyramid Subsampling Tile Engine: Scales tile region size by `sampleSize` (`TILE_SIZE * sampleSize`)
 *    so 8K/16K images never explode into hundreds of tiny tiles or thrash the LRU cache.
 * 5. Thread-Safe Lifecycle: Synchronizes `BitmapRegionDecoder` access and recycling, checks coroutine
 *    cancellation after blocking I/O, closes fallback streams, and lets GC safely reclaim displayed bitmaps.
 * 6. Synchronous 120Hz Gestures: Uses Float state for zero-allocation drag/pinch updates, focal-safe zoom
 *    clamping, real tile-decode debouncing, and smooth Animatable transitions for double-tap / reset.
 * 7. Interactive GIF Player: Pauses on first frame with an animated centered GIF badge (pulse + rotating
 *    arc motion indicators); tap to play/pause while retaining full zoom/pan support.
 */
@Composable
fun TilingImageView(
    imageUri: Uri,
    modifier: Modifier = Modifier,
    mimeType: String? = null,
    fileName: String = "",
    isCurrentPage: Boolean = true,
    showControls: Boolean = true,
    resetZoomTrigger: Int = 0,
    onTap: () -> Unit = {},
    onSwipeUp: () -> Unit = {},
    onScaleChanged: (Float) -> Unit = {},
    onZoomStateChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Synchronous float states for zero-allocation 120Hz gesture updates
    var currentScale by remember(imageUri) { mutableFloatStateOf(1f) }
    var currentOffsetX by remember(imageUri) { mutableFloatStateOf(0f) }
    var currentOffsetY by remember(imageUri) { mutableFloatStateOf(0f) }
    val currentOffset = Offset(currentOffsetX, currentOffsetY)

    // Keep container size accessible inside pointerInput without restarting it
    var containerSize by remember { mutableStateOf(Size.Zero) }
    val latestContainerSize by rememberUpdatedState(containerSize)

    var imageWidth by remember(imageUri) { mutableIntStateOf(0) }
    var imageHeight by remember(imageUri) { mutableIntStateOf(0) }
    val latestImageWidth by rememberUpdatedState(imageWidth)
    val latestImageHeight by rememberUpdatedState(imageHeight)

    var activeAnimationJob by remember(imageUri) { mutableStateOf<Job?>(null) }
    var singleTapJob by remember(imageUri) { mutableStateOf<Job?>(null) }
    var lastTapTime by remember(imageUri) { mutableLongStateOf(0L) }
    var lastTapPosition by remember(imageUri) { mutableStateOf(Offset.Zero) }

    fun animateTransformTo(targetScale: Float, targetOffset: Offset, durationMs: Int) {
        activeAnimationJob?.cancel()
        val startScale = currentScale
        val startX = currentOffsetX
        val startY = currentOffsetY
        activeAnimationJob = coroutineScope.launch {
            val progress = Animatable(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
            ) {
                val t = value
                currentScale = startScale + (targetScale - startScale) * t
                currentOffsetX = startX + (targetOffset.x - startX) * t
                currentOffsetY = startY + (targetOffset.y - startY) * t
            }
            onZoomStateChanged(targetScale > 1.05f)
        }
    }

    LaunchedEffect(resetZoomTrigger) {
        if (resetZoomTrigger > 0 && isCurrentPage) {
            onZoomStateChanged(false)
            animateTransformTo(1f, Offset.Zero, 250)
        }
    }

    LaunchedEffect(imageUri) {
        activeAnimationJob?.cancel()
        singleTapJob?.cancel()
        currentScale = 1f
        currentOffsetX = 0f
        currentOffsetY = 0f
        onZoomStateChanged(false)
    }

    LaunchedEffect(currentScale) {
        onScaleChanged(currentScale)
    }

    // Identify GIF and SVG formats accurately using mimeType, fileName, and URI
    val isGif = remember(mimeType, fileName, imageUri) {
        val mime = mimeType?.lowercase() ?: ""
        val name = fileName.lowercase()
        val uriStr = imageUri.toString().lowercase()
        mime == "image/gif" || mime.contains("gif") || name.endsWith(".gif") || uriStr.endsWith(".gif")
    }

    val isSvg = remember(mimeType, fileName, imageUri) {
        val mime = mimeType?.lowercase() ?: ""
        val name = fileName.lowercase()
        val uriStr = imageUri.toString().lowercase()
        mime.contains("svg") || name.endsWith(".svg") || uriStr.endsWith(".svg")
    }

    // 1. True 0ms Memory Bridge Request (384px matches MediaStoreThumbnailFetcher L1 cache tier)
    val thumbnailRequest = remember(imageUri) {
        ImageRequest.Builder(context)
            .data(imageUri)
            .size(384, 384)
            .precision(Precision.INEXACT)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    // Full-size Coil request used for SVGs, animated GIF playback, and unsupported-format fallback
    val fullMediaRequest = remember(imageUri) {
        ImageRequest.Builder(context)
            .data(imageUri)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    // GIF playback state (paused on first frame by default with centered animated GIF badge)
    var isGifPlaying by remember(imageUri) { mutableStateOf(false) }
    var gifFirstFrame by remember(imageUri) { mutableStateOf<Bitmap?>(null) }

    var baseBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var baseDecodeFailed by remember(imageUri) { mutableStateOf(false) }
    var exifTransform by remember(imageUri) { mutableStateOf(ExifTransform()) }

    val baseImageBitmap = remember(baseBitmap) {
        baseBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val gifFirstFrameImageBitmap = remember(gifFirstFrame) {
        gifFirstFrame?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    // Synchronized holder for native BitmapRegionDecoder and ParcelFileDescriptor
    val decoderHolder = remember(imageUri) {
        object {
            val lock = Any()
            var decoder: BitmapRegionDecoder? = null
            var pfd: ParcelFileDescriptor? = null

            @Volatile
            var disposed: Boolean = false

            fun closeAndRecycle() {
                synchronized(lock) {
                    try {
                        decoder?.recycle()
                    } catch (_: Throwable) {}
                    decoder = null
                    try {
                        pfd?.close()
                    } catch (_: Throwable) {}
                    pfd = null
                }
            }
        }
    }
    var hasRegionDecoder by remember(imageUri) { mutableStateOf(false) }

    val displayMetrics = remember(context) { context.resources.displayMetrics }
    val screenMaxDim = remember(displayMetrics) { max(displayMetrics.widthPixels, displayMetrics.heightPixels) }
    val memoryProfile = remember(context) { MemoryManager.getMemoryProfile(context) }

    // Safe pixel & texture-size budget for ARGB_8888 baseBitmap based on device RAM tier
    val isLowRamDevice = memoryProfile.totalDeviceRamGb <= 3.5 ||
        Runtime.getRuntime().maxMemory() < 256L * 1024L * 1024L
    val maxSafeBaseDim = if (isLowRamDevice) 2048 else 4096
    val maxBasePixels = if (isLowRamDevice) 4_000_000L else 9_200_000L

    // 2a. Load lightweight static first frame for GIFs so they pause cleanly until tapped
    LaunchedEffect(imageUri, isGif) {
        if (!isGif) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(imageUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }

                val rawW = bounds.outWidth
                val rawH = bounds.outHeight
                if (rawW > 0 && rawH > 0) {
                    val maxDim = max(rawW, rawH)
                    var sampleSize = 1
                    while (maxDim / sampleSize > maxSafeBaseDim && sampleSize < 32) {
                        sampleSize *= 2
                    }

                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val frame = context.contentResolver.openInputStream(imageUri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    }
                    if (isActive && frame != null) {
                        imageWidth = rawW
                        imageHeight = rawH
                        gifFirstFrame = frame
                    }
                }
            } catch (_: Throwable) {
                // Keep Coil thumbnail fallback if first-frame decode fails
            }
        }
    }

    // 2b. Load ARGB_8888 Base Preview Bitmap for regular / 4K / 8K / 16K photos
    LaunchedEffect(imageUri, isGif, isSvg) {
        if (isGif || isSvg) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            try {
                val transform = getExifTransform(context, imageUri)
                if (!isActive) return@withContext

                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(imageUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)
                }
                if (!isActive) return@withContext

                val rawW = options.outWidth
                val rawH = options.outHeight

                if (rawW > 0 && rawH > 0) {
                    val dispW = if (transform.swapsDimensions) rawH else rawW
                    val dispH = if (transform.swapsDimensions) rawW else rawH

                    val maxDim = max(rawW, rawH)
                    val targetDim = minOf(maxOf(screenMaxDim, 2048), maxSafeBaseDim)
                    var sampleSize = 1

                    // 1. Ensure bitmap stays within GPU texture dimension limit and pixel RAM budget
                    while (sampleSize < 64) {
                        val outW = max(1, rawW / sampleSize)
                        val outH = max(1, rawH / sampleSize)
                        val outPixels = outW.toLong() * outH.toLong()
                        if (max(outW, outH) <= maxSafeBaseDim && outPixels <= maxBasePixels) {
                            break
                        }
                        sampleSize *= 2
                    }

                    // 2. Further downsample if still unnecessarily larger than target screen dimension
                    while (maxDim / (sampleSize * 2) >= targetDim && sampleSize < 64) {
                        sampleSize *= 2
                    }

                    val decodeOptions = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888 // Full 32-bit color, no banding
                    }

                    var loadedBmp = context.contentResolver.openInputStream(imageUri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOptions)
                    }

                    if (!isActive) return@withContext

                    if (loadedBmp != null && !transform.isIdentity) {
                        val matrix = transform.toMatrix()
                        val transformed = Bitmap.createBitmap(
                            loadedBmp, 0, 0, loadedBmp.width, loadedBmp.height, matrix, true
                        )
                        if (transformed != loadedBmp) {
                            loadedBmp.recycle()
                            loadedBmp = transformed
                        }
                    }

                    if (!isActive) return@withContext

                    if (loadedBmp != null) {
                        exifTransform = transform
                        imageWidth = dispW
                        imageHeight = dispH
                        baseBitmap = loadedBmp
                    } else {
                        baseDecodeFailed = true
                    }
                } else {
                    baseDecodeFailed = true
                }
            } catch (_: Throwable) {
                if (isActive) {
                    baseDecodeFailed = true
                }
            }
        }
    }

    // 2c. Lazily initialize BitmapRegionDecoder ONLY for the currently active page
    //     to avoid keeping multiple open file descriptors & native decoders while swiping.
    LaunchedEffect(imageUri, isCurrentPage, isGif, isSvg, imageWidth, imageHeight) {
        if (isGif || isSvg || !isCurrentPage || (imageWidth <= 1200 && imageHeight <= 1200)) {
            if (hasRegionDecoder) {
                hasRegionDecoder = false
                withContext(Dispatchers.IO) {
                    decoderHolder.closeAndRecycle()
                }
            }
            return@LaunchedEffect
        }

        if (hasRegionDecoder) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            if (!isActive || decoderHolder.disposed) return@withContext
            var openedPfd: ParcelFileDescriptor? = null
            var createdDecoder: BitmapRegionDecoder? = null
            try {
                openedPfd = context.contentResolver.openFileDescriptor(imageUri, "r")
                if (openedPfd != null) {
                    createdDecoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        BitmapRegionDecoder.newInstance(openedPfd)
                    } else {
                        @Suppress("DEPRECATION")
                        BitmapRegionDecoder.newInstance(openedPfd.fileDescriptor, false)
                    }
                } else {
                    context.contentResolver.openInputStream(imageUri)?.use { streamForDecoder ->
                        createdDecoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            BitmapRegionDecoder.newInstance(streamForDecoder)
                        } else {
                            @Suppress("DEPRECATION")
                            BitmapRegionDecoder.newInstance(streamForDecoder, false)
                        }
                    }
                }

                if (!isActive || decoderHolder.disposed) {
                    try { createdDecoder?.recycle() } catch (_: Throwable) {}
                    try { openedPfd?.close() } catch (_: Throwable) {}
                    return@withContext
                }

                val decoderSnapshot = createdDecoder
                if (decoderSnapshot != null) {
                    synchronized(decoderHolder.lock) {
                        if (decoderHolder.disposed) {
                            try { decoderSnapshot.recycle() } catch (_: Throwable) {}
                            try { openedPfd?.close() } catch (_: Throwable) {}
                            return@withContext
                        }
                        decoderHolder.pfd = openedPfd
                        decoderHolder.decoder = decoderSnapshot
                    }
                    hasRegionDecoder = true
                } else {
                    try { openedPfd?.close() } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {
                try { createdDecoder?.recycle() } catch (_: Throwable) {}
                try { openedPfd?.close() } catch (_: Throwable) {}
            }
        }
    }

    // 3. Byte-budgeted Tile Cache & Visible Tile State
    val tileCache = remember(imageUri) {
        object : LruCache<TileKey, Tile>(MAX_TILE_CACHE_BYTES) {
            override fun sizeOf(key: TileKey, value: Tile): Int = value.bitmap.byteCount
        }
    }

    var visibleTiles by remember(imageUri) { mutableStateOf<List<Tile>>(emptyList()) }
    var currentGridRange by remember(imageUri) { mutableStateOf<TileGridRange?>(null) }
    var tileDecoderJob by remember(imageUri) { mutableStateOf<Job?>(null) }

    // Safe cleanup: synchronize decoder recycle & fd close; let GC safely reclaim any in-flight bitmaps
    DisposableEffect(imageUri) {
        onDispose {
            decoderHolder.disposed = true
            tileDecoderJob?.cancel()
            activeAnimationJob?.cancel()
            singleTapJob?.cancel()
            visibleTiles = emptyList()
            tileCache.evictAll()
            decoderHolder.closeAndRecycle()
            baseBitmap = null
            gifFirstFrame = null
        }
    }

    // Reset GIF pause state, zoom, and decoded tiles when page leaves viewport
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            if (isGif) {
                isGifPlaying = false
            }
            activeAnimationJob?.cancel()
            currentScale = 1f
            currentOffsetX = 0f
            currentOffsetY = 0f
            tileDecoderJob?.cancel()
            visibleTiles = emptyList()
            currentGridRange = null
            tileCache.evictAll()
        }
    }

    // Dedicated single-thread dispatcher matching BitmapRegionDecoder's synchronized native access
    val tileDispatcher = remember { Dispatchers.IO.limitedParallelism(1) }

    // 4. Update Visible Tiles on Zoom/Pan with Scaled Tile Regions & Real Debouncing
    LaunchedEffect(
        currentScale,
        currentOffsetX,
        currentOffsetY,
        containerSize,
        imageWidth,
        imageHeight,
        hasRegionDecoder,
        isCurrentPage
    ) {
        if (!isCurrentPage || !hasRegionDecoder || currentScale <= 1.15f ||
            imageWidth <= 0 || imageHeight <= 0 || containerSize.width <= 0f || containerSize.height <= 0f
        ) {
            if (visibleTiles.isNotEmpty()) {
                visibleTiles = emptyList()
            }
            currentGridRange = null
            tileDecoderJob?.cancel()
            return@LaunchedEffect
        }

        val viewW = containerSize.width
        val viewH = containerSize.height
        val imgW = imageWidth.toFloat()
        val imgH = imageHeight.toFloat()

        val baseScale = minOf(viewW / imgW, viewH / imgH)
        val effectiveScale = baseScale * currentScale

        // Optimal sample size based on screen effective scale
        val targetSampleSize = calculateTileSampleSize(effectiveScale)

        // Pyramid-scaled tile size in original image coordinates so every decoded tile is ~512x512 px.
        // Prevents 8K/16K images from exploding into hundreds of tiny tiles at low zoom.
        val regionTileSize = TILE_SIZE * targetSampleSize

        val centerX = viewW / 2f + currentOffsetX
        val centerY = viewH / 2f + currentOffsetY

        val origLeft = ((0f - centerX) / effectiveScale + imgW / 2f).coerceIn(0f, imgW)
        val origTop = ((0f - centerY) / effectiveScale + imgH / 2f).coerceIn(0f, imgH)
        val origRight = ((viewW - centerX) / effectiveScale + imgW / 2f).coerceIn(0f, imgW)
        val origBottom = ((viewH - centerY) / effectiveScale + imgH / 2f).coerceIn(0f, imgH)

        val rawCols = ceil(imgW / regionTileSize).toInt().coerceAtLeast(1)
        val rawRows = ceil(imgH / regionTileSize).toInt().coerceAtLeast(1)

        val startCol = (origLeft / regionTileSize).toInt().coerceIn(0, rawCols - 1)
        val endCol = (origRight / regionTileSize).toInt().coerceIn(0, rawCols - 1)
        val startRow = (origTop / regionTileSize).toInt().coerceIn(0, rawRows - 1)
        val endRow = (origBottom / regionTileSize).toInt().coerceIn(0, rawRows - 1)

        val newRange = TileGridRange(startCol, endCol, startRow, endRow, targetSampleSize)

        // If grid hasn't changed and decode job is already active, avoid restarting it
        if (newRange == currentGridRange && tileDecoderJob?.isActive == true) {
            return@LaunchedEffect
        }
        currentGridRange = newRange

        // 1. Immediately serve already-cached tiles (0ms)
        val cachedTiles = mutableListOf<Tile>()
        val missingKeys = mutableListOf<Pair<TileKey, Rect>>()

        for (col in startCol..endCol) {
            for (row in startRow..endRow) {
                val key = TileKey(col, row, targetSampleSize)
                val cached = tileCache.get(key)
                val left = col * regionTileSize
                val top = row * regionTileSize
                val right = min(left + regionTileSize, imageWidth)
                val bottom = min(top + regionTileSize, imageHeight)
                val rect = Rect(left, top, right, bottom)

                if (cached != null && !cached.bitmap.isRecycled) {
                    cachedTiles.add(cached)
                } else if (rect.width() > 0 && rect.height() > 0) {
                    missingKeys.add(Pair(key, rect))
                }
            }
        }

        if (cachedTiles.isNotEmpty()) {
            visibleTiles = cachedTiles
        }

        if (missingKeys.isEmpty()) {
            return@LaunchedEffect
        }

        // 2. Real debounce before launching region decode during rapid pinch/pan gestures
        delay(32L)
        if (!isActive) return@LaunchedEffect

        tileDecoderJob?.cancel()
        val transformSnapshot = exifTransform
        tileDecoderJob = coroutineScope.launch(tileDispatcher) {
            val progressiveList = cachedTiles.toMutableList()
            for ((key, rect) in missingKeys) {
                ensureActive()
                val tileBmp = decodeRegionTile(
                    lock = decoderHolder.lock,
                    decoderProvider = { decoderHolder.decoder },
                    rect = rect,
                    sampleSize = targetSampleSize,
                    transform = transformSnapshot
                )
                if (tileBmp != null && isActive) {
                    val tile = Tile(key, rect, tileBmp)
                    tileCache.put(key, tile)
                    progressiveList.add(tile)
                    val snapshot = progressiveList.toList()
                    withContext(Dispatchers.Main) {
                        if (!decoderHolder.disposed) {
                            visibleTiles = snapshot
                        }
                    }
                }
            }
        }
    }

    val gestureModifier = Modifier.pointerInput(imageUri) {
        val touchSlop = viewConfiguration.touchSlop
        val maxTapDistance = touchSlop.coerceAtLeast(24f)

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            activeAnimationJob?.cancel()

            val downTime = System.currentTimeMillis()
            val downPos = down.position
            var totalPan = Offset.Zero
            var hasMultiTouch = false
            var isDragging = false
            var isVerticalSwipe = false
            var totalDeltaY = 0f

            var gestureScale = currentScale
            var gestureOffsetX = currentOffsetX
            var gestureOffsetY = currentOffsetY

            do {
                val event = awaitPointerEvent()
                val pointerCount = event.changes.size
                val cSize = latestContainerSize
                val bmpW = if (latestImageWidth > 0) latestImageWidth.toFloat() else cSize.width
                val bmpH = if (latestImageHeight > 0) latestImageHeight.toFloat() else cSize.height
                val baseScale = if (cSize.width > 0f && cSize.height > 0f && bmpW > 0f && bmpH > 0f) {
                    minOf(cSize.width / bmpW, cSize.height / bmpH)
                } else 1f
                // Allow zooming past 100% native pixels even on 16K images (capped safely at 30x)
                val maxZoom = max(15f, (1f / baseScale) * 2f).coerceAtMost(30f)

                if (pointerCount >= 2) {
                    hasMultiTouch = true
                    val zoomChange = event.calculateZoom()
                    val panChange = event.calculatePan()
                    val centroid = event.calculateCentroid(useCurrent = false)

                    event.changes.forEach { it.consume() }

                    if (zoomChange != 1f || panChange != Offset.Zero) {
                        val newScale = (gestureScale * zoomChange).coerceIn(1f, maxZoom)
                        val effectiveZoomChange = if (gestureScale > 0f) newScale / gestureScale else 1f

                        val center = Offset(cSize.width / 2f, cSize.height / 2f)
                        val oldOffset = Offset(gestureOffsetX, gestureOffsetY)

                        // Focal-safe pinch tracking using the clamped effective zoom ratio
                        val newOffsetRaw = oldOffset + panChange +
                            (center + oldOffset - centroid) * (effectiveZoomChange - 1f)

                        val clampedOffset = clampOffset(
                            currentOffset = if (newScale > 1f) newOffsetRaw else Offset.Zero,
                            currentScale = newScale,
                            viewWidth = cSize.width,
                            viewHeight = cSize.height,
                            bitmapWidth = bmpW,
                            bitmapHeight = bmpH
                        )

                        gestureScale = newScale
                        gestureOffsetX = clampedOffset.x
                        gestureOffsetY = clampedOffset.y

                        // Synchronous state update — zero coroutine allocations per touch event
                        currentScale = newScale
                        currentOffsetX = clampedOffset.x
                        currentOffsetY = clampedOffset.y
                    }
                } else if (pointerCount == 1) {
                    val panChange = event.calculatePan()
                    totalPan += panChange

                    if (totalPan.getDistance() > maxTapDistance) {
                        isDragging = true
                    }

                    if (gestureScale > 1.05f) {
                        if (panChange != Offset.Zero) {
                            event.changes.forEach { it.consume() }

                            val oldOffset = Offset(gestureOffsetX, gestureOffsetY)
                            val newOffsetRaw = oldOffset + panChange

                            val clampedOffset = clampOffset(
                                currentOffset = newOffsetRaw,
                                currentScale = gestureScale,
                                viewWidth = cSize.width,
                                viewHeight = cSize.height,
                                bitmapWidth = bmpW,
                                bitmapHeight = bmpH
                            )

                            gestureOffsetX = clampedOffset.x
                            gestureOffsetY = clampedOffset.y

                            currentOffsetX = clampedOffset.x
                            currentOffsetY = clampedOffset.y
                        }
                    } else {
                        val absX = abs(totalPan.x)
                        val absY = abs(totalPan.y)

                        if (!isVerticalSwipe && absY > 16f && absY > absX * 1.3f) {
                            isVerticalSwipe = true
                        }

                        if (isVerticalSwipe) {
                            totalDeltaY += panChange.y
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            } while (event.changes.any { it.pressed })

            val duration = System.currentTimeMillis() - downTime
            val totalMovement = totalPan.getDistance()

            if (isVerticalSwipe && totalDeltaY < -60f) {
                onSwipeUp()
            } else if (hasMultiTouch) {
                if (gestureScale < 1.05f) {
                    onZoomStateChanged(false)
                    animateTransformTo(1f, Offset.Zero, 200)
                } else {
                    onZoomStateChanged(true)
                }
            } else if (isDragging) {
                onZoomStateChanged(gestureScale > 1.05f)
            } else if (duration < 320 && totalMovement <= maxTapDistance) {
                val now = System.currentTimeMillis()
                if (now - lastTapTime < 320 && (downPos - lastTapPosition).getDistance() < maxTapDistance * 2.5f) {
                    lastTapTime = 0L
                    singleTapJob?.cancel()

                    val cSize = latestContainerSize
                    val targetScale = if (currentScale > 1.05f) 1f else 3.5f
                    val bmpW = if (latestImageWidth > 0) latestImageWidth.toFloat() else cSize.width
                    val bmpH = if (latestImageHeight > 0) latestImageHeight.toFloat() else cSize.height
                    val center = Offset(cSize.width / 2f, cSize.height / 2f)
                    val tapDelta = center - downPos
                    val targetOffsetRaw = tapDelta * (targetScale - 1f)

                    val targetOffset = clampOffset(
                        currentOffset = if (targetScale > 1f) targetOffsetRaw else Offset.Zero,
                        currentScale = targetScale,
                        viewWidth = cSize.width,
                        viewHeight = cSize.height,
                        bitmapWidth = bmpW,
                        bitmapHeight = bmpH
                    )

                    animateTransformTo(targetScale, targetOffset, 280)
                } else {
                    lastTapTime = now
                    lastTapPosition = downPos
                    singleTapJob?.cancel()
                    singleTapJob = coroutineScope.launch {
                        delay(220L)
                        onTap()
                    }
                }
            }
        }
    }

    when {
        isGif -> {
            // Interactive GIF Viewer: Paused on first frame with centered animated GIF badge;
            // tap center badge to play/pause, tap anywhere else to toggle viewer bars.
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        containerSize = coordinates.size.toSize()
                    }
                    .then(gestureModifier),
                contentAlignment = Alignment.Center
            ) {
                // First-frame static layer (0ms Coil thumbnail underneath while first frame decodes)
                if (!isGifPlaying) {
                    if (gifFirstFrameImageBitmap != null) {
                        Image(
                            bitmap = gifFirstFrameImageBitmap,
                            contentDescription = "GIF preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = currentScale
                                    scaleY = currentScale
                                    translationX = currentOffset.x
                                    translationY = currentOffset.y
                                }
                        )
                    } else {
                        AsyncImage(
                            model = thumbnailRequest,
                            contentDescription = "GIF preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = currentScale
                                    scaleY = currentScale
                                    translationX = currentOffset.x
                                    translationY = currentOffset.y
                                }
                        )
                    }
                } else {
                    // Keep first frame underneath briefly so there's zero flash when animation loads
                    if (gifFirstFrameImageBitmap != null) {
                        Image(
                            bitmap = gifFirstFrameImageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = currentScale
                                    scaleY = currentScale
                                    translationX = currentOffset.x
                                    translationY = currentOffset.y
                                }
                        )
                    }
                    AsyncImage(
                        model = fullMediaRequest,
                        contentDescription = "Animated GIF",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = currentScale
                                scaleY = currentScale
                                translationX = currentOffset.x
                                translationY = currentOffset.y
                            }
                    )
                }

                // Centered animated GIF play badge (when paused)
                AnimatedVisibility(
                    visible = !isGifPlaying,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.85f),
                    exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.85f)
                ) {
                    GifCenterPlayBadge(
                        onClick = { isGifPlaying = true }
                    )
                }

                // Compact centered pause control (when playing and viewer bars are visible)
                AnimatedVisibility(
                    visible = isGifPlaying && showControls,
                    enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.85f),
                    exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.85f)
                ) {
                    GifCenterPauseBadge(
                        onClick = { isGifPlaying = false }
                    )
                }
            }
        }

        isSvg -> {
            // Dedicated Smooth GraphicsLayer Pipeline for Vector SVGs
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        containerSize = coordinates.size.toSize()
                    }
                    .then(gestureModifier),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = fullMediaRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = currentScale
                            scaleY = currentScale
                            translationX = currentOffset.x
                            translationY = currentOffset.y
                        }
                )
            }
        }

        else -> {
            // Full High-Performance Subsampling Tiling Engine for Standard / 4K / 8K / 16K Images
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        containerSize = coordinates.size.toSize()
                    }
                    .then(gestureModifier),
                contentAlignment = Alignment.Center
            ) {
                val baseBmp = baseBitmap
                val baseImg = baseImageBitmap
                val showBaseCanvas = baseBmp != null && baseImg != null && !baseBmp.isRecycled

                if (!showBaseCanvas) {
                    // Instant 0ms L1 Thumbnail Bridge while ARGB_8888 baseBitmap loads,
                    // or full-size Coil fallback if BitmapFactory cannot decode the format (e.g. exotic AVIF/RAW).
                    AsyncImage(
                        model = if (baseDecodeFailed) fullMediaRequest else thumbnailRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = currentScale
                                scaleY = currentScale
                                translationX = currentOffset.x
                                translationY = currentOffset.y
                            }
                    )
                } else {
                    // Unified Canvas for BOTH 1x and deep zoom — eliminates color/contrast jump when zooming!
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val canvasWidth = size.width
                        val canvasHeight = size.height
                        if (baseBmp.isRecycled) return@Canvas

                        val fullW = if (imageWidth > 0) imageWidth.toFloat() else baseBmp.width.toFloat()
                        val fullH = if (imageHeight > 0) imageHeight.toFloat() else baseBmp.height.toFloat()

                        val baseScale = minOf(canvasWidth / fullW, canvasHeight / fullH)
                        val dx = (canvasWidth - fullW * baseScale) / 2f
                        val dy = (canvasHeight - fullH * baseScale) / 2f

                        translate(left = currentOffset.x, top = currentOffset.y) {
                            scale(scale = currentScale, pivot = center) {
                                translate(left = dx, top = dy) {
                                    // 1. Draw crisp ARGB_8888 Base Preview Layer
                                    val baseScaleX = (fullW * baseScale) / baseBmp.width.toFloat()
                                    val baseScaleY = (fullH * baseScale) / baseBmp.height.toFloat()
                                    scale(scaleX = baseScaleX, scaleY = baseScaleY, pivot = Offset.Zero) {
                                        drawImage(image = baseImg)
                                    }

                                    // 2. Draw Pyramid-Subsampled High-Resolution Region Tiles on zoom
                                    if (currentScale > 1.15f) {
                                        for (tile in visibleTiles) {
                                            val tileBmp = tile.bitmap
                                            if (!tileBmp.isRecycled) {
                                                val tileX = tile.rect.left * baseScale
                                                val tileY = tile.rect.top * baseScale
                                                val tileW = tile.rect.width() * baseScale
                                                val tileH = tile.rect.height() * baseScale

                                                translate(left = tileX, top = tileY) {
                                                    scale(
                                                        scaleX = tileW / tileBmp.width.toFloat(),
                                                        scaleY = tileH / tileBmp.height.toFloat(),
                                                        pivot = Offset.Zero
                                                    ) {
                                                        drawImage(image = tile.imageBitmap)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Centered GIF play badge with two distinct animation indicators:
 * 1. Soft pulsing outer ring
 * 2. Smoothly rotating double arc ring
 * Tapping starts the GIF animation.
 */
@Composable
private fun GifCenterPlayBadge(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "gifBadgeMotion")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gifPulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gifPulseAlpha"
    )
    val arcRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gifArcRotation"
    )

    Box(
        modifier = modifier
            .size(96.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Animation indicator 1: Pulsing outer ring
        Box(
            modifier = Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                    alpha = pulseAlpha
                }
                .border(width = 2.dp, color = Color.White, shape = CircleShape)
        )

        // Animation indicator 2: Rotating dual motion arcs
        Canvas(
            modifier = Modifier
                .size(82.dp)
                .graphicsLayer { rotationZ = arcRotation }
        ) {
            val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = Color.White.copy(alpha = 0.9f),
                startAngle = 0f,
                sweepAngle = 70f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = Color.White.copy(alpha = 0.9f),
                startAngle = 180f,
                sweepAngle = 70f,
                useCenter = false,
                style = stroke
            )
        }

        // Frosted center circle with GIF label + Play icon
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.58f))
                .border(width = 1.5.dp, color = Color.White.copy(alpha = 0.88f), shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "GIF",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play GIF",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Compact centered pause badge shown only while a GIF is playing and viewer bars are visible.
 */
@Composable
private fun GifCenterPauseBadge(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(58.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.52f))
            .border(width = 1.5.dp, color = Color.White.copy(alpha = 0.82f), shape = CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "GIF",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Icon(
                imageVector = Icons.Rounded.Pause,
                contentDescription = "Pause GIF",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Calculates inSampleSize dynamically based on effective scale on screen:
 * When effectiveScale >= 0.70x -> inSampleSize = 1 (100% full uncompressed pixel sharpness)
 * When effectiveScale >= 0.35x -> inSampleSize = 2
 * When effectiveScale >= 0.18x -> inSampleSize = 4
 * Otherwise -> inSampleSize = 8
 */
private fun calculateTileSampleSize(effectiveScale: Float): Int {
    return when {
        effectiveScale >= 0.70f -> 1
        effectiveScale >= 0.35f -> 2
        effectiveScale >= 0.18f -> 4
        else -> 8
    }
}

/**
 * Thread-safely decodes a single sub-region tile from BitmapRegionDecoder with EXIF transform
 */
private fun decodeRegionTile(
    lock: Any,
    decoderProvider: () -> BitmapRegionDecoder?,
    rect: Rect,
    sampleSize: Int,
    transform: ExifTransform
): Bitmap? {
    return try {
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val tileBmp = synchronized(lock) {
            val decoder = decoderProvider() ?: return null
            if (decoder.isRecycled) return null

            val rawW = decoder.width
            val rawH = decoder.height
            val decodeRect = transform.mapDisplayRectToRaw(rect, rawW, rawH)

            decodeRect.left = decodeRect.left.coerceIn(0, rawW)
            decodeRect.top = decodeRect.top.coerceIn(0, rawH)
            decodeRect.right = decodeRect.right.coerceIn(0, rawW)
            decodeRect.bottom = decodeRect.bottom.coerceIn(0, rawH)

            if (decodeRect.width() <= 0 || decodeRect.height() <= 0) return null

            decoder.decodeRegion(decodeRect, options)
        } ?: return null

        if (!transform.isIdentity) {
            val matrix = transform.toMatrix()
            val transformed = Bitmap.createBitmap(
                tileBmp, 0, 0, tileBmp.width, tileBmp.height, matrix, true
            )
            if (transformed != tileBmp) {
                tileBmp.recycle()
                return transformed
            }
        }
        tileBmp
    } catch (_: Throwable) {
        null
    }
}

/**
 * Reads full EXIF orientation transform (including flips/transposes) from image Uri
 */
private fun getExifTransform(context: Context, uri: Uri): ExifTransform {
    return try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            ExifTransform(orientation)
        } ?: ExifTransform()
    } catch (_: Throwable) {
        ExifTransform()
    }
}

/**
 * Clamps pan offset so the zoomed image edges never expose black viewport background.
 */
private fun clampOffset(
    currentOffset: Offset,
    currentScale: Float,
    viewWidth: Float,
    viewHeight: Float,
    bitmapWidth: Float,
    bitmapHeight: Float
): Offset {
    if (viewWidth <= 0f || viewHeight <= 0f || bitmapWidth <= 0f || bitmapHeight <= 0f || currentScale <= 1f) {
        return Offset.Zero
    }

    val baseScale = minOf(viewWidth / bitmapWidth, viewHeight / bitmapHeight)
    val displayedBaseWidth = bitmapWidth * baseScale
    val displayedBaseHeight = bitmapHeight * baseScale

    val zoomedWidth = displayedBaseWidth * currentScale
    val zoomedHeight = displayedBaseHeight * currentScale

    val maxOffsetX = maxOf(0f, (zoomedWidth - viewWidth) / 2f)
    val maxOffsetY = maxOf(0f, (zoomedHeight - viewHeight) / 2f)

    return Offset(
        x = currentOffset.x.coerceIn(-maxOffsetX, maxOffsetX),
        y = currentOffset.y.coerceIn(-maxOffsetY, maxOffsetY)
    )
}
