package com.tkno.gallery.ui.screens.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Rational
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
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.tkno.gallery.ui.components.AmbientGlowBackground
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tkno.gallery.theme.DarkCapsuleSurface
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tkno.gallery.R
import com.tkno.gallery.data.model.MediaItem
import com.tkno.gallery.data.repository.SettingsManager
import com.tkno.gallery.ui.components.CustomIcons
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
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                activity?.isInPictureInPictureMode == true
            } else false
        )
    }

    DisposableEffect(activity) {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
    ) {
        VerticalPager(
            state = pagerState,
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
                    isInPipMode = isInPipMode,
                    onToggleFavorite = { onToggleFavorite?.invoke(item) },
                    onEditClick = { onEditClick?.invoke(item) },
                    onDeleteClick = { deleteItem(item) },
                    onShareClick = { shareItem(item) }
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
    isInPipMode: Boolean,
    onToggleFavorite: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onShareClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val scrubberShape by SettingsManager.videoScrubberShape.collectAsState()
    val capsuleBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
    val capsuleContent = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val capsuleElevation = if (isDark) 0.dp else 4.dp
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val coroutineScope = rememberCoroutineScope()
    val primaryAccent = MaterialTheme.colorScheme.primary

    val haptic = LocalHapticFeedback.current

    var isPlaying by remember { mutableStateOf(true) }
    var isLooping by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var videoFps by remember { mutableFloatStateOf(0f) }
    var isFirstFrameRendered by remember { mutableStateOf(false) }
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

    val exoPlayer: ExoPlayer? = remember(item.uri, isCurrentPage) {
        if (isCurrentPage) {
            VideoEngineManager.createHardenedPlayer(context).apply {
                val mediaItem = Media3Item.fromUri(item.uri)
                setMediaItem(mediaItem)
                repeatMode = Player.REPEAT_MODE_ONE
                prepare()
                playWhenReady = true
            }
        } else {
            null
        }
    }

    LaunchedEffect(isLooping, exoPlayer) {
        exoPlayer?.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    DisposableEffect(exoPlayer) {
        if (exoPlayer == null) return@DisposableEffect onDispose {}

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
            }

            override fun onRenderedFirstFrame() {
                isFirstFrameRendered = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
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
                try {
                    exoPlayer.prepare()
                    exoPlayer.play()
                } catch (_: Exception) {}
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
        }
    }

    DisposableEffect(context, exoPlayer, isCurrentPage) {
        if (isCurrentPage && exoPlayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
        if (isCurrentPage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PipUtils.updatePipParams(context, isPlaying, videoWidth, videoHeight)
        }
    }

    LaunchedEffect(isPlaying, isCurrentPage) {
        if (isCurrentPage && exoPlayer != null) {
            while (isPlaying) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                delay(100L)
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
        // Ambient Glow Background reflecting the video colors
        AmbientGlowBackground(
            mediaUri = item.uri,
            modifier = Modifier.fillMaxSize()
        )

        if (isCurrentPage && exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.view_video_player, null, false) as PlayerView).apply {
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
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
                modifier = Modifier.fillMaxSize()
            )
        }

        // Continuous video thumbnail placeholder during swiping and before first frame is rendered
        if (!isFirstFrameRendered || !isCurrentPage) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.uri)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Buffering Indicator
        if (isBuffering && isCurrentPage) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = primaryAccent
            )
        }

        // Animated Play/Pause indicator in center
        AnimatedVisibility(
            visible = (!isPlaying || showPlayPauseIndicator) && !isBuffering && isCurrentPage,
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
                val sliderValue = if (durationMs > 0) currentPositionMs.toFloat() / durationMs.toFloat() else 0f
                val sliderState = remember { androidx.compose.material3.SliderState(value = sliderValue) }
                sliderState.value = sliderValue
                Slider(
                    state = sliderState,
                    onValueChange = { fraction ->
                        val newPosition = (fraction * durationMs).toLong()
                        exoPlayer?.seekTo(newPosition)
                        currentPositionMs = newPosition
                    },
                    thumb = {
                        ScrubberThumb(
                            shape = scrubberShape,
                            color = primaryAccent,
                            size = 14.dp
                        )
                    },
                    track = { sliderState ->
                        SliderDefaults.Track(
                            sliderState = sliderState,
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
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
