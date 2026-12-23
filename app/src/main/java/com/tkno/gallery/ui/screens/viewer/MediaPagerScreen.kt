package com.tkno.gallery.ui.screens.viewer

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.layout.ContentScale
import androidx.print.PrintHelper
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import com.tkno.gallery.R
import com.tkno.gallery.util.PrintUtils
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.data.repository.SettingsManager
import com.tkno.gallery.ui.components.AmbientGlowBackground
import com.tkno.gallery.ui.components.CustomIcons
import com.tkno.gallery.ui.components.GalleryDropdownMenu
import com.tkno.gallery.ui.components.WaterRippleOverlay
import com.tkno.gallery.ui.screens.player.VideoPlayerScreen
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.tkno.gallery.util.ExifData
import com.tkno.gallery.util.ExifUtils
import com.tkno.gallery.util.MediaMetadataUtils
import com.tkno.gallery.util.GoogleLensUtils
import androidx.media3.exoplayer.ExoPlayer
import com.tkno.gallery.util.PipUtils
import com.tkno.gallery.util.VideoEngineManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun MediaPagerScreen(
    mediaItems: List<MediaItem>,
    initialIndex: Int,
    onBackClick: () -> Unit,
    isExternalViewerMode: Boolean = false,
    onCurrentItemChanged: ((MediaItem) -> Unit)? = null,
    onToggleFavorite: ((MediaItem) -> Unit)? = null,
    onDeleteMediaItem: ((MediaItem) -> Unit)? = null,
    onEditClick: ((MediaItem) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val capsuleBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
    val capsuleContent = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val capsuleElevation = if (isDark) 0.dp else 4.dp

    if (mediaItems.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) Color.Black else MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    var isExiting by remember { mutableStateOf(false) }

    val isViewerSettled by remember(sharedTransitionScope, animatedVisibilityScope) {
        derivedStateOf {
            if (isExiting) return@derivedStateOf false
            val transitionDone = animatedVisibilityScope == null ||
                (animatedVisibilityScope.transition.currentState == EnterExitState.Visible &&
                    animatedVisibilityScope.transition.targetState == EnterExitState.Visible)
            transitionDone && sharedTransitionScope?.isTransitionActive != true
        }
    }

    val currentOnBackClick by rememberUpdatedState(onBackClick)
    // Intercept system back button / gesture so SurfaceView detaches before the exit zoom starts
    val onBackHandler: () -> Unit = {
        if (!isExiting) {
            isExiting = true
            currentOnBackClick()
        }
    }
    BackHandler {
        onBackHandler()
    }

    val startIndex = initialIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { mediaItems.size })

    // Keep pager synchronized if initialIndex changes externally
    LaunchedEffect(initialIndex) {
        val target = initialIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
        if (mediaItems.isNotEmpty() && pagerState.currentPage != target) {
            try {
                pagerState.scrollToPage(target)
            } catch (_: Throwable) {}
        }
    }

    LaunchedEffect(pagerState.currentPage, mediaItems) {
        val current = mediaItems.getOrNull(pagerState.currentPage)
        if (current != null) {
            onCurrentItemChanged?.invoke(current)
        }
    }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() as? ComponentActivity }

    val prefs = remember(context) { context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE) }
    val useClassicViewerBar by SettingsManager.classicViewerBar.collectAsState()
    val ambientModeEnabled by SettingsManager.ambientMode.collectAsState()

    var pendingDeleteItem by remember { mutableStateOf<MediaItem?>(null) }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingDeleteItem?.let { item ->
                onDeleteMediaItem?.invoke(item)
            }
        }
        pendingDeleteItem = null
    }

    LaunchedEffect(mediaItems.size) {
        if (mediaItems.isNotEmpty() && pagerState.currentPage >= mediaItems.size) {
            pagerState.scrollToPage(mediaItems.size - 1)
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var isInPipMode by remember {
        mutableStateOf(activity?.isInPictureInPictureMode == true)
    }

    DisposableEffect(activity) {
        if (activity != null) {
            val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
                isInPipMode = info.isInPictureInPictureMode
            }
            activity.addOnPictureInPictureModeChangedListener(listener)
            onDispose {
                activity.removeOnPictureInPictureModeChangedListener(listener)
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        } else {
            onDispose {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var showBars by remember { mutableStateOf(false) }
    var isInitialRevealPending by remember { mutableStateOf(true) }

    // Reveal floating capsules once the enter zoom settles so insets/bars don't jank the transition
    LaunchedEffect(Unit) {
        snapshotFlow { isViewerSettled }.collect { settled ->
            if (settled) {
                if (isInitialRevealPending && !isInPipMode) {
                    showBars = true
                }
                isInitialRevealPending = false
            }
        }
    }

    val window = activity?.window
    val insetsController = remember(window) {
        window?.let { WindowCompat.getInsetsController(it, it.decorView) }
    }

    DisposableEffect(showBars, insetsController, isInPipMode, isInitialRevealPending) {
        insetsController?.let { controller ->
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if ((showBars || isInitialRevealPending) && !isInPipMode) {
                controller.show(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.statusBars())
            }
        }
        onDispose {
            insetsController?.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    var showExifSheet by remember { mutableStateOf(false) }
    var showWallpaperSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var exifData by remember { mutableStateOf<ExifData?>(null) }
    var isZoomedIn by remember { mutableStateOf(false) }
    var isVideoScrubbing by remember { mutableStateOf(false) }
    var resetZoomTrigger by remember { mutableIntStateOf(0) }
    var captureFrameTrigger by remember { mutableIntStateOf(0) }
    var isVideoLooping by remember { mutableStateOf(true) }
    var isRippleAnimating by remember { mutableStateOf(false) }

    val currentItem = mediaItems.getOrNull(pagerState.currentPage)
        ?: mediaItems.getOrNull(startIndex)
        ?: mediaItems.lastOrNull()

    // Lazily managed single ExoPlayer reused across video pages to prevent MediaCodec exhaustion on swipes
    val videoPlayerHolder = remember(context) {
        object {
            var player: ExoPlayer? = null
            fun getOrCreate(): ExoPlayer =
                player ?: VideoEngineManager.createHardenedPlayer(context).also { player = it }

            fun pauseIfCreated() {
                player?.let {
                    it.playWhenReady = false
                    it.pause()
                }
            }

            fun stopIfCreated() {
                player?.let {
                    it.playWhenReady = false
                    it.stop()
                    it.clearMediaItems()
                }
            }

            fun release() {
                player?.let {
                    it.stop()
                    it.clearMediaItems()
                    it.release()
                }
                player = null
            }
        }
    }

    DisposableEffect(videoPlayerHolder) {
        onDispose {
            videoPlayerHolder.release()
        }
    }

    LaunchedEffect(currentItem?.isVideo) {
        if (currentItem?.isVideo != true) {
            isVideoScrubbing = false
            videoPlayerHolder.stopIfCreated()
        }
    }

    LaunchedEffect(isViewerSettled) {
        if (!isViewerSettled) {
            videoPlayerHolder.pauseIfCreated()
        }
    }

    LaunchedEffect(isInPipMode) {
        showMoreMenu = false
        showExifSheet = false
        showWallpaperSheet = false
        if (!isInPipMode) {
            // When returning from PiP, hide bars for clean video playback
            showBars = false
        }
    }

    LaunchedEffect(showBars, currentItem?.isVideo, showMoreMenu, showExifSheet, showWallpaperSheet, isVideoScrubbing) {
        if (showBars && currentItem?.isVideo == true && !showMoreMenu && !showExifSheet && !showWallpaperSheet && !isVideoScrubbing) {
            delay(3500L)
            showBars = false
        }
    }

    if (currentItem == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) Color.Black else MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    fun deleteCurrentItem() {
        val itemToDelete = currentItem
        pendingDeleteItem = itemToDelete
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            coroutineScope.launch {
                try {
                    val intentSender = withContext(Dispatchers.IO) {
                        MediaStore.createTrashRequest(
                            context.contentResolver,
                            listOf(itemToDelete.uri),
                            true
                        ).intentSender
                    }
                    deleteLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                } catch (e: Exception) {
                    e.printStackTrace()
                    pendingDeleteItem = null
                }
            }
        } else {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val rows = context.contentResolver.delete(itemToDelete.uri, null, null)
                    withContext(Dispatchers.Main) {
                        if (rows > 0) {
                            onDeleteMediaItem?.invoke(itemToDelete)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    withContext(Dispatchers.Main) {
                        pendingDeleteItem = null
                    }
                }
            }
        }
    }

    LaunchedEffect(currentItem.uri) {
        if (!currentItem.isVideo) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                exifData = ExifUtils.readExif(context, currentItem.uri)
            }
        } else {
            exifData = null
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        isZoomedIn = false
        isVideoScrubbing = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color.Black else MaterialTheme.colorScheme.background)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isZoomedIn && !isVideoScrubbing,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 16.dp,
            key = { index -> mediaItems.getOrNull(index)?.uri?.toString() ?: index.toString() }
        ) { page ->
            val item = mediaItems[page]
            val isCurrentPage = (pagerState.currentPage == page)

            var contentModifier = Modifier
                .fillMaxSize()
                .clipToBounds()
            val isSharedPage = (page == pagerState.currentPage)
            if (isSharedPage && sharedTransitionScope != null && animatedVisibilityScope != null && item.id > 0L) {
                with(sharedTransitionScope) {
                    contentModifier = contentModifier.sharedElement(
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

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                // Photos keep the exact same static AmbientGlowBackground mechanism;
                // Video pages also show the matching static thumbnail glow during swipes/loading so
                // there is zero black flash before LiveAmbientVideoView smoothly fades in on top.
                AmbientGlowBackground(
                    mediaUri = item.uri,
                    modifier = Modifier.fillMaxSize(),
                    enabled = ambientModeEnabled
                )

                if (item.isVideo) {
                    Box(
                        modifier = contentModifier
                    ) {
                        // Continuous video thumbnail placeholder matching grid cache config for instant zero-decode zoom
                        AsyncImage(
                            model = remember(item.uri) {
                                ImageRequest.Builder(context)
                                    .data(item.uri)
                                    .size(384)
                                    .precision(Precision.INEXACT)
                                    .bitmapConfig(Bitmap.Config.HARDWARE)
                                    .crossfade(false)
                                    .memoryCachePolicy(CachePolicy.ENABLED)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .build()
                            },
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Defer ExoPlayer/SurfaceView/MediaCodec creation until the shared-element zoom settles,
                        // and detach immediately on exit so SurfaceView never fights animated bounds.
                        if (isCurrentPage && isViewerSettled) {
                            VideoPlayerScreen(
                                videoUri = item.uri,
                                videoTitle = item.name,
                                onBackClick = onBackHandler,
                                showControls = showBars,
                                onTap = {
                                    isInitialRevealPending = false
                                    showBars = !showBars
                                },
                                onSwipeUp = { showExifSheet = true },
                                onNextClick = if (page < mediaItems.size - 1) {
                                    {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(page + 1)
                                        }
                                    }
                                } else null,
                                onPreviousClick = if (page > 0) {
                                    {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(page - 1)
                                        }
                                    }
                                } else null,
                                captureFrameTrigger = captureFrameTrigger,
                                isLooping = isVideoLooping,
                                sharedPlayer = videoPlayerHolder.getOrCreate(),
                                onScrubbingChanged = { scrubbing ->
                                    isVideoScrubbing = scrubbing
                                }
                            )
                        }
                    }
                } else {
                    TilingImageView(
                        imageUri = item.uri,
                        mimeType = item.mimeType,
                        fileName = item.name,
                        isCurrentPage = isCurrentPage,
                        showControls = showBars,
                        modifier = contentModifier,
                        resetZoomTrigger = resetZoomTrigger,
                        onTap = {
                            isInitialRevealPending = false
                            showBars = !showBars
                        },
                        onSwipeUp = { showExifSheet = true },
                        onZoomStateChanged = { zoomed ->
                            if (isCurrentPage) {
                                isZoomedIn = zoomed
                            }
                        }
                    )
                }
            }
        }

        // Top Floating Action Controls (Back Circle & Capsule: FitScreen + Rotate + More)
        AnimatedVisibility(
            visible = showBars && !isInPipMode,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Back / Close Button in a Circle
                    Surface(
                        shape = CircleShape,
                        color = capsuleBg,
                        contentColor = capsuleContent,
                        shadowElevation = capsuleElevation,
                        modifier = Modifier.size(44.dp)
                    ) {
                        IconButton(
                            onClick = onBackHandler,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = if (isExternalViewerMode) Icons.Default.Close else CustomIcons.ChevronLeft,
                                contentDescription = stringResource(if (isExternalViewerMode) R.string.close else R.string.back),
                                tint = capsuleContent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Capsule containing FitScreen (when zoomed), Rotate, and Three Dots (More)
                    Surface(
                        shape = CircleShape,
                        color = capsuleBg,
                        contentColor = capsuleContent,
                        shadowElevation = capsuleElevation,
                        modifier = Modifier
                            .height(44.dp)
                            .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            // FitScreen Button (Only visible when image is zoomed in, placed to the left of Rotate)
                            AnimatedVisibility(
                                visible = !currentItem.isVideo && isZoomedIn,
                                enter = fadeIn() + expandHorizontally(),
                                exit = fadeOut() + shrinkHorizontally()
                            ) {
                                IconButton(
                                    onClick = {
                                        resetZoomTrigger++
                                        isZoomedIn = false
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = CustomIcons.ExpandContent,
                                        contentDescription = "Fit to Screen",
                                        tint = capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            // Capture Video Frame Button (Only visible when current media is video, placed to the left of Rotate)
                            AnimatedVisibility(
                                visible = currentItem.isVideo,
                                enter = fadeIn() + expandHorizontally(),
                                exit = fadeOut() + shrinkHorizontally()
                            ) {
                                IconButton(
                                    onClick = {
                                        captureFrameTrigger++
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = CustomIcons.ScreenshotFrame2,
                                        contentDescription = "Capture Frame",
                                        tint = capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            // Rotate Screen Button
                            IconButton(
                                onClick = {
                                    val act = context.findActivity() ?: return@IconButton
                                    if (isLandscape) {
                                        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    } else {
                                        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    }
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = CustomIcons.MobileRotate,
                                    contentDescription = "Rotate Screen",
                                    tint = if (isLandscape) MaterialTheme.colorScheme.primary else capsuleContent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Three Dots Button (Viewer Menu: Details, Copy to clipboard, Set as wallpaper, Print)
                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "More Options",
                                        tint = capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                GalleryDropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    // 1. Details
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.details)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Info,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            showExifSheet = true
                                        }
                                    )

                                    // 2. Copy to clipboard
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.copy_to_clipboard)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            copyMediaToClipboard(context, currentItem)
                                        }
                                    )

                                    // 3. Set as wallpaper
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.set_as_wallpaper)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Wallpaper,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            showWallpaperSheet = true
                                        }
                                    )

                                    // 4. Print (Images or video frame)
                                    if (!currentItem.isVideo) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.print)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Print,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                printMedia(context, currentItem)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Action Bar (Capsule matching top bar size or classic)
        AnimatedVisibility(
            visible = showBars && !isInPipMode,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
            modifier = if (useClassicViewerBar) {
                Modifier.align(Alignment.BottomCenter)
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            }
        ) {
            val barBgColor = if (useClassicViewerBar) {
                if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
            } else {
                capsuleBg
            }
            val barContentColor = capsuleContent
            val barElevation = capsuleElevation

            val primaryActions: @Composable RowScope.() -> Unit = {
                // Share
                IconButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = currentItem.mimeType
                            putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Media"))
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = CustomIcons.Share,
                        contentDescription = "Share",
                        tint = barContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Live Text / Google Lens (Images only)
                if (!currentItem.isVideo) {
                    IconButton(
                        onClick = {
                            if (!isRippleAnimating) {
                                isRippleAnimating = true
                                coroutineScope.launch {
                                    delay(320L)
                                    GoogleLensUtils.launchLens(context, currentItem.uri, currentItem.mimeType)
                                    delay(400L)
                                    isRippleAnimating = false
                                }
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = CustomIcons.CenterFocusStrong,
                            contentDescription = stringResource(R.string.live_text),
                            tint = if (isRippleAnimating) MaterialTheme.colorScheme.primary else barContentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Favorite
                val isFav = currentItem.isFavorite
                IconButton(
                    onClick = { onToggleFavorite?.invoke(currentItem) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Filled.Favorite else CustomIcons.Favorite,
                        contentDescription = if (isFav) "Unfavorite" else "Favorite",
                        tint = if (isFav) Color.Red else barContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Edit
                IconButton(
                    onClick = { onEditClick?.invoke(currentItem) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = CustomIcons.Edit,
                        contentDescription = "Edit",
                        tint = barContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Trash
                IconButton(
                    onClick = { deleteCurrentItem() },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = CustomIcons.Delete,
                        contentDescription = "Trash",
                        tint = barContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            val videoActions: @Composable RowScope.() -> Unit = {
                // Loop Video Toggle Button
                IconButton(
                    onClick = { isVideoLooping = !isVideoLooping },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = CustomIcons.Repeat,
                        contentDescription = "Loop Video",
                        tint = if (isVideoLooping) MaterialTheme.colorScheme.primary else barContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Picture in Picture (Pop-up) Button
                IconButton(
                    onClick = {
                        showMoreMenu = false
                        showBars = false
                        PipUtils.enterPip(context, true, currentItem.width, currentItem.height)
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = CustomIcons.PictureInPicture,
                        contentDescription = "Picture in Picture",
                        tint = barContentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (useClassicViewerBar) {
                Surface(
                    color = barBgColor,
                    shape = RoundedCornerShape(0.dp),
                    contentColor = barContentColor,
                    shadowElevation = barElevation,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .height(52.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        primaryActions()
                        if (currentItem.isVideo) {
                            videoActions()
                        }
                    }
                }
            } else if (currentItem.isVideo) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerActionCapsule(
                        backgroundColor = barBgColor,
                        contentColor = barContentColor,
                        shadowElevation = barElevation,
                        content = videoActions
                    )
                    ViewerActionCapsule(
                        backgroundColor = barBgColor,
                        contentColor = barContentColor,
                        shadowElevation = barElevation,
                        content = primaryActions
                    )
                }
            } else {
                ViewerActionCapsule(
                    backgroundColor = barBgColor,
                    contentColor = barContentColor,
                    shadowElevation = barElevation,
                    content = primaryActions
                )
            }
        }

        // Water Ripple Animation (Themed with app blue color)
        if (isRippleAnimating && !currentItem.isVideo) {
            WaterRippleOverlay(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Details BottomSheet
        if (showExifSheet) {
            val meta = remember(currentItem.uri) {
                MediaMetadataUtils.extractMetadata(context, currentItem)
            }

            ModalBottomSheet(
                onDismissRequest = { showExifSheet = false },
                containerColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                ) {
                    Text(
                        text = "Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    // General Information
                    DetailRow(label = "Filename", value = meta.filename)
                    DetailRow(
                        label = "Resolution",
                        value = meta.resolution + if (meta.badgeLabel.isNotEmpty()) " (${meta.badgeLabel})" else ""
                    )
                    if (meta.fps.isNotEmpty()) {
                        DetailRow(label = "Frame Rate (FPS)", value = meta.fps)
                    }
                    if (meta.megapixels.isNotEmpty()) {
                        DetailRow(label = "Megapixels", value = meta.megapixels)
                    }
                    if (meta.aspectRatio.isNotEmpty()) {
                        DetailRow(label = "Aspect Ratio", value = meta.aspectRatio)
                    }
                    DetailRow(label = "File Size", value = meta.fileSize)
                    DetailRow(label = "Date & Time", value = meta.dateAdded)
                    DetailRow(label = "Format / MIME", value = meta.mimeType)

                    // Directory & Storage Location
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    if (meta.parentFolder.isNotEmpty()) {
                        DetailRow(label = "Folder", value = meta.parentFolder)
                    }
                    if (meta.fullDirectory.isNotEmpty()) {
                        DetailRow(label = "Full Directory", value = meta.fullDirectory)
                    }

                    // Media Specific Details
                    if (meta.isVideo) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                        if (meta.duration.isNotEmpty()) DetailRow(label = "Duration", value = meta.duration)
                        if (meta.bitrate.isNotEmpty()) DetailRow(label = "Bitrate", value = meta.bitrate)
                        if (meta.videoCodec.isNotEmpty()) DetailRow(label = "Video Codec", value = meta.videoCodec)
                        if (meta.audioCodec.isNotEmpty()) DetailRow(label = "Audio Codec", value = meta.audioCodec)
                        if (meta.rotation.isNotEmpty()) DetailRow(label = "Rotation", value = meta.rotation)
                    } else {
                        // Image / EXIF Specific Details
                        if (meta.cameraModel.isNotEmpty() || meta.aperture.isNotEmpty() || meta.iso.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                            if (meta.cameraModel.isNotEmpty()) DetailRow(label = "Camera", value = "${meta.cameraMake} ${meta.cameraModel}".trim())
                            if (meta.aperture.isNotEmpty()) DetailRow(label = "Aperture", value = meta.aperture)
                            if (meta.exposureTime.isNotEmpty()) DetailRow(label = "Shutter Speed", value = meta.exposureTime)
                            if (meta.iso.isNotEmpty()) DetailRow(label = "ISO Speed", value = meta.iso)
                            if (meta.focalLength.isNotEmpty()) DetailRow(label = "Focal Length", value = meta.focalLength + if (meta.focalLength35mm.isNotEmpty()) " (${meta.focalLength35mm})" else "")
                            if (meta.flash.isNotEmpty()) DetailRow(label = "Flash", value = meta.flash)
                            if (meta.whiteBalance.isNotEmpty()) DetailRow(label = "White Balance", value = meta.whiteBalance)
                            if (meta.colorSpace.isNotEmpty()) DetailRow(label = "Color Space", value = meta.colorSpace)
                            if (meta.gpsCoordinates.isNotEmpty()) DetailRow(label = "GPS Coordinates", value = meta.gpsCoordinates)
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }

        // Wallpaper BottomSheet
        if (showWallpaperSheet) {
            WallpaperBottomSheet(
                mediaItem = currentItem,
                onDismissRequest = { showWallpaperSheet = false }
            )
        }
    }
}

private fun copyMediaToClipboard(context: Context, item: MediaItem) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newUri(context.contentResolver, item.name.ifEmpty { "Image" }, item.uri)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        e.printStackTrace()
        Toast.makeText(context, context.getString(R.string.copy_failed), Toast.LENGTH_SHORT).show()
    }
}

private fun printMedia(context: Context, item: MediaItem) {
    if (!item.isVideo) {
        PrintUtils.printImages(context, listOf(item))
    } else {
        if (!PrintHelper.systemSupportsPrint()) {
            Toast.makeText(context, context.getString(R.string.print_not_supported), Toast.LENGTH_SHORT).show()
            return
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, item.uri)
            val frame = retriever.getFrameAtTime()
            if (frame != null) {
                val printHelper = PrintHelper(context).apply {
                    scaleMode = PrintHelper.SCALE_MODE_FIT
                }
                printHelper.printBitmap("Gallery - ${item.name.ifEmpty { "Photo" }}", frame)
            } else {
                Toast.makeText(context, context.getString(R.string.print_failed), Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, context.getString(R.string.print_failed), Toast.LENGTH_SHORT).show()
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
}

@Composable
private fun ViewerActionCapsule(
    backgroundColor: Color,
    contentColor: Color,
    shadowElevation: androidx.compose.ui.unit.Dp,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        color = backgroundColor,
        shape = CircleShape,
        contentColor = contentColor,
        shadowElevation = shadowElevation,
        modifier = Modifier
            .height(44.dp)
            .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
    ) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = textColor.copy(alpha = 0.7f),
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(0.6f)
        )
    }
}
