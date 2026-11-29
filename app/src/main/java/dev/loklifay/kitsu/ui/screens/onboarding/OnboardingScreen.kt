package dev.loklifay.kitsu.ui.screens.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.scanner.ScanMode
import dev.loklifay.kitsu.ui.LocalThemeReveal
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberPermissionRequest
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCard
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCardsTile
import dev.loklifay.kitsu.ui.screens.settings.components.FolderPickerSheet
import dev.loklifay.kitsu.ui.screens.settings.components.IconPillOption
import dev.loklifay.kitsu.ui.screens.settings.components.IconPillTile
import dev.loklifay.kitsu.ui.screens.settings.components.LibraryScopeConfirmation
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.ThemeAccentTile
import dev.loklifay.kitsu.ui.screens.settings.components.scanModeCards
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.LibraryScopeViewModel
import dev.loklifay.kitsu.ui.viewmodels.OnboardingState
import dev.loklifay.kitsu.ui.viewmodels.OnboardingViewModel
import dev.loklifay.kitsu.ui.viewmodels.ScopeChange
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.util.isGranted
import dev.loklifay.kitsu.util.mediaReadPermission

/**
 * The first-run setup, over the app while it is pending, plus the watcher that starts the first scan
 * whenever access to the music arrives (from the setup, a list, or the system settings).
 */
@Composable
fun OnboardingHost(viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MediaAccessWatcher(onGrant = viewModel::onMediaAccessGranted)
    val motion = currentMotion()
    AnimatedVisibility(
        visible = state == OnboardingState.PENDING,
        enter = motion.enter(fadeIn()),
        exit = motion.exit(fadeOut()),
    ) {
        OnboardingScreen(onFinish = viewModel::finish, onSkip = viewModel::skip)
    }
}

/** Notices on every resume whether the audio permission turned up since the last one. */
@Composable
private fun MediaAccessWatcher(onGrant: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.isGranted(mediaReadPermission)) }
    val grant by rememberUpdatedState(onGrant)
    LifecycleResumeEffect(Unit) {
        val now = context.isGranted(mediaReadPermission)
        if (now && !granted) grant()
        granted = now
        onPauseOrDispose {}
    }
}

private const val STEP_ACCESS = 0
private const val STEP_LIBRARY = 1
private const val STEP_LOOK = 2
private const val STEP_COUNT = 3

@Composable
private fun OnboardingScreen(onFinish: () -> Unit, onSkip: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(STEP_ACCESS) }
    val motion = currentMotion()
    BackHandler { if (step > STEP_ACCESS) step-- else onSkip() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = MAX_WIDTH).padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepDots(step)
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onSkip) { Text(stringResource(R.string.onboarding_skip)) }
            }
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val sign = if (targetState > initialState) 1 else -1
                    val enter = slideInHorizontally { sign * it / SLIDE_SHARE } + fadeIn()
                    val exit = slideOutHorizontally { -sign * it / SLIDE_SHARE } + fadeOut()
                    motion.enter(enter).togetherWith(motion.exit(exit))
                },
                modifier = Modifier.weight(1f).widthIn(max = MAX_WIDTH),
                label = "onboarding_step",
            ) { shown ->
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (shown) {
                        STEP_ACCESS -> AccessStep()
                        STEP_LIBRARY -> LibraryStep()
                        else -> LookStep()
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = MAX_WIDTH).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > STEP_ACCESS) {
                    TextButton(onClick = { step-- }) { Text(stringResource(R.string.action_back)) }
                }
                Spacer(modifier = Modifier.weight(1f))
                Button(
                    onClick = { if (step < STEP_LOOK) step++ else onFinish() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (step < STEP_LOOK) R.string.onboarding_next else R.string.action_done))
                    Spacer(modifier = Modifier.width(8.dp))
                    val icon = if (step < STEP_LOOK) {
                        Lucide.drawable.lucide_ic_arrow_right
                    } else {
                        Lucide.drawable.lucide_ic_check
                    }
                    Icon(
                        lucide(icon),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StepDots(step: Int) {
    val description = stringResource(R.string.onboarding_step, step + 1, STEP_COUNT)
    Row(
        modifier = Modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(STEP_COUNT) { index ->
            Box(
                modifier = Modifier
                    .size(width = if (index == step) 20.dp else 8.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(
                        if (index <= step) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    ),
            )
        }
    }
}

@Composable
private fun StepHeader(@DrawableRes icon: Int, title: String, text: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                lucide(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(text = title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ColumnScope.AccessStep() {
    StepHeader(
        icon = Lucide.drawable.lucide_ic_music,
        title = stringResource(R.string.onboarding_welcome_title),
        text = stringResource(R.string.onboarding_welcome_text),
    )
    val media = rememberPermissionRequest(
        permission = mediaReadPermission,
        rationale = R.string.onboarding_media_rationale,
        icon = Lucide.drawable.lucide_ic_music,
    )
    ActionGroup {
        PermissionRow(
            icon = Lucide.drawable.lucide_ic_folder_open,
            label = stringResource(R.string.onboarding_media_access),
            neededFor = stringResource(R.string.onboarding_media_needed),
            granted = media.granted,
            onRequest = media::request,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifications = rememberPermissionRequest(
                permission = Manifest.permission.POST_NOTIFICATIONS,
                rationale = R.string.notification_permission_message,
                icon = Lucide.drawable.lucide_ic_bell,
            )
            PermissionRow(
                icon = Lucide.drawable.lucide_ic_bell,
                label = stringResource(R.string.onboarding_notifications),
                neededFor = stringResource(R.string.onboarding_notifications_desc),
                granted = notifications.granted,
                onRequest = notifications::request,
            )
        }
    }
}

@Composable
private fun PermissionRow(
    @DrawableRes icon: Int,
    label: String,
    neededFor: String,
    granted: Boolean,
    onRequest: () -> Unit,
) {
    ActionRow(
        icon = lucide(icon),
        label = label,
        subtitle = if (granted) stringResource(R.string.onboarding_granted) else neededFor,
        enabled = true,
        onClick = { if (!granted) onRequest() },
        trailing = {
            if (granted) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_circle_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            } else {
                Text(
                    text = stringResource(R.string.permission_allow),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

/** The scan modes as Settings → Library offers them, changed through the same scope rule. */
@Composable
private fun ColumnScope.LibraryStep(
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    scopeViewModel: LibraryScopeViewModel = hiltViewModel(),
) {
    val scanner by settingsViewModel.scannerPreferences.collectAsStateWithLifecycle()
    val pending by scopeViewModel.pending.collectAsStateWithLifecycle()
    val backupResult by scopeViewModel.backupResult.collectAsStateWithLifecycle()
    var pickingFolders by remember { mutableStateOf(false) }
    var folderDraft by remember { mutableStateOf<ScopeChange?>(null) }

    StepHeader(
        icon = Lucide.drawable.lucide_ic_library,
        title = stringResource(R.string.onboarding_library_title),
        text = stringResource(R.string.onboarding_library_text),
    )
    ChoiceCardsTile(
        title = stringResource(R.string.library_scan_mode),
        cards = scanModeCards(),
        selectedKey = scanner.scanMode,
        onSelect = { scopeViewModel.propose(ScopeChange.Mode(it)) },
    )
    if (scanner.scanMode == ScanMode.FOLDERS_ONLY) {
        SettingsTile(
            title = stringResource(R.string.library_select_folders),
            icon = lucide(Lucide.drawable.lucide_ic_folder_search),
            subtitle = if (scanner.scanFolders.isEmpty()) {
                stringResource(R.string.library_no_folders)
            } else {
                scanner.scanFolders.joinToString { it.substringAfterLast('/') }
            },
            onClick = { pickingFolders = true },
        )
    }

    if (pickingFolders) {
        FolderPickerSheet(
            title = stringResource(R.string.library_select_folders),
            includedFolders = scanner.scanFolders,
            excludedFolders = scanner.excludedFolders,
            onFoldersChange = { included, excluded -> folderDraft = ScopeChange.Folders(included, excluded) },
            onDismiss = {
                folderDraft?.let(scopeViewModel::propose)
                folderDraft = null
                pickingFolders = false
            },
        )
    }
    LibraryScopeConfirmation(
        pending = pending,
        backupResult = backupResult,
        onConfirm = scopeViewModel::confirm,
        onDismiss = scopeViewModel::dismiss,
        onBackupResultShow = scopeViewModel::clearBackupResult,
    )
}

/** Theme and navigation with the same tiles as Settings → Appearance; the app behind changes as they do. */
@Composable
private fun ColumnScope.LookStep(viewModel: SettingsViewModel = hiltViewModel()) {
    val theme by viewModel.themePreferences.collectAsStateWithLifecycle()
    val appearance by viewModel.appearancePreferences.collectAsStateWithLifecycle()
    val themeReveal = LocalThemeReveal.current

    StepHeader(
        icon = Lucide.drawable.lucide_ic_palette,
        title = stringResource(R.string.onboarding_look_title),
        text = stringResource(R.string.onboarding_look_text),
    )
    IconPillTile(
        title = stringResource(R.string.appearance_theme),
        icon = lucide(Lucide.drawable.lucide_ic_sun_moon),
        selectedKey = theme.themeMode,
        options = listOf(
            IconPillOption("light", stringResource(R.string.theme_light), Lucide.drawable.lucide_ic_sun),
            IconPillOption("dark", stringResource(R.string.theme_dark), Lucide.drawable.lucide_ic_moon),
            IconPillOption("system", stringResource(R.string.theme_system), Lucide.drawable.lucide_ic_smartphone),
        ),
        onSelect = { mode, origin ->
            val apply = { viewModel.updatePreference(PreferenceKeys.THEME_MODE, mode) }
            if (themeReveal != null) themeReveal.change(origin, apply) else apply()
        },
    )
    SwitchSettingsTile(
        title = stringResource(R.string.appearance_material_you),
        icon = lucide(Lucide.drawable.lucide_ic_wand_sparkles),
        subtitle = stringResource(R.string.appearance_material_you_desc),
        checked = theme.dynamicColor,
        onCheckedChange = { viewModel.updatePreference(PreferenceKeys.DYNAMIC_COLOR, it) },
    )
    ThemeAccentTile(theme = theme, onColorSelect = viewModel::setAccent, onCustomApply = viewModel::setCustomAccent)
    ChoiceCardsTile(
        title = stringResource(R.string.appearance_nav_type),
        cards = listOf(
            ChoiceCard(
                key = "bottom_bar",
                title = stringResource(R.string.nav_bottom_bar),
                description = stringResource(R.string.onboarding_nav_bar_desc),
                icon = Lucide.drawable.lucide_ic_panel_bottom,
            ),
            ChoiceCard(
                key = "drawer",
                title = stringResource(R.string.nav_drawer),
                description = stringResource(R.string.onboarding_nav_drawer_desc),
                icon = Lucide.drawable.lucide_ic_panel_left,
            ),
        ),
        selectedKey = appearance.navigationType,
        onSelect = { viewModel.updatePreference(PreferenceKeys.NAVIGATION_TYPE, it) },
    )
    SwitchSettingsTile(
        title = stringResource(R.string.nav_labels_title),
        icon = lucide(Lucide.drawable.lucide_ic_tag),
        subtitle = stringResource(R.string.nav_labels_subtitle),
        checked = appearance.showNavLabels,
        onCheckedChange = { viewModel.updatePreference(PreferenceKeys.SHOW_NAV_LABELS, it) },
    )
}

/**
 * On Home, for a setup that was skipped: one tap reopens it, the other puts the offer away for good.
 * Draws nothing in any other state.
 */
@Composable
fun OnboardingPromptCard(modifier: Modifier = Modifier, viewModel: OnboardingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state != OnboardingState.SKIPPED) return
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_library),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(stringResource(R.string.onboarding_prompt_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = stringResource(R.string.onboarding_prompt_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::reopen) { Text(stringResource(R.string.onboarding_prompt_open)) }
                TextButton(onClick = viewModel::dismissPrompt) { Text(stringResource(R.string.action_hide)) }
            }
        }
    }
}

private val MAX_WIDTH = 560.dp
private const val SLIDE_SHARE = 4
