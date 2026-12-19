package com.tkno.gallery.ui.screens.menu

import com.tkno.gallery.data.model.ScrubberShape
import com.tkno.gallery.data.repository.SettingsManager
import com.tkno.gallery.ui.components.CustomIcons
import com.tkno.gallery.ui.components.ScrubberThumb
import com.tkno.gallery.ui.page.settings.about.WhatsNewDialog

import android.app.LocaleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.widget.Toast
import androidx.compose.material.icons.filled.ArrowDownward
import com.tkno.gallery.util.LanguageManager
import com.tkno.gallery.util.CustomLanguage
import com.tkno.gallery.util.RemoteLanguageItem
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ContactSupport
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.ViewComfy
import com.tkno.gallery.ui.component.SettingItem
import androidx.compose.material3.*
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tkno.gallery.R
import com.tkno.gallery.ui.component.*

import com.tkno.gallery.ui.page.settings.BasePreferencePage
import com.tkno.gallery.ui.page.settings.about.UpdatePage
import com.tkno.gallery.ui.svg.drawablevectors.DynamicColorImageVectors
import com.tkno.gallery.ui.svg.drawablevectors.coder
import java.util.Locale

enum class MenuSubScreen {
    Main, Settings, GeneralSettings, LookAndFeel, InterfaceAndInteraction, Languages, DarkTheme, Sponsor, Troubleshooting, About, Credits, Update
}

@Composable
fun MenuScreen(
    modifier: Modifier = Modifier,
    currentRoute: String? = null,
    onCloseMenu: () -> Unit = {},
    onNavigateToRoute: (String) -> Unit = {}
) {
    MainMenuList(
        currentRoute = currentRoute,
        onCloseDrawer = onCloseMenu,
        onNavigateToRoute = onNavigateToRoute
    )
}

@Composable
fun MainMenuList(
    currentRoute: String? = null,
    onCloseDrawer: () -> Unit = {},
    onNavigateToRoute: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var pendingRoute by remember { mutableStateOf<String?>(null) }
    var navigationJob by remember { mutableStateOf<Job?>(null) }
    val effectiveRoute = pendingRoute ?: currentRoute

    LaunchedEffect(currentRoute) {
        if (pendingRoute == currentRoute) {
            pendingRoute = null
        }
    }

    val navigateWithClose: (String, Boolean) -> Unit = { route, isAlreadySelected ->
        navigationJob?.cancel()
        navigationJob = scope.launch {
            try {
                if (!isAlreadySelected) {
                    pendingRoute = route
                    delay(400) // Allow full capsule expansion animation to finish before closing
                }
                onNavigateToRoute(route)
            } finally {
                pendingRoute = null
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.offset(x = (-12).dp)
                ) {
                    IconButton(onClick = onCloseDrawer) {
                        Icon(
                            imageVector = CustomIcons.LeftPanelClose,
                            contentDescription = stringResource(id = R.string.nav_menu),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = stringResource(id = R.string.menu),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        )
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            val isSettingsSelected = effectiveRoute in listOf(
                "settings",
                "general_settings",
                "appearance",
                "dark_theme",
                "dynamic_color",
                "languages",
                "interface_and_interaction"
            )
            val isSponsorSelected = effectiveRoute == "sponsor"
            val isTroubleshootingSelected = effectiveRoute == "troubleshooting"
            val isAboutSelected = effectiveRoute in listOf("about", "credits", "update")

            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CapsuleNavigationDrawerItem(
                        label = { Text(stringResource(id = R.string.settings)) },
                        icon = {
                            Icon(
                                imageVector = if (isSettingsSelected) Icons.Filled.Settings else Icons.Outlined.Settings,
                                contentDescription = null
                            )
                        },
                        selected = isSettingsSelected,
                        onClick = { navigateWithClose("settings", isSettingsSelected) },
                    )
                    CapsuleNavigationDrawerItem(
                        label = { Text(stringResource(id = R.string.sponsor)) },
                        icon = {
                            Icon(
                                imageVector = if (isSponsorSelected) Icons.Filled.VolunteerActivism else Icons.Outlined.VolunteerActivism,
                                contentDescription = null
                            )
                        },
                        selected = isSponsorSelected,
                        onClick = { navigateWithClose("sponsor", isSponsorSelected) },
                    )
                    CapsuleNavigationDrawerItem(
                        label = { Text(stringResource(id = R.string.trouble_shooting)) },
                        icon = {
                            Icon(
                                imageVector = if (isTroubleshootingSelected) Icons.Filled.BugReport else Icons.Outlined.BugReport,
                                contentDescription = null
                            )
                        },
                        selected = isTroubleshootingSelected,
                        onClick = { navigateWithClose("troubleshooting", isTroubleshootingSelected) },
                    )
                    CapsuleNavigationDrawerItem(
                        label = { Text(stringResource(id = R.string.about)) },
                        icon = {
                            Icon(
                                imageVector = if (isAboutSelected) Icons.Filled.Info else Icons.Outlined.Info,
                                contentDescription = null
                            )
                        },
                        selected = isAboutSelected,
                        onClick = { navigateWithClose("about", isAboutSelected) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CapsuleNavigationDrawerItem(
    label: @Composable () -> Unit,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expansionFraction by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "capsuleExpansion",
    )
    val capsuleColor by animateColorAsState(
        targetValue =
            if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "capsuleColor",
    )
    val iconColor by animateColorAsState(
        targetValue =
            if (selected) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "iconColor",
    )
    val labelColor by animateColorAsState(
        targetValue =
            if (selected) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        label = "labelColor",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Layout(
        content = {
            Box(modifier = Modifier.clip(CircleShape).background(capsuleColor))
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides iconColor) { icon() }
            }
            Box(contentAlignment = Alignment.CenterStart) {
                CompositionLocalProvider(LocalContentColor provides labelColor) { label() }
            }
        },
        modifier =
            modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(CircleShape)
                .semantics { this.selected = selected }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                ),
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val totalHeight = constraints.maxHeight
        val startPadding = 16.dp.roundToPx()
        val iconLabelGap = 12.dp.roundToPx()
        val endCapsulePadding = 16.dp.roundToPx()
        val endPadding = 24.dp.roundToPx()

        val iconPlaceable = measurables[1].measure(Constraints())
        val labelStartOffset = startPadding + iconPlaceable.width + iconLabelGap
        val labelMaxWidth = (totalWidth - labelStartOffset - endPadding).coerceAtLeast(0)
        val labelPlaceable = measurables[2].measure(Constraints(maxWidth = labelMaxWidth))

        val unselectedStart = 0
        val unselectedEnd =
            (labelStartOffset + labelPlaceable.width + endCapsulePadding).coerceAtMost(totalWidth)

        val capsuleStart = lerp(unselectedStart, 0, expansionFraction)
        val capsuleEnd = lerp(unselectedEnd, totalWidth, expansionFraction)
        val capsuleWidth = (capsuleEnd - capsuleStart).coerceAtLeast(0)

        val capsulePlaceable =
            measurables[0].measure(Constraints.fixed(width = capsuleWidth, height = totalHeight))

        layout(totalWidth, totalHeight) {
            capsulePlaceable.placeRelative(x = capsuleStart, y = 0)
            iconPlaceable.placeRelative(
                x = startPadding,
                y = (totalHeight - iconPlaceable.height) / 2,
            )
            labelPlaceable.placeRelative(
                x = labelStartOffset,
                y = (totalHeight - labelPlaceable.height) / 2,
            )
        }
    }
}

@Composable
fun SettingsPage(
    onNavigateBack: () -> Unit,
    onNavigateTo: (String) -> Unit
) {
    BasePreferencePage(
        title = stringResource(id = R.string.settings),
        onBack = onNavigateBack
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = paddingValues
        ) {
            item {
                SettingItem(
                    title = stringResource(id = R.string.general_settings),
                    description = stringResource(id = R.string.general_settings_desc),
                    icon = Icons.Rounded.SettingsApplications,
                    onClick = { onNavigateTo("general") }
                )
            }
            item {
                SettingItem(
                    title = stringResource(id = R.string.look_and_feel),
                    description = stringResource(id = R.string.display_settings),
                    icon = Icons.Rounded.Palette,
                    onClick = { onNavigateTo("appearance") }
                )
            }
            item {
                SettingItem(
                    title = stringResource(R.string.interface_and_interaction),
                    description = stringResource(R.string.interface_and_interaction_desc),
                    icon = Icons.Rounded.ViewComfy,
                    onClick = { onNavigateTo("interface_and_interaction") }
                )
            }
        }
    }
}

@Composable
fun GeneralSettingsPage(
    onNavigateBack: () -> Unit
) {
    val showResolutionBadges by SettingsManager.showResolutionBadges.collectAsState()
    val cardRoundedCorners by SettingsManager.cardRoundedCorners.collectAsState()
    val ambientGlow by SettingsManager.ambientGlow.collectAsState()
    val videoSeekDuration by SettingsManager.videoSeekDuration.collectAsState()
    val videoScrubberShape by SettingsManager.videoScrubberShape.collectAsState()
    val wideVideoProgressBar by SettingsManager.wideVideoProgressBar.collectAsState()

    var showSeekDialog by remember { mutableStateOf(false) }
    var showScrubberShapeDialog by remember { mutableStateOf(false) }

    val seekIcon = when (videoSeekDuration) {
        5 -> CustomIcons.Forward5
        30 -> CustomIcons.Forward30
        else -> CustomIcons.Forward10
    }

    BasePreferencePage(
        title = stringResource(id = R.string.general_settings),
        onBack = onNavigateBack
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = paddingValues
        ) {
            item(key = "video_seek_duration") {
                PreferenceItem(
                    title = stringResource(id = R.string.video_seek_duration),
                    icon = seekIcon,
                    description = stringResource(
                        when (videoSeekDuration) {
                            5 -> R.string.seek_5_seconds
                            30 -> R.string.seek_30_seconds
                            else -> R.string.seek_10_seconds
                        }
                    ),
                    onClick = { showSeekDialog = true }
                )
            }
            item(key = "video_scrubber_shape") {
                val shapeLabel = stringResource(
                    when (videoScrubberShape) {
                        ScrubberShape.CIRCLE -> R.string.scrubber_shape_circle
                        ScrubberShape.STAR -> R.string.scrubber_shape_star
                        ScrubberShape.TRIANGLE -> R.string.scrubber_shape_triangle
                        ScrubberShape.SQUARE -> R.string.scrubber_shape_square
                    }
                )
                PreferenceItem(
                    title = stringResource(id = R.string.video_scrubber_shape),
                    icon = Icons.Outlined.Category,
                    description = shapeLabel,
                    onClick = { showScrubberShapeDialog = true }
                )
            }
            item(key = "wide_video_progress_bar") {
                PreferenceSwitch(
                    title = stringResource(id = R.string.wide_video_progress_bar),
                    icon = Icons.Outlined.LinearScale,
                    isChecked = wideVideoProgressBar,
                    description = stringResource(id = R.string.wide_video_progress_bar_desc),
                    onCheckedChange = { newValue ->
                        SettingsManager.setWideVideoProgressBar(newValue)
                    }
                )
            }
            item(key = "ambient_glow") {
                PreferenceSwitch(
                    title = stringResource(id = R.string.ambient_glow),
                    icon = Icons.Outlined.AutoAwesome,
                    isChecked = ambientGlow,
                    description = stringResource(id = R.string.ambient_glow_desc),
                    onCheckedChange = { newValue ->
                        SettingsManager.setAmbientGlow(newValue)
                    }
                )
            }
            item(key = "show_resolution_badges") {
                PreferenceSwitch(
                    title = stringResource(id = R.string.show_resolution_badges),
                    icon = Icons.Outlined.HighQuality,
                    isChecked = showResolutionBadges,
                    description = stringResource(id = R.string.show_resolution_badges_desc),
                    onCheckedChange = { newValue ->
                        SettingsManager.setShowResolutionBadges(newValue)
                    }
                )
            }
            item(key = "card_rounded_corners") {
                PreferenceSwitch(
                    title = stringResource(id = R.string.card_rounded_corners),
                    icon = Icons.Outlined.RoundedCorner,
                    isChecked = cardRoundedCorners,
                    description = stringResource(id = R.string.card_rounded_corners_desc),
                    onCheckedChange = { newValue ->
                        SettingsManager.setCardRoundedCorners(newValue)
                    }
                )
            }
        }

        if (showSeekDialog) {
            AlertDialog(
                onDismissRequest = { showSeekDialog = false },
                title = { Text(text = stringResource(id = R.string.video_seek_duration)) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val options = listOf(
                            5 to stringResource(id = R.string.seek_5_seconds),
                            10 to stringResource(id = R.string.seek_10_seconds),
                            30 to stringResource(id = R.string.seek_30_seconds)
                        )
                        options.forEach { (seconds, label) ->
                            PreferenceSingleChoiceItem(
                                text = label,
                                selected = (videoSeekDuration == seconds),
                                onClick = {
                                    SettingsManager.setVideoSeekDuration(seconds)
                                    showSeekDialog = false
                                }
                            )
                        }
                    }
                },
                confirmButton = {
                    OutlinedButton(
                        onClick = { showSeekDialog = false },
                        shape = RoundedCornerShape(20.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
                    ) {
                        Text(text = stringResource(id = R.string.cancel))
                    }
                }
            )
        }

        if (showScrubberShapeDialog) {
            AlertDialog(
                onDismissRequest = { showScrubberShapeDialog = false },
                title = { Text(text = stringResource(id = R.string.video_scrubber_shape)) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val shapeOptions = listOf(
                            ScrubberShape.CIRCLE to stringResource(id = R.string.scrubber_shape_circle),
                            ScrubberShape.STAR to stringResource(id = R.string.scrubber_shape_star),
                            ScrubberShape.TRIANGLE to stringResource(id = R.string.scrubber_shape_triangle),
                            ScrubberShape.SQUARE to stringResource(id = R.string.scrubber_shape_square)
                        )
                        shapeOptions.forEach { (shape, label) ->
                            Surface(
                                onClick = {
                                    SettingsManager.setVideoScrubberShape(shape)
                                    showScrubberShapeDialog = false
                                },
                                color = androidx.compose.ui.graphics.Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ScrubberThumb(
                                        shape = shape,
                                        color = if (videoScrubberShape == shape) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        size = 20.dp
                                    )
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text(
                                        text = label,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (videoScrubberShape == shape) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    RadioButton(
                                        selected = (videoScrubberShape == shape),
                                        onClick = {
                                            SettingsManager.setVideoScrubberShape(shape)
                                            showScrubberShapeDialog = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    OutlinedButton(
                        onClick = { showScrubberShapeDialog = false },
                        shape = RoundedCornerShape(20.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
                    ) {
                        Text(text = stringResource(id = R.string.cancel))
                    }
                }
            )
        }
    }
}

fun getSavedLocaleDisplayName(context: android.content.Context): String {
    val prefs = context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE)
    val langTag = prefs.getString("app_language", "system") ?: "system"
    return LanguageManager.getDisplayName(context, langTag)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearancePreferences(
    onNavigateBack: () -> Unit,
    onNavigateTo: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE) }

    var darkThemePref by remember { mutableIntStateOf(prefs.getInt("dark_theme_mode", 0)) }
    var isDynamicColor by remember { mutableStateOf(prefs.getBoolean("dynamic_color", true)) }
    var dynamicColorIcons by remember { mutableStateOf(prefs.getBoolean("dynamic_color_icons", false)) }
    var appLanguagePref by remember { mutableStateOf(prefs.getString("app_language", "system") ?: "system") }

    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "dark_theme_mode") {
                darkThemePref = p.getInt("dark_theme_mode", 0)
            } else if (key == "dynamic_color") {
                isDynamicColor = p.getBoolean("dynamic_color", true)
            } else if (key == "dynamic_color_icons") {
                dynamicColorIcons = p.getBoolean("dynamic_color_icons", false)
            } else if (key == "app_language") {
                appLanguagePref = p.getString("app_language", "system") ?: "system"
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val isDark = when (darkThemePref) {
        1 -> true
        2 -> false
        else -> isSystemInDarkTheme()
    }

    val darkThemeDesc = when (darkThemePref) {
        1 -> stringResource(id = R.string.on)
        2 -> stringResource(id = R.string.off)
        else -> stringResource(id = R.string.follow_system)
    }

    val dynamicColorDesc = when {
        !isDynamicColor -> stringResource(id = R.string.off)
        dynamicColorIcons -> stringResource(id = R.string.icon_color_dynamic)
        else -> stringResource(id = R.string.icon_color_original)
    }

    BasePreferencePage(
        title = stringResource(id = R.string.look_and_feel),
        onBack = onNavigateBack,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PreferenceSwitchWithDivider(
                    title = stringResource(id = R.string.dynamic_color),
                    icon = Icons.Outlined.Colorize,
                    isChecked = isDynamicColor,
                    description = dynamicColorDesc,
                    onChecked = {
                        val newValue = !isDynamicColor
                        isDynamicColor = newValue
                        prefs.edit().putBoolean("dynamic_color", newValue).apply()
                    },
                    onClick = { onNavigateTo("dynamic_color") },
                )
            }
            PreferenceSwitchWithDivider(
                title = stringResource(id = R.string.dark_theme),
                icon = if (isDark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                isChecked = isDark,
                description = darkThemeDesc,
                onChecked = {
                    val newPref = if (isDark) 2 else 1
                    darkThemePref = newPref
                    prefs.edit().putInt("dark_theme_mode", newPref).apply()
                },
                onClick = { onNavigateTo("dark_theme") },
            )
            PreferenceItem(
                title = stringResource(R.string.language),
                icon = Icons.Outlined.Language,
                description = LanguageManager.getDisplayName(context, appLanguagePref),
            ) {
                onNavigateTo("languages")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InterfaceAndInteractionPreferences(
    onNavigateBack: () -> Unit
) {
    val hideLabels by SettingsManager.hideNavigationLabels.collectAsState()
    val useClassicTaskbar by SettingsManager.useClassicTaskbar.collectAsState()
    val animateIndicator by SettingsManager.animateTaskbarIndicator.collectAsState()
    val useClassicViewerBar by SettingsManager.classicViewerBar.collectAsState()

    BasePreferencePage(
        title = stringResource(id = R.string.interface_and_interaction),
        onBack = onNavigateBack,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            PreferenceSubtitle(text = stringResource(R.string.navigation))

            PreferenceSwitch(
                title = stringResource(R.string.hide_navigation_labels),
                description = stringResource(R.string.hide_navigation_labels_desc),
                icon = Icons.Outlined.VisibilityOff,
                isChecked = hideLabels,
                onCheckedChange = { newValue ->
                    SettingsManager.setHideNavigationLabels(newValue)
                }
            )

            PreferenceSwitch(
                title = stringResource(R.string.use_classic_taskbar),
                description = stringResource(R.string.use_classic_taskbar_desc),
                icon = Icons.Outlined.Dashboard,
                isChecked = useClassicTaskbar,
                onCheckedChange = { newValue ->
                    SettingsManager.setUseClassicTaskbar(newValue)
                }
            )

            PreferenceSwitch(
                title = stringResource(R.string.animate_taskbar_indicator),
                description = stringResource(R.string.animate_taskbar_indicator_desc),
                icon = Icons.Outlined.Animation,
                isChecked = animateIndicator,
                onCheckedChange = { newValue ->
                    SettingsManager.setAnimateTaskbarIndicator(newValue)
                }
            )

            PreferenceSubtitle(text = stringResource(R.string.media_viewer))

            PreferenceSwitch(
                title = stringResource(id = R.string.classic_viewer_bar),
                icon = Icons.Outlined.ViewAgenda,
                isChecked = useClassicViewerBar,
                description = stringResource(id = R.string.classic_viewer_bar_desc),
                onCheckedChange = { newValue ->
                    SettingsManager.setClassicViewerBar(newValue)
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DarkThemePreferences(onNavigateBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE) }
    var darkThemePref by remember { mutableIntStateOf(prefs.getInt("dark_theme_mode", 0)) }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val typography = MaterialTheme.typography
            val overrideTypography = remember(typography) {
                typography.copy(headlineMedium = typography.displaySmall)
            }
            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(id = R.string.dark_theme),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = { BackButton { onNavigateBack() } },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        content = { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 48.dp
                )
            ) {
                if (Build.VERSION.SDK_INT >= 29) {
                    item {
                        PreferenceSingleChoiceItem(
                            text = stringResource(R.string.follow_system),
                            selected = darkThemePref == 0,
                            onClick = {
                                darkThemePref = 0
                                prefs.edit().putInt("dark_theme_mode", 0).apply()
                            }
                        )
                    }
                }
                item {
                    PreferenceSingleChoiceItem(
                        text = stringResource(R.string.on),
                        selected = darkThemePref == 1,
                        onClick = {
                            darkThemePref = 1
                            prefs.edit().putInt("dark_theme_mode", 1).apply()
                        }
                    )
                }
                item {
                    PreferenceSingleChoiceItem(
                        text = stringResource(R.string.off),
                        selected = darkThemePref == 2,
                        onClick = {
                            darkThemePref = 2
                            prefs.edit().putInt("dark_theme_mode", 2).apply()
                        }
                    )
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DynamicColorPreferences(onNavigateBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE) }
    var isDynamicColor by remember { mutableStateOf(prefs.getBoolean("dynamic_color", true)) }
    var dynamicColorIcons by remember { mutableStateOf(prefs.getBoolean("dynamic_color_icons", false)) }

    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "dynamic_color") {
                isDynamicColor = p.getBoolean("dynamic_color", true)
            } else if (key == "dynamic_color_icons") {
                dynamicColorIcons = p.getBoolean("dynamic_color_icons", false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val typography = MaterialTheme.typography
            val overrideTypography = remember(typography) {
                typography.copy(headlineMedium = typography.displaySmall)
            }
            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(id = R.string.dynamic_color),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = { BackButton { onNavigateBack() } },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        content = { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 48.dp
                )
            ) {
                item {
                    PreferenceSwitch(
                        title = stringResource(id = R.string.dynamic_color),
                        description = stringResource(id = R.string.dynamic_color_desc),
                        icon = Icons.Outlined.Colorize,
                        isChecked = isDynamicColor,
                        onClick = {
                            val newValue = !isDynamicColor
                            isDynamicColor = newValue
                            prefs.edit().putBoolean("dynamic_color", newValue).apply()
                        }
                    )
                }

                if (isDynamicColor) {
                    item {
                        PreferenceSubtitle(text = stringResource(R.string.dynamic_color_icons))
                    }
                    item {
                        PreferenceSingleChoiceItem(
                            text = stringResource(R.string.icon_color_original),
                            selected = !dynamicColorIcons,
                            onClick = {
                                dynamicColorIcons = false
                                prefs.edit().putBoolean("dynamic_color_icons", false).apply()
                            }
                        )
                    }
                    item {
                        PreferenceSingleChoiceItem(
                            text = stringResource(R.string.icon_color_dynamic),
                            selected = dynamicColorIcons,
                            onClick = {
                                dynamicColorIcons = true
                                prefs.edit().putBoolean("dynamic_color_icons", true).apply()
                            }
                        )
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadLanguagesBottomSheet(
    onDismissRequest: () -> Unit,
    onLanguageInstalled: (CustomLanguage) -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var remoteLanguages by remember { mutableStateOf<List<RemoteLanguageItem>>(emptyList()) }
    var downloadingCode by remember { mutableStateOf<String?>(null) }

    fun loadLanguages() {
        isLoading = true
        errorMessage = null
        if (!LanguageManager.isNetworkAvailable(context)) {
            isLoading = false
            errorMessage = context.getString(R.string.no_internet_error)
            return
        }
        coroutineScope.launch {
            val result = LanguageManager.fetchRemoteLanguages()
            result
                .onSuccess { list ->
                    remoteLanguages = list
                    isLoading = false
                }
                .onFailure { err ->
                    if (
                        !LanguageManager.isNetworkAvailable(context) ||
                            err is java.net.UnknownHostException ||
                            err is java.net.ConnectException ||
                            err is java.net.SocketTimeoutException ||
                            err is java.io.IOException
                    ) {
                        errorMessage = context.getString(R.string.no_internet_error)
                    } else {
                        errorMessage =
                            err.localizedMessage ?: context.getString(R.string.download_failed)
                    }
                    isLoading = false
                }
        }
    }

    LaunchedEffect(Unit) { loadLanguages() }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp)
        ) {
            Text(
                text = stringResource(id = R.string.download_languages),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
            Text(
                text = stringResource(id = R.string.download_languages_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                errorMessage != null -> {
                    Column(
                        modifier =
                            Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.size(56.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = errorMessage ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = { loadLanguages() },
                            shape = RoundedCornerShape(20.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                        ) {
                            Icon(
                                Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(id = R.string.retry))
                        }
                    }
                }
                remoteLanguages.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(id = R.string.no_downloaded_languages),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    val installed =
                        remember(remoteLanguages) {
                            LanguageManager.getInstalledCustomLanguages(context)
                                .map { it.code }
                                .toSet()
                        }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        items(remoteLanguages) { item ->
                            val isInstalled =
                                installed.contains(item.code) ||
                                    LanguageManager.isBuiltInLanguage(item.code)
                            val isDownloading = downloadingCode == item.code

                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        Text(
                                            text = item.englishName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (isInstalled) {
                                        FilledTonalButton(
                                            onClick = {},
                                            enabled = false,
                                            shape = RoundedCornerShape(20.dp),
                                            elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                        ) {
                                            Icon(
                                                Icons.Outlined.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.installed))
                                        }
                                    } else if (isDownloading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.5.dp,
                                        )
                                    } else {
                                        Button(
                                            shape = RoundedCornerShape(20.dp),
                                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                                            onClick = {
                                                if (!LanguageManager.isNetworkAvailable(context)) {
                                                    Toast.makeText(
                                                            context,
                                                            context.getString(
                                                                R.string.no_internet_error
                                                            ),
                                                            Toast.LENGTH_SHORT,
                                                        )
                                                        .show()
                                                    return@Button
                                                }
                                                downloadingCode = item.code
                                                coroutineScope.launch {
                                                    val res =
                                                        LanguageManager.downloadRemoteLanguage(
                                                            context,
                                                            item,
                                                        )
                                                    downloadingCode = null
                                                    res.onSuccess { customLang ->
                                                            Toast.makeText(
                                                                    context,
                                                                    context.getString(
                                                                        R.string.language_downloaded
                                                                    ),
                                                                    Toast.LENGTH_SHORT,
                                                                )
                                                                .show()
                                                            onLanguageInstalled(customLang)
                                                            onDismissRequest()
                                                        }
                                                        .onFailure { e ->
                                                            val msg =
                                                                if (
                                                                    !LanguageManager
                                                                        .isNetworkAvailable(
                                                                            context
                                                                        ) ||
                                                                        e is
                                                                            java.net.UnknownHostException ||
                                                                        e is
                                                                            java.net.ConnectException ||
                                                                        e is
                                                                            java.net.SocketTimeoutException
                                                                ) {
                                                                    context.getString(
                                                                        R.string.no_internet_error
                                                                    )
                                                                } else {
                                                                    e.localizedMessage
                                                                        ?: context.getString(
                                                                            R.string.download_failed
                                                                        )
                                                                }
                                                            Toast.makeText(
                                                                    context,
                                                                    msg,
                                                                    Toast.LENGTH_SHORT,
                                                                )
                                                                .show()
                                                        }
                                                }
                                            }
                                        ) {
                                            Icon(
                                                Icons.Filled.ArrowDownward,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.install))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagesPage(onNavigateBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE) }
    var selectedLangTag by remember { mutableStateOf(prefs.getString("app_language", "system") ?: "system") }
    var refreshCustomTrigger by remember { mutableIntStateOf(0) }
    var showDownloadSheet by remember { mutableStateOf(false) }

    val installedCustomLanguages = remember(selectedLangTag, refreshCustomTrigger) {
        LanguageManager.getInstalledCustomLanguages(context)
    }

    val defaultLanguagesList = remember {
        listOf(
            Triple("English", "en", Locale.ENGLISH),
            Triple("العربية", "ar", Locale.forLanguageTag("ar")),
            Triple("Français", "fr", Locale.FRENCH)
        )
    }

    val effectiveTag = LanguageManager.resolveEffectiveLanguageTag(context, "system")
    val effectiveName = LanguageManager.getDisplayName(context, effectiveTag)

    fun setAppLanguage(langTag: String, locale: Locale?) {
        selectedLangTag = langTag
        prefs.edit().putString("app_language", langTag).commit()

        val localeListCompat = if (langTag == "system" || locale == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(langTag)
        }
        AppCompatDelegate.setApplicationLocales(localeListCompat)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(android.content.Context.LOCALE_SERVICE) as? LocaleManager
            if (localeManager != null) {
                val localeList = if (langTag == "system" || locale == null) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList(locale)
                }
                localeManager.applicationLocales = localeList
            }
        }
    }

    if (showDownloadSheet) {
        DownloadLanguagesBottomSheet(
            onDismissRequest = { showDownloadSheet = false },
            onLanguageInstalled = { customLang ->
                refreshCustomTrigger++
                setAppLanguage(customLang.code, Locale.forLanguageTag(customLang.code))
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val typography = MaterialTheme.typography
            val overrideTypography = remember(typography) {
                typography.copy(headlineMedium = typography.displaySmall)
            }
            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = {
                        Text(text = stringResource(id = R.string.language), color = MaterialTheme.colorScheme.onBackground)
                    },
                    navigationIcon = { BackButton { onNavigateBack() } },
                    actions = {
                        IconButton(onClick = { showDownloadSheet = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = stringResource(id = R.string.download_languages),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        content = { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp
                )
            ) {
                item {
                    PreferencesHintCard(
                        title = stringResource(id = R.string.translate),
                        description = stringResource(id = R.string.translate_desc),
                        icon = Icons.Outlined.Translate,
                    ) {
                        uriHandler.openUri("https://github.com/hamzabellouch/language/tree/main/Gallery")
                    }
                }

                // 1. Suggested (System default)
                item {
                    PreferenceSubtitle(text = stringResource(id = R.string.suggested))
                }

                item(key = "system") {
                    PreferenceSingleChoiceItem(
                        text = stringResource(id = R.string.follow_system),
                        description = effectiveName,
                        selected = selectedLangTag == "system",
                        onClick = { setAppLanguage("system", null) },
                    )
                }

                // 2. Built-in Core Languages
                item {
                    PreferenceSubtitle(text = stringResource(id = R.string.built_in_languages))
                }

                items(defaultLanguagesList, key = { it.second }) { (displayName, langTag, locale) ->
                    PreferenceSingleChoiceItem(
                        text = displayName,
                        selected = selectedLangTag == langTag,
                        onClick = { setAppLanguage(langTag, locale) },
                    )
                }

                // 3. Downloaded Languages
                if (installedCustomLanguages.isNotEmpty()) {
                    item {
                        PreferenceSubtitle(text = stringResource(id = R.string.downloaded_languages))
                    }

                    items(installedCustomLanguages, key = { it.code }) { customLang ->
                        Surface(
                            onClick = {
                                setAppLanguage(customLang.code, Locale.forLanguageTag(customLang.code))
                            },
                            color = Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(
                                        text = customLang.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = customLang.englishName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        LanguageManager.deleteCustomLanguage(context, customLang.code)
                                        if (selectedLangTag == customLang.code) {
                                            setAppLanguage("system", null)
                                        }
                                        refreshCustomTrigger++
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.language_deleted),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = stringResource(R.string.delete),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                                RadioButton(
                                    selected = selectedLangTag == customLang.code,
                                    onClick = {
                                        setAppLanguage(customLang.code, Locale.forLanguageTag(customLang.code))
                                    },
                                    modifier = Modifier.padding().clearAndSetSemantics {},
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}


@Composable
fun Conversation(modifier: Modifier = Modifier, text: String) {
    Row(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/* ---------------- SponsorsPage ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SponsorsPage(onNavigateBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
        canScroll = { true },
    )
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isStarred by remember { mutableStateOf(false) }
    var isTransforming by remember { mutableStateOf(false) }

    val containerColor by animateColorAsState(
        targetValue = if (isStarred) Color(0xFFFFC107) else MaterialTheme.colorScheme.primary,
        animationSpec = tween(durationMillis = 400),
        label = "capsuleContainerColor",
    )
    val buttonContentColor by animateColorAsState(
        targetValue = if (isStarred) Color(0xFF212121) else MaterialTheme.colorScheme.onPrimary,
        animationSpec = tween(durationMillis = 400),
        label = "capsuleContentColor",
    )

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val typography = MaterialTheme.typography
            val overrideTypography = remember(typography) {
                typography.copy(headlineMedium = typography.displaySmall)
            }

            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = {
                        Text(text = stringResource(id = R.string.sponsors), color = MaterialTheme.colorScheme.onBackground)
                    },
                    navigationIcon = { BackButton { onNavigateBack() } },
                    scrollBehavior = scrollBehavior,
                    expandedHeight = TopAppBarDefaults.LargeAppBarExpandedHeight + 24.dp,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        content = { values ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(values)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                        Text(
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .align(Alignment.CenterHorizontally),
                            text = stringResource(id = R.string.msg_from_developer),
                            style = MaterialTheme.typography.labelLarge,
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.developer_avatar),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(48.dp)
                                    .aspectRatio(1f, true)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Conversation(
                                    modifier = Modifier.padding(bottom = 12.dp),
                                    text = stringResource(id = R.string.sponsor_msg),
                                )
                                Conversation(
                                    modifier = Modifier,
                                    text = stringResource(id = R.string.sponsor_msg2),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Button(
                                onClick = {
                                    if (isStarred) {
                                        uriHandler.openUri("https://github.com/hamzabellouch/gallery")
                                    } else if (!isTransforming) {
                                        isTransforming = true
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.sponsor_unavailable),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        coroutineScope.launch {
                                            delay(2000L)
                                            isStarred = true
                                            isTransforming = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = containerColor,
                                    contentColor = buttonContentColor,
                                ),
                                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            ) {
                                AnimatedContent(
                                    targetState = isStarred,
                                    transitionSpec = {
                                        (fadeIn(animationSpec = tween(300)) +
                                            slideInVertically(animationSpec = tween(300)) { height ->
                                                height
                                            })
                                            .togetherWith(
                                                fadeOut(animationSpec = tween(300)) +
                                                    slideOutVertically(animationSpec = tween(300)) { height ->
                                                        -height
                                                    }
                                            )
                                    },
                                    label = "sponsorStarTransition",
                                ) { starred ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            modifier = Modifier
                                                .padding(end = 8.dp)
                                                .size(ButtonDefaults.IconSize),
                                            imageVector = if (starred) Icons.Outlined.StarBorder
                                            else Icons.Outlined.VolunteerActivism,
                                            contentDescription = null,
                                        )
                                        Text(
                                            text = stringResource(
                                                id = if (starred) R.string.star else R.string.sponsor
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

/* ---------------- TroubleShootingPage ---------------- */

private const val reportProblemFormUrl = "https://docs.google.com/forms/d/e/1FAIpQLScLCRgTEY0IqBHoJdyzaCDa92a6tOyeOSz1TScqj0e8iQ89MQ/viewform?usp=header"

@Composable
fun TroubleShootingPage(onNavigateBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var showContactDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    val prefs = remember { context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE) }
    var darkThemePref by remember { mutableIntStateOf(prefs.getInt("dark_theme_mode", 0)) }

    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == "dark_theme_mode") {
                darkThemePref = p.getInt("dark_theme_mode", 0)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val isDark = when (darkThemePref) {
        1 -> true
        2 -> false
        else -> isSystemInDarkTheme()
    }

    val emailContainer = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
    val emailContent = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)

    val whatsappContainer = if (isDark) Color(0xFF0A2B1D) else Color(0xFFE8F8F0)
    val whatsappContent = if (isDark) Color(0xFF25D366) else Color(0xFF128C7E)

    val facebookContainer = if (isDark) Color(0xFF0D2646) else Color(0xFFE7F3FF)
    val facebookContent = if (isDark) Color(0xFF4599FF) else Color(0xFF1877F2)

    val instagramContainer = if (isDark) Color(0xFF3D1625) else Color(0xFFFDF0F3)
    val instagramContent = if (isDark) Color(0xFFFF527B) else Color(0xFFD82E62)

    val linkedinContainer = if (isDark) Color(0xFF0E2E4E) else Color(0xFFE8F2FF)
    val linkedinContent = if (isDark) Color(0xFF55A4FC) else Color(0xFF0A66C2)

    val xContainer = if (isDark) Color(0xFF16181C) else Color(0xFFF5F8FA)
    val xContent = if (isDark) Color(0xFFE7E9EA) else Color(0xFF0F1419)

    val youtubeContainer = if (isDark) Color(0xFF3A1115) else Color(0xFFFFEBEE)
    val youtubeContent = if (isDark) Color(0xFFE53935) else Color(0xFFCC0000)

    val tiktokContainer = if (isDark) Color(0xFF1E1E1E) else Color(0xFFF1F1F1)
    val tiktokContent = if (isDark) Color(0xFFFFFFFF) else Color(0xFF010101)

    val redditContainer = if (isDark) Color(0xFF3D1E16) else Color(0xFFFFEBE5)
    val redditContent = if (isDark) Color(0xFFFF5A1F) else Color(0xFFFF4500)

    val blueskyContainer = if (isDark) Color(0xFF0A2E4C) else Color(0xFFE8F8FF)
    val blueskyContent = if (isDark) Color(0xFF3BA1FF) else Color(0xFF0085FF)

    val telegramContainer = if (isDark) Color(0xFF0F2C3D) else Color(0xFFE8F5FA)
    val telegramContent = if (isDark) Color(0xFF52B6E9) else Color(0xFF24A1DE)

    val githubContainer = if (isDark) Color(0xFF161B22) else Color(0xFFF0F2F5)
    val githubContent = if (isDark) Color(0xFFF0F6FC) else Color(0xFF24292F)

    val threadsContainer = if (isDark) Color(0xFF181818) else Color(0xFFF4F4F4)
    val threadsContent = if (isDark) Color(0xFFFFFFFF) else Color(0xFF101010)

    val githubIoContainer = if (isDark) Color(0xFF0A2628) else Color(0xFFE6F7F8)
    val githubIoContent = if (isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)

    val googleContainer = if (isDark) Color(0xFF10263E) else Color(0xFFE8F0FE)
    val googleContent = if (isDark) Color(0xFF669DF6) else Color(0xFF1A73E8)

    BasePreferencePage(
        title = stringResource(R.string.trouble_shooting),
        onBack = onNavigateBack,
    ) { padding ->
        LazyColumn(contentPadding = padding) {
            item {
                val pagerState = rememberPagerState(initialPage = 0) { 15 }
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth(),
                    ) { page ->
                        when (page) {
                            0 -> PreferencesHintCard(
                                title = stringResource(R.string.contact),
                                description = stringResource(R.string.contact_desc),
                                icon = Icons.Outlined.Email,
                                containerColor = emailContainer,
                                contentColor = emailContent,
                                textColor = Color.White,
                            ) { showContactDialog = true }

                            1 -> PreferencesHintCard(
                                title = stringResource(id = R.string.whatsapp),
                                icon = painterResource(id = R.drawable.ic_whatsapp),
                                description = stringResource(id = R.string.whatsapp_desc),
                                containerColor = whatsappContainer,
                                contentColor = whatsappContent,
                                textColor = Color.White,
                            ) { 
                                uriHandler.openUri("https://whatsapp.com/channel/0029Vb7MArw0LKZMpjjqOk2P") 
                            }

                            2 -> PreferencesHintCard(
                                title = stringResource(id = R.string.facebook),
                                icon = painterResource(id = R.drawable.ic_facebook),
                                description = stringResource(id = R.string.facebook_desc),
                                containerColor = facebookContainer,
                                contentColor = facebookContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.facebook.com/hamzabellouch1") }

                            3 -> PreferencesHintCard(
                                title = stringResource(id = R.string.instagram),
                                icon = painterResource(id = R.drawable.ic_instagram),
                                description = stringResource(id = R.string.instagram_desc),
                                containerColor = instagramContainer,
                                contentColor = instagramContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.instagram.com/hamzabellouch0") }

                            4 -> PreferencesHintCard(
                                title = stringResource(id = R.string.linkedin),
                                icon = painterResource(id = R.drawable.ic_linkedin),
                                description = stringResource(id = R.string.linkedin_desc),
                                containerColor = linkedinContainer,
                                contentColor = linkedinContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.linkedin.com/in/hamzabellouch") }

                            5 -> PreferencesHintCard(
                                title = stringResource(id = R.string.x_platform),
                                icon = painterResource(id = R.drawable.ic_x),
                                description = stringResource(id = R.string.x_desc),
                                containerColor = xContainer,
                                contentColor = xContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://x.com/hamzabellouch0") }

                            6 -> PreferencesHintCard(
                                title = stringResource(id = R.string.youtube),
                                icon = painterResource(id = R.drawable.ic_youtube),
                                description = stringResource(id = R.string.youtube_desc),
                                containerColor = youtubeContainer,
                                contentColor = youtubeContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.youtube.com/@hamzabellouch") }

                            7 -> PreferencesHintCard(
                                title = stringResource(id = R.string.tiktok),
                                icon = painterResource(id = R.drawable.ic_tiktok),
                                description = stringResource(id = R.string.tiktok_desc),
                                containerColor = tiktokContainer,
                                contentColor = tiktokContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.tiktok.com/@hamzabellouch0") }

                            8 -> PreferencesHintCard(
                                title = stringResource(id = R.string.reddit),
                                icon = painterResource(id = R.drawable.ic_reddit),
                                description = stringResource(id = R.string.reddit_desc),
                                containerColor = redditContainer,
                                contentColor = redditContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.reddit.com") }

                            9 -> PreferencesHintCard(
                                title = stringResource(id = R.string.bluesky),
                                icon = painterResource(id = R.drawable.ic_bluesky),
                                description = stringResource(id = R.string.bluesky_desc),
                                containerColor = blueskyContainer,
                                contentColor = blueskyContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://bsky.app/profile/hamzabellouch.bsky.social") }

                            10 -> PreferencesHintCard(
                                title = stringResource(id = R.string.telegram_channel),
                                icon = painterResource(id = R.drawable.icons8_telegram_app),
                                description = stringResource(id = R.string.telegram_channel_desc),
                                containerColor = telegramContainer,
                                contentColor = telegramContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://t.me/hamzabellouch") }

                            11 -> PreferencesHintCard(
                                title = stringResource(id = R.string.github),
                                icon = painterResource(id = R.drawable.ic_github),
                                description = stringResource(id = R.string.github_desc),
                                containerColor = githubContainer,
                                contentColor = githubContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://github.com/hamzabellouch") }

                            12 -> PreferencesHintCard(
                                title = stringResource(id = R.string.threads),
                                icon = painterResource(id = R.drawable.ic_threads),
                                description = stringResource(id = R.string.threads_desc),
                                containerColor = threadsContainer,
                                contentColor = threadsContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://www.threads.com/hamzabellouch0") }

                            13 -> PreferencesHintCard(
                                title = stringResource(id = R.string.github_io),
                                icon = painterResource(id = R.drawable.ic_globe),
                                description = stringResource(id = R.string.github_io_desc),
                                containerColor = githubIoContainer,
                                contentColor = githubIoContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://hamzabellouch.github.io") }

                            14 -> PreferencesHintCard(
                                title = stringResource(id = R.string.google),
                                icon = painterResource(id = R.drawable.ic_google),
                                description = stringResource(id = R.string.google_desc),
                                containerColor = googleContainer,
                                contentColor = googleContent,
                                textColor = Color.White,
                            ) { uriHandler.openUri("https://profile.google/@hamzabellouch") }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        repeat(15) { iteration ->
                            val color = if (pagerState.currentPage == iteration) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                            Box(
                                modifier = Modifier
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .size(8.dp)
                            )
                        }
                    }
                }
            }
            item {
                OutlinedCard(
                    modifier = Modifier.padding(16.dp),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    PreferenceInfo(
                        modifier = Modifier,
                        text = stringResource(R.string.issue_tracker_hint),
                    )
                    PreferenceItem(
                        title = stringResource(R.string.links_issue_tracker),
                        description = null,
                        icon = Icons.AutoMirrored.Outlined.OpenInNew,
                        onClick = { uriHandler.openUri("https://github.com/hamzabellouch/gallery/issues") },
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 16.dp, bottom = 14.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = { showReportDialog = true }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = CustomIcons.Report,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.problem_report),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showContactDialog) {
        AlertDialog(
            onDismissRequest = { showContactDialog = false },
            confirmButton = {
                FilledButtonWithIcon(
                    icon = Icons.AutoMirrored.Outlined.ArrowForward,
                    text = stringResource(id = R.string.proceed),
                    onClick = {
                        showContactDialog = false
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:hamzabellouchcontact@gmail.com")
                            setPackage("com.google.android.gm")
                        }
                        try {
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            val fallbackIntent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:hamzabellouchcontact@gmail.com")
                            }
                            try {
                                context.startActivity(Intent.createChooser(fallbackIntent, "Send Email"))
                            } catch (ex: Exception) {
                                android.widget.Toast.makeText(context, "No email app found", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                )
            },
            dismissButton = {
                OutlinedButtonWithIcon(
                    icon = Icons.Outlined.Cancel,
                    text = stringResource(id = R.string.cancel),
                    onClick = { showContactDialog = false },
                )
            },
            title = { Text(text = stringResource(R.string.contact_developer)) },
            text = { Text(text = stringResource(R.string.contact_developer_confirm)) },
        )
    }

    if (showReportDialog) {
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            icon = {
                Icon(
                    imageVector = CustomIcons.Report,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.problem_report),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.problem_report_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    showReportDialog = false
                                    uriHandler.openUri(reportProblemFormUrl)
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = CustomIcons.Report,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.open_report_form),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButtonWithIcon(
                    icon = Icons.Outlined.Cancel,
                    text = stringResource(id = R.string.cancel),
                    onClick = { showReportDialog = false },
                )
            }
        )
    }
}

/* ---------------- AboutPage ---------------- */

private const val releaseURL = "https://github.com/hamzabellouch/gallery/releases"
private const val repoUrl = "https://github.com/hamzabellouch/gallery/blob/main/README.md"
private const val githubIssueUrl = "https://github.com/hamzabellouch/gallery/issues"
private const val matrixSpaceUrl = "https://sites.google.com/view/hamzabellouch"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutPage(
    onNavigateBack: () -> Unit,
    onNavigateToCreditsPage: () -> Unit,
    onNavigateToUpdatePage: () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()

    val prefs = remember { context.getSharedPreferences("gallery_prefs", android.content.Context.MODE_PRIVATE) }
    var isAutoUpdateEnabled by remember {
        mutableStateOf(prefs.getBoolean("auto_update_enabled", false))
    }

    var showWhatsNewDialog by remember { mutableStateOf(false) }

    // فحص ما إذا كان الزر مخفياً مؤقتاً (لم تمر 24 ساعة بعد)
    val whatsNewDismissedUntil = remember {
        prefs.getLong("whats_new_dismissed_until", 0L)
    }
    var isWhatsNewDismissed by remember {
        mutableStateOf(System.currentTimeMillis() < whatsNewDismissedUntil)
    }

    val versionName = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }
    val info = "App version: $versionName\nPackage name: ${context.packageName}\nDevice: Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})"
    val uriHandler = LocalUriHandler.current

    fun openUrl(url: String) {
        uriHandler.openUri(url)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val typography = MaterialTheme.typography
            val overrideTypography =
                remember(typography) { typography.copy(headlineMedium = typography.displaySmall) }

            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = {
                        Text(modifier = Modifier, text = stringResource(id = R.string.about), color = MaterialTheme.colorScheme.onBackground)
                    },
                    navigationIcon = { BackButton { onNavigateBack() } },
                    actions = {
                        if (!isWhatsNewDismissed) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .clip(CircleShape)
                            ) {
                                Row(
                                    modifier = Modifier.height(36.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // الجزء الأيسر: الأيقونة + النص (عند الضغط يفتح النافذة)
                                    Row(
                                        modifier = Modifier
                                            .clickable(
                                                role = Role.Button,
                                                onClick = { showWhatsNewDialog = true }
                                            )
                                            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = CustomIcons.LocalFireDepartment,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(R.string.whats_new),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }

                                    // الجزء الأيمن: زر 'X' لإخفاء الكبسولة لمدة 24 ساعة
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                role = Role.Button,
                                                onClick = {
                                                    val dismissUntil = System.currentTimeMillis() + 24 * 60 * 60 * 1000L
                                                    prefs.edit().putLong("whats_new_dismissed_until", dismissUntil).apply()
                                                    isWhatsNewDismissed = true
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.close),
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    expandedHeight = TopAppBarDefaults.LargeAppBarExpandedHeight + 24.dp,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        content = {
            LazyColumn(modifier = Modifier.padding(it)) {
                item {
                    PreferenceItem(
                        title = stringResource(R.string.readme),
                        description = stringResource(R.string.readme_desc),
                        icon = Icons.Outlined.Description,
                    ) {
                        openUrl(repoUrl)
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.release),
                        description = stringResource(R.string.release_desc),
                        icon = Icons.Outlined.NewReleases,
                    ) {
                        openUrl(releaseURL)
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.github_issue),
                        description = stringResource(R.string.github_issue_desc),
                        icon = Icons.AutoMirrored.Outlined.ContactSupport,
                    ) {
                        openUrl(githubIssueUrl)
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.github_stars),
                        description = stringResource(R.string.github_stars_desc),
                        icon = Icons.Outlined.StarBorder,
                    ) {
                        openUrl("https://github.com/hamzabellouch/gallery")
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.website),
                        description = matrixSpaceUrl,
                        icon = Icons.Outlined.Language,
                    ) {
                        openUrl(matrixSpaceUrl)
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(id = R.string.credits),
                        description = stringResource(id = R.string.credits_desc),
                        icon = Icons.Outlined.AutoAwesome,
                    ) {
                        onNavigateToCreditsPage()
                    }
                }
                item {
                    PreferenceSwitchWithDivider(
                        title = stringResource(R.string.auto_update),
                        description = stringResource(R.string.check_for_updates_desc),
                        icon =
                            if (isAutoUpdateEnabled) Icons.Outlined.Update
                            else Icons.Outlined.UpdateDisabled,
                        isChecked = isAutoUpdateEnabled,
                        isSwitchEnabled = true,
                        onClick = onNavigateToUpdatePage,
                        onChecked = {
                            isAutoUpdateEnabled = !isAutoUpdateEnabled
                            prefs.edit().putBoolean("auto_update_enabled", isAutoUpdateEnabled).apply()
                        },
                    )
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.privacy_policy),
                        description = stringResource(R.string.privacy_policy_desc),
                        icon = CustomIcons.Policy,
                    ) {
                        openUrl("https://github.com/hamzabellouch/gallery/blob/main/PRIVACY_POLICY.md")
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.version),
                        description = versionName,
                        icon = Icons.Outlined.Info,
                    ) {
                        coroutineScope.launch {
                            clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("info", info)))
                        }
                        android.widget.Toast.makeText(context, context.getString(R.string.info_copied), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                item {
                    PreferenceItem(
                        title = stringResource(R.string.package_name),
                        description = context.packageName,
                        icon = Icons.Outlined.Code,
                    ) {
                        coroutineScope.launch {
                            clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("package_name", context.packageName)))
                        }
                        android.widget.Toast.makeText(context, context.getString(R.string.info_copied), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        },
    )

    if (showWhatsNewDialog) {
        WhatsNewDialog(
            onDismissRequest = { showWhatsNewDialog = false },
            versionName = versionName
        )
    }
}

/* ---------------- CreditsPage ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditsPage(onNavigateBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(),
        canScroll = { true },
    )

    val creditsList = remember {
        listOf(
            Triple("ReadYou", "GPL-3.0 License", "https://github.com/Ashinch/ReadYou"),
            Triple("Android Jetpack", "Apache License, Version 2.0", "https://github.com/androidx/androidx"),
            Triple("Kotlin", "Apache License, Version 2.0", "https://kotlinlang.org/"),
            Triple("Material Design 3", "Apache License, Version 2.0", "https://m3.material.io/"),
            Triple("Material Icons", "Apache License, Version 2.0", "https://fonts.google.com/icons"),
            Triple("Media3", "Apache License, Version 2.0", "https://github.com/androidx/media"),
            Triple("Coil", "Apache License, Version 2.0", "https://github.com/coil-kt/coil"),
            Triple("OkHttp", "Apache License, Version 2.0", "https://github.com/square/okhttp"),
            Triple("kotlinx.serialization", "Apache License, Version 2.0", "https://github.com/Kotlin/kotlinx.serialization"),
            Triple("AndroidX ExifInterface", "Apache License, Version 2.0", "https://developer.android.com/jetpack/androidx/releases/exifinterface"),
            Triple("App icon by Icons8", "Universal Multimedia Licensing Agreement for Icons8", "https://icons8.com/"),
        )
    }

    val uriHandler = LocalUriHandler.current

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val typography = MaterialTheme.typography
            val overrideTypography = remember(typography) {
                typography.copy(headlineMedium = typography.displaySmall)
            }

            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(id = R.string.credits),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    navigationIcon = { BackButton { onNavigateBack() } },
                    scrollBehavior = scrollBehavior,
                    expandedHeight = TopAppBarDefaults.LargeAppBarExpandedHeight + 24.dp,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        content = { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 32.dp
                ),
            ) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillParentMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .clip(MaterialTheme.shapes.large)
                            .clearAndSetSemantics {},
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        val painter = rememberVectorPainter(image = DynamicColorImageVectors.coder())
                        Image(
                            painter = painter,
                            contentDescription = null,
                            modifier = Modifier.padding(horizontal = 72.dp, vertical = 48.dp),
                        )
                    }
                }
                items(creditsList) { item ->
                    CreditItem(title = item.first, license = item.second) {
                        uriHandler.openUri(item.third)
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        },
    )
}
