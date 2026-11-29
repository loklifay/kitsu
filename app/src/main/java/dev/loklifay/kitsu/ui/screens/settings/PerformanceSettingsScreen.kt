package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.BackgroundPassTile
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCard
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCardsTile
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.RulerSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SteppedSliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.viewmodels.CacheSettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import kotlinx.coroutines.delay

val PERFORMANCE_SETTINGS = settingsIndex(
    SettingsTarget.PERFORMANCE,
    R.string.perf_energy_saving to "energy saving battery mode power",
    R.string.perf_cover_cache to "cover artwork embedded extract",
    R.string.perf_preload to "preload tracks buffer",
    R.string.perf_blur_quality to "blur quality low medium high",
    R.string.perf_threshold to "energy saving battery threshold percent",
    R.string.perf_waveform_cache_size to "waveform cache size mb",
    R.string.waveform_gen_title to "waveform generate cache precompute",
    under = mapOf(R.string.perf_threshold to R.string.perf_energy_saving),
)

@Composable
fun PerformanceSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    cacheViewModel: CacheSettingsViewModel = hiltViewModel(),
) {
    val performance by viewModel.performancePreferences.collectAsStateWithLifecycle()
    val effective by viewModel.effectivePerformance.collectAsStateWithLifecycle()
    val waveformCacheBytes by cacheViewModel.waveformCacheBytes.collectAsStateWithLifecycle()
    val artworkCacheBytes by cacheViewModel.artworkCacheBytes.collectAsStateWithLifecycle()
    val waveformGen by cacheViewModel.waveformGenState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        cacheViewModel.refreshWaveformCacheSize()
        cacheViewModel.refreshArtworkCacheSize()
    }
    LaunchedEffect(waveformGen.running) {
        if (waveformGen.running) {
            while (true) {
                cacheViewModel.refreshWaveformCacheSize()
                delay(1500)
            }
        } else {
            cacheViewModel.refreshWaveformCacheSize()
        }
    }

    SettingsScaffold(
        title = stringResource(R.string.settings_performance),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.PERFORMANCE,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.perf_energy)) {
                ChoiceCardsTile(
                    title = stringResource(R.string.perf_energy_saving),
                    cards = listOf(
                        ChoiceCard(
                            key = ENERGY_OFF,
                            title = stringResource(R.string.perf_off),
                            description = stringResource(R.string.perf_energy_saving_desc_off),
                            icon = Lucide.drawable.lucide_ic_zap,
                        ),
                        ChoiceCard(
                            key = ENERGY_AUTO,
                            title = stringResource(R.string.perf_auto),
                            description = stringResource(
                                R.string.perf_energy_saving_desc_auto_at,
                                performance.energySavingThreshold,
                            ),
                            icon = Lucide.drawable.lucide_ic_battery_low,
                        ),
                        ChoiceCard(
                            key = ENERGY_ALWAYS,
                            title = stringResource(R.string.perf_always),
                            description = stringResource(R.string.perf_energy_saving_desc_always),
                            icon = Lucide.drawable.lucide_ic_leaf,
                        ),
                    ),
                    selectedKey = performance.energySavingMode,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.ENERGY_SAVING_MODE, it) },
                    footnote = if (performance.energySavingMode == ENERGY_AUTO) {
                        stringResource(
                            if (effective.isEnergySaving) {
                                R.string.perf_energy_active_now
                            } else {
                                R.string.perf_energy_idle_now
                            },
                        )
                    } else {
                        null
                    },
                )

                NestedSettings(visible = performance.energySavingMode == ENERGY_AUTO) {
                    RulerSettingsTile(
                        title = stringResource(R.string.perf_threshold),
                        icon = lucide(Lucide.drawable.lucide_ic_battery_low),
                        range = ENERGY_THRESHOLD_RANGE,
                        value = performance.energySavingThreshold,
                        onValueChange = { viewModel.updatePreference(PreferenceKeys.ENERGY_SAVING_THRESHOLD, it) },
                        valueText = { "$it%" },
                        onTick = viewModel::tick,
                    )
                }

                NestedSettings(visible = performance.energySavingMode != ENERGY_OFF) {
                    Text(
                        text = stringResource(R.string.perf_energy_saving_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.perf_caching)) {
                val coversExtracted = performance.coverCacheMode == COVER_MODE_DISK
                val artworkMegabytes = "%.1f".format(artworkCacheBytes / BYTES_PER_MB)
                SwitchSettingsTile(
                    title = stringResource(R.string.perf_cover_cache),
                    icon = lucide(Lucide.drawable.lucide_ic_image),
                    subtitle = stringResource(
                        if (coversExtracted) R.string.perf_cover_cache_desc_on else R.string.perf_cover_cache_desc_off,
                        artworkMegabytes,
                    ),
                    checked = coversExtracted,
                    onCheckedChange = { extract ->
                        viewModel.updatePreference(
                            PreferenceKeys.COVER_CACHE_MODE,
                            if (extract) COVER_MODE_DISK else COVER_MODE_OFF,
                        )
                    },
                )

                val megabytes = stringResource(R.string.unit_megabytes)
                SteppedSliderSettingsTile(
                    title = stringResource(R.string.perf_waveform_cache_size),
                    icon = lucide(Lucide.drawable.lucide_ic_database_zap),
                    values = WAVEFORM_CACHE_SIZES_MB,
                    selected = performance.waveformCacheSizeMb,
                    onValueChange = { viewModel.updatePreference(PreferenceKeys.WAVEFORM_CACHE_SIZE_MB, it) },
                    valueLabel = { "$it $megabytes" },
                )
                CacheUsage(usedBytes = waveformCacheBytes, limitMb = performance.waveformCacheSizeMb)

                BackgroundPassTile(
                    title = stringResource(R.string.waveform_gen_title),
                    icon = lucide(Lucide.drawable.lucide_ic_audio_waveform),
                    subtitle = if (waveformGen.running) {
                        stringResource(R.string.waveform_gen_running, waveformGen.done, waveformGen.total)
                    } else {
                        stringResource(R.string.waveform_gen_desc)
                    },
                    pass = waveformGen,
                    onToggle = cacheViewModel::toggleWaveformGeneration,
                )

                val preloadOffLabel = stringResource(R.string.perf_preload_value_none)
                // Each step is ten more seconds of the next track, which is what Media3 preloads.
                SteppedSliderSettingsTile(
                    title = stringResource(R.string.perf_preload),
                    icon = lucide(Lucide.drawable.lucide_ic_list_start),
                    values = listOf(0, 1, 2, 3),
                    selected = performance.preloadTracks,
                    onValueChange = { viewModel.updatePreference(PreferenceKeys.PRELOAD_TRACKS, it) },
                    valueLabel = { step ->
                        if (step == 0) {
                            preloadOffLabel
                        } else {
                            stringResource(R.string.unit_seconds_value, step * PRELOAD_SECONDS_PER_STEP)
                        }
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.perf_rendering)) {
                SegmentedSettingsTile(
                    title = stringResource(R.string.perf_blur_quality),
                    icon = lucide(Lucide.drawable.lucide_ic_droplet),
                    subtitle = stringResource(R.string.perf_blur_energy_override).takeIf { effective.isEnergySaving },
                    selectedKey = performance.blurQuality,
                    options = listOf(
                        "low" to stringResource(R.string.perf_low),
                        "medium" to stringResource(R.string.perf_medium),
                        "high" to stringResource(R.string.perf_high),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.BLUR_QUALITY, it) },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** How full the waveform cache is against its limit; eviction keeps it under, so the bar never overflows. */
@Composable
private fun CacheUsage(usedBytes: Long, limitMb: Int) {
    val fraction by animateFloatAsState(
        targetValue = if (limitMb > 0) (usedBytes / BYTES_PER_MB / limitMb).coerceIn(0f, 1f) else 0f,
        label = "cache_usage",
    )
    Column(modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 12.dp)) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            drawStopIndicator = {},
        )
        Text(
            text = stringResource(
                R.string.perf_waveform_cache_used_of,
                "%.1f".format(usedBytes / BYTES_PER_MB),
                limitMb,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private const val ENERGY_OFF = "off"
private const val ENERGY_AUTO = "auto"
private const val ENERGY_ALWAYS = "always"
private const val COVER_MODE_DISK = "disk"
private const val COVER_MODE_OFF = "off"
private val ENERGY_THRESHOLD_RANGE = 5..50
private val WAVEFORM_CACHE_SIZES_MB = listOf(10, 25, 50, 100, 250)
private const val BYTES_PER_MB = 1_048_576f
private const val PRELOAD_SECONDS_PER_STEP = 10
