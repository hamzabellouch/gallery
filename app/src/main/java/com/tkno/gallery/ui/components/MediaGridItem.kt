package com.tkno.gallery.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import android.os.Build
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.data.model.ResolutionBadge
import com.tkno.gallery.util.FormatUtils

private val overlayGradient = Brush.verticalGradient(
    colors = listOf(
        Color.Black.copy(alpha = 0.35f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.65f)
    )
)

private val shapeYear = RoundedCornerShape(4.dp)
private val shapeMonth = RoundedCornerShape(6.dp)
private val shapeMedium = RoundedCornerShape(10.dp)
private val shapeDefault = RoundedCornerShape(14.dp)

private val paddingYear = 0.5.dp
private val paddingMonth = 1.dp
private val paddingDefault = 2.dp

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
fun MediaGridItem(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    columnCount: Int = 3,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    showResolutionBadge: Boolean = false,
    roundedCorners: Boolean = true,
    isFastScrolling: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val context = LocalContext.current

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val shape = if (roundedCorners) {
        when {
            columnCount >= 10 -> shapeYear
            columnCount >= 7 -> shapeMonth
            columnCount >= 4 -> shapeMedium
            else -> shapeDefault
        }
    } else {
        RectangleShape
    }

    val paddingDp = when {
        columnCount >= 10 -> paddingYear
        columnCount >= 7 -> paddingMonth
        else -> paddingDefault
    }

    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)

    var boxModifier = modifier
        .aspectRatio(1f)
        .padding(paddingDp)
        .clip(shape)
        .background(placeholderColor)

    if (isSelectionMode && isSelected) {
        boxModifier = boxModifier.border(
            width = if (columnCount >= 7) 1.5.dp else 2.5.dp,
            color = MaterialTheme.colorScheme.primary,
            shape = shape
        )
    }

    // Crucial: Shared element transitions are only enabled in Day views (<= 4 columns)
    // and disabled during active fast-scrubbing to eliminate layout coordinate tracking overhead
    if (!isFastScrolling && columnCount <= 4 && sharedTransitionScope != null && animatedVisibilityScope != null && !isSelectionMode) {
        with(sharedTransitionScope) {
            boxModifier = boxModifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "media_${item.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ ->
                    spring(
                        dampingRatio = 0.88f,
                        stiffness = 500f
                    )
                }
            )
        }
    }

    // Adaptive thumbnail sizing mapped directly to Android hardware thumbnail cache tiers
    val targetThumbnailPx = when {
        columnCount >= 10 -> 96     // Android MICRO_KIND hardware thumbnail cache
        columnCount >= 7 -> 160    // Month view
        columnCount == 4 -> 256    // Medium view
        else -> 384                // Large view
    }

    Box(
        modifier = boxModifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    ) {
        if (!isFastScrolling) {
            val imageRequest = remember(item.uri, targetThumbnailPx) {
                ImageRequest.Builder(context)
                    .data(item.uri)
                    .size(targetThumbnailPx)
                    .precision(Precision.INEXACT)
                    .bitmapConfig(Bitmap.Config.HARDWARE)
                    .crossfade(false)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
            }

            // High-Speed Ultra-Smooth Grid Thumbnail Request
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Dim overlay when selected in selection mode
        if (isSelectionMode && isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
            )
        }

        // Selection Checkmark Overlay
        if (isSelectionMode) {
            val checkSize = when {
                columnCount >= 10 -> 14.dp
                columnCount >= 7 -> 18.dp
                else -> 24.dp
            }
            val iconSize = when {
                columnCount >= 10 -> 10.dp
                columnCount >= 7 -> 12.dp
                else -> 16.dp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(if (columnCount >= 7) 3.dp else 6.dp)
                    .size(checkSize)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.45f)
                    )
                    .then(
                        if (!isSelected) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                        else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }

        val isGif = remember(item.mimeType, item.name) {
            !item.isVideo && (
                item.mimeType.contains("gif", ignoreCase = true) ||
                    item.name.endsWith(".gif", ignoreCase = true)
                )
        }

        // Overlays and badges are only shown on larger zoom levels (columns <= 4) and when not fast-scrubbing
        if (!isFastScrolling && columnCount <= 4 && !isSelectionMode) {
            val badge = item.resolutionBadge

            // Gradient overlay for text legibility
            if (item.isVideo || item.isFavorite || (showResolutionBadge && badge != ResolutionBadge.NONE)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(overlayGradient)
                )
            }

            // Centered circular GIF badge (with outer double-ring cue for animated GIFs)
            if (isGif) {
                val outerRingSize = if (columnCount == 4) 36.dp else 44.dp
                val innerCircleSize = if (columnCount == 4) 30.dp else 36.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(outerRingSize)
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.45f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(innerCircleSize)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .border(
                                width = 1.2.dp,
                                color = Color.White.copy(alpha = 0.88f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "GIF",
                            color = Color.White,
                            fontSize = if (columnCount == 4) 8.5.sp else 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }

            // Top-Right Resolution Badge (8K, 4K, 2K, Full HD, HD)
            if (showResolutionBadge && badge != ResolutionBadge.NONE) {
                Icon(
                    painter = painterResource(id = badge.iconResId),
                    contentDescription = "${badge.label} Media",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(if (columnCount == 4) 3.dp else 4.dp)
                        .size(if (columnCount == 4) 18.dp else 22.dp)
                )
            }

            // Bottom-Left Video Badge with Play icon and Duration in a compact capsule
            if (item.isVideo) {
                Surface(
                    shape = CircleShape,
                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomLeft)
                        .padding(if (columnCount == 4) 3.dp else 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (columnCount == 4) 4.dp else 5.dp,
                            vertical = 1.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(if (columnCount == 4) 8.5.dp else 10.dp)
                        )
                        Spacer(modifier = Modifier.width(1.5.dp))
                        Text(
                            text = FormatUtils.formatDuration(item.durationMs),
                            color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                            fontSize = if (columnCount == 4) 8.sp else 9.5.sp,
                            fontWeight = if (isDark) FontWeight.Normal else FontWeight.SemiBold
                        )
                    }
                }
            }

            // Bottom-Right Favorite Heart Badge (for both photos and videos)
            if (item.isFavorite) {
                Surface(
                    shape = CircleShape,
                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomRight)
                        .padding(if (columnCount == 4) 3.dp else 4.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(if (columnCount == 4) 3.dp else 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "Favorite",
                            tint = Color.Red,
                            modifier = Modifier.size(if (columnCount == 4) 9.dp else 11.dp)
                        )
                    }
                }
            }
        } else if (!isFastScrolling && columnCount == 7 && !isSelectionMode) {
            // Minimal video icon capsule for month view
            if (item.isVideo) {
                Surface(
                    shape = CircleShape,
                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                    shadowElevation = if (isDark) 0.dp else 1.dp,
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomLeft)
                        .padding(1.5.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(1.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(7.dp)
                        )
                    }
                }
            } else if (isGif) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomLeft)
                        .padding(1.5.dp)
                ) {
                    Text(
                        text = "GIF",
                        color = Color.White,
                        fontSize = 6.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                }
            }

            // Minimal favorite heart badge for month view
            if (item.isFavorite) {
                Surface(
                    shape = CircleShape,
                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shadowElevation = if (isDark) 0.dp else 1.dp,
                    modifier = Modifier
                        .align(AbsoluteAlignment.BottomRight)
                        .padding(1.5.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(1.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "Favorite",
                            tint = Color.Red,
                            modifier = Modifier.size(7.dp)
                        )
                    }
                }
            }
        }
    }
}
