package com.tkno.gallery.ui.screens.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tkno.gallery.R
import com.tkno.gallery.data.model.Album
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.data.repository.SettingsManager
import com.tkno.gallery.ui.components.CustomIcons
import com.tkno.gallery.ui.components.GalleryDropdownMenu
import com.tkno.gallery.ui.components.ClassicBottomBar
import com.tkno.gallery.ui.components.FastScrollbar
import com.tkno.gallery.ui.components.FloatingBottomBar
import com.tkno.gallery.ui.components.MediaGridItem
import com.tkno.gallery.util.FormatUtils
import com.tkno.gallery.util.PrintUtils
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class GroupedMediaCacheEntry(
    val sourceRef: WeakReference<List<MediaItem>>,
    val gridLevel: GalleryGridLevel,
    val favoriteOnly: Boolean,
    val albumId: String?,
    val grouped: Map<String, List<MediaItem>>
)

/**
 * Keeps grouped media maps alive across NavHost enter/pop transitions so returning from
 * MediaPagerScreen does not synchronously re-group the entire gallery on frame 1 of the exit animation.
 */
private object HomeGridGroupingCache {
    var allEntry: GroupedMediaCacheEntry? = null
    var imagesEntry: GroupedMediaCacheEntry? = null
    var videosEntry: GroupedMediaCacheEntry? = null
    var albumEntry: GroupedMediaCacheEntry? = null

    fun getOrCompute(
        slot: String,
        source: List<MediaItem>,
        gridLevel: GalleryGridLevel,
        favoriteOnly: Boolean,
        albumId: String? = null,
        compute: () -> Map<String, List<MediaItem>>
    ): Map<String, List<MediaItem>> {
        val current = when (slot) {
            "all" -> allEntry
            "images" -> imagesEntry
            "videos" -> videosEntry
            else -> albumEntry
        }
        if (current != null &&
            current.sourceRef.get() === source &&
            current.gridLevel == gridLevel &&
            current.favoriteOnly == favoriteOnly &&
            current.albumId == albumId
        ) {
            return current.grouped
        }
        val computed = compute()
        val entry = GroupedMediaCacheEntry(
            sourceRef = WeakReference(source),
            gridLevel = gridLevel,
            favoriteOnly = favoriteOnly,
            albumId = albumId,
            grouped = computed
        )
        when (slot) {
            "all" -> allEntry = entry
            "images" -> imagesEntry = entry
            "videos" -> videosEntry = entry
            else -> albumEntry = entry
        }
        return computed
    }
}

@Stable
enum class GalleryGridLevel(val columnCount: Int) {
    Large(3),   // 3 items / row - Days
    Medium(4),  // 4 items / row - Days
    Month(7),   // 7 items / row - Months
    Year(10);   // 10 items / row - Years

    fun zoomIn(): GalleryGridLevel = when (this) {
        Year -> Month
        Month -> Medium
        Medium -> Large
        Large -> Large
    }

    fun zoomOut(): GalleryGridLevel = when (this) {
        Large -> Medium
        Medium -> Month
        Month -> Year
        Year -> Year
    }
}

enum class Tab {
    Media, Console, Videos, Images
}

@Stable
data class TabInfo(
    val tab: Tab,
    val label: String,
    val icon: ImageVector
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    mediaItems: List<MediaItem>,
    albums: List<Album> = emptyList(),
    focusedMediaId: Long? = null,
    onItemClick: (MediaItem, List<MediaItem>) -> Unit,
    onVideoShortsClick: ((MediaItem, List<MediaItem>) -> Unit)? = null,
    onAlbumClick: (Album) -> Unit = {},
    onNavigateToRoute: (String) -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onAddFavorites: (Collection<String>) -> Unit = {},
    onToggleFavorites: (Collection<String>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val exportFavoritesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val favItems = mediaItems.filter { it.isFavorite }
                    val content = favItems.joinToString("\n") { it.name }
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(content.toByteArray(Charsets.UTF_8))
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Exported ${favItems.size} favorites", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Export failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val importFavoritesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val lines = context.contentResolver.openInputStream(uri)?.bufferedReader()?.useLines { seq ->
                        seq.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    } ?: emptySet()

                    if (lines.isEmpty()) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "File is empty", Toast.LENGTH_SHORT).show()
                        }
                        return@launch
                    }

                    val matchedUris = mediaItems.filter { item ->
                        lines.any { line ->
                            item.name.equals(line, ignoreCase = true) ||
                            item.path.equals(line, ignoreCase = true) ||
                            item.path.endsWith("/$line", ignoreCase = true) ||
                            item.uri.toString().equals(line, ignoreCase = true)
                        }
                    }.map { it.uri.toString() }

                    if (matchedUris.isNotEmpty()) {
                        onAddFavorites(matchedUris)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Imported ${matchedUris.size} favorites", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "No matching media files found in gallery", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Import failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val prefs = remember { context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE) }

    val useClassicTaskbar by SettingsManager.useClassicTaskbar.collectAsState()
    val hideNavigationLabels by SettingsManager.hideNavigationLabels.collectAsState()
    val animateTaskbarIndicator by SettingsManager.animateTaskbarIndicator.collectAsState()
    val showResolutionBadges by SettingsManager.showResolutionBadges.collectAsState()
    val cardRoundedCorners by SettingsManager.cardRoundedCorners.collectAsState()

    var isShortsModeActive by rememberSaveable {
        mutableStateOf(prefs.getBoolean("video_shorts_mode", false))
    }

    val savedLevelName = prefs.getString("gallery_grid_level", GalleryGridLevel.Large.name)
    var gridLevel by rememberSaveable {
        mutableStateOf(
            try { GalleryGridLevel.valueOf(savedLevelName ?: GalleryGridLevel.Large.name) }
            catch (e: Exception) { GalleryGridLevel.Large }
        )
    }

    fun zoomIn() {
        val next = gridLevel.zoomIn()
        if (next != gridLevel) {
            gridLevel = next
            prefs.edit().putString("gallery_grid_level", next.name).apply()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun zoomOut() {
        val next = gridLevel.zoomOut()
        if (next != gridLevel) {
            gridLevel = next
            prefs.edit().putString("gallery_grid_level", next.name).apply()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(Tab.Media) }
    var isFavoriteFilterActive by rememberSaveable { mutableStateOf(false) }

    var selectedAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedAlbum = remember(selectedAlbumId, albums) {
        if (selectedAlbumId != null) albums.find { it.id == selectedAlbumId } else null
    }

    var locallyDeletedIds by remember { mutableStateOf(emptySet<Long>()) }
    var pendingDeleteIds by remember { mutableStateOf(emptySet<Long>()) }

    LaunchedEffect(mediaItems) {
        if (locallyDeletedIds.isNotEmpty()) {
            val currentIds = mediaItems.map { it.id }.toSet()
            locallyDeletedIds = locallyDeletedIds.intersect(currentIds)
        }
    }

    val effectiveMediaItems = remember(mediaItems, locallyDeletedIds) {
        if (locallyDeletedIds.isEmpty()) mediaItems else mediaItems.filter { it.id !in locallyDeletedIds }
    }

    val filteredMediaItems = remember(effectiveMediaItems, isFavoriteFilterActive) {
        if (isFavoriteFilterActive) {
            effectiveMediaItems.filter { it.isFavorite }
        } else {
            effectiveMediaItems
        }
    }

    fun groupByLevel(items: List<MediaItem>, level: GalleryGridLevel): Map<String, List<MediaItem>> {
        return when (level) {
            GalleryGridLevel.Large, GalleryGridLevel.Medium ->
                items.groupBy { FormatUtils.formatDateHeader(it.dateAddedSec) }
            GalleryGridLevel.Month ->
                items.groupBy { FormatUtils.formatMonthHeader(it.dateAddedSec) }
            GalleryGridLevel.Year ->
                items.groupBy { FormatUtils.formatYearHeader(it.dateAddedSec) }
        }
    }

    // Lazily compute & cache only the active tab's grouped map to eliminate main-thread stalls on Back navigation
    val allGrouped = remember(effectiveMediaItems, isFavoriteFilterActive, gridLevel, currentTab) {
        if (currentTab != Tab.Media) emptyMap()
        else HomeGridGroupingCache.getOrCompute("all", effectiveMediaItems, gridLevel, isFavoriteFilterActive) {
            groupByLevel(filteredMediaItems, gridLevel)
        }
    }

    val imagesGrouped = remember(effectiveMediaItems, isFavoriteFilterActive, gridLevel, currentTab) {
        if (currentTab != Tab.Images) emptyMap()
        else HomeGridGroupingCache.getOrCompute("images", effectiveMediaItems, gridLevel, isFavoriteFilterActive) {
            groupByLevel(filteredMediaItems.filter { !it.isVideo }, gridLevel)
        }
    }

    val videosGrouped = remember(effectiveMediaItems, isFavoriteFilterActive, gridLevel, currentTab) {
        if (currentTab != Tab.Videos) emptyMap()
        else HomeGridGroupingCache.getOrCompute("videos", effectiveMediaItems, gridLevel, isFavoriteFilterActive) {
            groupByLevel(filteredMediaItems.filter { it.isVideo }, gridLevel)
        }
    }

    val albumGrouped = remember(selectedAlbum, effectiveMediaItems, isFavoriteFilterActive, gridLevel, currentTab) {
        val album = selectedAlbum
        if (currentTab != Tab.Console || album == null) emptyMap()
        else HomeGridGroupingCache.getOrCompute("album", effectiveMediaItems, gridLevel, isFavoriteFilterActive, album.id) {
            val items = filteredMediaItems.filter {
                val key = if (it.bucketId.isNotBlank()) "${it.volumeName}_${it.bucketId}" else it.albumName
                key == album.id || it.bucketId == album.id || (album.id.isBlank() && it.albumName == album.name)
            }
            groupByLevel(items, gridLevel)
        }
    }

    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    val selectedItemIds = remember { mutableStateListOf<Long>() }
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(currentTab) {
        isSelectionMode = false
        selectedItemIds.clear()
        if (currentTab != Tab.Console) {
            selectedAlbumId = null
        }
    }

    BackHandler(enabled = isSelectionMode || (currentTab == Tab.Console && selectedAlbum != null)) {
        if (isSelectionMode) {
            isSelectionMode = false
            selectedItemIds.clear()
        } else if (currentTab == Tab.Console && selectedAlbum != null) {
            selectedAlbumId = null
        }
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            locallyDeletedIds = locallyDeletedIds + pendingDeleteIds
            isSelectionMode = false
            selectedItemIds.clear()
        }
        pendingDeleteIds = emptySet()
    }

    fun shareSelectedItems() {
        val selectedMedia = filteredMediaItems.filter { it.id in selectedItemIds }
        if (selectedMedia.isEmpty()) return
        val uris = ArrayList(selectedMedia.map { it.uri })
        val intent = Intent().apply {
            if (uris.size == 1) {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_STREAM, uris[0])
                val firstItem = selectedMedia.firstOrNull()
                val mime = firstItem?.mimeType ?: ""
                type = if (mime.isNotBlank()) mime else if (firstItem?.isVideo == true) "video/*" else "image/*"
            } else {
                action = Intent.ACTION_SEND_MULTIPLE
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                type = "*/*"
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share via"))
    }

    fun deleteSelectedItems() {
        val selectedMedia = filteredMediaItems.filter { it.id in selectedItemIds }
        if (selectedMedia.isEmpty()) return
        val targetIds = selectedMedia.map { it.id }.toSet()
        pendingDeleteIds = targetIds
        val uris = selectedMedia.map { it.uri }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scope.launch {
                try {
                    val intentSender = withContext(Dispatchers.IO) {
                        MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender
                    }
                    deleteLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                } catch (e: Exception) {
                    e.printStackTrace()
                    pendingDeleteIds = emptySet()
                }
            }
        } else {
            scope.launch(Dispatchers.IO) {
                try {
                    uris.forEach { uri ->
                        context.contentResolver.delete(uri, null, null)
                    }
                    withContext(Dispatchers.Main) {
                        locallyDeletedIds = locallyDeletedIds + targetIds
                        selectedItemIds.clear()
                        isSelectionMode = false
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    withContext(Dispatchers.Main) {
                        pendingDeleteIds = emptySet()
                    }
                }
            }
        }
    }

    fun toggleItemSelection(id: Long) {
        if (selectedItemIds.contains(id)) {
            selectedItemIds.remove(id)
        } else {
            selectedItemIds.add(id)
        }
    }

    fun enterSelectionMode(initialId: Long) {
        isSelectionMode = true
        selectedItemIds.clear()
        selectedItemIds.add(initialId)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val galleryGridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }
    val albumsGridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }
    val videosGridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }
    val imagesGridState = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }
    val albumMediaGridState = rememberSaveable(selectedAlbumId, saver = LazyGridState.Saver) { LazyGridState() }

    fun findGridIndexForMediaId(groupedMedia: Map<String, List<MediaItem>>, targetMediaId: Long): Int? {
        var currentIndex = 0
        for ((_, items) in groupedMedia) {
            currentIndex++ // header item takes 1 slot
            for (item in items) {
                if (item.id == targetMediaId) {
                    return currentIndex
                }
                currentIndex++
            }
        }
        return null
    }

    // Instant & seamless synchronization of grid position with the currently viewed media item in full-screen pager
    LaunchedEffect(focusedMediaId, selectedAlbum?.id) {
        val targetId = focusedMediaId ?: return@LaunchedEffect
        val (stateToScroll, groupedMap) = when (currentTab) {
            Tab.Media -> Pair(galleryGridState, allGrouped)
            Tab.Videos -> Pair(videosGridState, videosGrouped)
            Tab.Images -> Pair(imagesGridState, imagesGrouped)
            Tab.Console -> if (selectedAlbum != null) Pair(albumMediaGridState, albumGrouped) else Pair(null, null)
        }
        if (stateToScroll != null && groupedMap != null) {
            val gridIndex = findGridIndexForMediaId(groupedMap, targetId)
            if (gridIndex != null) {
                val visibleIndices = stateToScroll.layoutInfo.visibleItemsInfo.map { it.index }
                if (visibleIndices.isEmpty() || gridIndex !in visibleIndices) {
                    stateToScroll.scrollToItem(gridIndex, 0)
                }
            }
        }
    }

    fun loadNavOrder(): List<Tab> {
        val allTabs = listOf(Tab.Media, Tab.Console, Tab.Videos, Tab.Images)
        val saved = prefs.getString("nav_tab_order", null) ?: return allTabs
        val names = saved.split(",")
        val list = names.mapNotNull { name ->
            try { Tab.valueOf(name) } catch (e: Exception) { null }
        }.distinct()
        val missing = allTabs.filter { it !in list }
        val result = list + missing
        return if (result.size == 4) result else allTabs
    }

    fun saveNavOrder(list: List<Tab>) {
        val saved = list.joinToString(",") { it.name }
        prefs.edit().putString("nav_tab_order", saved).apply()
    }

    val reorderableTabs = remember { mutableStateListOf(*loadNavOrder().toTypedArray()) }
    val activeColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. Grid content (fills the whole screen edge to edge behind top and bottom floating bars)
        when (currentTab) {
            Tab.Media -> {
                MediaGridContent(
                    groupedMedia = allGrouped,
                    gridLevel = gridLevel,
                    isSelectionMode = isSelectionMode,
                    selectedItemIds = selectedItemIds,
                    onToggleSelect = ::toggleItemSelection,
                    onEnterSelectionMode = ::enterSelectionMode,
                    onZoomIn = ::zoomIn,
                    onZoomOut = ::zoomOut,
                    state = galleryGridState,
                    onItemClick = onItemClick,
                    accentColor = activeColor,
                    showResolutionBadges = showResolutionBadges,
                    cardRoundedCorners = cardRoundedCorners,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope
                )
            }
            Tab.Console -> {
                if (selectedAlbum != null) {
                    MediaGridContent(
                        groupedMedia = albumGrouped,
                        gridLevel = gridLevel,
                        isSelectionMode = isSelectionMode,
                        selectedItemIds = selectedItemIds,
                        onToggleSelect = ::toggleItemSelection,
                        onEnterSelectionMode = ::enterSelectionMode,
                        onZoomIn = ::zoomIn,
                        onZoomOut = ::zoomOut,
                        state = albumMediaGridState,
                        onItemClick = onItemClick,
                        accentColor = activeColor,
                        showResolutionBadges = showResolutionBadges,
                        cardRoundedCorners = cardRoundedCorners,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                } else {
                    ConsoleContent(
                        albums = albums,
                        state = albumsGridState,
                        cardRoundedCorners = cardRoundedCorners,
                        onAlbumClick = { album ->
                            selectedAlbumId = album.id
                            onAlbumClick(album)
                        }
                    )
                }
            }
            Tab.Videos -> {
                MediaGridContent(
                    groupedMedia = videosGrouped,
                    gridLevel = gridLevel,
                    isSelectionMode = isSelectionMode,
                    selectedItemIds = selectedItemIds,
                    onToggleSelect = ::toggleItemSelection,
                    onEnterSelectionMode = ::enterSelectionMode,
                    onZoomIn = ::zoomIn,
                    onZoomOut = ::zoomOut,
                    state = videosGridState,
                    onItemClick = { item, list ->
                        if (isShortsModeActive && onVideoShortsClick != null) {
                            onVideoShortsClick(item, list)
                        } else {
                            onItemClick(item, list)
                        }
                    },
                    accentColor = activeColor,
                    showResolutionBadges = showResolutionBadges,
                    cardRoundedCorners = cardRoundedCorners,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope
                )
            }
            Tab.Images -> {
                MediaGridContent(
                    groupedMedia = imagesGrouped,
                    gridLevel = gridLevel,
                    isSelectionMode = isSelectionMode,
                    selectedItemIds = selectedItemIds,
                    onToggleSelect = ::toggleItemSelection,
                    onEnterSelectionMode = ::enterSelectionMode,
                    onZoomIn = ::zoomIn,
                    onZoomOut = ::zoomOut,
                    state = imagesGridState,
                    onItemClick = onItemClick,
                    accentColor = activeColor,
                    showResolutionBadges = showResolutionBadges,
                    cardRoundedCorners = cardRoundedCorners,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope
                )
            }
        }

        // 2. Floating Top Bar Capsules (Left & Right) with NO solid bar background
        val selectedCount = selectedItemIds.size
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val topCapsuleBgColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f) else MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Capsule: [ Menu Button / Back Button + Title ("Gallery", "Albums" / Album Name, "Videos", "Images") ]
            Surface(
                color = topCapsuleBgColor,
                shape = RoundedCornerShape(percent = 50),
                tonalElevation = 0.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .height(46.dp)
                    .weight(1f, fill = false)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, end = 16.dp)
                ) {
                    if (isSelectionMode) {
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedItemIds.clear()
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Selection",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else if (currentTab == Tab.Console && selectedAlbum != null) {
                        IconButton(
                            onClick = {
                                selectedAlbumId = null
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Albums",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = CustomIcons.LeftPanelOpen,
                                contentDescription = "Open Drawer",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Text(
                        text = if (isSelectionMode) {
                            "$selectedCount"
                        } else if (currentTab == Tab.Console && selectedAlbum != null) {
                            selectedAlbum.name
                        } else {
                            when (currentTab) {
                                Tab.Media -> "Gallery"
                                Tab.Console -> "Albums"
                                Tab.Videos -> "Videos"
                                Tab.Images -> "Images"
                            }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right Capsule: [ Heart Icon + 3-dots Menu Icon ] (Hidden on Albums tab root, visible when viewing an album or on other tabs)
            if (currentTab != Tab.Console || selectedAlbum != null) {
                Surface(
                    color = topCapsuleBgColor,
                    shape = RoundedCornerShape(percent = 50),
                    tonalElevation = 0.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.height(46.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        if (isSelectionMode) {
                            // Action 1: Share
                            IconButton(
                                onClick = { shareSelectedItems() },
                                enabled = selectedCount > 0,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share",
                                    tint = if (selectedCount > 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Action 2: Trash / Delete
                            IconButton(
                                onClick = { deleteSelectedItems() },
                                enabled = selectedCount > 0,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = CustomIcons.Delete,
                                    contentDescription = "Trash",
                                    tint = if (selectedCount > 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Action 3: 3-dots Menu
                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "More Options",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                val currentItems = when (currentTab) {
                                    Tab.Media -> filteredMediaItems
                                    Tab.Videos -> filteredMediaItems.filter { it.isVideo }
                                    Tab.Images -> filteredMediaItems.filter { !it.isVideo }
                                    Tab.Console -> if (selectedAlbum != null) albumGrouped.values.flatten() else emptyList()
                                }
                                val isAllSelected = selectedItemIds.size == currentItems.size && currentItems.isNotEmpty()
                                val selectedMedia = remember(selectedItemIds, filteredMediaItems) {
                                    filteredMediaItems.filter { it.id in selectedItemIds }
                                }
                                val areAllFavorites = selectedMedia.isNotEmpty() && selectedMedia.all { it.isFavorite }
                                val hasAnyVideo = selectedMedia.any { it.isVideo }
                                val isPrintEnabled = selectedMedia.isNotEmpty() && !hasAnyVideo

                                GalleryDropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    // 1. Select all / Deselect all
                                    DropdownMenuItem(
                                        text = { Text(if (isAllSelected) stringResource(R.string.deselect_all) else stringResource(R.string.select_all)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.SelectAll,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            val allIds = currentItems.map { it.id }
                                            if (selectedItemIds.containsAll(allIds)) {
                                                selectedItemIds.clear()
                                            } else {
                                                selectedItemIds.clear()
                                                selectedItemIds.addAll(allIds)
                                            }
                                        }
                                    )

                                    // 2. Favorite (Replaces duplicate Trash; bulk toggle favorite)
                                    DropdownMenuItem(
                                        text = { Text(if (areAllFavorites) stringResource(R.string.unfavorite) else stringResource(R.string.favorite)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (areAllFavorites) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                                contentDescription = null,
                                                tint = if (areAllFavorites) Color.Red else LocalContentColor.current,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        enabled = selectedMedia.isNotEmpty(),
                                        onClick = {
                                            showMoreMenu = false
                                            val uris = selectedMedia.map { it.uri.toString() }
                                            onToggleFavorites(uris)
                                            val msg = if (areAllFavorites) {
                                                context.getString(R.string.removed_from_favorites)
                                            } else {
                                                context.getString(R.string.added_to_favorites)
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    )

                                    // 3. Print (Photos only; dim/disabled if any video is selected)
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.print)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Print,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        enabled = isPrintEnabled,
                                        onClick = {
                                            showMoreMenu = false
                                            PrintUtils.printImages(context, selectedMedia)
                                        }
                                    )
                                }
                            }
                        } else {
                            if (currentTab == Tab.Videos) {
                                IconButton(
                                    onClick = {
                                        isShortsModeActive = !isShortsModeActive
                                        prefs.edit().putBoolean("video_shorts_mode", isShortsModeActive).apply()
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = CustomIcons.KeyboardDoubleArrowDown,
                                        contentDescription = "TikTok Scrolling Video Mode",
                                        tint = if (isShortsModeActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (currentTab == Tab.Media || currentTab == Tab.Videos || currentTab == Tab.Images || (currentTab == Tab.Console && selectedAlbum != null)) {
                                IconButton(
                                    onClick = {
                                        isFavoriteFilterActive = !isFavoriteFilterActive
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFavoriteFilterActive) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "Favorites Only",
                                        tint = if (isFavoriteFilterActive) Color.Red else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "More Options",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                GalleryDropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    if (isFavoriteFilterActive) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.export_favorites)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.UploadFile,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                val favCount = mediaItems.count { it.isFavorite }
                                                if (favCount == 0) {
                                                    Toast.makeText(context, context.getString(R.string.no_favorites_to_export), Toast.LENGTH_SHORT).show()
                                                } else {
                                                    val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                                                    exportFavoritesLauncher.launch("favorites_$dateStr.txt")
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.import_favorites)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.FileDownload,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                importFavoritesLauncher.launch(arrayOf("text/plain", "text/*", "*/*"))
                                            }
                                        )
                                    }

                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.select_items)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            isSelectionMode = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.trash)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = CustomIcons.Delete,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onNavigateToRoute("trash")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Bottom Bar (Classic full-width NavigationBar or Floating Pill Dock)
        AnimatedVisibility(
            visible = !isSelectionMode,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(250)),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            if (useClassicTaskbar) {
                ClassicBottomBar(
                    tabs = reorderableTabs,
                    currentTab = currentTab,
                    onTabSelect = { newTab ->
                        if (newTab == currentTab && newTab == Tab.Console && selectedAlbum != null) {
                            selectedAlbumId = null
                        } else {
                            currentTab = newTab
                        }
                    },
                    hideLabels = hideNavigationLabels,
                    onOrderChanged = { newOrder ->
                        saveNavOrder(newOrder)
                    }
                )
            } else {
                FloatingBottomBar(
                    tabs = reorderableTabs,
                    currentTab = currentTab,
                    onTabSelect = { newTab ->
                        if (newTab == currentTab && newTab == Tab.Console && selectedAlbum != null) {
                            selectedAlbumId = null
                        } else {
                            currentTab = newTab
                        }
                    },
                    hideLabels = hideNavigationLabels,
                    animateIndicator = animateTaskbarIndicator,
                    onOrderChanged = { newOrder ->
                        saveNavOrder(newOrder)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MediaGridContent(
    groupedMedia: Map<String, List<MediaItem>>,
    gridLevel: GalleryGridLevel,
    isSelectionMode: Boolean = false,
    selectedItemIds: List<Long> = emptyList(),
    onToggleSelect: (Long) -> Unit = {},
    onEnterSelectionMode: (Long) -> Unit = {},
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    state: LazyGridState = rememberLazyGridState(),
    onItemClick: (MediaItem, List<MediaItem>) -> Unit,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    showResolutionBadges: Boolean = false,
    cardRoundedCorners: Boolean = true,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val fullFlattenedList = remember(groupedMedia) {
        groupedMedia.values.flatten()
    }

    val columnCount = gridLevel.columnCount

    if (groupedMedia.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No media files found.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        var accumulatedZoom = 1f
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val changes = event.changes
                            var count = 0
                            var p1: androidx.compose.ui.input.pointer.PointerInputChange? = null
                            var p2: androidx.compose.ui.input.pointer.PointerInputChange? = null
                            for (i in 0 until changes.size) {
                                val change = changes[i]
                                if (change.pressed) {
                                    count++
                                    if (count == 1) p1 = change
                                    else if (count == 2) {
                                        p2 = change
                                        break
                                    }
                                }
                            }
                            if (count >= 2 && p1 != null && p2 != null) {
                                val prevDistance = (p1.previousPosition - p2.previousPosition).getDistance()
                                val currDistance = (p1.position - p2.position).getDistance()
                                if (prevDistance > 0f && currDistance > 0f) {
                                    val zoom = currDistance / prevDistance
                                    accumulatedZoom *= zoom
                                    if (accumulatedZoom > 1.25f) {
                                        onZoomIn()
                                        accumulatedZoom = 1f
                                    } else if (accumulatedZoom < 0.80f) {
                                        onZoomOut()
                                        accumulatedZoom = 1f
                                    }
                                    for (i in 0 until changes.size) {
                                        changes[i].consume()
                                    }
                                }
                            } else {
                                accumulatedZoom = 1f
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            val sidePadding = when {
                columnCount >= 10 -> 1.dp
                columnCount >= 7 -> 2.dp
                else -> 4.dp
            }
            val topPadding = 64.dp + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val bottomPadding = 96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            var isFastScrolling by remember { mutableStateOf(false) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columnCount),
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                    top = topPadding,
                    bottom = bottomPadding
                )
            ) {
                groupedMedia.forEach { (headerDate, itemsInGroup) ->
                    item(
                        span = { GridItemSpan(columnCount) },
                        key = "header_${gridLevel.name}_$headerDate",
                        contentType = "header"
                    ) {
                        Text(
                            text = headerDate,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .padding(
                                    top = 12.dp,
                                    bottom = 6.dp
                                )
                        )
                    }

                    items(
                        itemsInGroup,
                        key = { it.id },
                        contentType = { if (it.isVideo) "video" else "image" }
                    ) { item ->
                        val isSelected = item.id in selectedItemIds
                        MediaGridItem(
                            item = item,
                            columnCount = columnCount,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            showResolutionBadge = showResolutionBadges,
                            roundedCorners = cardRoundedCorners,
                            isFastScrolling = isFastScrolling,
                            onClick = {
                                if (isSelectionMode) {
                                    onToggleSelect(item.id)
                                } else {
                                    onItemClick(item, fullFlattenedList)
                                }
                            },
                            onLongClick = {
                                if (!isSelectionMode) {
                                    onEnterSelectionMode(item.id)
                                } else {
                                    onToggleSelect(item.id)
                                }
                            },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                    }
                }
            }

            FastScrollbar(
                gridState = state,
                mediaItems = fullFlattenedList,
                groupedMedia = groupedMedia,
                gridLevel = gridLevel,
                columnCount = columnCount,
                accentColor = accentColor,
                onFastScrollStateChange = { isFastScrolling = it },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

@Composable
private fun ConsoleContent(
    albums: List<Album>,
    state: LazyGridState = rememberLazyGridState(),
    cardRoundedCorners: Boolean = true,
    onAlbumClick: (Album) -> Unit
) {
    val context = LocalContext.current
    val iconColor = MaterialTheme.colorScheme.primary
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val albumShape = if (cardRoundedCorners) RoundedCornerShape(16.dp) else RectangleShape
    val albumCoverShape = if (cardRoundedCorners) RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp) else RectangleShape

    if (albums.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No albums found",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
        }
    } else {
        val topPadding = 64.dp + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottomPadding = 96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = topPadding,
                bottom = bottomPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(albums, key = { it.id }, contentType = { "album" }) { album ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(albumShape)
                        .clickable {
                            onAlbumClick(album)
                        },
                    shape = albumShape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(albumCoverShape)
                        ) {
                            if (album.coverUri != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(album.coverUri)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = album.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .align(Alignment.Center),
                                    tint = iconColor
                                )
                            }

                            if (album.isOnSdCard) {
                                Icon(
                                    imageVector = CustomIcons.SdCard,
                                    contentDescription = "SD Card",
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                        .align(Alignment.TopEnd),
                                    tint = Color.White
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = album.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                text = "${album.itemCount} items",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
        }
    }
}

