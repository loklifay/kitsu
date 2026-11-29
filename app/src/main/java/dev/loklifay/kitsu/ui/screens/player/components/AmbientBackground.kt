package dev.loklifay.kitsu.ui.screens.player.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.FrameSteps
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion
import kotlin.math.exp
import kotlin.random.Random

/** AGSL needs Android 13; below it the player keeps the blurred cover. */
val ambientBackgroundSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Soft blends the cover's colours; vivid moves the blurred cover itself; pulse swirls it to the beat. */
enum class HazeStyle { SOFT, VIVID, PULSE }

/** Null means the blurred cover; AOD has its own switch. */
val AppearancePreferences.hazeStyle: HazeStyle?
    get() = hazeStyleOf(playerBackgroundStyle)

/** Null for the blurred cover or where no haze can be drawn. */
fun hazeStyleOf(key: String): HazeStyle? = when (key) {
    "ambient" -> HazeStyle.SOFT
    "vivid" -> HazeStyle.VIVID
    "pulse" -> HazeStyle.PULSE
    else -> null
}.takeIf { ambientBackgroundSupported }

val AppearancePreferences.drawsAmbientBackground: Boolean
    get() = hazeStyle != null

@Composable
@ReadOnlyComposable
fun ambientBackgroundStill(energySaving: Boolean): Boolean = currentMotion() == MotionLevel.OFF || energySaving

/** Five soft blobs of the artwork's colours drift on their own orbits inside a space bent by a noise field. */
private val AMBIENT_SHADER = """
uniform float2 resolution;
uniform float time;
uniform float glow;
layout(color) uniform half4 color0;
layout(color) uniform half4 color1;
layout(color) uniform half4 color2;
layout(color) uniform half4 color3;
layout(color) uniform half4 color4;

${hazeNoise(octaves = 4, lacunarity = 2.02f)}
float2 orbit(float seed, float t) {
    return float2(
        0.5 + 0.42 * sin(t * (0.21 + 0.05 * seed) + seed * 1.7),
        0.5 + 0.44 * cos(t * (0.17 + 0.04 * seed) + seed * 2.9)
    );
}

float influence(float2 position, float2 center, float aspect) {
    float2 delta = (position - center) * float2(aspect, 1.0);
    float distanceSquared = dot(delta, delta);
    return 1.0 / (distanceSquared * distanceSquared + 0.002);
}

half4 main(float2 coord) {
    float2 uv = coord / resolution;
    float aspect = resolution.x / resolution.y;
    float t = time * 0.6;

    float2 p = float2(uv.x * aspect, uv.y) * 1.8;
    float2 warp = float2(
        fbm(p + float2(0.0, t * 0.12)),
        fbm(p + float2(5.2, 1.3) - t * 0.10)
    );
    float2 curl = float2(
        fbm(p + 2.2 * warp + float2(1.7, 9.2) + t * 0.07),
        fbm(p + 2.2 * warp + float2(8.3, 2.8) - t * 0.06)
    );
    float2 flowed = uv + (curl - 0.5) * 0.7;

    float w0 = influence(flowed, orbit(0.0, t), aspect);
    float w1 = influence(flowed, orbit(1.0, t), aspect);
    float w2 = influence(flowed, orbit(2.0, t), aspect);
    float w3 = influence(flowed, orbit(3.0, t), aspect);
    float w4 = influence(flowed, orbit(4.0, t), aspect);
    half3 color = (color0.rgb * w0 + color1.rgb * w1 + color2.rgb * w2 + color3.rgb * w3 + color4.rgb * w4)
        / (w0 + w1 + w2 + w3 + w4);

    color *= 1.0 + 0.18 * glow;
    // Dither: a slow gradient over a whole screen bands visibly in 8 bits.
    color += (hash(coord) - 0.5) / 255.0;
    return half4(color, 1.0);
}
"""

internal data class AmbientMotion(val time: Float, val speed: Float = 0f, val glow: Float = 0f) {
    val settled: Boolean get() = speed < SETTLED && glow < SETTLED
}

/** Speed and glow ease exponentially towards their targets, independent of frame rate; time integrates the speed. */
internal fun AmbientMotion.advance(
    seconds: Float,
    playing: Boolean,
    bass: Float,
    pace: Float = 1f,
    speedup: Float = BASS_SPEEDUP,
): AmbientMotion {
    val energy = if (playing) bass.coerceIn(0f, 1f) else 0f
    val nextGlow = ease(glow, energy, seconds, if (energy > glow) GLOW_RISE_SECONDS else GLOW_FALL_SECONDS)
    val targetSpeed = if (playing) pace * (1f + nextGlow * speedup) else 0f
    val blend = 1f - exp(-seconds / SPEED_EASE_SECONDS)
    // The exact integral of the eased speed over the step; the end speed times the step overshoots.
    val travelled = targetSpeed * seconds + (speed - targetSpeed) * SPEED_EASE_SECONDS * blend
    return AmbientMotion(
        time = time + travelled,
        speed = speed + (targetSpeed - speed) * blend,
        glow = nextGlow,
    )
}

private fun ease(current: Float, target: Float, seconds: Float, timeConstant: Float): Float =
    current + (target - current) * (1f - exp(-seconds / timeConstant))

private const val SETTLED = 0.005f
private const val GLOW_RISE_SECONDS = 0.08f
private const val GLOW_FALL_SECONDS = 0.45f
private const val SPEED_EASE_SECONDS = 0.35f
internal const val BASS_SPEEDUP = 1.5f

/** About 30 steps a second; more is invisible and costs GPU. Just under 1/30 s so two 60 Hz frames always reach it. */
private const val FRAME_INTERVAL_SECONDS = 0.03f

/** A longer gap is a stall, not elapsed flow, and is not stepped over whole. */
private const val MAX_STEP_SECONDS = 0.1f

private val COLOR_UNIFORMS = List(ArtworkColors.AMBIENT_COLOR_COUNT) { "color$it" }

private const val NANOS_PER_SECOND = 1e9f
private const val SEED_TIME_RANGE = 100f
private const val COLOR_FADE_MS = 1200

/** Shared by both hazes: stepped about 30 times a second while playing, not ticking once settled or [still]. */
@Composable
internal fun rememberAmbientMotion(
    isPlaying: Boolean,
    still: Boolean,
    bassLevel: (() -> Float)?,
    pace: Float,
    speedup: Float = BASS_SPEEDUP,
): State<AmbientMotion> {
    val motion = remember { mutableStateOf(AmbientMotion(time = Random.nextFloat() * SEED_TIME_RANGE)) }

    LaunchedEffect(isPlaying, still, bassLevel, pace, speedup) {
        if (still) {
            motion.value = motion.value.copy(speed = 0f, glow = 0f)
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        var pending = 0f
        // Once paused and settled no frame is requested at all.
        while (isPlaying || !motion.value.settled) {
            // Written inside the frame callback: written after it returns, it reaches the next vsync and misses
            // the frame the other perpetual animations share.
            withFrameNanos { now ->
                pending += (now - last) / NANOS_PER_SECOND
                last = now
                if (pending >= FRAME_INTERVAL_SECONDS && FrameSteps.isStep(now)) {
                    motion.value = motion.value.advance(
                        seconds = pending.coerceAtMost(MAX_STEP_SECONDS),
                        playing = isPlaying,
                        bass = bassLevel?.invoke() ?: 0f,
                        pace = pace,
                        speedup = speedup,
                    )
                    pending = 0f
                }
            }
        }
    }
    return motion
}

/** [colors] holds exactly [ArtworkColors.AMBIENT_COLOR_COUNT] colours; [still] freezes one frame. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun AmbientHaze(
    colors: List<Color>,
    isPlaying: Boolean,
    still: Boolean,
    bassLevel: (() -> Float)?,
    modifier: Modifier = Modifier,
    pace: Float = 1f,
) {
    val motion by rememberAmbientMotion(isPlaying, still, bassLevel, pace)
    SoftHaze(colors, { motion }, modifier)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun SoftHaze(colors: List<Color>, motion: () -> AmbientMotion, modifier: Modifier = Modifier) {
    val shader = remember { RuntimeShader(AMBIENT_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }
    val blended = List(ArtworkColors.AMBIENT_COLOR_COUNT) { index ->
        animateColorAsState(colors[index], tween(COLOR_FADE_MS), label = "ambient_color")
    }
    HazeCanvas(modifier) {
        val now = motion()
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", now.time)
        shader.setFloatUniform("glow", now.glow)
        blended.forEachIndexed { index, color -> shader.setColorUniform(COLOR_UNIFORMS[index], color.value.toArgb()) }
        drawRect(brush)
    }
}
