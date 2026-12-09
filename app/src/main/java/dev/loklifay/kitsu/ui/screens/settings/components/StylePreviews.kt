package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.PlaybackStatus
import dev.loklifay.kitsu.domain.model.RepeatMode as PlayerRepeatMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.miniplayer.MiniPlayer
import dev.loklifay.kitsu.ui.screens.library.components.TrackListItem
import dev.loklifay.kitsu.ui.screens.player.components.AlbumArtDisplay
import dev.loklifay.kitsu.ui.screens.player.components.AudioVisualizer
import dev.loklifay.kitsu.ui.screens.player.components.HazeStyle
import dev.loklifay.kitsu.ui.screens.player.components.MiniVisualizer
import dev.loklifay.kitsu.ui.screens.player.components.PlayerBackground
import dev.loklifay.kitsu.ui.screens.player.components.PlayerControls
import dev.loklifay.kitsu.ui.screens.player.components.PlayerProgressBar
import dev.loklifay.kitsu.ui.screens.player.components.PlayerTrackInfo
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerStyle
import dev.loklifay.kitsu.ui.screens.player.components.hazeStyle
import dev.loklifay.kitsu.ui.screens.player.components.progressColors
import dev.loklifay.kitsu.ui.screens.player.components.visualizerAccent
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow

private const val PREVIEW_DURATION_MS = 200_000L
private const val PROGRESS_LOOP_MS = 14_000
private const val PROGRESS_FROM = 0.12f
private const val PROGRESS_TO = 0.88f
private const val STILL_PROGRESS = 0.4f

/** The phone the miniatures are laid out for before they are shrunk to fit. */
private val PHONE_WIDTH = 360.dp
const val PHONE_ASPECT = 360f / 680f
const val MINI_PLAYER_ASPECT = 360f / 108f

/**
 * What every preview draws: the playing track with its colours and waveform when there is one, a
 * stand-in otherwise, so a style is judged on the music it will actually be seen with.
 */
@Immutable
class PreviewSubject(val track: Track, val artworkColors: ArtworkColors, val waveform: FloatArray)

/**
 * A track without artwork is shown with [R.drawable.preview_cover], and, when the colours follow
 * the artwork ([artworkColorsOn]), with that cover's colours, so a colour choice is never judged in grey.
 */
@Composable
fun rememberPreviewSubject(
    artworkColorsOn: Boolean,
    viewModel: PlayerViewModel = sharedPlayerViewModel(),
): PreviewSubject {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors by viewModel.artworkColors.collectAsStateWithLifecycle()
    val waveform by viewModel.waveformData.collectAsStateWithLifecycle()
    val title = stringResource(R.string.preview_track_title)
    val artist = stringResource(R.string.preview_track_artist)
    val packageName = LocalContext.current.packageName
    val standInCover = "android.resource://$packageName/${R.drawable.preview_cover}"
    val playing = state.currentTrack
    val track = remember(playing, title, artist, standInCover) {
        when {
            playing == null -> Track(
                title = title,
                artist = artist,
                duration = PREVIEW_DURATION_MS,
                filePath = "",
                fileName = "",
                fileSize = 0,
                artworkUri = standInCover,
            )

            playing.artworkUri == null -> playing.copy(artworkUri = standInCover)

            else -> playing
        }
    }
    val shownColors = if (track.artworkUri == standInCover && artworkColorsOn) STAND_IN_COLORS else colors
    val shownWaveform = waveform?.takeIf { it.isNotEmpty() } ?: SYNTHETIC_WAVEFORM
    return remember(track, shownColors, shownWaveform) { PreviewSubject(track, shownColors, shownWaveform) }
}

/** The colours [R.drawable.preview_cover] is painted in. */
private val STAND_IN_COLORS = ArtworkColors(
    primary = Color(0xFFFF8A65),
    onPrimary = Color.White,
    secondary = Color(0xFFB5306E),
    gradientStart = Color(0xFF2A1463),
    gradientEnd = Color(0xFF12092B),
    ambient = listOf(
        Color(0xFF2A1463),
        Color(0xFFB5306E),
        Color(0xFFFF8A4C),
        Color(0xFF1B0E3F),
        Color(0xFFFFB07A),
    ),
    isDefault = false,
)

/**
 * Lays [content] out as if on a [designWidth]-wide screen and draws it at whatever width it is
 * given, by lending it a smaller density: the real components, only smaller.
 */
@Composable
fun Miniature(designWidth: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(modifier = modifier) {
        val outer = LocalDensity.current
        val scale = if (constraints.hasBoundedWidth) maxWidth / designWidth else 1f
        CompositionLocalProvider(LocalDensity provides Density(outer.density * scale, outer.fontScale)) {
            Box(modifier = Modifier.fillMaxSize(), content = content)
        }
    }
}

/** With motion off no transition is created. */
@Composable
private fun rememberPreviewProgress(): State<Float> = if (currentMotion() == MotionLevel.OFF) {
    remember { mutableFloatStateOf(STILL_PROGRESS) }
} else {
    rememberInfiniteTransition(label = "preview_progress").animateFloat(
        initialValue = PROGRESS_FROM,
        targetValue = PROGRESS_TO,
        animationSpec = infiniteRepeatable(tween(PROGRESS_LOOP_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "preview_position",
    )
}

/** The player's backdrop as the player would draw it, over which a preview is placed. */
@Composable
fun PreviewStage(
    subject: PreviewSubject,
    appearance: AppearancePreferences,
    modifier: Modifier = Modifier,
    haze: HazeStyle? = appearance.hazeStyle,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier) {
        PlayerBackground(
            artworkUri = subject.track.artworkUri,
            artworkColors = subject.artworkColors,
            blurAmount = appearance.playerBlurAmount,
            brightness = appearance.playerBrightness,
            blurQuality = "low",
            haze = haze,
            isPlaying = true,
            stillAmbient = currentMotion() == MotionLevel.OFF,
            ambientPace = appearance.playerBackgroundSpeed / PERCENT,
        )
        content()
    }
}

/** The seek bar on its own, moving along by itself. The one place the preview's position is read. */
@Composable
fun PreviewSeekBar(
    subject: PreviewSubject,
    appearance: AppearancePreferences,
    modifier: Modifier = Modifier,
    style: String = appearance.progressBarStyle,
    waveformShape: String = appearance.waveformShape,
) {
    val progress by rememberPreviewProgress()
    val colors = progressColors(appearance.progressBarColor, subject.artworkColors, MaterialTheme.colorScheme.primary)
    PlayerProgressBar(
        positionMs = (progress * PREVIEW_DURATION_MS).toLong(),
        durationMs = PREVIEW_DURATION_MS,
        accentColor = colors.accent,
        onSeek = {},
        modifier = modifier,
        style = style,
        gradientStart = colors.gradientStart,
        gradientEnd = colors.gradientEnd,
        soundBarDensity = appearance.soundBarDensity,
        waveformShape = waveformShape,
        dotsDensity = appearance.dotsDensity,
        waveformData = subject.waveform,
    )
}

@Composable
fun ProgressStylePreview(
    subject: PreviewSubject,
    appearance: AppearancePreferences,
    modifier: Modifier = Modifier,
    style: String = appearance.progressBarStyle,
    waveformShape: String = appearance.waveformShape,
) {
    PreviewStage(subject, appearance, modifier) {
        PreviewSeekBar(
            subject = subject,
            appearance = appearance,
            style = style,
            waveformShape = waveformShape,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 16.dp),
        )
    }
}

/** The whole player shrunk to a phone: cover in [coverStyle], caption, seek bar and controls. */
@Composable
fun PlayerMiniature(
    subject: PreviewSubject,
    appearance: AppearancePreferences,
    modifier: Modifier = Modifier,
    coverStyle: String = appearance.coverStyle,
    haze: HazeStyle? = appearance.hazeStyle,
) {
    Miniature(designWidth = PHONE_WIDTH, modifier = modifier) {
        PreviewStage(subject, appearance, Modifier.fillMaxSize(), haze) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (coverStyle == "fullscreen") 0.dp else 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AlbumArtDisplay(
                    artworkUri = subject.track.artworkUri,
                    albumTitle = subject.track.album,
                    style = coverStyle,
                    cornerRadius = appearance.coverCornerRadius,
                    isPlaying = true,
                    trackId = subject.track.id,
                )
                Spacer(modifier = Modifier.height(24.dp))
                PlayerTrackInfo(
                    title = subject.track.title,
                    artist = artistLabel(subject.track.artist),
                    origin = null,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                PreviewSeekBar(
                    subject = subject,
                    appearance = appearance,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                PlayerControls(
                    isPlaying = true,
                    shuffleEnabled = false,
                    repeatMode = PlayerRepeatMode.OFF,
                    onPlayPause = {},
                    onPrevious = {},
                    onRestart = {},
                    onNext = {},
                    onSeekForward = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                )
            }
        }
    }
}

@Composable
fun MiniPlayerStylePreview(
    subject: PreviewSubject,
    style: String,
    modifier: Modifier = Modifier,
    visualizerSensitivity: Int = DEFAULT_SENSITIVITY,
) {
    val progress = rememberPreviewProgress()
    val audio = rememberSyntheticAudio(running = style == "visualizer")
    val state = remember(subject.track) {
        PlaybackState(
            playbackStatus = PlaybackStatus.PLAYING,
            currentTrack = subject.track,
            durationMs = PREVIEW_DURATION_MS,
        )
    }
    Miniature(designWidth = PHONE_WIDTH, modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            MiniPlayer(
                playbackState = state,
                positionMs = { (progress.value * PREVIEW_DURATION_MS).toLong() },
                artworkColors = subject.artworkColors,
                onExpandClick = {},
                onPlayPause = {},
                onNext = {},
                onPrevious = {},
                modifier = Modifier.padding(horizontal = 8.dp),
                style = style,
                visualizerSensitivity = visualizerSensitivity,
                visualizer = { accent, slotModifier ->
                    MiniVisualizer(
                        fftData = audio.fft,
                        accentColor = accent,
                        modifier = slotModifier,
                        sensitivity = visualizerSensitivity,
                    )
                },
            )
        }
    }
}

@Composable
fun VisualizerStylePreview(
    subject: PreviewSubject,
    appearance: AppearancePreferences,
    style: VisualizerStyle,
    modifier: Modifier = Modifier,
) {
    val audio = rememberSyntheticAudio(running = true)
    PreviewStage(subject, appearance, modifier) {
        AudioVisualizer(
            fftData = audio.fft,
            waveformData = { audio.wave.value },
            style = style,
            accentColor = visualizerAccent(
                appearance.visualizerColor,
                subject.artworkColors,
                MaterialTheme.colorScheme.primary,
                neutral = Color.White,
            ),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 12.dp),
            height = 64.dp,
            sensitivity = appearance.visualizerSensitivity,
            smoothness = appearance.visualizerSmoothness,
        )
    }
}

/** A library row at [coverSize], the one the size setting changes. */
@Composable
fun TrackRowPreview(
    subject: PreviewSubject,
    coverSize: Dp,
    appearance: AppearancePreferences,
    modifier: Modifier = Modifier,
) {
    TrackListItem(
        track = subject.track,
        onClick = {},
        modifier = modifier.fillMaxWidth(),
        showTrackNumber = appearance.showTrackNumbers,
        showDuration = appearance.showDuration,
        coverSize = coverSize,
    )
}

/** A synthetic spectrum and waveform that move like music, for previews that must not record. */
@Stable
class SyntheticAudio {
    val fft = MutableStateFlow(FloatArray(SYNTHETIC_BANDS))
    val wave: MutableState<FloatArray> = mutableStateOf(FloatArray(SYNTHETIC_WAVE_SAMPLES))

    fun step(seconds: Float) {
        fft.value = syntheticSpectrum(seconds, SYNTHETIC_BANDS)
        wave.value = syntheticWave(seconds, SYNTHETIC_WAVE_SAMPLES)
    }
}

/** Steps [SyntheticAudio] on the frame clock at most [STEPS_PER_SECOND] times, and not at all when still. */
@Composable
fun rememberSyntheticAudio(running: Boolean): SyntheticAudio {
    val audio = remember { SyntheticAudio() }
    val still = currentMotion() == MotionLevel.OFF
    LaunchedEffect(running, still) {
        var elapsed = STILL_SECONDS
        audio.step(elapsed)
        if (!running || still) return@LaunchedEffect
        var last = withFrameNanos { it }
        var pending = 0f
        while (true) {
            val now = withFrameNanos { it }
            pending += (now - last) / NANOS_PER_SECOND
            last = now
            if (pending >= 1f / STEPS_PER_SECOND) {
                elapsed += pending
                pending = 0f
                audio.step(elapsed)
            }
        }
    }
    return audio
}

/**
 * Band levels in 0..1 at [seconds]: a falling tilt like real music, a kick every half second in the
 * low bands and slow ripples above, so every visualiser style has something to show.
 */
internal fun syntheticSpectrum(seconds: Float, bands: Int): FloatArray {
    val beat = 1f - (seconds % BEAT_SECONDS) / BEAT_SECONDS
    return FloatArray(bands) { band ->
        val tilt = TILT_BASE * exp(-band / TILT_FALLOFF) + TILT_FLOOR
        val ripple = RIPPLE_MID + RIPPLE_DEPTH * sin(seconds * RIPPLE_SPEED + band * RIPPLE_SPREAD) *
            sin(seconds * SWAY_SPEED - band * SWAY_SPREAD)
        val kick = KICK_DEPTH * beat * beat * exp(-band / KICK_FALLOFF)
        (tilt * ripple + kick).coerceIn(0f, 1f)
    }
}

internal fun syntheticWave(seconds: Float, samples: Int): FloatArray = FloatArray(samples) { index ->
    val x = index.toFloat() / samples * 2f * PI.toFloat()
    val value = WAVE_LOW * sin(x * WAVE_LOW_CYCLES + seconds * WAVE_SPEED) +
        WAVE_HIGH * sin(x * WAVE_HIGH_CYCLES - seconds * WAVE_SPEED * 2f)
    value.coerceIn(-1f, 1f)
}

/** A seek-bar waveform with loud and quiet passages, for when the playing track has none decoded. */
private val SYNTHETIC_WAVEFORM = FloatArray(SYNTHETIC_WAVEFORM_BARS) { index ->
    val x = index.toFloat() / SYNTHETIC_WAVEFORM_BARS
    val passages = abs(sin(x * PASSAGE_RATE) * sin(x * PHRASE_RATE + 1f))
    (WAVEFORM_FLOOR + WAVEFORM_BODY * passages + WAVEFORM_GRAIN * abs(sin(x * GRAIN_RATE))).coerceIn(0f, 1f)
}

private const val PERCENT = 100f
private const val DEFAULT_SENSITIVITY = 70
private const val SYNTHETIC_BANDS = 32
private const val SYNTHETIC_WAVE_SAMPLES = 256
private const val STEPS_PER_SECOND = 30f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val STILL_SECONDS = 1.3f
private const val BEAT_SECONDS = 0.5f
private const val TILT_BASE = 0.55f
private const val TILT_FALLOFF = 10f
private const val TILT_FLOOR = 0.08f
private const val RIPPLE_MID = 0.7f
private const val RIPPLE_DEPTH = 0.3f
private const val RIPPLE_SPEED = 2.2f
private const val RIPPLE_SPREAD = 0.45f
private const val SWAY_SPEED = 1.3f
private const val SWAY_SPREAD = 0.2f
private const val KICK_DEPTH = 0.35f
private const val KICK_FALLOFF = 4f
private const val WAVE_LOW = 0.55f
private const val WAVE_HIGH = 0.25f
private const val WAVE_SPEED = 3f
private const val WAVE_LOW_CYCLES = 2f
private const val WAVE_HIGH_CYCLES = 7f
private const val SYNTHETIC_WAVEFORM_BARS = 160
private const val PASSAGE_RATE = 23f
private const val PHRASE_RATE = 5.3f
private const val GRAIN_RATE = 61f
private const val WAVEFORM_FLOOR = 0.3f
private const val WAVEFORM_BODY = 0.5f
private const val WAVEFORM_GRAIN = 0.2f
