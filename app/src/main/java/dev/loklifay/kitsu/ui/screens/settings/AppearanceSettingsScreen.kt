package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.domain.service.AppIconManager.AppIcon
import dev.loklifay.kitsu.ui.LocalThemeReveal
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.miniplayer.MiniPlayerButtonsEditor
import dev.loklifay.kitsu.ui.components.miniplayer.parseMiniPlayerButtons
import dev.loklifay.kitsu.ui.components.navigation.NavTabHighlight
import dev.loklifay.kitsu.ui.navigation.SETTINGS_TAB_ID
import dev.loklifay.kitsu.ui.navigation.allBottomNavItems
import dev.loklifay.kitsu.ui.navigation.getOrderedNavItems
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.MAX_TRACK_MENU_TILES
import dev.loklifay.kitsu.ui.screens.library.components.TrackMenuTilesEditor
import dev.loklifay.kitsu.ui.screens.library.components.parseTrackMenuTiles
import dev.loklifay.kitsu.ui.screens.player.AodElement
import dev.loklifay.kitsu.ui.screens.player.AodExitGesture
import dev.loklifay.kitsu.ui.screens.player.MAX_BRIGHTNESS_PERCENT
import dev.loklifay.kitsu.ui.screens.player.MAX_PLAYER_BAR_ACTIONS
import dev.loklifay.kitsu.ui.screens.player.MIN_BRIGHTNESS_PERCENT
import dev.loklifay.kitsu.ui.screens.player.PLAY_BUTTON_FILLED
import dev.loklifay.kitsu.ui.screens.player.components.AlbumArtDisplay
import dev.loklifay.kitsu.ui.screens.player.components.PlayerBarEditor
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerStyle
import dev.loklifay.kitsu.ui.screens.player.components.ambientBackgroundSupported
import dev.loklifay.kitsu.ui.screens.player.components.dotsDensityStep
import dev.loklifay.kitsu.ui.screens.player.components.drawsAmbientBackground
import dev.loklifay.kitsu.ui.screens.player.components.hazeStyleOf
import dev.loklifay.kitsu.ui.screens.player.components.soundDensityStep
import dev.loklifay.kitsu.ui.screens.player.encodeAodOrder
import dev.loklifay.kitsu.ui.screens.player.parseAodOrder
import dev.loklifay.kitsu.ui.screens.player.parsePlayerBar
import dev.loklifay.kitsu.ui.screens.player.showsAodElement
import dev.loklifay.kitsu.ui.screens.settings.components.AnchoredSliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.AppIconPickerTile
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCard
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCardsTile
import dev.loklifay.kitsu.ui.screens.settings.components.ExpandableSettingsCard
import dev.loklifay.kitsu.ui.screens.settings.components.IconPillOption
import dev.loklifay.kitsu.ui.screens.settings.components.IconPillTile
import dev.loklifay.kitsu.ui.screens.settings.components.MINI_PLAYER_ASPECT
import dev.loklifay.kitsu.ui.screens.settings.components.MiniPlayerStylePreview
import dev.loklifay.kitsu.ui.screens.settings.components.Miniature
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.PHONE_ASPECT
import dev.loklifay.kitsu.ui.screens.settings.components.PlayerMiniature
import dev.loklifay.kitsu.ui.screens.settings.components.PreviewSectionHeader
import dev.loklifay.kitsu.ui.screens.settings.components.PreviewSubject
import dev.loklifay.kitsu.ui.screens.settings.components.ProgressStylePreview
import dev.loklifay.kitsu.ui.screens.settings.components.ReorderableToggleList
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SingleChoiceSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SliderAnchor
import dev.loklifay.kitsu.ui.screens.settings.components.SliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.StylePickerTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.ThemeAccentTile
import dev.loklifay.kitsu.ui.screens.settings.components.ToggleRow
import dev.loklifay.kitsu.ui.screens.settings.components.TrackRowPreview
import dev.loklifay.kitsu.ui.screens.settings.components.VisualizerStylePreview
import dev.loklifay.kitsu.ui.screens.settings.components.knownIdOrder
import dev.loklifay.kitsu.ui.screens.settings.components.rememberPreviewSubject
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.AppearanceSettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.widget.WidgetColorSource
import dev.loklifay.kitsu.widget.WidgetTheme
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json

val APPEARANCE_SETTINGS = settingsIndex(
    SettingsTarget.APPEARANCE,
    R.string.settings_language to "language locale english russian язык",
    R.string.settings_home_sections to "home screen sections cards главный экран",
    R.string.appearance_theme to "theme light dark system тема",
    R.string.appearance_pure_black to "amoled pure black oled dark чёрный",
    R.string.appearance_accent to "accent color palette eyedropper pipette пипетка",
    R.string.appearance_material_you to "material you dynamic wallpaper",
    R.string.appearance_dynamic_colors to "dynamic colors artwork album",
    R.string.appearance_cover_style to "cover style card fullscreen vinyl",
    R.string.appearance_cover_radius to "cover corner radius round",
    R.string.appearance_player_background to "player background ambient haze lava animated artwork фон дымка",
    R.string.player_background_reactive to "player background music bass reactive фон бас",
    R.string.player_background_speed to "haze speed ambient background скорость дымка",
    R.string.appearance_blur to "blur background player",
    R.string.appearance_brightness to "brightness background player",
    R.string.appearance_progress_style to "progress bar line wave dots",
    R.string.appearance_waveform_shape to "waveform shape bars mirrored форма волны",
    R.string.appearance_sound_density to "waveform density bars",
    R.string.appearance_dots_density to "dot density progress dots",
    R.string.appearance_progress_color to "progress bar color accent artwork",
    R.string.appearance_classical_titles to "classical work movement composer произведение часть классика",
    R.string.player_bar_title to "player buttons bar actions favorite lyrics queue speed кнопки панель плеера",
    R.string.appearance_mini_style to "mini player style",
    R.string.appearance_widget_transparency to "widget transparency background виджет прозрачность",
    R.string.appearance_widget_theme to "widget theme light dark виджет тема светлый",
    R.string.appearance_widget_color to "widget color accent artwork material you виджет цвет",
    R.string.appearance_widget_lyrics_translation to "widget lyrics translation second line виджет перевод текст",
    R.string.mini_player_position_title to "mini player position overlay nav",
    R.string.appearance_view_mode to "view mode list grid detailed",
    R.string.appearance_grid_columns to "grid columns",
    R.string.appearance_cover_size to "cover size list thumbnail",
    R.string.appearance_show_track_num to "track number show",
    R.string.appearance_show_duration to "duration show",
    R.string.appearance_highlight_playing to "highlight playing current track row accent cover подсветка текущий",
    R.string.appearance_alphabet_bar to "alphabet bar index a-z letters scroll grouped алфавит",
    R.string.track_menu_tiles_title to "track menu tiles context actions quick плитки меню трека",
    R.string.appearance_nav_type to "navigation bottom bar drawer",
    R.string.nav_labels_title to "navigation labels",
    R.string.nav_tab_highlight_title to "navigation tab highlight selected indicator pill brightness фон яркость",
    R.string.appearance_font to "font inter system",
    R.string.appearance_ui_scale to "ui scale zoom size",
    R.string.appearance_animations to "animations full minimal off motion",
    R.string.appearance_aod to "always on display aod screen saver",
    R.string.aod_element_clock to "aod clock часы",
    R.string.aod_element_track to "aod track title artist",
    R.string.aod_element_cover to "aod cover album art обложка",
    R.string.aod_element_progress to "aod progress bar position прогресс",
    R.string.aod_element_controls to "aod controls playback buttons управление",
    R.string.aod_element_visualizer to "aod visualizer визуализатор",
    R.string.aod_element_date to "aod date day дата",
    R.string.aod_element_next to "aod next track следующий",
    R.string.aod_exit_gesture to "aod exit leave tap double swipe выход жест",
    R.string.player_play_button_style to "play button filled circle disc кнопка воспроизведения круг",
    R.string.mini_player_buttons_title to "mini player buttons previous next favorite кнопки мини-плеера",
    R.string.aod_ambient_background to "aod ambient haze background дымка фон",
    R.string.aod_ambient_brightness to "aod haze brightness яркость дымки",
    R.string.appearance_aod_brightness to "aod brightness dim яркость",
    R.string.appearance_aod_auto to "aod idle automatic timeout",
    R.string.visualizer_style to "visualizer bars wave circular blob",
    R.string.visualizer_color to "visualizer color accent artwork",
    R.string.visualizer_sensitivity to "visualizer sensitivity",
    R.string.visualizer_smoothness to "visualizer smoothness",
    under = mapOf(
        R.string.appearance_pure_black to R.string.appearance_theme,
        R.string.player_background_reactive to R.string.appearance_player_background,
        R.string.player_background_speed to R.string.appearance_player_background,
        R.string.appearance_blur to R.string.appearance_player_background,
        R.string.appearance_waveform_shape to R.string.appearance_progress_style,
        R.string.appearance_sound_density to R.string.appearance_progress_style,
        R.string.appearance_dots_density to R.string.appearance_progress_style,
        R.string.appearance_grid_columns to R.string.appearance_view_mode,
        R.string.aod_ambient_brightness to R.string.aod_ambient_background,
    ),
)

/** 25% stops from a quarter of the designed pace to double. */
private val AMBIENT_SPEED_RANGE = 25f..200f
private const val AMBIENT_SPEED_STEPS = 6

/** Past half the player's brightness the always-on screen stops being dim. */
private val AOD_HAZE_BRIGHTNESS_RANGE = 5f..50f
private const val AOD_HAZE_BRIGHTNESS_STEPS = 8

/** 7 discrete stops on the 0..100 density sliders. */
private const val DENSITY_SLIDER_STEPS = 5
private val COVER_SIZE_RANGE = 32..96
private val COVER_RADIUS_RANGE = 0..32

/** The slider covers the usual corners; a typed value may round the cover much further. */
private val COVER_RADIUS_EXACT_RANGE = 0..64
private const val COVER_RADIUS_STEP = 4

/** Wide and low, the shape of the strip a seek bar or a visualiser lives in. */
private const val STRIP_ASPECT = 4.6f
private const val STRIP_INLINE_ASPECT = 3.6f
private const val PLAYER_INLINE_WIDTH_SHARE = 0.4f

/** The pinned player miniature takes this much of the width; its height follows the phone's shape. */
private const val PINNED_PREVIEW_WIDTH_SHARE = 0.34f
private const val PLAYER_HEADER_KEY = "player_header"
private const val PLAYER_SECTION_END_KEY = "player_section_end"

/** What the visualiser switch turns on when there was no shape before. */
private const val DEFAULT_VISUALIZER = "bars"

/** What the sections below the screen write through: one preference, whatever type its key holds. */
private interface PreferenceWriter {
    fun <T> write(key: Preferences.Key<T>, value: T)
}

@Composable
fun AppearanceSettingsScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToHomeScreen: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    appearanceViewModel: AppearanceSettingsViewModel = hiltViewModel(),
) {
    val theme by viewModel.themePreferences.collectAsStateWithLifecycle()
    val appearance by viewModel.appearancePreferences.collectAsStateWithLifecycle()
    val langPrefs by viewModel.languagePreferences.collectAsStateWithLifecycle()
    val subject = rememberPreviewSubject(artworkColorsOn = theme.dynamicColorFromArtwork)
    val preferences = remember(viewModel) {
        object : PreferenceWriter {
            override fun <T> write(key: Preferences.Key<T>, value: T) = viewModel.updatePreference(key, value)
        }
    }

    val currentIcon = AppIcon.entries.find { it.name.lowercase() == appearance.appIcon }
        ?: appearanceViewModel.getCurrentAppIcon()

    // A reset can change the theme, so it spreads like a theme change; undo spreads back.
    val themeReveal = LocalThemeReveal.current
    val underReveal = { change: () -> Unit ->
        if (themeReveal != null) themeReveal.change(null, change) else change()
    }
    val resetMessage = stringResource(R.string.appearance_reset_done)
    val undoLabel = stringResource(R.string.action_undo)
    val resetAppearance = {
        underReveal {
            appearanceViewModel.resetAppearance { undo ->
                ToastManager.undoable(resetMessage, undoLabel) { underReveal(undo) }
            }
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.settings_appearance),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.APPEARANCE,
        actions = { AppearanceMenu(onReset = resetAppearance) },
    ) {
        item {
            SettingsSection(title = stringResource(R.string.settings_language)) {
                SingleChoiceSettingsTile(
                    title = stringResource(R.string.settings_language),
                    selectedKey = langPrefs.appLanguage,
                    options = listOf(
                        "system" to stringResource(R.string.language_system),
                        "en" to stringResource(R.string.language_en),
                        "ru" to stringResource(R.string.language_ru),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.APP_LANGUAGE, it) },
                    icon = lucide(Lucide.drawable.lucide_ic_languages),
                    optionIcon = { LanguageFlag(it) },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.appearance_icon)) {
                AppIconPickerTile(
                    selectedIcon = currentIcon,
                    onIconSelect = { appearanceViewModel.setAppIcon(it) },
                    icon = lucide(Lucide.drawable.lucide_ic_app_window),
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.settings_home_screen)) {
                SettingsTile(
                    title = stringResource(R.string.settings_home_sections),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_dashboard),
                    subtitle = stringResource(R.string.settings_home_sections_desc),
                    onClick = onNavigateToHomeScreen,
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.appearance_theme_colors)) {
                IconPillTile(
                    title = stringResource(R.string.appearance_theme),
                    icon = lucide(Lucide.drawable.lucide_ic_sun_moon),
                    selectedKey = theme.themeMode,
                    options = listOf(
                        IconPillOption("light", stringResource(R.string.theme_light), Lucide.drawable.lucide_ic_sun),
                        IconPillOption("dark", stringResource(R.string.theme_dark), Lucide.drawable.lucide_ic_moon),
                        IconPillOption(
                            "system",
                            stringResource(R.string.theme_system),
                            Lucide.drawable.lucide_ic_smartphone,
                        ),
                    ),
                    onSelect = { mode, origin ->
                        val apply = { viewModel.updatePreference(PreferenceKeys.THEME_MODE, mode) }
                        if (themeReveal != null) themeReveal.change(origin, apply) else apply()
                    },
                )

                NestedSettings(visible = theme.themeMode != "light") {
                    SwitchSettingsTile(
                        title = stringResource(R.string.appearance_pure_black),
                        icon = lucide(Lucide.drawable.lucide_ic_moon_star),
                        checked = theme.amoledMode,
                        onCheckedChange = { viewModel.updatePreference(PreferenceKeys.AMOLED_MODE, it) },
                    )
                }

                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_material_you),
                    icon = lucide(Lucide.drawable.lucide_ic_wand_sparkles),
                    subtitle = stringResource(R.string.appearance_material_you_desc),
                    checked = theme.dynamicColor,
                    onCheckedChange = { viewModel.updatePreference(PreferenceKeys.DYNAMIC_COLOR, it) },
                )

                ThemeAccentTile(
                    theme = theme,
                    onColorSelect = viewModel::setAccent,
                    onCustomApply = viewModel::setCustomAccent,
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_dynamic_colors),
                    icon = lucide(Lucide.drawable.lucide_ic_blend),
                    subtitle = stringResource(
                        if (theme.dynamicColorFromArtwork) {
                            R.string.appearance_dynamic_desc
                        } else {
                            R.string.appearance_dynamic_desc_off
                        },
                    ),
                    checked = theme.dynamicColorFromArtwork,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.DYNAMIC_COLOR_FROM_ARTWORK, it)
                    },
                )
            }
        }

        // With the preview on, the header is sticky: the miniature stays above the player settings
        // while they scroll, and the empty header after them lets it go once they are past.
        val playerHeader: @Composable () -> Unit = {
            PreviewSectionHeader(
                title = stringResource(R.string.appearance_player_ui),
                toggleLabel = stringResource(R.string.player_preview_toggle),
                shown = appearance.playerPreview,
                onShownChange = { viewModel.updatePreference(PreferenceKeys.PLAYER_PREVIEW, it) },
            ) {
                PlayerMiniature(
                    subject = subject,
                    appearance = appearance,
                    modifier = Modifier
                        .fillMaxWidth(PINNED_PREVIEW_WIDTH_SHARE)
                        .aspectRatio(PHONE_ASPECT)
                        .clip(RoundedCornerShape(KitsuRadius.XL))
                        .clearAndSetSemantics {},
                )
            }
        }
        if (appearance.playerPreview) {
            stickyHeader(key = PLAYER_HEADER_KEY) { playerHeader() }
        } else {
            item(key = PLAYER_HEADER_KEY) { playerHeader() }
        }

        item {
            Column {
                StylePickerTile(
                    title = stringResource(R.string.appearance_cover_style),
                    icon = lucide(Lucide.drawable.lucide_ic_disc_3),
                    selectedKey = appearance.coverStyle,
                    options = listOf(
                        "card" to stringResource(R.string.cover_card),
                        "fullscreen" to stringResource(R.string.cover_fullscreen),
                        "vinyl" to stringResource(R.string.cover_vinyl),
                        "compact" to stringResource(R.string.cover_compact),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.COVER_STYLE, it) },
                    preview = { key, previewModifier ->
                        PlayerMiniature(subject, appearance, previewModifier, coverStyle = key)
                    },
                    previewAspect = PHONE_ASPECT,
                )

                AnchoredSliderSettingsTile(
                    title = stringResource(R.string.appearance_cover_radius),
                    icon = lucide(Lucide.drawable.lucide_ic_square_round_corner),
                    value = appearance.coverCornerRadius,
                    range = COVER_RADIUS_RANGE,
                    step = COVER_RADIUS_STEP,
                    unitLabel = stringResource(R.string.unit_dp),
                    wheelRange = COVER_RADIUS_EXACT_RANGE,
                    exactOnDoubleTap = true,
                    onValueChange = { viewModel.updatePreference(PreferenceKeys.COVER_CORNER_RADIUS, it) },
                    preview = { radius -> CoverRadiusPreview(subject, radius) },
                )

                PlayerBackgroundSettings(
                    appearance = appearance,
                    subject = subject,
                    preferences = preferences,
                )

                SliderSettingsTile(
                    title = stringResource(R.string.appearance_brightness),
                    icon = lucide(Lucide.drawable.lucide_ic_sun_dim),
                    value = appearance.playerBrightness.toFloat(),
                    onValueChange = {
                        viewModel.updatePreference(PreferenceKeys.PLAYER_BRIGHTNESS, it.roundToInt())
                    },
                    valueRange = 0f..100f,
                    valueLabel = { "${it.roundToInt()}%" },
                )

                StylePickerTile(
                    title = stringResource(R.string.appearance_progress_style),
                    icon = lucide(Lucide.drawable.lucide_ic_activity),
                    selectedKey = appearance.progressBarStyle,
                    options = listOf(
                        "line" to stringResource(R.string.progress_line),
                        "wave" to stringResource(R.string.progress_wave),
                        "sound" to stringResource(R.string.progress_sound),
                        "dots" to stringResource(R.string.progress_dots),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.PROGRESS_BAR_STYLE, it) },
                    preview = { key, previewModifier ->
                        ProgressStylePreview(subject, appearance, previewModifier, style = key)
                    },
                    previewAspect = STRIP_ASPECT / 2,
                    inlinePreviewAspect = STRIP_INLINE_ASPECT,
                )

                NestedSettings(visible = appearance.progressBarStyle == "sound") {
                    StylePickerTile(
                        title = stringResource(R.string.appearance_waveform_shape),
                        icon = lucide(Lucide.drawable.lucide_ic_audio_waveform),
                        selectedKey = appearance.waveformShape,
                        options = listOf(
                            "bars" to stringResource(R.string.waveform_shape_bars),
                            "blocks" to stringResource(R.string.waveform_shape_blocks),
                            "mirror" to stringResource(R.string.waveform_shape_mirror),
                            "top" to stringResource(R.string.waveform_shape_top),
                            "envelope" to stringResource(R.string.waveform_shape_envelope),
                        ),
                        onSelect = { viewModel.updatePreference(PreferenceKeys.WAVEFORM_SHAPE, it) },
                        preview = { key, previewModifier ->
                            ProgressStylePreview(
                                subject = subject,
                                appearance = appearance,
                                modifier = previewModifier,
                                style = "sound",
                                waveformShape = key,
                            )
                        },
                        previewAspect = STRIP_ASPECT / 2,
                    )

                    // Sparsest on the left, densest on the right, mirroring SOUND_DENSITY_STEPS.
                    val soundDensityLabels = listOf(
                        stringResource(R.string.sound_density_minimal),
                        stringResource(R.string.sound_density_sparse),
                        stringResource(R.string.sound_density_relaxed),
                        stringResource(R.string.sound_density_normal),
                        stringResource(R.string.sound_density_dense),
                        stringResource(R.string.sound_density_ultra),
                        stringResource(R.string.sound_density_solid),
                    )

                    SliderSettingsTile(
                        title = stringResource(R.string.appearance_sound_density),
                        icon = lucide(Lucide.drawable.lucide_ic_audio_lines),
                        value = appearance.soundBarDensity.toFloat(),
                        onValueChange = {
                            viewModel.updatePreference(PreferenceKeys.SOUND_BAR_DENSITY, it.roundToInt())
                        },
                        valueRange = 0f..100f,
                        steps = DENSITY_SLIDER_STEPS,
                        valueLabel = { value ->
                            soundDensityLabels[soundDensityStep(value.roundToInt())]
                        },
                    )
                }

                NestedSettings(visible = appearance.progressBarStyle == "dots") {
                    val dotsDensityLabels = listOf(
                        stringResource(R.string.dots_density_minimal),
                        stringResource(R.string.dots_density_sparse),
                        stringResource(R.string.dots_density_relaxed),
                        stringResource(R.string.dots_density_normal),
                        stringResource(R.string.dots_density_dense),
                        stringResource(R.string.dots_density_tight),
                        stringResource(R.string.dots_density_tightest),
                    )

                    SliderSettingsTile(
                        title = stringResource(R.string.appearance_dots_density),
                        icon = lucide(Lucide.drawable.lucide_ic_ellipsis),
                        value = appearance.dotsDensity.toFloat(),
                        onValueChange = {
                            viewModel.updatePreference(PreferenceKeys.DOTS_DENSITY, it.roundToInt())
                        },
                        valueRange = 0f..100f,
                        steps = DENSITY_SLIDER_STEPS,
                        valueLabel = { value -> dotsDensityLabels[dotsDensityStep(value.roundToInt())] },
                    )
                }

                StylePickerTile(
                    title = stringResource(R.string.appearance_progress_color),
                    icon = lucide(Lucide.drawable.lucide_ic_paintbrush_vertical),
                    selectedKey = appearance.progressBarColor,
                    options = listOf(
                        "track_accent" to stringResource(R.string.progress_color_track),
                        "app_accent" to stringResource(R.string.progress_color_app),
                        "neutral" to stringResource(R.string.progress_color_neutral),
                        "gradient" to stringResource(R.string.progress_color_gradient),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.PROGRESS_BAR_COLOR, it) },
                    preview = { key, previewModifier ->
                        ProgressStylePreview(subject, appearance.copy(progressBarColor = key), previewModifier)
                    },
                    previewAspect = STRIP_ASPECT / 2,
                )

                val shownBarActions = parsePlayerBar(appearance.playerBarActions).size
                ExpandableSettingsCard(
                    title = stringResource(R.string.player_bar_title),
                    summary = stringResource(R.string.player_bar_summary, shownBarActions, MAX_PLAYER_BAR_ACTIONS),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_grid),
                ) {
                    Text(
                        text = stringResource(R.string.player_bar_hint, MAX_PLAYER_BAR_ACTIONS),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    PlayerBarEditor(
                        barJson = appearance.playerBarActions,
                        onBarChange = { viewModel.updatePreference(PreferenceKeys.PLAYER_BAR_ACTIONS, it) },
                    )
                }

                ChoiceCardsTile(
                    title = stringResource(R.string.player_play_button_style),
                    cards = listOf(
                        ChoiceCard(
                            key = "plain",
                            title = stringResource(R.string.player_play_button_plain),
                            description = stringResource(R.string.player_play_button_plain_desc),
                            icon = Lucide.drawable.lucide_ic_play,
                        ),
                        ChoiceCard(
                            key = PLAY_BUTTON_FILLED,
                            title = stringResource(R.string.player_play_button_filled),
                            description = stringResource(R.string.player_play_button_filled_desc),
                            icon = Lucide.drawable.lucide_ic_circle_play,
                        ),
                    ),
                    selectedKey = appearance.playerPlayButton,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.PLAYER_PLAY_BUTTON, it) },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_classical_titles),
                    icon = lucide(Lucide.drawable.lucide_ic_book_open),
                    subtitle = stringResource(R.string.appearance_classical_titles_desc),
                    checked = appearance.classicalTitles,
                    onCheckedChange = { viewModel.updatePreference(PreferenceKeys.CLASSICAL_TITLES, it) },
                )

                VisualizerSettings(
                    appearance = appearance,
                    subject = subject,
                    preferences = preferences,
                )
            }
        }
        if (appearance.playerPreview) stickyHeader(key = PLAYER_SECTION_END_KEY) {}

        item {
            SettingsSection(title = stringResource(R.string.appearance_mini_player)) {
                StylePickerTile(
                    title = stringResource(R.string.appearance_mini_style),
                    icon = lucide(Lucide.drawable.lucide_ic_panel_bottom),
                    selectedKey = appearance.miniPlayerStyle,
                    options = listOf(
                        "minimal" to stringResource(R.string.mini_minimal),
                        "standard" to stringResource(R.string.mini_standard),
                        "extended" to stringResource(R.string.mini_extended),
                        "visualizer" to stringResource(R.string.mini_visualizer),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.MINI_PLAYER_STYLE, it) },
                    preview = { key, previewModifier ->
                        MiniPlayerStylePreview(
                            subject = subject,
                            style = key,
                            modifier = previewModifier,
                            visualizerSensitivity = appearance.visualizerSensitivity,
                        )
                    },
                    previewAspect = MINI_PLAYER_ASPECT,
                    columns = 1,
                    inlinePreviewAspect = MINI_PLAYER_ASPECT,
                )

                SingleChoiceSettingsTile(
                    title = stringResource(R.string.mini_player_position_title),
                    icon = lucide(Lucide.drawable.lucide_ic_move),
                    selectedKey = appearance.miniPlayerPosition,
                    options = listOf(
                        "above_nav" to stringResource(R.string.mini_player_above_nav),
                        "overlay" to stringResource(R.string.mini_player_overlay),
                    ),
                    onSelect = {
                        viewModel.updatePreference(PreferenceKeys.MINI_PLAYER_POSITION, it)
                    },
                )

                ExpandableSettingsCard(
                    title = stringResource(R.string.mini_player_buttons_title),
                    summary = stringResource(
                        R.string.mini_player_buttons_summary,
                        parseMiniPlayerButtons(appearance.miniPlayerButtons, appearance.miniPlayerStyle).size,
                    ),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_grid),
                ) {
                    MiniPlayerButtonsEditor(
                        buttonsJson = appearance.miniPlayerButtons,
                        style = appearance.miniPlayerStyle,
                        onChange = { viewModel.updatePreference(PreferenceKeys.MINI_PLAYER_BUTTONS, it) },
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.appearance_widgets)) {
                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_widget_theme),
                    icon = lucide(Lucide.drawable.lucide_ic_sun_moon),
                    selectedKey = appearance.widgetTheme,
                    options = listOf(
                        WidgetTheme.DARK.key to stringResource(R.string.theme_dark),
                        WidgetTheme.LIGHT.key to stringResource(R.string.theme_light),
                        WidgetTheme.AUTO.key to stringResource(R.string.appearance_widget_theme_auto),
                    ),
                    onSelect = appearanceViewModel::setWidgetTheme,
                )
                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_widget_color),
                    icon = lucide(Lucide.drawable.lucide_ic_palette),
                    subtitle = stringResource(R.string.appearance_widget_color_desc),
                    selectedKey = appearance.widgetColorSource,
                    options = listOf(
                        WidgetColorSource.APP.key to stringResource(R.string.appearance_widget_color_app),
                        WidgetColorSource.ARTWORK.key to stringResource(R.string.appearance_widget_color_artwork),
                        WidgetColorSource.SYSTEM.key to stringResource(R.string.appearance_widget_color_system),
                    ),
                    onSelect = appearanceViewModel::setWidgetColorSource,
                )
                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_widget_lyrics_translation),
                    icon = lucide(Lucide.drawable.lucide_ic_languages),
                    subtitle = stringResource(R.string.appearance_widget_lyrics_translation_desc),
                    checked = appearance.widgetLyricsTranslation,
                    onCheckedChange = { viewModel.updatePreference(PreferenceKeys.WIDGET_LYRICS_TRANSLATION, it) },
                )
                SliderSettingsTile(
                    title = stringResource(R.string.appearance_widget_transparency),
                    icon = lucide(Lucide.drawable.lucide_ic_layers),
                    subtitle = stringResource(R.string.appearance_widget_transparency_desc),
                    value = appearance.widgetTransparency.toFloat(),
                    onValueChange = { appearanceViewModel.setWidgetTransparency(it.roundToInt()) },
                    valueRange = 0f..100f,
                    valueLabel = { "${it.roundToInt()}%" },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.appearance_list_ui)) {
                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_view_mode),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_list),
                    selectedKey = appearance.listViewMode,
                    options = listOf(
                        "list" to stringResource(R.string.view_list),
                        "grid" to stringResource(R.string.view_grid),
                        "detailed" to stringResource(R.string.view_detailed),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.LIST_VIEW_MODE, it) },
                )

                NestedSettings(visible = appearance.listViewMode == "grid") {
                    SegmentedSettingsTile(
                        title = stringResource(R.string.appearance_grid_columns),
                        icon = lucide(Lucide.drawable.lucide_ic_columns_3),
                        selectedKey = appearance.gridColumns.toString(),
                        options = listOf(
                            "0" to stringResource(R.string.grid_auto),
                            "2" to "2",
                            "3" to "3",
                            "4" to "4",
                        ),
                        onSelect = { viewModel.updatePreference(PreferenceKeys.GRID_COLUMNS, it.toInt()) },
                    )
                }

                AnchoredSliderSettingsTile(
                    title = stringResource(R.string.appearance_cover_size),
                    icon = lucide(Lucide.drawable.lucide_ic_image),
                    value = appearance.coverSizeInList,
                    range = COVER_SIZE_RANGE,
                    step = 4,
                    anchors = listOf(
                        SliderAnchor(40, stringResource(R.string.cover_small)),
                        SliderAnchor(56, stringResource(R.string.cover_medium)),
                        SliderAnchor(72, stringResource(R.string.cover_large)),
                    ),
                    unitLabel = stringResource(R.string.unit_dp),
                    onValueChange = { viewModel.updatePreference(PreferenceKeys.COVER_SIZE_IN_LIST, it) },
                    preview = { size ->
                        TrackRowPreview(subject, size.dp, appearance, Modifier.clearAndSetSemantics {})
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_show_track_num),
                    icon = lucide(Lucide.drawable.lucide_ic_hash),
                    checked = appearance.showTrackNumbers,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SHOW_TRACK_NUMBERS, it)
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_show_duration),
                    icon = lucide(Lucide.drawable.lucide_ic_clock_3),
                    checked = appearance.showDuration,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SHOW_DURATION, it)
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.appearance_highlight_playing),
                    icon = lucide(Lucide.drawable.lucide_ic_audio_lines),
                    subtitle = stringResource(
                        if (appearance.highlightPlayingTrack) {
                            R.string.appearance_highlight_playing_on
                        } else {
                            R.string.appearance_highlight_playing_off
                        },
                    ),
                    checked = appearance.highlightPlayingTrack,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.HIGHLIGHT_PLAYING_TRACK, it)
                    },
                )

                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_alphabet_bar),
                    icon = lucide(Lucide.drawable.lucide_ic_arrow_down_a_z),
                    subtitle = stringResource(R.string.appearance_alphabet_bar_subtitle),
                    selectedKey = appearance.alphabetBarMode,
                    options = listOf(
                        AlphabetBarMode.SCROLL_KEY to stringResource(R.string.alphabet_bar_scroll),
                        AlphabetBarMode.GROUPED_KEY to stringResource(R.string.alphabet_bar_grouped),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.ALPHABET_BAR_MODE, it) },
                )

                ExpandableSettingsCard(
                    title = stringResource(R.string.track_menu_tiles_title),
                    summary = stringResource(
                        R.string.player_bar_summary,
                        parseTrackMenuTiles(appearance.trackMenuTiles).size,
                        MAX_TRACK_MENU_TILES,
                    ),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_grid),
                ) {
                    Text(
                        text = stringResource(R.string.track_menu_tiles_hint, MAX_TRACK_MENU_TILES),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    TrackMenuTilesEditor(
                        tilesJson = appearance.trackMenuTiles,
                        onChange = { viewModel.updatePreference(PreferenceKeys.TRACK_MENU_TILES, it) },
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.appearance_navigation)) {
                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_nav_type),
                    icon = lucide(Lucide.drawable.lucide_ic_navigation),
                    selectedKey = appearance.navigationType,
                    options = listOf(
                        "bottom_bar" to stringResource(R.string.nav_bottom_bar),
                        "drawer" to stringResource(R.string.nav_drawer),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.NAVIGATION_TYPE, it) },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.nav_labels_title),
                    icon = lucide(Lucide.drawable.lucide_ic_tag),
                    subtitle = stringResource(R.string.nav_labels_subtitle),
                    checked = appearance.showNavLabels,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SHOW_NAV_LABELS, it)
                    },
                )

                SegmentedSettingsTile(
                    title = stringResource(R.string.nav_tab_highlight_title),
                    icon = lucide(Lucide.drawable.lucide_ic_sun_medium),
                    selectedKey = appearance.navTabHighlight,
                    options = listOf(
                        NavTabHighlight.BRIGHTNESS_KEY to stringResource(R.string.nav_tab_highlight_brightness),
                        NavTabHighlight.PILL_KEY to stringResource(R.string.nav_tab_highlight_pill),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.NAV_TAB_HIGHLIGHT, it) },
                )

                NavTabOrderEditor(
                    navTabOrder = appearance.navTabOrder,
                    onOrderChange = { newOrder ->
                        viewModel.updatePreference(PreferenceKeys.NAV_TAB_ORDER, newOrder)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.appearance_additional)) {
                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_font),
                    icon = lucide(Lucide.drawable.lucide_ic_case_sensitive),
                    selectedKey = appearance.fontFamily,
                    options = listOf(
                        "system" to stringResource(R.string.font_system),
                        "inter" to "Inter",
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.FONT_FAMILY, it) },
                )

                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_ui_scale),
                    icon = lucide(Lucide.drawable.lucide_ic_scaling),
                    selectedKey = appearance.uiScale.toString(),
                    options = listOf("85", "100", "115", "130").map { it to "$it%" },
                    onSelect = { viewModel.updatePreference(PreferenceKeys.UI_SCALE, it.toInt()) },
                )

                SegmentedSettingsTile(
                    title = stringResource(R.string.appearance_animations),
                    icon = lucide(Lucide.drawable.lucide_ic_sparkles),
                    selectedKey = appearance.animationsLevel,
                    options = listOf(
                        "full" to stringResource(R.string.anim_full),
                        "minimal" to stringResource(R.string.anim_minimal),
                        "off" to stringResource(R.string.anim_off),
                    ),
                    onSelect = {
                        viewModel.updatePreference(PreferenceKeys.ANIMATIONS_LEVEL, it)
                        viewModel.updatePreference(PreferenceKeys.REDUCE_MOTION, it == "off")
                    },
                )

                AodSettings(
                    appearance = appearance,
                    preferences = preferences,
                )
            }
        }
    }
}

/** The overflow button in the top bar: actions on the whole screen. */
@Composable
private fun AppearanceMenu(onReset: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
            contentDescription = stringResource(R.string.action_more),
        )
    }
    if (open) {
        ActionSheet(
            onDismiss = { open = false },
            header = { SheetTitle(stringResource(R.string.settings_appearance)) },
        ) {
            ActionGroup {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                    label = stringResource(R.string.appearance_reset),
                    onClick = {
                        open = false
                        onReset()
                    },
                )
            }
        }
    }
}

/** The cover at the player's own proportions, so the corner is judged at the size it is drawn. */
@Composable
private fun CoverRadiusPreview(subject: PreviewSubject, radius: Int) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Miniature(
            designWidth = 360.dp,
            modifier = Modifier
                .fillMaxWidth(PLAYER_INLINE_WIDTH_SHARE)
                .aspectRatio(1f)
                .clearAndSetSemantics {},
        ) {
            AlbumArtDisplay(
                artworkUri = subject.track.artworkUri,
                albumTitle = subject.track.album,
                style = "card",
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun PlayerBackgroundSettings(
    appearance: AppearancePreferences,
    subject: PreviewSubject,
    preferences: PreferenceWriter,
) {
    val ambientBackground = appearance.drawsAmbientBackground
    if (ambientBackgroundSupported) {
        StylePickerTile(
            title = stringResource(R.string.appearance_player_background),
            icon = lucide(Lucide.drawable.lucide_ic_blend),
            subtitle = if (ambientBackground && appearance.coverStyle == "fullscreen") {
                stringResource(R.string.player_background_fullscreen_hint)
            } else {
                null
            },
            selectedKey = appearance.playerBackgroundStyle,
            options = listOf(
                "artwork" to stringResource(R.string.player_background_artwork),
                "ambient" to stringResource(R.string.player_background_ambient),
                "vivid" to stringResource(R.string.player_background_vivid),
                "pulse" to stringResource(R.string.player_background_pulse),
            ),
            onSelect = { preferences.write(PreferenceKeys.PLAYER_BACKGROUND_STYLE, it) },
            preview = { key, previewModifier ->
                PlayerMiniature(subject, appearance, previewModifier, haze = hazeStyleOf(key))
            },
            previewAspect = PHONE_ASPECT,
            columns = 2,
        )

        NestedSettings(visible = ambientBackground) {
            SwitchSettingsTile(
                title = stringResource(R.string.player_background_reactive),
                icon = lucide(Lucide.drawable.lucide_ic_audio_lines),
                subtitle = stringResource(R.string.player_background_reactive_desc),
                checked = appearance.playerBackgroundReactive,
                onCheckedChange = { preferences.write(PreferenceKeys.PLAYER_BACKGROUND_REACTIVE, it) },
            )

            SliderSettingsTile(
                title = stringResource(R.string.player_background_speed),
                icon = lucide(Lucide.drawable.lucide_ic_gauge),
                value = appearance.playerBackgroundSpeed.toFloat(),
                onValueChange = { preferences.write(PreferenceKeys.PLAYER_BACKGROUND_SPEED, it.roundToInt()) },
                valueRange = AMBIENT_SPEED_RANGE,
                steps = AMBIENT_SPEED_STEPS,
                valueLabel = { "${it.roundToInt()}%" },
            )
        }
    }

    NestedSettings(visible = !ambientBackground) {
        SliderSettingsTile(
            title = stringResource(R.string.appearance_blur),
            icon = lucide(Lucide.drawable.lucide_ic_droplet),
            value = appearance.playerBlurAmount.toFloat(),
            onValueChange = { preferences.write(PreferenceKeys.PLAYER_BLUR_AMOUNT, it.roundToInt()) },
            valueRange = 0f..100f,
            valueLabel = { "${it.roundToInt()}%" },
        )
    }
}

/** One card: the switch in its header, the shape, colour and response inside. */
@Composable
private fun VisualizerSettings(
    appearance: AppearancePreferences,
    subject: PreviewSubject,
    preferences: PreferenceWriter,
) {
    val styleOptions = listOf(
        "bars" to stringResource(R.string.visualizer_bars),
        "mirrored" to stringResource(R.string.visualizer_mirrored),
        "wave" to stringResource(R.string.visualizer_wave),
        "circular" to stringResource(R.string.visualizer_circular),
        "blob" to stringResource(R.string.visualizer_blob),
    )
    val enabled = appearance.visualizerStyle != "off"
    val styleTitle = stringResource(R.string.visualizer_style)
    val colorTitle = stringResource(R.string.visualizer_color)
    val sensitivityTitle = stringResource(R.string.visualizer_sensitivity)
    val smoothnessTitle = stringResource(R.string.visualizer_smoothness)
    val selectStyle = { style: String -> preferences.write(PreferenceKeys.VISUALIZER_STYLE, style) }

    ExpandableSettingsCard(
        title = stringResource(R.string.visualizer_section),
        summary = when {
            !enabled -> stringResource(R.string.visualizer_off)
            else -> styleOptions.firstOrNull { it.first == appearance.visualizerStyle }?.second.orEmpty()
        },
        icon = lucide(Lucide.drawable.lucide_ic_chart_no_axes_column),
        innerTitles = listOf(styleTitle, colorTitle, sensitivityTitle, smoothnessTitle),
        checked = enabled,
        onCheckedChange = { on ->
            if (on) selectStyle(DEFAULT_VISUALIZER) else preferences.write(PreferenceKeys.VISUALIZER_STYLE, "off")
        },
    ) {
        StylePickerTile(
            title = styleTitle,
            icon = lucide(Lucide.drawable.lucide_ic_shapes),
            subtitle = if (enabled) null else stringResource(R.string.visualizer_off),
            selectedKey = appearance.visualizerStyle,
            options = styleOptions,
            onSelect = selectStyle,
            preview = { key, previewModifier ->
                VisualizerStylePreview(subject, appearance, VisualizerStyle.fromKey(key), previewModifier)
            },
            previewAspect = STRIP_ASPECT / 2,
            inlinePreviewAspect = if (enabled) STRIP_ASPECT else null,
        )

        StylePickerTile(
            title = stringResource(R.string.visualizer_color),
            icon = lucide(Lucide.drawable.lucide_ic_paintbrush_vertical),
            selectedKey = appearance.visualizerColor,
            options = listOf(
                "track_accent" to stringResource(R.string.progress_color_track),
                "app_accent" to stringResource(R.string.progress_color_app),
                "neutral" to stringResource(R.string.progress_color_neutral),
            ),
            onSelect = { preferences.write(PreferenceKeys.VISUALIZER_COLOR, it) },
            preview = { key, previewModifier ->
                val style = VisualizerStyle.fromKey(appearance.visualizerStyle)
                    .takeIf { enabled } ?: VisualizerStyle.BARS
                VisualizerStylePreview(subject, appearance.copy(visualizerColor = key), style, previewModifier)
            },
            previewAspect = STRIP_ASPECT / 2,
        )

        SliderSettingsTile(
            title = stringResource(R.string.visualizer_sensitivity),
            icon = lucide(Lucide.drawable.lucide_ic_gauge),
            value = appearance.visualizerSensitivity.toFloat(),
            onValueChange = { preferences.write(PreferenceKeys.VISUALIZER_SENSITIVITY, it.roundToInt()) },
            valueRange = 10f..100f,
            steps = DENSITY_SLIDER_STEPS,
            valueLabel = { "${it.roundToInt()}%" },
        )

        SliderSettingsTile(
            title = stringResource(R.string.visualizer_smoothness),
            icon = lucide(Lucide.drawable.lucide_ic_spline),
            value = appearance.visualizerSmoothness.toFloat(),
            onValueChange = { preferences.write(PreferenceKeys.VISUALIZER_SMOOTHNESS, it.roundToInt()) },
            valueRange = 0f..95f,
            steps = DENSITY_SLIDER_STEPS,
            valueLabel = { "${it.roundToInt()}%" },
        )
    }
}

/** The always-on screen folded into one card: its switch in the header, what it shows inside. */
@Composable
private fun AodSettings(appearance: AppearancePreferences, preferences: PreferenceWriter) {
    val shownParts = parseAodOrder(appearance.aodElementOrder)
        .filter { appearance.showsAodElement(it) }
        .map { stringResource(aodLabel(it)) }
    ExpandableSettingsCard(
        title = stringResource(R.string.appearance_aod),
        summary = if (appearance.alwaysOnDisplay) {
            shownParts.joinToString(" · ").ifEmpty { stringResource(R.string.aod_elements_all_off) }
        } else {
            stringResource(R.string.appearance_aod_desc)
        },
        icon = lucide(Lucide.drawable.lucide_ic_monitor_smartphone),
        innerTitles = listOf(
            stringResource(R.string.aod_ambient_background),
            stringResource(R.string.aod_ambient_brightness),
            stringResource(R.string.appearance_aod_brightness),
            stringResource(R.string.appearance_aod_auto),
            stringResource(R.string.aod_exit_gesture),
        ) + AodElement.entries.map { stringResource(aodLabel(it)) },
        checked = appearance.alwaysOnDisplay,
        onCheckedChange = { preferences.write(PreferenceKeys.ALWAYS_ON_DISPLAY, it) },
    ) {
        AodElementsEditor(
            appearance = appearance,
            onOrderChange = { preferences.write(PreferenceKeys.AOD_ELEMENT_ORDER, it) },
            onToggle = { key, value -> preferences.write(key, value) },
        )

        if (ambientBackgroundSupported) {
            SwitchSettingsTile(
                title = stringResource(R.string.aod_ambient_background),
                icon = lucide(Lucide.drawable.lucide_ic_blend),
                subtitle = stringResource(R.string.aod_ambient_background_desc),
                checked = appearance.aodAmbientBackground,
                onCheckedChange = { preferences.write(PreferenceKeys.AOD_AMBIENT_BACKGROUND, it) },
            )

            NestedSettings(visible = appearance.aodAmbientBackground) {
                SliderSettingsTile(
                    title = stringResource(R.string.aod_ambient_brightness),
                    icon = lucide(Lucide.drawable.lucide_ic_sun_dim),
                    value = appearance.aodAmbientBrightness.toFloat(),
                    onValueChange = { preferences.write(PreferenceKeys.AOD_AMBIENT_BRIGHTNESS, it.roundToInt()) },
                    valueRange = AOD_HAZE_BRIGHTNESS_RANGE,
                    steps = AOD_HAZE_BRIGHTNESS_STEPS,
                    valueLabel = { "${it.roundToInt()}%" },
                )
            }
        }

        SliderSettingsTile(
            title = stringResource(R.string.appearance_aod_brightness),
            icon = lucide(Lucide.drawable.lucide_ic_sun_medium),
            value = appearance.aodBrightness.toFloat(),
            onValueChange = { preferences.write(PreferenceKeys.AOD_BRIGHTNESS, it.roundToInt()) },
            valueRange = MIN_BRIGHTNESS_PERCENT.toFloat()..MAX_BRIGHTNESS_PERCENT.toFloat(),
            valueLabel = { "${it.roundToInt()}%" },
        )

        SingleChoiceSettingsTile(
            title = stringResource(R.string.aod_exit_gesture),
            icon = lucide(Lucide.drawable.lucide_ic_log_out),
            selectedKey = appearance.aodExitGesture,
            options = listOf(
                AodExitGesture.TAP.key to stringResource(R.string.aod_exit_tap),
                AodExitGesture.DOUBLE_TAP.key to stringResource(R.string.aod_exit_double_tap),
                AodExitGesture.SWIPE_UP.key to stringResource(R.string.aod_exit_swipe_up),
            ),
            onSelect = { preferences.write(PreferenceKeys.AOD_EXIT_GESTURE, it) },
        )

        SingleChoiceSettingsTile(
            title = stringResource(R.string.appearance_aod_auto),
            icon = lucide(Lucide.drawable.lucide_ic_timer),
            selectedKey = appearance.aodAutoDelay.toString(),
            options = listOf(
                "0" to stringResource(R.string.aod_auto_never),
                "15" to stringResource(R.string.interval_15s),
                "30" to stringResource(R.string.interval_30s),
                "60" to stringResource(R.string.duration_60s),
                "120" to stringResource(R.string.aod_auto_2min),
            ),
            onSelect = { preferences.write(PreferenceKeys.AOD_AUTO_DELAY, it.toInt()) },
        )
    }
}

private fun aodLabel(element: AodElement): Int = when (element) {
    AodElement.COVER -> R.string.aod_element_cover
    AodElement.CLOCK -> R.string.aod_element_clock
    AodElement.TRACK -> R.string.aod_element_track
    AodElement.PROGRESS -> R.string.aod_element_progress
    AodElement.CONTROLS -> R.string.aod_element_controls
    AodElement.VISUALIZER -> R.string.aod_element_visualizer
    AodElement.DATE -> R.string.aod_element_date
    AodElement.NEXT -> R.string.aod_element_next
}

/** The always-on screen's parts; every part is optional, so a blank screen is legitimate. */
@Composable
private fun AodElementsEditor(
    appearance: AppearancePreferences,
    onOrderChange: (String) -> Unit,
    onToggle: (Preferences.Key<Boolean>, Boolean) -> Unit,
) {
    val labels = mapOf(
        AodElement.COVER to stringResource(R.string.aod_element_cover),
        AodElement.CLOCK to stringResource(R.string.aod_element_clock),
        AodElement.TRACK to stringResource(R.string.aod_element_track),
        AodElement.PROGRESS to stringResource(R.string.aod_element_progress),
        AodElement.CONTROLS to stringResource(R.string.aod_element_controls),
        AodElement.VISUALIZER to stringResource(R.string.aod_element_visualizer),
        AodElement.DATE to stringResource(R.string.aod_element_date),
        AodElement.NEXT to stringResource(R.string.aod_element_next),
    )
    val icons = mapOf(
        AodElement.COVER to lucide(Lucide.drawable.lucide_ic_image),
        AodElement.CLOCK to lucide(Lucide.drawable.lucide_ic_clock),
        AodElement.TRACK to lucide(Lucide.drawable.lucide_ic_music),
        AodElement.PROGRESS to lucide(Lucide.drawable.lucide_ic_activity),
        AodElement.CONTROLS to lucide(Lucide.drawable.lucide_ic_circle_play),
        AodElement.VISUALIZER to lucide(Lucide.drawable.lucide_ic_chart_no_axes_column),
        AodElement.DATE to lucide(Lucide.drawable.lucide_ic_calendar),
        AodElement.NEXT to lucide(Lucide.drawable.lucide_ic_skip_forward),
    )
    val keys = mapOf(
        AodElement.COVER to PreferenceKeys.AOD_SHOW_COVER,
        AodElement.CLOCK to PreferenceKeys.AOD_SHOW_CLOCK,
        AodElement.TRACK to PreferenceKeys.AOD_SHOW_TRACK,
        AodElement.PROGRESS to PreferenceKeys.AOD_SHOW_PROGRESS,
        AodElement.CONTROLS to PreferenceKeys.AOD_SHOW_CONTROLS,
        AodElement.VISUALIZER to PreferenceKeys.AOD_SHOW_VISUALIZER,
        AodElement.DATE to PreferenceKeys.AOD_SHOW_DATE,
        AodElement.NEXT to PreferenceKeys.AOD_SHOW_NEXT,
    )

    val order = parseAodOrder(appearance.aodElementOrder)

    ReorderableToggleList(
        rows = order.map { element ->
            ToggleRow(
                id = element.id,
                label = labels.getValue(element),
                visible = appearance.showsAodElement(element),
                icon = icons.getValue(element),
            )
        },
        onOrderChange = { ids ->
            onOrderChange(encodeAodOrder(ids.mapNotNull(AodElement::fromId)))
        },
        onToggleVisible = { id ->
            val element = AodElement.fromId(id) ?: return@ReorderableToggleList
            onToggle(keys.getValue(element), !appearance.showsAodElement(element))
        },
    )

    if (order.none { appearance.showsAodElement(it) }) {
        AodElementsNote(stringResource(R.string.aod_elements_all_off))
    }
}

@Composable
private fun AodElementsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** The tab list after switching [id], or null when refused: hiding settings, or emptying a list that reads as "all". */
internal fun navTabsAfterToggle(shown: List<String>, id: String): List<String>? = when {
    id == SETTINGS_TAB_ID && id in shown -> null
    id in shown -> (shown - id).ifEmpty { null }
    else -> shown + id
}

@Composable
private fun NavTabOrderEditor(navTabOrder: List<String>, onOrderChange: (String) -> Unit) {
    val allIds = allBottomNavItems.map { it.id }
    val labels = allBottomNavItems.associate { it.id to stringResource(it.labelResId) }
    val icons = allBottomNavItems.associate { it.id to it.icon }

    // Here the stored order *is* the visibility: a tab shows exactly when it is listed, and the
    // rest trail behind it with their eye closed. Read the way the bar reads it, settings included.
    val shown = getOrderedNavItems(knownIdOrder(navTabOrder, allIds)).map { it.id }
    val ordered = shown + allIds.filter { it !in shown }
    val lastTabWarning = stringResource(R.string.nav_tabs_min_one)
    val settingsWarning = stringResource(R.string.nav_tabs_settings_locked)

    Text(
        text = stringResource(R.string.nav_tabs_title),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )

    ReorderableToggleList(
        rows = ordered.map { id ->
            ToggleRow(
                id = id,
                label = labels[id] ?: id,
                visible = id in shown,
                icon = icons[id],
                locked = id == SETTINGS_TAB_ID,
            )
        },
        onOrderChange = { ids -> onOrderChange(Json.encodeToString(ids.filter { it in shown })) },
        onToggleVisible = { id ->
            val next = navTabsAfterToggle(shown, id)
            when {
                next != null -> onOrderChange(Json.encodeToString(next))
                id == SETTINGS_TAB_ID -> ToastManager.info(settingsWarning)
                else -> ToastManager.warning(lastTabWarning)
            }
        },
    )
}

@Composable
private fun LanguageFlag(languageKey: String) {
    val flag = when (languageKey) {
        "en" -> R.drawable.flag_gb
        "ru" -> R.drawable.flag_ru
        else -> null
    }
    if (flag == null) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_globe),
            contentDescription = null,
            modifier = Modifier.size(width = 24.dp, height = 16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Image(
            painter = painterResource(flag),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 24.dp, height = 16.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
    }
}
