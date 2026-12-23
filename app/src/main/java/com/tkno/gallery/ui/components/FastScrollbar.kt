package com.tkno.gallery.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.theme.TaskbarActivePrimaryDark
import com.tkno.gallery.theme.TaskbarActivePrimaryLight
import com.tkno.gallery.ui.screens.home.GalleryGridLevel
import com.tkno.gallery.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Exact 1:1 visual row mapping matching LazyVerticalGrid's headers and item chunks.
 * Eliminates nonlinear drift caused by date headers spanning a full row while media items span 1 column.
 */
private class GridRowMap(
    val rowFirstItem: IntArray,
    val rowTimestampSec: LongArray,
    val rowIsHeader: BooleanArray,
    val itemToRow: IntArray
) {
    val totalRows: Int get() = rowFirstItem.size
    val isEmpty: Boolean get() = rowFirstItem.isEmpty()
}

private fun buildGridRowMap(
    groupedMedia: Map<String, List<MediaItem>>?,
    mediaItems: List<MediaItem>,
    columnCount: Int
): GridRowMap {
    val cols = columnCount.coerceAtLeast(1)
    if (groupedMedia != null && groupedMedia.isNotEmpty()) {
        val totalItems = groupedMedia.size + groupedMedia.values.sumOf { it.size }
        val estimatedRows = groupedMedia.size + groupedMedia.values.sumOf { (it.size + cols - 1) / cols }
        val rowFirstItem = IntArray(estimatedRows)
        val rowTimestampSec = LongArray(estimatedRows)
        val rowIsHeader = BooleanArray(estimatedRows)
        val itemToRow = IntArray(totalItems)

        var itemIdx = 0
        var rowIdx = 0
        for ((_, items) in groupedMedia) {
            val headerTs = items.firstOrNull()?.dateAddedSec ?: 0L
            rowFirstItem[rowIdx] = itemIdx
            rowTimestampSec[rowIdx] = headerTs
            rowIsHeader[rowIdx] = true
            itemToRow[itemIdx] = rowIdx
            itemIdx++
            rowIdx++

            var i = 0
            while (i < items.size) {
                val end = (i + cols).coerceAtMost(items.size)
                rowFirstItem[rowIdx] = itemIdx
                rowTimestampSec[rowIdx] = items[i].dateAddedSec
                rowIsHeader[rowIdx] = false
                while (i < end) {
                    itemToRow[itemIdx] = rowIdx
                    itemIdx++
                    i++
                }
                rowIdx++
            }
        }
        return GridRowMap(rowFirstItem, rowTimestampSec, rowIsHeader, itemToRow)
    }

    val totalItems = mediaItems.size
    if (totalItems == 0) {
        return GridRowMap(IntArray(0), LongArray(0), BooleanArray(0), IntArray(0))
    }

    val totalRows = (totalItems + cols - 1) / cols
    val rowFirstItem = IntArray(totalRows)
    val rowTimestampSec = LongArray(totalRows)
    val rowIsHeader = BooleanArray(totalRows)
    val itemToRow = IntArray(totalItems)

    var rowIdx = 0
    var i = 0
    while (i < totalItems) {
        val end = (i + cols).coerceAtMost(totalItems)
        rowFirstItem[rowIdx] = i
        rowTimestampSec[rowIdx] = mediaItems[i].dateAddedSec
        rowIsHeader[rowIdx] = false
        while (i < end) {
            itemToRow[i] = rowIdx
            i++
        }
        rowIdx++
    }
    return GridRowMap(rowFirstItem, rowTimestampSec, rowIsHeader, itemToRow)
}

/**
 * Estimates average photo row height in pixels from currently visible items (excluding full-span headers).
 */
private fun estimatePhotoRowHeightPx(layoutInfo: LazyGridLayoutInfo, rowMap: GridRowMap): Float {
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty() || rowMap.isEmpty) return 0f

    var sum = 0f
    var count = 0
    for (info in visible) {
        val idx = info.index
        if (idx in rowMap.itemToRow.indices) {
            val row = rowMap.itemToRow[idx]
            if (!rowMap.rowIsHeader[row] && info.size.height > 0) {
                sum += info.size.height.toFloat()
                count++
            }
        }
    }
    return if (count > 0) sum / count else visible.first().size.height.toFloat().coerceAtLeast(0f)
}

/**
 * Computes exact normalized scroll progress [0f..1f] using visual rows, sub-row pixel offset,
 * and visible viewport span so the thumb reaches 0.0 at top and 1.0 at bottom with pixel precision.
 */
private fun computeScrollProgress(gridState: LazyGridState, rowMap: GridRowMap): Float {
    if (rowMap.totalRows <= 1) return 0f
    if (!gridState.canScrollBackward) return 0f
    if (!gridState.canScrollForward) return 1f

    val layoutInfo = gridState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return 0f

    val avgRowPx = estimatePhotoRowHeightPx(layoutInfo, rowMap)
    val viewportPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat().coerceAtLeast(0f)
    val visibleRowSpan = if (avgRowPx > 0f && viewportPx > 0f) {
        (viewportPx / avgRowPx).coerceAtLeast(1f)
    } else {
        val firstRow = rowMap.itemToRow[visible.first().index.coerceIn(0, rowMap.itemToRow.lastIndex)]
        val lastRow = rowMap.itemToRow[visible.last().index.coerceIn(0, rowMap.itemToRow.lastIndex)]
        (lastRow - firstRow + 1).toFloat().coerceAtLeast(1f)
    }

    val maxScrollableRow = (rowMap.totalRows.toFloat() - visibleRowSpan).coerceAtLeast(1f)
    val firstIdx = gridState.firstVisibleItemIndex.coerceIn(0, rowMap.itemToRow.lastIndex)
    val firstRow = rowMap.itemToRow[firstIdx]
    val firstItemHeight = visible.firstOrNull { it.index == firstIdx }?.size?.height?.toFloat()
        ?.takeIf { it > 0f } ?: avgRowPx
    val subRowFraction = if (firstItemHeight > 0f) {
        (gridState.firstVisibleItemScrollOffset.toFloat() / firstItemHeight).coerceIn(0f, 1f)
    } else 0f

    return ((firstRow.toFloat() + subRowFraction) / maxScrollableRow).coerceIn(0f, 1f)
}

/**
 * Computes exact (itemIndex, scrollOffsetPx) for a normalized drag progress [0f..1f].
 */
private fun computeScrollTarget(
    progress: Float,
    gridState: LazyGridState,
    rowMap: GridRowMap
): Pair<Int, Int> {
    if (rowMap.isEmpty) return 0 to 0
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) return 0 to 0

    val layoutInfo = gridState.layoutInfo
    val avgRowPx = estimatePhotoRowHeightPx(layoutInfo, rowMap)
    val viewportPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat().coerceAtLeast(0f)
    val visibleRowSpan = if (avgRowPx > 0f && viewportPx > 0f) {
        (viewportPx / avgRowPx).coerceAtLeast(1f)
    } else 1f

    val maxScrollableRow = (rowMap.totalRows.toFloat() - visibleRowSpan).coerceAtLeast(1f)
    if (p >= 0.999f) {
        val lastRow = (rowMap.totalRows - 1).coerceAtLeast(0)
        return rowMap.rowFirstItem[lastRow] to 0
    }

    val targetRowFloat = (p * maxScrollableRow).coerceIn(0f, (rowMap.totalRows - 1).coerceAtLeast(0).toFloat())
    val targetRow = targetRowFloat.toInt().coerceIn(0, rowMap.rowFirstItem.lastIndex)
    val targetItem = rowMap.rowFirstItem[targetRow]
    val subRowOffsetPx = if (!rowMap.rowIsHeader[targetRow] && avgRowPx > 0f) {
        ((targetRowFloat - targetRow) * avgRowPx).roundToInt().coerceAtLeast(0)
    } else 0
    return targetItem to subRowOffsetPx
}

/**
 * High-Precision Google Photos-Style Timeline FastScrollbar:
 *
 * 1. Exact Visual Row Mapping: Aligns thumb position 1:1 with real rows (date headers + column chunks),
 *    eliminating nonlinear jumps between sparse and dense date sections.
 * 2. Sub-Row Pixel Precision: Includes `firstVisibleItemScrollOffset` and viewport row span so the thumb
 *    glides pixel-by-pixel from 0% (exact top) to 100% (exact bottom).
 * 3. Zero-Jump Drag Grab: Locks smoothly under the finger on drag start with no offset snap, and keeps
 *    `pointerInput` alive across minor layout height changes.
 * 4. Frame-Synced Conflated Scrolling: Jumps directly to the latest drag target at most once per frame.
 * 5. Crisp High-Contrast Handle: Sharp anti-aliased circular thumb with subtle border ring.
 */
@Composable
fun FastScrollbar(
    gridState: LazyGridState,
    mediaItems: List<MediaItem>,
    modifier: Modifier = Modifier,
    groupedMedia: Map<String, List<MediaItem>>? = null,
    gridLevel: GalleryGridLevel = GalleryGridLevel.Large,
    columnCount: Int = 3,
    rowsPerCycle: Int = 50, // Kept for API compatibility
    accentColor: Color? = null,
    onFastScrollStateChange: (Boolean) -> Unit = {}
) {
    if (mediaItems.isEmpty() && (groupedMedia == null || groupedMedia.isEmpty())) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val prefs = remember(context) { context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE) }
    val isDynamicColor = prefs.getBoolean("dynamic_color", true)
    val dynamicColorIcons = prefs.getBoolean("dynamic_color_icons", false)
    val applyDynamicToIcons = isDynamicColor && dynamicColorIcons
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val primaryColor = accentColor ?: if (applyDynamicToIcons) {
        MaterialTheme.colorScheme.primary
    } else {
        if (isDark) TaskbarActivePrimaryDark else TaskbarActivePrimaryLight
    }

    var isDragging by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableFloatStateOf(0f) }

    val handleSizeDp = 40.dp
    val handleSizePx = remember(density) { with(density) { handleSizeDp.toPx() } }

    var lastMonthText by remember { mutableStateOf("") }

    // Auto-hide timer: stays visible while scrolling/dragging, fades out after 2.5s of rest
    LaunchedEffect(gridState.isScrollInProgress, isDragging) {
        if (gridState.isScrollInProgress || isDragging) {
            isVisible = true
        } else {
            delay(2500)
            isVisible = false
        }
    }

    // Build exact visual row map matching LazyVerticalGrid headers and column chunks
    val rowMap = remember(groupedMedia, mediaItems, columnCount) {
        buildGridRowMap(groupedMedia, mediaItems, columnCount)
    }
    val latestRowMap by rememberUpdatedState(rowMap)

    // Drag progress tracking (0f..1f)
    var dragProgress by remember { mutableFloatStateOf(0f) }
    val targetProgressState = remember { mutableFloatStateOf(0f) }
    var isFastScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(isFastScrubbing) {
        onFastScrollStateChange(isFastScrubbing)
    }

    // Frame-synced, conflated scroll dispatcher using exact row + sub-row offset targets
    LaunchedEffect(isDragging) {
        if (isDragging) {
            var settleJob: Job? = null
            var lastItem = -1
            var lastOffset = -1
            snapshotFlow { targetProgressState.floatValue }
                .distinctUntilChanged()
                .conflate()
                .collect { progress ->
                    val map = latestRowMap
                    val (itemIdx, offsetPx) = computeScrollTarget(progress, gridState, map)
                    if (itemIdx != lastItem || offsetPx != lastOffset) {
                        lastItem = itemIdx
                        lastOffset = offsetPx
                        isFastScrubbing = true
                        settleJob?.cancel()
                        settleJob = launch {
                            delay(220)
                            isFastScrubbing = false
                        }
                        gridState.scrollToItem(itemIdx, offsetPx)
                        withFrameNanos { }
                    }
                }
        } else {
            isFastScrubbing = false
        }
    }

    // Exact floating date pill matching the active visual row
    val currentDateText by remember(rowMap, gridLevel) {
        derivedStateOf {
            if (rowMap.isEmpty) return@derivedStateOf ""
            val rowIdx = if (isDragging) {
                val (targetItem, _) = computeScrollTarget(dragProgress, gridState, rowMap)
                rowMap.itemToRow[targetItem.coerceIn(0, rowMap.itemToRow.lastIndex)]
            } else {
                val topItem = gridState.firstVisibleItemIndex.coerceIn(0, rowMap.itemToRow.lastIndex)
                rowMap.itemToRow[topItem]
            }
            val timestampSec = rowMap.rowTimestampSec[rowIdx.coerceIn(0, rowMap.rowTimestampSec.lastIndex)]
            if (timestampSec == 0L) ""
            else when (gridLevel) {
                GalleryGridLevel.Year -> FormatUtils.formatYearHeader(timestampSec)
                GalleryGridLevel.Month, GalleryGridLevel.Large, GalleryGridLevel.Medium ->
                    FormatUtils.formatMonthHeader(timestampSec)
            }
        }
    }

    // Subtle haptic tick when crossing date/month boundaries
    LaunchedEffect(currentDateText) {
        if (currentDateText.isNotBlank() && currentDateText != lastMonthText) {
            if (lastMonthText.isNotBlank() && (isDragging || gridState.isScrollInProgress)) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastMonthText = currentDateText
        }
    }

    val maxScrollTravelPx = (trackHeightPx - handleSizePx).coerceAtLeast(0f)
    val latestMaxScrollTravelPx by rememberUpdatedState(maxScrollTravelPx)

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 56.dp, bottom = 80.dp, start = 4.dp, end = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .onGloballyPositioned { coordinates ->
                    trackHeightPx = coordinates.size.height.toFloat()
                },
            contentAlignment = Alignment.TopEnd
        ) {
            // 1. Sleek vertical track guideline matching theme accent
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(primaryColor.copy(alpha = 0.22f))
            )

            // 2. Continuous Progress Fill Indicator (GPU GraphicsLayer Translated, ZERO recompositions)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer {
                        val prog = if (isDragging) dragProgress else computeScrollProgress(gridState, rowMap)
                        translationY = (prog * maxScrollTravelPx).coerceIn(0f, maxScrollTravelPx)
                    }
                    .width(3.5.dp)
                    .height(handleSizeDp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(primaryColor)
            )

            // 3. Interactive Floating Drag Handle & Floating Date Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .graphicsLayer {
                        val prog = if (isDragging) dragProgress else computeScrollProgress(gridState, rowMap)
                        translationY = (prog * maxScrollTravelPx).coerceIn(0f, maxScrollTravelPx)
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                // Lock cleanly at current visual progress — zero snap/jump on touch!
                                val startProg = computeScrollProgress(gridState, latestRowMap)
                                dragProgress = startProg
                                targetProgressState.floatValue = startProg
                                isDragging = true
                            },
                            onDragEnd = {
                                isFastScrubbing = false
                                scope.launch {
                                    delay(50)
                                    isDragging = false
                                }
                            },
                            onDragCancel = {
                                isFastScrubbing = false
                                isDragging = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val travel = latestMaxScrollTravelPx
                                if (travel > 0f && !latestRowMap.isEmpty) {
                                    val newProgress = (dragProgress + dragAmount / travel).coerceIn(0f, 1f)
                                    dragProgress = newProgress
                                    targetProgressState.floatValue = newProgress
                                }
                            }
                        )
                    }
            ) {
                // Floating Date Pill (Google Photos Style)
                AnimatedVisibility(
                    visible = (isDragging || gridState.isScrollInProgress) && currentDateText.isNotBlank(),
                    enter = fadeIn() + scaleIn(initialScale = 0.85f),
                    exit = fadeOut() + scaleOut(targetScale = 0.85f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Text(
                            text = currentDateText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                // Crisp High-Contrast Circular Drag Handle with subtle border ring
                val borderColor = if (isDark) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    Color.Black.copy(alpha = 0.10f)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(handleSizeDp)
                        .shadow(elevation = 6.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(width = 1.dp, color = borderColor, shape = CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.UnfoldMore,
                        contentDescription = "Timeline Fast Scroll",
                        tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
