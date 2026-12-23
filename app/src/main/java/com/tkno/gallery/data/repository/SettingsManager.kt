package com.tkno.gallery.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.tkno.gallery.App
import com.tkno.gallery.data.model.ScrubberShape
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SettingsManager: Centralized, application-scoped single source of truth for app preferences.
 * 
 * Solves:
 * 1. State desynchronization across screens (HomeScreen, TrashScreen, MenuScreen, MediaPager).
 * 2. WeakReference garbage collection of SharedPreferences listeners in Android's SharedPreferencesImpl.
 * 3. Preference revert on app exit/background recreation by enforcing immediate synchronous .commit()
 *    and permanent StateFlow observability.
 */
object SettingsManager {

    private const val PREFS_NAME = "gallery_prefs"

    // Preference Keys
    const val KEY_SHOW_RESOLUTION_BADGES = "show_resolution_badges"
    const val KEY_CARD_ROUNDED_CORNERS = "card_rounded_corners"
    const val KEY_AMBIENT_GLOW = "ambient_glow"
    const val KEY_USE_CLASSIC_TASKBAR = "use_classic_taskbar"
    const val KEY_HIDE_NAVIGATION_LABELS = "hide_navigation_labels"
    const val KEY_ANIMATE_TASKBAR_INDICATOR = "animate_taskbar_indicator"
    const val KEY_CLASSIC_VIEWER_BAR = "classic_viewer_bar"
    const val KEY_VIDEO_SEEK_DURATION = "video_seek_duration"
    const val KEY_VIDEO_SCRUBBER_SHAPE = "video_scrubber_shape"
    const val KEY_WIDE_VIDEO_PROGRESS_BAR = "wide_video_progress_bar"

    // Default Values
    const val DEFAULT_SHOW_RESOLUTION_BADGES = false
    const val DEFAULT_CARD_ROUNDED_CORNERS = true
    const val DEFAULT_AMBIENT_MODE = true
    const val DEFAULT_USE_CLASSIC_TASKBAR = false
    const val DEFAULT_HIDE_NAVIGATION_LABELS = false
    const val DEFAULT_ANIMATE_TASKBAR_INDICATOR = true
    const val DEFAULT_CLASSIC_VIEWER_BAR = false
    const val DEFAULT_VIDEO_SEEK_DURATION = 5
    private val DEFAULT_VIDEO_SCRUBBER_SHAPE = ScrubberShape.CIRCLE.key
    const val DEFAULT_WIDE_VIDEO_PROGRESS_BAR = true

    private lateinit var prefs: SharedPreferences

    private val _showResolutionBadges = MutableStateFlow(DEFAULT_SHOW_RESOLUTION_BADGES)
    val showResolutionBadges: StateFlow<Boolean> = _showResolutionBadges.asStateFlow()

    private val _cardRoundedCorners = MutableStateFlow(DEFAULT_CARD_ROUNDED_CORNERS)
    val cardRoundedCorners: StateFlow<Boolean> = _cardRoundedCorners.asStateFlow()

    private val _ambientMode = MutableStateFlow(DEFAULT_AMBIENT_MODE)
    val ambientMode: StateFlow<Boolean> = _ambientMode.asStateFlow()

    private val _useClassicTaskbar = MutableStateFlow(DEFAULT_USE_CLASSIC_TASKBAR)
    val useClassicTaskbar: StateFlow<Boolean> = _useClassicTaskbar.asStateFlow()

    private val _hideNavigationLabels = MutableStateFlow(DEFAULT_HIDE_NAVIGATION_LABELS)
    val hideNavigationLabels: StateFlow<Boolean> = _hideNavigationLabels.asStateFlow()

    private val _animateTaskbarIndicator = MutableStateFlow(DEFAULT_ANIMATE_TASKBAR_INDICATOR)
    val animateTaskbarIndicator: StateFlow<Boolean> = _animateTaskbarIndicator.asStateFlow()

    private val _classicViewerBar = MutableStateFlow(DEFAULT_CLASSIC_VIEWER_BAR)
    val classicViewerBar: StateFlow<Boolean> = _classicViewerBar.asStateFlow()

    private val _videoSeekDuration = MutableStateFlow(DEFAULT_VIDEO_SEEK_DURATION)
    val videoSeekDuration: StateFlow<Int> = _videoSeekDuration.asStateFlow()

    private val _videoScrubberShape = MutableStateFlow(ScrubberShape.CIRCLE)
    val videoScrubberShape: StateFlow<ScrubberShape> = _videoScrubberShape.asStateFlow()

    private val _wideVideoProgressBar = MutableStateFlow(DEFAULT_WIDE_VIDEO_PROGRESS_BAR)
    val wideVideoProgressBar: StateFlow<Boolean> = _wideVideoProgressBar.asStateFlow()

    // Strong-referenced permanent listener to avoid garbage collection from WeakHashMap in Android OS
    private val preferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        when (key) {
            KEY_SHOW_RESOLUTION_BADGES -> _showResolutionBadges.value = p.getBoolean(KEY_SHOW_RESOLUTION_BADGES, DEFAULT_SHOW_RESOLUTION_BADGES)
            KEY_CARD_ROUNDED_CORNERS -> _cardRoundedCorners.value = p.getBoolean(KEY_CARD_ROUNDED_CORNERS, DEFAULT_CARD_ROUNDED_CORNERS)
            KEY_AMBIENT_GLOW -> _ambientMode.value = p.getBoolean(KEY_AMBIENT_GLOW, DEFAULT_AMBIENT_MODE)
            KEY_USE_CLASSIC_TASKBAR -> _useClassicTaskbar.value = p.getBoolean(KEY_USE_CLASSIC_TASKBAR, DEFAULT_USE_CLASSIC_TASKBAR)
            KEY_HIDE_NAVIGATION_LABELS -> _hideNavigationLabels.value = p.getBoolean(KEY_HIDE_NAVIGATION_LABELS, DEFAULT_HIDE_NAVIGATION_LABELS)
            KEY_ANIMATE_TASKBAR_INDICATOR -> _animateTaskbarIndicator.value = p.getBoolean(KEY_ANIMATE_TASKBAR_INDICATOR, DEFAULT_ANIMATE_TASKBAR_INDICATOR)
            KEY_CLASSIC_VIEWER_BAR -> _classicViewerBar.value = p.getBoolean(KEY_CLASSIC_VIEWER_BAR, DEFAULT_CLASSIC_VIEWER_BAR)
            KEY_VIDEO_SEEK_DURATION -> _videoSeekDuration.value = p.getInt(KEY_VIDEO_SEEK_DURATION, DEFAULT_VIDEO_SEEK_DURATION)
            KEY_VIDEO_SCRUBBER_SHAPE -> _videoScrubberShape.value = ScrubberShape.fromKey(p.getString(KEY_VIDEO_SCRUBBER_SHAPE, DEFAULT_VIDEO_SCRUBBER_SHAPE))
            KEY_WIDE_VIDEO_PROGRESS_BAR -> _wideVideoProgressBar.value = p.getBoolean(KEY_WIDE_VIDEO_PROGRESS_BAR, DEFAULT_WIDE_VIDEO_PROGRESS_BAR)
        }
    }

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        val appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Read initial persisted state
        _showResolutionBadges.value = prefs.getBoolean(KEY_SHOW_RESOLUTION_BADGES, DEFAULT_SHOW_RESOLUTION_BADGES)
        _cardRoundedCorners.value = prefs.getBoolean(KEY_CARD_ROUNDED_CORNERS, DEFAULT_CARD_ROUNDED_CORNERS)
        _ambientMode.value = prefs.getBoolean(KEY_AMBIENT_GLOW, DEFAULT_AMBIENT_MODE)
        _useClassicTaskbar.value = prefs.getBoolean(KEY_USE_CLASSIC_TASKBAR, DEFAULT_USE_CLASSIC_TASKBAR)
        _hideNavigationLabels.value = prefs.getBoolean(KEY_HIDE_NAVIGATION_LABELS, DEFAULT_HIDE_NAVIGATION_LABELS)
        _animateTaskbarIndicator.value = prefs.getBoolean(KEY_ANIMATE_TASKBAR_INDICATOR, DEFAULT_ANIMATE_TASKBAR_INDICATOR)
        _classicViewerBar.value = prefs.getBoolean(KEY_CLASSIC_VIEWER_BAR, DEFAULT_CLASSIC_VIEWER_BAR)
        _videoSeekDuration.value = prefs.getInt(KEY_VIDEO_SEEK_DURATION, DEFAULT_VIDEO_SEEK_DURATION)
        _videoScrubberShape.value = ScrubberShape.fromKey(prefs.getString(KEY_VIDEO_SCRUBBER_SHAPE, DEFAULT_VIDEO_SCRUBBER_SHAPE))
        _wideVideoProgressBar.value = prefs.getBoolean(KEY_WIDE_VIDEO_PROGRESS_BAR, DEFAULT_WIDE_VIDEO_PROGRESS_BAR)

        prefs.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
    }

    private fun ensureInitialized(context: Context? = null) {
        if (!::prefs.isInitialized) {
            val ctx = context?.applicationContext ?: App.context
            init(ctx)
        }
    }

    fun setShowResolutionBadges(enabled: Boolean) {
        ensureInitialized()
        _showResolutionBadges.value = enabled
        prefs.edit().putBoolean(KEY_SHOW_RESOLUTION_BADGES, enabled).commit()
    }

    fun setCardRoundedCorners(enabled: Boolean) {
        ensureInitialized()
        _cardRoundedCorners.value = enabled
        prefs.edit().putBoolean(KEY_CARD_ROUNDED_CORNERS, enabled).commit()
    }

    fun setAmbientMode(enabled: Boolean) {
        ensureInitialized()
        _ambientMode.value = enabled
        prefs.edit().putBoolean(KEY_AMBIENT_GLOW, enabled).commit()
    }

    fun setUseClassicTaskbar(enabled: Boolean) {
        ensureInitialized()
        _useClassicTaskbar.value = enabled
        prefs.edit().putBoolean(KEY_USE_CLASSIC_TASKBAR, enabled).commit()
    }

    fun setHideNavigationLabels(enabled: Boolean) {
        ensureInitialized()
        _hideNavigationLabels.value = enabled
        prefs.edit().putBoolean(KEY_HIDE_NAVIGATION_LABELS, enabled).commit()
    }

    fun setAnimateTaskbarIndicator(enabled: Boolean) {
        ensureInitialized()
        _animateTaskbarIndicator.value = enabled
        prefs.edit().putBoolean(KEY_ANIMATE_TASKBAR_INDICATOR, enabled).commit()
    }

    fun setClassicViewerBar(enabled: Boolean) {
        ensureInitialized()
        _classicViewerBar.value = enabled
        prefs.edit().putBoolean(KEY_CLASSIC_VIEWER_BAR, enabled).commit()
    }

    fun setVideoSeekDuration(seconds: Int) {
        ensureInitialized()
        _videoSeekDuration.value = seconds
        prefs.edit().putInt(KEY_VIDEO_SEEK_DURATION, seconds).commit()
    }

    fun setVideoScrubberShape(shape: ScrubberShape) {
        ensureInitialized()
        _videoScrubberShape.value = shape
        prefs.edit().putString(KEY_VIDEO_SCRUBBER_SHAPE, shape.key).commit()
    }

    fun setWideVideoProgressBar(enabled: Boolean) {
        ensureInitialized()
        _wideVideoProgressBar.value = enabled
        prefs.edit().putBoolean(KEY_WIDE_VIDEO_PROGRESS_BAR, enabled).commit()
    }
}
