package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.LyricsPrefetch
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.AndroidAutoPreview
import dev.loklifay.kitsu.ui.screens.settings.components.ExpandableSettingsCard
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SingleChoiceSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.viewmodels.IntegrationsViewModel
import dev.loklifay.kitsu.ui.viewmodels.TokenCheck

val INTEGRATION_SETTINGS = settingsIndex(
    SettingsTarget.INTEGRATIONS,
    R.string.integrations_listenbrainz_title to "listenbrainz scrobble scrobbling listening history",
    R.string.integrations_listenbrainz_login to "listenbrainz token login account",
    R.string.integrations_lyrics_prefetch to "lyrics lrclib prefetch ahead wifi",
    R.string.integrations_lyrics_save_lrc to "lyrics lrc file save",
    R.string.integrations_lyrics_fetch_all to "lyrics lrclib download library",
    R.string.integrations_musicbrainz to "musicbrainz metadata tags auto tag",
    R.string.integrations_android_auto to "android auto car enable head unit",
    R.string.integrations_auto_covers to "android auto covers artwork car",
)

@Composable
fun IntegrationsSettingsScreen(onNavigateBack: () -> Unit = {}, viewModel: IntegrationsViewModel = hiltViewModel()) {
    val integrations by viewModel.preferences.collectAsStateWithLifecycle()
    val tokenCheck by viewModel.listenBrainzCheck.collectAsStateWithLifecycle()
    val rejectedListens by viewModel.listenBrainzRejectedQueue.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyricsPreferences.collectAsStateWithLifecycle()
    val lyricsFetch by viewModel.lyricsFetchState.collectAsStateWithLifecycle()

    var showListenBrainzTokenDialog by remember { mutableStateOf(false) }

    if (showListenBrainzTokenDialog) {
        var tokenInput by remember { mutableStateOf("") }
        val dismiss = {
            showListenBrainzTokenDialog = false
            viewModel.resetListenBrainzCheck()
        }
        KitsuDialog(
            onDismiss = dismiss,
            title = stringResource(R.string.integrations_listenbrainz_token_title),
            confirm = DialogAction(
                label = stringResource(R.string.action_save),
                enabled = tokenInput.isNotBlank(),
                busy = tokenCheck is TokenCheck.Checking,
                onClick = { viewModel.saveListenBrainzToken(tokenInput) },
            ),
            dismiss = DialogAction(stringResource(R.string.action_cancel), onClick = dismiss),
        ) {
            DialogMessage(stringResource(R.string.integrations_listenbrainz_token_message))
            Spacer(modifier = Modifier.height(16.dp))
            // An unreachable server says nothing about the token; only "invalid" marks the field.
            val problem = when (tokenCheck) {
                TokenCheck.Invalid -> R.string.integrations_listenbrainz_token_invalid
                TokenCheck.Unreachable -> R.string.integrations_listenbrainz_unreachable
                else -> null
            }
            KitsuTextField(
                value = tokenInput,
                onValueChange = {
                    tokenInput = it.trim()
                    viewModel.resetListenBrainzCheck()
                },
                placeholder = stringResource(R.string.integrations_listenbrainz_token_hint),
                leadingIcon = lucide(Lucide.drawable.lucide_ic_key_round),
                isError = tokenCheck is TokenCheck.Invalid,
                supportingText = problem?.let { stringResource(it) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        LaunchedEffect(tokenCheck) {
            if (tokenCheck is TokenCheck.Valid) dismiss()
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.settings_integrations),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.INTEGRATIONS,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.integrations_services)) {
                val connected = integrations.listenbrainzToken.isNotEmpty()
                val rejectedQueue = rejectedListens
                val summary = when {
                    !integrations.listenbrainzEnabled -> stringResource(R.string.integrations_listenbrainz_desc)
                    rejectedQueue != null -> stringResource(R.string.integrations_listenbrainz_on_token_rejected)
                    connected -> stringResource(R.string.integrations_listenbrainz_on_connected)
                    else -> stringResource(R.string.integrations_listenbrainz_on_no_token)
                }
                val loginTitle = stringResource(R.string.integrations_listenbrainz_login)
                ExpandableSettingsCard(
                    title = stringResource(R.string.integrations_listenbrainz_title),
                    summary = summary,
                    icon = lucide(Lucide.drawable.lucide_ic_radio_tower),
                    innerTitles = listOf(loginTitle),
                    checked = integrations.listenbrainzEnabled,
                    onCheckedChange = { viewModel.updatePreference(PreferenceKeys.LISTENBRAINZ_ENABLED, it) },
                ) {
                    AnimatedVisibility(visible = integrations.listenbrainzEnabled) {
                        SettingsTile(
                            title = loginTitle,
                            icon = lucide(
                                when {
                                    rejectedQueue != null -> Lucide.drawable.lucide_ic_circle_alert
                                    connected -> Lucide.drawable.lucide_ic_circle_check
                                    else -> Lucide.drawable.lucide_ic_log_in
                                },
                            ),
                            accentIcon = connected && rejectedQueue == null,
                            subtitle = when {
                                rejectedQueue != null -> pluralStringResource(
                                    R.plurals.integrations_listenbrainz_token_rejected_queue,
                                    rejectedQueue,
                                    rejectedQueue,
                                )

                                connected -> stringResource(R.string.integrations_listenbrainz_token_replace)

                                else -> stringResource(R.string.integrations_token_required)
                            },
                            onClick = { showListenBrainzTokenDialog = true },
                        )
                    }
                }
                SwitchSettingsTile(
                    title = stringResource(R.string.integrations_musicbrainz),
                    icon = lucide(Lucide.drawable.lucide_ic_sparkles),
                    subtitle = stringResource(R.string.integrations_musicbrainz_desc),
                    checked = integrations.musicbrainzEnabled,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.MUSICBRAINZ_ENABLED, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.integrations_lyrics)) {
                SingleChoiceSettingsTile(
                    title = stringResource(R.string.integrations_lyrics_prefetch),
                    icon = lucide(Lucide.drawable.lucide_ic_mic_vocal),
                    subtitle = stringResource(R.string.integrations_lyrics_prefetch_desc),
                    selectedKey = lyrics.prefetch,
                    options = listOf(
                        LyricsPrefetch.OFF to stringResource(R.string.common_off),
                        LyricsPrefetch.WIFI to stringResource(R.string.integrations_lyrics_prefetch_wifi),
                        LyricsPrefetch.ALWAYS to stringResource(R.string.integrations_lyrics_prefetch_always),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.LYRICS_PREFETCH, it) },
                    optionIcon = { key ->
                        Icon(
                            imageVector = lucide(
                                when (key) {
                                    LyricsPrefetch.WIFI -> Lucide.drawable.lucide_ic_wifi
                                    LyricsPrefetch.ALWAYS -> Lucide.drawable.lucide_ic_signal
                                    else -> Lucide.drawable.lucide_ic_cloud_off
                                },
                            ),
                            contentDescription = null,
                        )
                    },
                )
                SwitchSettingsTile(
                    title = stringResource(R.string.integrations_lyrics_save_lrc),
                    icon = lucide(Lucide.drawable.lucide_ic_file_text),
                    subtitle = stringResource(R.string.integrations_lyrics_save_lrc_desc),
                    checked = lyrics.saveLrcFiles,
                    onCheckedChange = { viewModel.updatePreference(PreferenceKeys.LYRICS_SAVE_LRC, it) },
                )
                SettingsTile(
                    title = stringResource(R.string.integrations_lyrics_fetch_all),
                    icon = lucide(Lucide.drawable.lucide_ic_cloud_download),
                    subtitle = if (lyricsFetch.running) {
                        stringResource(
                            R.string.library_fetch_artwork_running,
                            lyricsFetch.done,
                            lyricsFetch.total,
                            lyricsFetch.found,
                        )
                    } else {
                        stringResource(R.string.integrations_lyrics_fetch_all_desc)
                    },
                    onClick = viewModel::toggleLyricsFetch,
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.integrations_in_the_car)) {
                val autoEnabled = integrations.androidAutoEnabled
                val showCovers = integrations.androidAutoShowCovers
                val coversTitle = stringResource(R.string.integrations_auto_covers)
                ExpandableSettingsCard(
                    title = stringResource(R.string.integrations_android_auto),
                    summary = when {
                        !autoEnabled -> stringResource(R.string.integrations_auto_summary_off)
                        showCovers -> stringResource(R.string.integrations_auto_summary_covers)
                        else -> stringResource(R.string.integrations_auto_summary_plain)
                    },
                    icon = lucide(Lucide.drawable.lucide_ic_car),
                    innerTitles = listOf(coversTitle),
                    checked = autoEnabled,
                    onCheckedChange = { viewModel.updatePreference(PreferenceKeys.ANDROID_AUTO_ENABLED, it) },
                ) {
                    AndroidAutoPreview(
                        enabled = autoEnabled,
                        showCovers = showCovers,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Text(
                        text = if (autoEnabled) {
                            stringResource(R.string.integrations_auto_preview_on)
                        } else {
                            stringResource(R.string.integrations_auto_preview_off)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    SwitchSettingsTile(
                        title = coversTitle,
                        icon = lucide(
                            if (showCovers) Lucide.drawable.lucide_ic_image else Lucide.drawable.lucide_ic_image_off,
                        ),
                        subtitle = if (showCovers) {
                            stringResource(R.string.integrations_auto_covers_on)
                        } else {
                            stringResource(R.string.integrations_auto_covers_off)
                        },
                        checked = showCovers,
                        enabled = autoEnabled,
                        onCheckedChange = {
                            viewModel.updatePreference(PreferenceKeys.ANDROID_AUTO_SHOW_COVERS, it)
                        },
                    )
                }
            }
        }
    }
}
