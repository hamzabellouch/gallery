package com.tkno.gallery.util

import android.content.Context
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory

@OptIn(UnstableApi::class)
object VideoEngineManager {

    private const val TAG = "VideoEngineManager"
    const val MAX_AUTO_RETRIES = 1
    const val LOADING_TIMEOUT_MS = 12_000L

    @Volatile
    var isInitialized: Boolean = false
        private set

    lateinit var renderersFactory: DefaultRenderersFactory
        private set

    lateinit var extractorsFactory: DefaultExtractorsFactory
        private set

    fun init(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (!isInitialized) {
                val appContext = context.applicationContext

                // 1. Full-Spectrum Hardened Extractors Factory (MP4, MKV, WebM, TS, AVI, FLV, OGG)
                extractorsFactory = DefaultExtractorsFactory().apply {
                    setConstantBitrateSeekingEnabled(false) // Do not assume CBR for high-bitrate VBR videos
                    // Preserving Edit Lists is crucial for audio/video synchronization (e.g. LATM/AAC audio with H.264 60fps)
                    setMp4ExtractorFlags(Mp4Extractor.FLAG_READ_SEF_DATA)
                    // Keep Matroska Cues seeking enabled (do NOT set FLAG_DISABLE_SEEK_FOR_CUES)
                    setTsExtractorFlags(
                        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                            DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
                    )
                }

                // 2. Hardware Accelerated Renderers with Safe Queueing, Generic HW Retry & Decoder Fallback
                val retryCodecAdapterFactory = HardwareVideoRetryCodecAdapterFactory(
                    MediaCodecAdapter.Factory.getDefault(appContext)
                )
                renderersFactory = object : DefaultRenderersFactory(appContext) {
                    override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory {
                        return retryCodecAdapterFactory
                    }
                }.apply {
                    setEnableDecoderFallback(true)
                    // No bundled FFmpeg/AV1 extension modules are installed; avoid reflective lookups
                    setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                    setMediaCodecSelector(MediaCodecSelector.DEFAULT)
                    // Let Media3 manage async queueing dynamically per device to avoid frame drops on high-FPS AVC
                    setAllowedVideoJoiningTimeMs(5000)
                }

                isInitialized = true
            }
        }
    }

    /**
     * Device-agnostic MediaCodecAdapter.Factory wrapper for hardware video decoders.
     *
     * On many Android devices across vendors, a hardware video decoder rejects aggressive realtime
     * hints (KEY_OPERATING_RATE / KEY_PRIORITY=0) during MediaCodec.configure() even when the
     * hardware block can decode the stream much faster than a CPU software decoder.
     *
     * Behavior:
     * 1. Always attempts Media3's original Configuration untouched first (zero impact on capable codecs).
     * 2. Only if a non-software video decoder fails configuration/start, retries the same hardware
     *    codec without KEY_OPERATING_RATE, and then without realtime KEY_PRIORITY.
     * 3. If all hardware retries fail, rethrows the original error so Media3 falls back cleanly.
     */
    private class HardwareVideoRetryCodecAdapterFactory(
        private val delegate: MediaCodecAdapter.Factory
    ) : MediaCodecAdapter.Factory {

        override fun createAdapter(
            configuration: MediaCodecAdapter.Configuration
        ): MediaCodecAdapter {
            try {
                return delegate.createAdapter(configuration)
            } catch (primaryError: Throwable) {
                val codecInfo = configuration.codecInfo
                val isHardwareVideoDecoder =
                    !codecInfo.softwareOnly &&
                        codecInfo.mimeType.startsWith("video/") &&
                        configuration.surface != null

                if (!isHardwareVideoDecoder) {
                    throw primaryError
                }

                val originalFormat = configuration.mediaFormat
                val hasOperatingRate = originalFormat.containsKey(MediaFormat.KEY_OPERATING_RATE)
                val hasRealtimePriority =
                    originalFormat.containsKey(MediaFormat.KEY_PRIORITY) &&
                        runCatching { originalFormat.getInteger(MediaFormat.KEY_PRIORITY) == 0 }
                            .getOrDefault(false)

                if (!hasOperatingRate && !hasRealtimePriority) {
                    throw primaryError
                }

                val retryFormats = buildList {
                    if (hasOperatingRate) {
                        add(
                            "without_operating_rate" to copyWithoutRealtimeHints(
                                source = originalFormat,
                                stripOperatingRate = true,
                                relaxPriority = false
                            )
                        )
                    }
                    if (hasRealtimePriority) {
                        add(
                            "without_operating_rate_and_realtime_priority" to copyWithoutRealtimeHints(
                                source = originalFormat,
                                stripOperatingRate = hasOperatingRate,
                                relaxPriority = true
                            )
                        )
                    }
                }

                for ((reason, retryFormat) in retryFormats) {
                    Log.w(
                        TAG,
                        "HW decoder ${codecInfo.name} failed initial configure (${primaryError.message}); retrying $reason"
                    )
                    try {
                        val retryConfig = MediaCodecAdapter.Configuration.createForVideoDecoding(
                            codecInfo,
                            retryFormat,
                            configuration.format,
                            configuration.surface,
                            configuration.crypto
                        )
                        val adapter = delegate.createAdapter(retryConfig)
                        Log.i(
                            TAG,
                            "HW decoder ${codecInfo.name} succeeded on retry ($reason)"
                        )
                        return adapter
                    } catch (retryError: Throwable) {
                        Log.w(
                            TAG,
                            "HW decoder ${codecInfo.name} retry ($reason) failed: ${retryError.message}"
                        )
                    }
                }

                throw primaryError
            }
        }

        private fun copyWithoutRealtimeHints(
            source: MediaFormat,
            stripOperatingRate: Boolean,
            relaxPriority: Boolean
        ): MediaFormat {
            val copy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaFormat(source)
            } else {
                source
            }
            if (stripOperatingRate && copy.containsKey(MediaFormat.KEY_OPERATING_RATE)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    copy.removeKey(MediaFormat.KEY_OPERATING_RATE)
                } else {
                    val currentRate = runCatching {
                        copy.getFloat(MediaFormat.KEY_OPERATING_RATE)
                    }.getOrDefault(-1f)
                    if (currentRate > 30f) {
                        copy.setFloat(MediaFormat.KEY_OPERATING_RATE, 30f)
                    }
                }
            }
            if (relaxPriority && copy.containsKey(MediaFormat.KEY_PRIORITY)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    copy.removeKey(MediaFormat.KEY_PRIORITY)
                } else {
                    copy.setInteger(MediaFormat.KEY_PRIORITY, 1)
                }
            }
            return copy
        }
    }

    /**
     * Builds a hardened, memory-bounded ExoPlayer instance suitable for HD, Full HD, 2K, 4K, and 8K local playback.
     */
    fun createHardenedPlayer(context: Context): ExoPlayer {
        init(context)
        val appContext = context.applicationContext

        // 3. Balanced Dynamic LoadControl with real byte ceilings to prevent both micro-stutters and OOM/GC stalls
        val memoryProfile = MemoryManager.getMemoryProfile(appContext)
        val (minBufferMs, maxBufferMs, targetBufferBytes) = when (memoryProfile.maxAppMemoryLimitMb) {
            200 -> Triple(5_000, 15_000, 24 * 1024 * 1024)
            500 -> Triple(8_000, 20_000, 48 * 1024 * 1024)
            else -> Triple(10_000, 30_000, 96 * 1024 * 1024)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE))
            .setBufferDurationsMs(
                /* minBufferMs = */ minBufferMs,
                /* maxBufferMs = */ maxBufferMs,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000
            )
            .setTargetBufferBytes(targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(3_000, false)
            .build()

        // 4. MediaSourceFactory equipped with hardened extractors
        val mediaSourceFactory = DefaultMediaSourceFactory(appContext, extractorsFactory)

        // 5. TrackSelector with unconstrained dimensions for single-track local files (conservative devices
        //    sometimes under-report 1080p60/4K codec levels). Real failures are caught with bounded retry & error UI.
        val trackSelector = DefaultTrackSelector(appContext).apply {
            setParameters(
                buildUponParameters()
                    .setExceedRendererCapabilitiesIfNecessary(true)
                    .setAllowMultipleAdaptiveSelections(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    .setMaxVideoFrameRate(Int.MAX_VALUE)
                    .setMaxVideoBitrate(Int.MAX_VALUE)
            )
        }

        // 6. Audio Attributes with automatic transient focus management
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    /**
     * Returns whether an automatic retry makes sense for the given playback error.
     */
    fun isRecoverableError(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED -> true
            else -> false
        }
    }

    /**
     * Produces a clear, user-facing description for playback failures.
     */
    fun describePlaybackError(error: PlaybackException): String {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "This video codec or format is not supported by this device."
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                "This video resolution or frame rate exceeds your device's decoder capabilities."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "Failed to initialize the video decoder for this file."
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "The video file could not be found."
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                "Permission denied while reading this video file."
            else -> error.localizedMessage ?: "Playback error (${error.errorCodeName})"
        }
    }
}
