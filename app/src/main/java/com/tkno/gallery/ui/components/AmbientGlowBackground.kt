package com.tkno.gallery.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.tkno.gallery.data.repository.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Tiny in-memory cache of softened 64x64 ambient bitmaps (~16KB each, max 256KB total)
// so incoming video/photo pages show their exact matching glow on frame 0 without fading from black.
private val softenedAmbientCache = LruCache<String, Bitmap>(16)

/**
 * Ambient Glow Background (Photos & seamless video swipe/loading backdrop):
 * Produces a soft, vibrant ambient glow backdrop matching the colors of the media item,
 * smoothly fading to dark edges (similar to YouTube's Ambient Mode).
 *
 * During active video playback, LiveAmbientVideoView handles the 100% live GPU glow.
 */
@Composable
fun AmbientGlowBackground(
    mediaUri: Uri,
    modifier: Modifier = Modifier,
    alpha: Float = 0.65f,
    enabled: Boolean? = null
) {
    val context = LocalContext.current
    val ambientModeSetting by SettingsManager.ambientMode.collectAsState()
    val isGlowEnabled = enabled ?: ambientModeSetting

    if (!isGlowEnabled) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
        )
        return
    }

    val cacheKey = mediaUri.toString()
    var currentBitmap by remember(cacheKey) {
        mutableStateOf<Bitmap?>(softenedAmbientCache.get(cacheKey)?.takeUnless { it.isRecycled })
    }

    LaunchedEffect(cacheKey) {
        if (currentBitmap != null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val cached = softenedAmbientCache.get(cacheKey)?.takeUnless { it.isRecycled }
                if (cached != null) {
                    withContext(Dispatchers.Main) { currentBitmap = cached }
                    return@withContext
                }
                val loader = SingletonImageLoader.get(context)
                val request = ImageRequest.Builder(context)
                    .data(mediaUri)
                    .size(96)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()

                val result = loader.execute(request)
                if (result is SuccessResult) {
                    val rawBitmap = when (val img = result.image) {
                        is BitmapImage -> img.bitmap
                        else -> img.toBitmap()
                    }
                    val softened = softenBitmap(rawBitmap)
                    softenedAmbientCache.put(cacheKey, softened)
                    withContext(Dispatchers.Main) {
                        currentBitmap = softened
                    }
                }
            } catch (_: Throwable) {
                // Keep previous glow on failure
            }
        }
    }

    val staticGlowAlpha by animateFloatAsState(
        targetValue = if (currentBitmap != null) alpha else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "ambientGlowFadeIn"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
    ) {
        // Static blurred backdrop image matching current photo colors.
        // Pre-blurred on CPU at tiny resolution so GPU RenderEffect never drops during swipes.
        Crossfade(
            targetState = currentBitmap,
            animationSpec = tween(durationMillis = 300),
            label = "ambientGlowCrossfade"
        ) { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.alpha = staticGlowAlpha
                            scaleX = 1.20f
                            scaleY = 1.20f
                        }
                )
            }
        }

        // Soft vertical gradient to blend the glow smoothly into the top and bottom dark bars
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.88f),
                        0.22f to Color.Black.copy(alpha = 0.35f),
                        0.50f to Color.Transparent,
                        0.78f to Color.Black.copy(alpha = 0.35f),
                        1.0f to Color.Black.copy(alpha = 0.88f)
                    )
                )
        )
    }
}

/**
 * Pre-softens and blurs a bitmap by downscaling to 32x32, applying a fast 3-pass separable box blur
 * (approximating a large Gaussian blur), and upscaling to 64x64 with bilinear filtering.
 */
private fun softenBitmap(src: Bitmap): Bitmap {
    val size = 32
    val small = Bitmap.createScaledBitmap(src, size, size, true)
    val working = if (small.config == Bitmap.Config.ARGB_8888) {
        small.copy(Bitmap.Config.ARGB_8888, true)
    } else {
        small.copy(Bitmap.Config.ARGB_8888, true).also { small.recycle() }
    }

    val pixels = IntArray(size * size)
    val temp = IntArray(size * size)
    working.getPixels(pixels, 0, size, 0, 0, size, size)

    val radius = 4
    val window = radius * 2 + 1

    repeat(3) {
        // Horizontal pass
        for (y in 0 until size) {
            val rowOffset = y * size
            for (x in 0 until size) {
                var r = 0
                var g = 0
                var b = 0
                for (dx in -radius..radius) {
                    val sx = (x + dx).coerceIn(0, size - 1)
                    val c = pixels[rowOffset + sx]
                    r += (c shr 16) and 0xFF
                    g += (c shr 8) and 0xFF
                    b += c and 0xFF
                }
                temp[rowOffset + x] = (0xFF shl 24) or
                    ((r / window) shl 16) or
                    ((g / window) shl 8) or
                    (b / window)
            }
        }
        // Vertical pass
        for (x in 0 until size) {
            for (y in 0 until size) {
                var r = 0
                var g = 0
                var b = 0
                for (dy in -radius..radius) {
                    val sy = (y + dy).coerceIn(0, size - 1)
                    val c = temp[sy * size + x]
                    r += (c shr 16) and 0xFF
                    g += (c shr 8) and 0xFF
                    b += c and 0xFF
                }
                pixels[y * size + x] = (0xFF shl 24) or
                    ((r / window) shl 16) or
                    ((g / window) shl 8) or
                    (b / window)
            }
        }
    }

    working.setPixels(pixels, 0, size, 0, 0, size, size)
    return Bitmap.createScaledBitmap(working, 64, 64, true)
}
