package com.tkno.gallery.ui.screens.player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tkno.gallery.R
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.data.repository.SettingsManager
import com.tkno.gallery.ui.components.AmbientGlowBackground
import com.tkno.gallery.ui.components.CustomIcons
import com.tkno.gallery.ui.components.LiveAmbientVideoView
import com.tkno.gallery.ui.components.ScrubberThumb
import com.tkno.gallery.util.FormatUtils
import com.tkno.gallery.util.PipUtils
import com.tkno.gallery.util.VideoEngineManager
import com.tkno.gallery.util.VideoFrameCaptureUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun ShortsPlayerScreen(
    mediaItems: List<MediaItem>,
    initialIndex: Int,
    onBackClick: () -> Unit,
    onCurrentItemChanged: ((MediaItem) -> Unit)? = null,
    onToggleFavorite: ((MediaItem) -> Unit)? = null,
    onDeleteMediaItem: ((MediaItem) -> Unit)? = null,
    onEditClick: ((MediaItem) -> Unit)? = null
) {
    if (mediaItems.isEmpty()) {
        LaunchedEffect(Unit) { onBackClick() }
        return
    }

    BackHandler {
        onBackClick()
    }

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val coroutineScope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() as? ComponentActivity }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scrubberShape by SettingsManager.videoScrubberShape.collectAsState()
    val capsuleBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
    val capsuleContent = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val capsuleElevation = if (isDark) 0.dp else 4.dp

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

    val startIndex = initialIndex.coerceIn(0, mediaItems.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = startIndex,
        pageCount = { mediaItems.size }
    )

    // Single shared ExoPlayer across the entire Shorts pager to avoid MediaCodec exhaustion during fast swiping
    val sharedExoPlayer = remember(context) {
        VideoEngineManager.createHardenedPlayer(context)
    }
    DisposableEffect(sharedExoPlayer) {
        onDispose {
            sharedExoPlayer.stop()
            sharedExoPlayer.clearMediaItems()
            sharedExoPlayer.release()
        }
    }

    LaunchedEffect(pagerState.currentPage, mediaItems) {
        val current = mediaItems.getOrNull(pagerState.currentPage)
        if (current != null) {
            onCurrentItemChanged?.invoke(current)
        }
    }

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

    fun deleteItem(item: MediaItem) {
        pendingDeleteItem = item
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            coroutineScope.launch {
                try {
                    val intentSender = withContext(Dispatchers.IO) {
                        MediaStore.createTrashRequest(
                            context.contentResolver,
                            listOf(item.uri),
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
                    val rows = context.contentResolver.delete(item.uri, null, null)
                    withContext(Dispatchers.Main) {
                        if (rows > 0) {
                            onDeleteMediaItem?.invoke(item)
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

    fun shareItem(item: MediaItem) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = if (item.mimeType.isNotBlank()) item.mimeType else "video/*"
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Video"))
    }

    var isScrubbingAny by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
    ) {
        VerticalPager(
            state = pagerState,
            userScrollEnabled = !isScrubbingAny,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
            key = { index -> mediaItems.getOrNull(index)?.id ?: index }
        ) { page ->
            val item = mediaItems.getOrNull(page)
            if (item != null) {
                val isCurrentPage = (pagerState.currentPage == page)
                ShortsVideoPageItem(
                    item = item,
                    isCurrentPage = isCurrentPage,
                    sharedPlayer = sharedExoPlayer,
                    isInPipMode = isInPipMode,
                    onToggleFavorite = { onToggleFavorite?.invoke(item) },
                    onEditClick = { onEditClick?.invoke(item) },
                    onDeleteClick = { deleteItem(item) },
                    onShareClick = { shareItem(item) },
                    onScrubbingChanged = { scrubbing ->
                        isScrubbingAny = scrubbing
                    }
                )
            }
        }

        // Top-Left Floating Back Button
        if (!isInPipMode) {
            Surface(
                shape = CircleShape,
                color = capsuleBg,
                contentColor = capsuleContent,
                tonalElevation = 0.dp,
                shadowElevation = capsuleElevation,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 8.dp)
                    .size(44.dp)
                    .align(Alignment.TopStart)
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = CustomIcons.ChevronLeft,
                        contentDescription = "Back",
                        tint = capsuleContent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShortsVideoPageItem(
    item: MediaItem,
    isCurrentPage: Boolean,
    sharedPlayer: ExoPlayer,
    isInPipMode: Boolean,
    onToggleFavorite: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onShareClick: () -> Unit,
    onScrubbingChanged: (Boolean) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scrubberShape by SettingsManager.videoScrubberShape.collectAsState()
    val ambientModeEnabled by SettingsManager.ambientMode.collectAsState()
    val capsuleBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
    val capsuleContent = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val capsuleElevation = if (isDark) 0.dp else 4.dp
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val coroutineScope = rememberCoroutineScope()
    val primaryAccent = MaterialTheme.colorScheme.primary

    val haptic = LocalHapticFeedback.current

    var isPlaying by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isScrubbing by remember(item.uri) { mutableStateOf(false) }
    var wasPlayingBeforeScrub by remember(item.uri) { mutableStateOf(false) }
    var scrubFraction by remember(item.uri) { mutableFloatStateOf(0f) }
    var playbackError by remember(item.uri, isCurrentPage) { mutableStateOf<String?>(null) }
    var autoRetryCount by remember(item.uri, isCurrentPage) { mutableIntStateOf(0) }
    var currentPositionMs by remember(item.uri) { mutableLongStateOf(0L) }
    var durationMs by remember(item.uri) { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var videoWidth by remember(item.uri) { mutableIntStateOf(0) }
    var videoHeight by remember(item.uri) { mutableIntStateOf(0) }
    var videoPixelRatio by remember(item.uri) { mutableFloatStateOf(1f) }
    var videoFps by remember(item.uri) { mutableFloatStateOf(0f) }
    var isFirstFrameRendered by remember(item.uri) { mutableStateOf(false) }
    var isCapturingFrame by remember { mutableStateOf(false) }
    var currentSurfaceView by remember { mutableStateOf<View?>(null) }
    var showPlayPauseIndicator by remember { mutableStateOf(false) }
    var isCapsuleExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            isCapsuleExpanded = false
        }
    }

    LaunchedEffect(isInPipMode) {
        isCapsuleExpanded = false
    }

    LaunchedEffect(isCapsuleExpanded) {
        if (isCapsuleExpanded) {
            delay(4000L)
            isCapsuleExpanded = false
        }
    }

    // Double-tap heart pop animation states
    val heartScale = remember { Animatable(0f) }
    val heartAlpha = remember { Animatable(0f) }
    val heartRotation = remember { Animatable(0f) }
    var showDoubleTapHeart by remember { mutableStateOf(false) }

    fun triggerDoubleTapLike() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!item.isFavorite) {
            onToggleFavorite()
        }
        coroutineScope.launch {
            showDoubleTapHeart = true
            heartRotation.snapTo((-15..15).random().toFloat())
            heartScale.snapTo(0.2f)
            heartAlpha.snapTo(1f)
            // Pop in with bouncy spring
            heartScale.animateTo(
                targetValue = 1.35f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
            heartScale.animateTo(
                targetValue = 1.15f,
                animationSpec = tween(100)
            )
            delay(280)
            // Float upwards and fade out
            launch {
                heartScale.animateTo(1.55f, tween(250))
            }
            heartAlpha.animateTo(0f, tween(250))
            showDoubleTapHeart = false
        }
    }

    val exoPlayer: ExoPlayer? = if (isCurrentPage) sharedPlayer else null

    DisposableEffect(exoPlayer, item.uri) {
        if (exoPlayer == null) return@DisposableEffect onDispose {}

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                when (playbackState) {
                    Player.STATE_READY -> {
                        playbackError = null
                        autoRetryCount = 0
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    }
                    Player.STATE_ENDED, Player.STATE_IDLE -> {
                        isBuffering = false
                    }
                }
            }

            override fun onRenderedFirstFrame() {
                isFirstFrameRendered = true
                isBuffering = false
                playbackError = null
                autoRetryCount = 0
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
                videoPixelRatio = if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1f
            }

            override fun onTracksChanged(tracks: Tracks) {
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_VIDEO) {
                        for (i in 0 until group.length) {
                            val format = group.getTrackFormat(i)
                            if (format.frameRate > 0f) {
                                videoFps = format.frameRate
                            }
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                error.printStackTrace()
                if (VideoEngineManager.isRecoverableError(error) &&
                    autoRetryCount < VideoEngineManager.MAX_AUTO_RETRIES
                ) {
                    autoRetryCount++
                    isBuffering = true
                    try {
                        exoPlayer.prepare()
                        exoPlayer.play()
                        return
                    } catch (_: Exception) {}
                }
                isBuffering = false
                playbackError = VideoEngineManager.describePlaybackError(error)
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Prepare media item AFTER listener is attached so no initial state/error events are missed
    LaunchedEffect(exoPlayer, item.uri) {
        if (exoPlayer == null) return@LaunchedEffect
        isFirstFrameRendered = false
        isBuffering = true
        playbackError = null
        autoRetryCount = 0
        currentPositionMs = 0L
        durationMs = 0L
        videoWidth = 0
        videoHeight = 0
        videoPixelRatio = 1f
        (currentSurfaceView as? LiveAmbientVideoView)?.resetFrameState()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItem(Media3Item.fromUri(item.uri))
        exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(isLooping, exoPlayer) {
        exoPlayer?.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Watchdog timeout: never leave the spinner frozen indefinitely if decoder/source stalls
    LaunchedEffect(exoPlayer, item.uri, isBuffering, playbackError) {
        if (exoPlayer != null && isBuffering && playbackError == null) {
            delay(VideoEngineManager.LOADING_TIMEOUT_MS)
            if (exoPlayer.playbackState == Player.STATE_BUFFERING ||
                (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.playWhenReady)
            ) {
                isBuffering = false
                playbackError = "Video loading timed out. The file may be too heavy or unsupported."
            }
        }
    }

    DisposableEffect(context, exoPlayer, isCurrentPage) {
        if (isCurrentPage && exoPlayer != null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action == PipUtils.ACTION_PIP_CONTROL) {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                exoPlayer.seekTo(0)
                            }
                            exoPlayer.play()
                        }
                    }
                }
            }
            val filter = IntentFilter(PipUtils.ACTION_PIP_CONTROL)
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            onDispose {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {}
                PipUtils.disableAutoPip(context)
            }
        } else {
            onDispose {}
        }
    }

    LaunchedEffect(isPlaying, videoWidth, videoHeight, isCurrentPage) {
        if (isCurrentPage) {
            PipUtils.updatePipParams(context, isPlaying, videoWidth, videoHeight)
        }
    }

    LaunchedEffect(isPlaying, isCurrentPage, isScrubbing) {
        if (isCurrentPage && exoPlayer != null && !isScrubbing) {
            while (isPlaying) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                delay(100L)
            }
        }
    }

    DisposableEffect(item.uri, isCurrentPage) {
        onDispose {
            if (isCurrentPage) {
                onScrubbingChanged(false)
            }
        }
    }

    val sliderInteractionSource = remember(item.uri) { MutableInteractionSource() }
    val isSliderPressed by sliderInteractionSource.collectIsPressedAsState()
    val isSliderDragged by sliderInteractionSource.collectIsDraggedAsState()

    val beginScrub: () -> Unit = {
        val player = exoPlayer
        if (player != null && !isScrubbing) {
            val dur = player.duration.coerceAtLeast(durationMs)
            if (dur > 0L) durationMs = dur
            val pos = player.currentPosition.coerceAtLeast(0L)
            currentPositionMs = pos
            scrubFraction = if (durationMs > 0L) (pos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            wasPlayingBeforeScrub = player.isPlaying ||
                (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE)
            isScrubbing = true
            onScrubbingChanged(true)
            player.pause()
        }
    }

    val finishScrub: () -> Unit = {
        val player = exoPlayer
        if (isScrubbing) {
            val clamped = scrubFraction.coerceIn(0f, 1f)
            if (player != null && durationMs > 0L) {
                val finalPos = (clamped * durationMs).toLong()
                currentPositionMs = finalPos
                player.seekTo(finalPos)
            }
            val shouldResume = wasPlayingBeforeScrub
            isScrubbing = false
            wasPlayingBeforeScrub = false
            onScrubbingChanged(false)
            if (shouldResume && player != null) {
                player.play()
            }
        }
    }

    LaunchedEffect(sliderInteractionSource, exoPlayer, item.uri) {
        sliderInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press || interaction is DragInteraction.Start) {
                beginScrub()
            }
        }
    }

    // Fallback recovery if a touch/drag gesture is cancelled without triggering onValueChangeFinished
    LaunchedEffect(isScrubbing, isSliderPressed, isSliderDragged) {
        if (isScrubbing && !isSliderPressed && !isSliderDragged) {
            delay(120L)
            if (isScrubbing && !isSliderPressed && !isSliderDragged) {
                finishScrub()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(exoPlayer, item.isFavorite) {
                detectTapGestures(
                    onDoubleTap = {
                        triggerDoubleTapLike()
                    },
                    onTap = {
                        exoPlayer?.let { player ->
                            if (player.isPlaying) {
                                player.pause()
                            } else {
                                if (player.playbackState == Player.STATE_ENDED) {
                                    player.seekTo(0)
                                }
                                player.play()
                            }
                            showPlayPauseIndicator = true
                            coroutineScope.launch {
                                delay(700)
                                showPlayPauseIndicator = false
                            }
                        }
                    }
                )
            }
    ) {
        if (isCurrentPage && exoPlayer != null) {
            if (ambientModeEnabled) {
                AndroidView(
                    factory = { ctx ->
                        LiveAmbientVideoView(ctx).apply {
                            keepScreenOn = true
                            setAmbientOptions(alpha = 0.65f, glowEnabled = true)
                            setVideoSize(videoWidth, videoHeight, videoPixelRatio)
                            onVideoSurfaceAvailable = { surface ->
                                exoPlayer.setVideoSurface(surface)
                            }
                            onVideoSurfaceDestroyed = { surface ->
                                exoPlayer.clearVideoSurface(surface)
                            }
                            currentSurfaceView = this
                        }
                    },
                    update = { liveView ->
                        liveView.setAmbientOptions(alpha = 0.65f, glowEnabled = true)
                        liveView.setVideoSize(videoWidth, videoHeight, videoPixelRatio)
                        liveView.onVideoSurfaceAvailable = { surface ->
                            exoPlayer.setVideoSurface(surface)
                        }
                        liveView.onVideoSurfaceDestroyed = { surface ->
                            exoPlayer.clearVideoSurface(surface)
                        }
                        if (currentSurfaceView !== liveView) {
                            currentSurfaceView = liveView
                        }
                    },
                    onRelease = { liveView ->
                        exoPlayer.clearVideoSurface()
                        liveView.onVideoSurfaceAvailable = null
                        liveView.onVideoSurfaceDestroyed = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.view_video_player, null, false) as PlayerView).apply {
                            player = exoPlayer
                            useController = false
                            keepScreenOn = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            setKeepContentOnPlayerReset(false)
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setOnTouchListener { _, _ -> false }

                            val videoSurface = videoSurfaceView
                            if (videoSurface != null) {
                                currentSurfaceView = videoSurface
                                if (videoSurface is SurfaceView) {
                                    videoSurface.holder.setKeepScreenOn(true)
                                }
                            }
                        }
                    },
                    update = { playerView ->
                        if (playerView.player != exoPlayer) {
                            playerView.player = exoPlayer
                        }
                        val videoSurface = playerView.videoSurfaceView
                        if (videoSurface != null && currentSurfaceView != videoSurface) {
                            currentSurfaceView = videoSurface
                        }
                    },
                    onRelease = { playerView ->
                        if (playerView.player === exoPlayer) {
                            playerView.player = null
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Mask uninitialized/stale buffer until BOTH the first frame is rendered AND video size is known.
        // Show the matching static thumbnail glow while swiping/loading when Ambient Mode is ON, then smoothly
        // crossfade out into the live GPU glow (eliminates the black void -> sudden glow pop during swipes).
        val isVideoReady = isCurrentPage && isFirstFrameRendered && videoWidth > 0 && videoHeight > 0
        val placeholderAlpha by animateFloatAsState(
            targetValue = if (isVideoReady) 0f else 1f,
            animationSpec = tween(durationMillis = if (isVideoReady) 280 else 0),
            label = "shortsPlaceholderFade"
        )
        if (placeholderAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = placeholderAlpha }
                    .background(Color.Black)
            ) {
                if (ambientModeEnabled) {
                    AmbientGlowBackground(
                        mediaUri = item.uri,
                        modifier = Modifier.fillMaxSize(),
                        enabled = true
                    )
                }
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.uri)
                        .size(384, 384)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Buffering Indicator
        if (isBuffering && !isScrubbing && isCurrentPage && playbackError == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = primaryAccent
            )
        }

        // Error Retry Overlay
        if (isCurrentPage && playbackError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Unable to play video",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isDark) Color.White else MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = playbackError ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = (if (isDark) Color.White else MaterialTheme.colorScheme.onBackground).copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        playbackError = null
                        autoRetryCount = 0
                        isBuffering = true
                        exoPlayer?.prepare()
                        exoPlayer?.play()
                    },
                    shape = RoundedCornerShape(20.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Retry")
                }
            }
        }

        // Animated Play/Pause indicator in center
        AnimatedVisibility(
            visible = (!isPlaying || showPlayPauseIndicator) && !isScrubbing && !isBuffering && playbackError == null && isCurrentPage,
            enter = fadeIn(tween(150)) + scaleIn(tween(150)),
            exit = fadeOut(tween(250)) + scaleOut(tween(250)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                shadowElevation = if (isDark) 0.dp else 4.dp,
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) CustomIcons.Pause else CustomIcons.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
        }

        // Double-Tap Animated Big Heart in Center of Screen (TikTok Style)
        if (showDoubleTapHeart && isCurrentPage) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = "Liked",
                    tint = Color(0xFFFF2B54),
                    modifier = Modifier
                        .size(116.dp)
                        .graphicsLayer {
                            scaleX = heartScale.value
                            scaleY = heartScale.value
                            alpha = heartAlpha.value
                            rotationZ = heartRotation.value
                        }
                )
            }
        }

        // Subtle gradient overlay at bottom for readability
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                if (isDark) Color.Black.copy(alpha = 0.75f) else MaterialTheme.colorScheme.background.copy(alpha = 0.75f)
                            )
                        )
                    )
            )
        }

        // Right-Side TikTok Action Column
        if (!isInPipMode) {
            val actionButtonTint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = 56.dp)
            ) {
                // 1. Favorite (Heart)
                TikTokActionButton(
                    icon = if (item.isFavorite) Icons.Filled.Favorite else CustomIcons.Favorite,
                    label = "Favorite",
                    tint = if (item.isFavorite) Color(0xFFFF2B54) else actionButtonTint,
                    onClick = onToggleFavorite
                )

                // 2. Edit
                TikTokActionButton(
                    icon = CustomIcons.Edit,
                    label = "Edit",
                    tint = actionButtonTint,
                    onClick = onEditClick
                )

                // 3. Trash / Delete
                TikTokActionButton(
                    icon = CustomIcons.Delete,
                    label = "Trash",
                    tint = actionButtonTint,
                    onClick = onDeleteClick
                )

                // 4. Share
                TikTokActionButton(
                    icon = CustomIcons.Share,
                    label = "Share",
                    tint = actionButtonTint,
                    onClick = onShareClick
                )
            }
        }

        // Bottom Controls: Time & Progress Bar (clean & lowered to bottom edge)
        if (!isInPipMode) {
            val bottomTimeColor = if (isDark) Color.White else MaterialTheme.colorScheme.onBackground
            val inactiveTrackColor = (if (isDark) Color.White else MaterialTheme.colorScheme.onBackground).copy(alpha = 0.35f)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
            ) {
                // Time Display
                Text(
                    text = "${FormatUtils.formatDuration(currentPositionMs)} / ${FormatUtils.formatDuration(durationMs)}",
                    color = bottomTimeColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                )

                // Slider Progress Bar (lowered close to the bottom edge)
                val sliderValue = if (isScrubbing) {
                    scrubFraction.coerceIn(0f, 1f)
                } else if (durationMs > 0L) {
                    (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val sliderState = remember(item.uri) { androidx.compose.material3.SliderState(value = sliderValue) }
                if (!isScrubbing) {
                    sliderState.value = sliderValue
                }
                Slider(
                    state = sliderState,
                    onValueChange = { fraction ->
                        beginScrub()
                        val clamped = fraction.coerceIn(0f, 1f)
                        scrubFraction = clamped
                        sliderState.value = clamped
                        if (durationMs > 0L) {
                            val newPosition = (clamped * durationMs).toLong()
                            currentPositionMs = newPosition
                            exoPlayer?.seekTo(newPosition)
                        }
                    },
                    onValueChangeFinished = {
                        finishScrub()
                    },
                    interactionSource = sliderInteractionSource,
                    thumb = {
                        ScrubberThumb(
                            shape = scrubberShape,
                            color = primaryAccent,
                            size = 14.dp
                        )
                    },
                    track = { state ->
                        SliderDefaults.Track(
                            sliderState = state,
                            colors = SliderDefaults.colors(
                                thumbColor = primaryAccent,
                                activeTrackColor = primaryAccent,
                                inactiveTrackColor = inactiveTrackColor
                            ),
                            modifier = Modifier.height(4.dp)
                        )
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = primaryAccent,
                        activeTrackColor = primaryAccent,
                        inactiveTrackColor = inactiveTrackColor
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                )
            }
        }

        // Click outside scrim to collapse capsule
        if (isCapsuleExpanded && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { isCapsuleExpanded = false }
                    )
            )
        }

        // Top-Right Floating Action Capsule / Circle (More Options)
        if (!isInPipMode) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Surface(
                    shape = CircleShape,
                    color = capsuleBg,
                    contentColor = capsuleContent,
                    shadowElevation = capsuleElevation,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(end = 16.dp, top = 8.dp)
                        .height(44.dp)
                        .align(Alignment.TopEnd)
                        .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 2.dp)
                    ) {
                        AnimatedVisibility(
                            visible = isCapsuleExpanded,
                            enter = fadeIn(tween(200)) + expandHorizontally(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)),
                            exit = fadeOut(tween(150)) + shrinkHorizontally(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                // 1. Rotate Screen Orientation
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
                                        tint = if (isLandscape) primaryAccent else capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                // 2. Screenshot / Save Frame
                                IconButton(
                                    onClick = {
                                        if (!isCapturingFrame) {
                                            isCapturingFrame = true
                                            coroutineScope.launch {
                                                val success = VideoFrameCaptureUtils.captureAndSave(
                                                    context = context,
                                                    videoUri = item.uri,
                                                    currentPositionMs = currentPositionMs,
                                                    surfaceView = currentSurfaceView,
                                                    videoWidth = videoWidth,
                                                    videoHeight = videoHeight
                                                )
                                                isCapturingFrame = false
                                                if (success) {
                                                    Toast.makeText(context, "Frame saved to gallery successfully", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "Could not capture frame", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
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

                                // 3. Picture in Picture
                                IconButton(
                                    onClick = {
                                        isCapsuleExpanded = false
                                        PipUtils.enterPip(context, isPlaying, videoWidth, videoHeight)
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = CustomIcons.PictureInPicture,
                                        contentDescription = "Picture in Picture",
                                        tint = capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                // 4. Loop / Replay
                                IconButton(
                                    onClick = {
                                        isLooping = !isLooping
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = CustomIcons.Repeat,
                                        contentDescription = if (isLooping) "Disable Loop" else "Enable Loop",
                                        tint = if (isLooping) primaryAccent else capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                // 5. Playback Speed
                                IconButton(
                                    onClick = {
                                        playbackSpeed = when (playbackSpeed) {
                                            1.0f -> 1.25f
                                            1.25f -> 1.5f
                                            1.5f -> 2.0f
                                            2.0f -> 0.5f
                                            else -> 1.0f
                                        }
                                        exoPlayer?.playbackParameters = PlaybackParameters(playbackSpeed)
                                        Toast.makeText(context, "${playbackSpeed}x", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = CustomIcons.Speed,
                                        contentDescription = "Playback Speed (${playbackSpeed}x)",
                                        tint = if (playbackSpeed != 1.0f) primaryAccent else capsuleContent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        // More / Toggle Button (Circle with 3 dots when collapsed, X when expanded)
                        IconButton(
                            onClick = { isCapsuleExpanded = !isCapsuleExpanded },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Crossfade(
                                targetState = isCapsuleExpanded,
                                animationSpec = tween(150),
                                label = "more_close_toggle"
                            ) { expanded ->
                                Icon(
                                    imageVector = if (expanded) Icons.Default.Close else Icons.Default.MoreVert,
                                    contentDescription = if (expanded) "Close" else "More Options",
                                    tint = capsuleContent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TikTokActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f) else MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
            contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
            shadowElevation = if (isDark) 0.dp else 4.dp,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (isDark) Color.White else MaterialTheme.colorScheme.onBackground,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
