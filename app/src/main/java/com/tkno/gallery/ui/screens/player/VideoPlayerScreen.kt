package com.tkno.gallery.ui.screens.player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.LayoutInflater
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import kotlin.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.tkno.gallery.R
import com.tkno.gallery.data.repository.SettingsManager
import com.tkno.gallery.util.PipUtils
import com.tkno.gallery.ui.components.AmbientGlowBackground
import com.tkno.gallery.ui.components.CustomIcons
import com.tkno.gallery.ui.components.LiveAmbientVideoView
import com.tkno.gallery.ui.components.ScrubberThumb
import com.tkno.gallery.util.FormatUtils
import com.tkno.gallery.util.VideoEngineManager
import com.tkno.gallery.util.VideoFrameCaptureUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.media3.ui.AspectRatioFrameLayout

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private enum class GestureFeedbackType {
    NONE, BRIGHTNESS, VOLUME
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    videoUri: Uri,
    videoTitle: String,
    onBackClick: () -> Unit,
    showControls: Boolean = true,
    onTap: () -> Unit = {},
    onSwipeUp: () -> Unit = {},
    onNextClick: (() -> Unit)? = null,
    onPreviousClick: (() -> Unit)? = null,
    captureFrameTrigger: Int = 0,
    isLooping: Boolean = true,
    sharedPlayer: ExoPlayer? = null,
    onScrubbingChanged: (Boolean) -> Unit = {}
) {
    // Intercept system back button & system back swipe gesture reliably
    BackHandler {
        onBackClick()
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isCapturingFrame by remember { mutableStateOf(false) }
    var currentSurfaceView by remember { mutableStateOf<View?>(null) }

    val activity = remember(context) { context.findActivity() as? ComponentActivity }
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
            }
        } else {
            onDispose {}
        }
    }


    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var isScrubbing by remember(videoUri) { mutableStateOf(false) }
    var wasPlayingBeforeScrub by remember(videoUri) { mutableStateOf(false) }
    var scrubFraction by remember(videoUri) { mutableFloatStateOf(0f) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var autoRetryCount by remember(videoUri) { mutableIntStateOf(0) }
    var currentPositionMs by remember(videoUri) { mutableLongStateOf(0L) }
    var durationMs by remember(videoUri) { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var videoWidth by remember(videoUri) { mutableIntStateOf(0) }
    var videoHeight by remember(videoUri) { mutableIntStateOf(0) }
    var videoPixelRatio by remember(videoUri) { mutableFloatStateOf(1f) }
    var videoFps by remember(videoUri) { mutableFloatStateOf(0f) }
    var isFirstFrameRendered by remember(videoUri) { mutableStateOf(false) }
    val primaryAccent = MaterialTheme.colorScheme.primary

    val ambientModeEnabled by SettingsManager.ambientMode.collectAsState()

    val seekSeconds by SettingsManager.videoSeekDuration.collectAsState()
    val seekMs = seekSeconds * 1000L

    val forwardIcon = when (seekSeconds) {
        5 -> CustomIcons.Forward5
        30 -> CustomIcons.Forward30
        else -> CustomIcons.Forward10
    }

    val replayIcon = when (seekSeconds) {
        5 -> CustomIcons.Replay5
        30 -> CustomIcons.Replay30
        else -> CustomIcons.Replay10
    }

    // Visual Feedback States for Volume & Brightness Gestures
    var activeGestureFeedback by remember { mutableStateOf(GestureFeedbackType.NONE) }
    var gestureFeedbackValue by remember { mutableFloatStateOf(0f) }
    var gestureDismissJob by remember { mutableStateOf<Job?>(null) }

    val useClassicViewerBar by SettingsManager.classicViewerBar.collectAsState()
    val scrubberShape by SettingsManager.videoScrubberShape.collectAsState()
    val wideVideoProgressBar by SettingsManager.wideVideoProgressBar.collectAsState()

    val gestureBottomPadding by animateDpAsState(
        targetValue = if (showControls) {
            if (useClassicViewerBar) 68.dp else 78.dp
        } else {
            24.dp
        },
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "gestureBottomPadding"
    )

    LaunchedEffect(captureFrameTrigger) {
        if (captureFrameTrigger > 0 && !isCapturingFrame) {
            isCapturingFrame = true
            val success = VideoFrameCaptureUtils.captureAndSave(
                context = context,
                videoUri = videoUri,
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

    // Reuse externally managed ExoPlayer when provided to prevent MediaCodec exhaustion on rapid swipes
    val ownsPlayer = sharedPlayer == null
    val exoPlayer: ExoPlayer = remember(sharedPlayer) {
        sharedPlayer ?: VideoEngineManager.createHardenedPlayer(context)
    }

    DisposableEffect(exoPlayer, ownsPlayer) {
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
                // Bounded retry for transient/decoder-init errors; never retry infinitely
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
            if (ownsPlayer) {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                exoPlayer.release()
            }
        }
    }

    // Prepare media item AFTER listener is attached so no initial state/error events are missed
    LaunchedEffect(exoPlayer, videoUri) {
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
        exoPlayer.setMediaItem(MediaItem.fromUri(videoUri))
        exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(exoPlayer, isLooping) {
        exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Watchdog timeout: never leave the spinner frozen indefinitely if decoder/source stalls
    LaunchedEffect(exoPlayer, videoUri, isBuffering, playbackError) {
        if (isBuffering && playbackError == null) {
            delay(VideoEngineManager.LOADING_TIMEOUT_MS)
            if (exoPlayer.playbackState == Player.STATE_BUFFERING ||
                (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.playWhenReady)
            ) {
                isBuffering = false
                playbackError = "Video loading timed out. The file may be too heavy or unsupported."
            }
        }
    }

    DisposableEffect(context, exoPlayer) {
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
    }

    LaunchedEffect(isPlaying, videoWidth, videoHeight) {
        PipUtils.updatePipParams(context, isPlaying, videoWidth, videoHeight)
    }

    // Progress ticker: Polled only when controls are active and user is not scrubbing
    LaunchedEffect(isPlaying, showControls, isScrubbing) {
        if (!showControls || isScrubbing) return@LaunchedEffect
        while (isPlaying) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(250L)
        }
    }

    DisposableEffect(videoUri) {
        onDispose {
            onScrubbingChanged(false)
        }
    }

    val sliderInteractionSource = remember(videoUri) { MutableInteractionSource() }
    val isSliderPressed by sliderInteractionSource.collectIsPressedAsState()
    val isSliderDragged by sliderInteractionSource.collectIsDraggedAsState()

    val beginScrub: () -> Unit = {
        if (!isScrubbing) {
            val dur = exoPlayer.duration.coerceAtLeast(durationMs)
            if (dur > 0L) durationMs = dur
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            currentPositionMs = pos
            scrubFraction = if (durationMs > 0L) (pos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            wasPlayingBeforeScrub = exoPlayer.isPlaying ||
                (exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED && exoPlayer.playbackState != Player.STATE_IDLE)
            isScrubbing = true
            onScrubbingChanged(true)
            exoPlayer.pause()
        }
    }

    val finishScrub: () -> Unit = {
        if (isScrubbing) {
            val clamped = scrubFraction.coerceIn(0f, 1f)
            val finalPos = (clamped * durationMs).toLong()
            if (durationMs > 0L) {
                currentPositionMs = finalPos
                exoPlayer.seekTo(finalPos)
            }
            val shouldResume = wasPlayingBeforeScrub
            isScrubbing = false
            wasPlayingBeforeScrub = false
            onScrubbingChanged(false)
            if (shouldResume) {
                exoPlayer.play()
            }
        }
    }

    LaunchedEffect(sliderInteractionSource, exoPlayer, videoUri) {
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

    val resBadgeResId = remember(videoWidth, videoHeight, videoTitle) {
        val maxDim = maxOf(videoWidth, videoHeight)
        val minDim = minOf(videoWidth, videoHeight)

        fun hasTag(title: String, tag: String): Boolean {
            val regex = Regex("(?i)(^|[^a-z0-9])${Regex.escape(tag)}($|[^a-z0-9])")
            return regex.containsMatchIn(title)
        }

        when {
            maxDim >= 7000 || minDim >= 3800 || hasTag(videoTitle, "8K") -> R.drawable.ic_8k
            minDim >= 2160 || maxDim >= 3500 || hasTag(videoTitle, "4K") || hasTag(videoTitle, "UHD") || hasTag(videoTitle, "2160p") -> R.drawable.ic_4k
            minDim >= 1400 || (maxDim >= 1440 && minDim >= 1080 && maxDim < 1920) || hasTag(videoTitle, "2K") || hasTag(videoTitle, "QHD") || hasTag(videoTitle, "1440p") -> R.drawable.ic_2k
            maxDim >= 1700 || minDim >= 950 || hasTag(videoTitle, "1080p") || hasTag(videoTitle, "FHD") || hasTag(videoTitle, "1080") -> R.drawable.ic_fhd
            maxDim >= 1150 || minDim >= 650 || hasTag(videoTitle, "720p") || hasTag(videoTitle, "HD") || hasTag(videoTitle, "720") -> R.drawable.ic_hd
            else -> 0
        }
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        PlayerGestureController(
            onSingleTap = {
                onTap()
            },
            onDoubleTapLeft = {
                val newPos = (exoPlayer.currentPosition - seekMs).coerceAtLeast(0)
                exoPlayer.seekTo(newPos)
            },
            onDoubleTapRight = {
                val dur = exoPlayer.duration
                val target = exoPlayer.currentPosition + seekMs
                val newPos = if (dur > 0) target.coerceAtMost(dur) else target.coerceAtLeast(0)
                exoPlayer.seekTo(newPos)
            },
            onVolumeChange = { volFraction ->
                gestureDismissJob?.cancel()
                activeGestureFeedback = GestureFeedbackType.VOLUME
                gestureFeedbackValue = volFraction
            },
            onBrightnessChange = { brightnessFraction ->
                gestureDismissJob?.cancel()
                activeGestureFeedback = GestureFeedbackType.BRIGHTNESS
                gestureFeedbackValue = brightnessFraction
            },
            onGestureStart = {
                gestureDismissJob?.cancel()
            },
            onGestureEnd = {
                gestureDismissJob?.cancel()
                gestureDismissJob = coroutineScope.launch {
                    delay(1000L)
                    activeGestureFeedback = GestureFeedbackType.NONE
                }
            },
            onSwipeUp = onSwipeUp
        ) {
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
        // Show the matching static thumbnail glow while loading when Ambient Mode is ON, then smoothly
        // crossfade out into the live GPU glow (eliminates the black void -> sudden glow pop during swipes).
        val isVideoReady = isFirstFrameRendered && videoWidth > 0 && videoHeight > 0
        val placeholderAlpha by animateFloatAsState(
            targetValue = if (isVideoReady) 0f else 1f,
            animationSpec = tween(durationMillis = if (isVideoReady) 280 else 0),
            label = "videoPlaceholderFade"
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
                        mediaUri = videoUri,
                        modifier = Modifier.fillMaxSize(),
                        enabled = true
                    )
                }
                AsyncImage(
                    model = remember(videoUri) {
                        ImageRequest.Builder(context)
                            .data(videoUri)
                            .size(384)
                            .precision(Precision.INEXACT)
                            .bitmapConfig(Bitmap.Config.HARDWARE)
                            .crossfade(false)
                            .memoryCachePolicy(coil3.request.CachePolicy.ENABLED)
                            .diskCachePolicy(coil3.request.CachePolicy.ENABLED)
                            .build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Buffering Indicator
        if (isBuffering && !isScrubbing && playbackError == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = primaryAccent
            )
        }

        // Error Retry Overlay
        playbackError?.let { err ->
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
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = (if (isDark) Color.White else MaterialTheme.colorScheme.onBackground).copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        playbackError = null
                        autoRetryCount = 0
                        isBuffering = true
                        exoPlayer.prepare()
                        exoPlayer.play()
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

        // Overlay Controls (Automatically hidden when adjusting Brightness or Volume)
        AnimatedVisibility(
            visible = showControls && !isInPipMode && playbackError == null && activeGestureFeedback == GestureFeedbackType.NONE,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                // Center Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val showAsPlaying = isPlaying || (isScrubbing && wasPlayingBeforeScrub)

                    if (isDark) {
                        // Original Dark Mode: Clean White Icons on Pure Black background
                        val hasPrev = onPreviousClick != null
                        IconButton(
                            onClick = { onPreviousClick?.invoke() },
                            enabled = hasPrev
                        ) {
                            Icon(
                                imageVector = CustomIcons.SkipPrevious,
                                contentDescription = "Previous Video",
                                tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.32f),
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(onClick = {
                            exoPlayer.seekTo((exoPlayer.currentPosition - seekMs).coerceAtLeast(0))
                        }) {
                            Icon(
                                imageVector = replayIcon,
                                contentDescription = "-${seekSeconds}s",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    // If video ended, seek back to start before playing
                                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                        exoPlayer.seekTo(0)
                                    }
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier.size(64.dp)
                        ) {
                            Icon(
                                imageVector = if (showAsPlaying) CustomIcons.Pause else CustomIcons.PlayArrow,
                                contentDescription = if (showAsPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(52.dp)
                            )
                        }

                        IconButton(onClick = {
                            val dur = exoPlayer.duration
                            val target = exoPlayer.currentPosition + seekMs
                            exoPlayer.seekTo(if (dur > 0) target.coerceAtMost(dur) else target.coerceAtLeast(0))
                        }) {
                            Icon(
                                imageVector = forwardIcon,
                                contentDescription = "+${seekSeconds}s",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        val hasNext = onNextClick != null
                        IconButton(
                            onClick = { onNextClick?.invoke() },
                            enabled = hasNext
                        ) {
                            Icon(
                                imageVector = CustomIcons.SkipNext,
                                contentDescription = "Next Video",
                                tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.32f),
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    } else {
                        // Light Mode: Clear translucent pills for contrast against light frames
                        val hasPrev = onPreviousClick != null
                        Surface(
                            shape = CircleShape,
                            color = if (hasPrev) MaterialTheme.colorScheme.background.copy(alpha = 0.75f) else MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                            shadowElevation = if (hasPrev) 4.dp else 0.dp,
                            modifier = Modifier.size(46.dp)
                        ) {
                            IconButton(
                                onClick = { onPreviousClick?.invoke() },
                                enabled = hasPrev
                            ) {
                                Icon(
                                    imageVector = CustomIcons.SkipPrevious,
                                    contentDescription = "Previous Video",
                                    tint = if (hasPrev) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                            shadowElevation = 4.dp,
                            modifier = Modifier.size(46.dp)
                        ) {
                            IconButton(onClick = {
                                exoPlayer.seekTo((exoPlayer.currentPosition - seekMs).coerceAtLeast(0))
                            }) {
                                Icon(
                                    imageVector = replayIcon,
                                    contentDescription = "-${seekSeconds}s",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                            shadowElevation = 6.dp,
                            modifier = Modifier.size(68.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (exoPlayer.isPlaying) {
                                        exoPlayer.pause()
                                    } else {
                                        // If video ended, seek back to start before playing
                                        if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                            exoPlayer.seekTo(0)
                                        }
                                        exoPlayer.play()
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = if (showAsPlaying) CustomIcons.Pause else CustomIcons.PlayArrow,
                                    contentDescription = if (showAsPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                            shadowElevation = 4.dp,
                            modifier = Modifier.size(46.dp)
                        ) {
                            IconButton(onClick = {
                                val dur = exoPlayer.duration
                                val target = exoPlayer.currentPosition + seekMs
                                exoPlayer.seekTo(if (dur > 0) target.coerceAtMost(dur) else target.coerceAtLeast(0))
                            }) {
                                Icon(
                                    imageVector = forwardIcon,
                                    contentDescription = "+${seekSeconds}s",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        val hasNext = onNextClick != null
                        Surface(
                            shape = CircleShape,
                            color = if (hasNext) MaterialTheme.colorScheme.background.copy(alpha = 0.75f) else MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                            shadowElevation = if (hasNext) 4.dp else 0.dp,
                            modifier = Modifier.size(46.dp)
                        ) {
                            IconButton(
                                onClick = { onNextClick?.invoke() },
                                enabled = hasNext
                            ) {
                                Icon(
                                    imageVector = CustomIcons.SkipNext,
                                    contentDescription = "Next Video",
                                    tint = if (hasNext) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom Progress Bar & Time Display
                val timeTextColor = if (isDark) Color.White else MaterialTheme.colorScheme.onBackground
                val inactiveTrackColor = (if (isDark) Color.White else MaterialTheme.colorScheme.onBackground).copy(alpha = 0.35f)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 98.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${FormatUtils.formatDuration(currentPositionMs)} / ${FormatUtils.formatDuration(durationMs)}",
                            color = timeTextColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        playbackSpeed = when (playbackSpeed) {
                                            1.0f -> 1.25f
                                            1.25f -> 1.5f
                                            1.5f -> 2.0f
                                            2.0f -> 0.5f
                                            else -> 1.0f
                                        }
                                        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${playbackSpeed}x",
                                    color = timeTextColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    val sliderValue = if (isScrubbing) {
                        scrubFraction.coerceIn(0f, 1f)
                    } else if (durationMs > 0L) {
                        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val sliderState = remember(videoUri) { androidx.compose.material3.SliderState(value = sliderValue) }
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
                                exoPlayer.seekTo(newPosition)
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
                                size = if (wideVideoProgressBar) 12.dp else 14.dp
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
                                modifier = if (wideVideoProgressBar) Modifier else Modifier.height(4.dp)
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
        }

        // Bottom-Aligned Companion Capsule for Volume & Brightness Feedback (matching bottom action bar size & styling)
        AnimatedVisibility(
            visible = activeGestureFeedback != GestureFeedbackType.NONE && !isInPipMode,
            enter = fadeIn(animationSpec = tween(150)) + slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(220)) + slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = gestureBottomPadding)
        ) {
            val capsuleBg = if (isDark) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
            }
            val capsuleContent = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
            val capsuleElevation = if (isDark) 0.dp else 4.dp

            Surface(
                shape = CircleShape,
                color = capsuleBg,
                contentColor = capsuleContent,
                shadowElevation = capsuleElevation,
                modifier = Modifier.height(44.dp)
            ) {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val icon = when (activeGestureFeedback) {
                        GestureFeedbackType.BRIGHTNESS -> when {
                            gestureFeedbackValue < 0.35f -> Icons.Filled.BrightnessLow
                            gestureFeedbackValue < 0.70f -> Icons.Filled.BrightnessMedium
                            else -> Icons.Filled.BrightnessHigh
                        }
                        GestureFeedbackType.VOLUME -> when {
                            gestureFeedbackValue <= 0.01f -> Icons.AutoMirrored.Filled.VolumeOff
                            gestureFeedbackValue < 0.50f -> Icons.AutoMirrored.Filled.VolumeDown
                            else -> Icons.AutoMirrored.Filled.VolumeUp
                        }
                        else -> Icons.Default.PlayArrow
                    }

                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = capsuleContent,
                        modifier = Modifier.size(22.dp)
                    )

                    // Track / Progress bar
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(capsuleContent.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction = gestureFeedbackValue.coerceIn(0f, 1f))
                                .clip(CircleShape)
                                .background(primaryAccent)
                        )
                    }

                    // Percentage Text
                    Text(
                        text = "${(gestureFeedbackValue * 100).toInt()}%",
                        color = capsuleContent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(36.dp)
                    )
                }
            }
        }
    }
}
