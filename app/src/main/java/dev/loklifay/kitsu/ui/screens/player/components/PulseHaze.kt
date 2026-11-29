package dev.loklifay.kitsu.ui.screens.player.components

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import dev.loklifay.kitsu.util.KitsuLog

/** A sharper and a washed-out copy of the cover dragged through two rounds of domain warping. */
private val PULSE_SHADER = """
uniform float2 resolution;
uniform float time;
uniform float glow;
uniform float artworkMix;
uniform shader previousDetail;
uniform shader currentDetail;
uniform shader previousWash;
uniform shader currentWash;
${hazeNoise(octaves = 3, lacunarity = 2.03f)}
$SOFT_CLAMP
${crossfadeFetch("detailTexel", previous = "previousDetail", current = "currentDetail")}
${crossfadeFetch("washTexel", previous = "previousWash", current = "currentWash")}
${smoothSampler("detailSmooth", "detailTexel")}
${smoothSampler("washSmooth", "washTexel")}
half3 detail(float2 uv) {
    return detailSmooth(uv, $DETAIL_SIZE.0);
}

half3 wash(float2 uv) {
    return washSmooth(uv, $WASH_SIZE.0);
}

half4 main(float2 coord) {
    float2 uv = coord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);
    float t = time * 0.12;

    float2 q = float2(fbm(p * 1.4 + float2(0.0, t)), fbm(p * 1.4 + float2(5.2, -0.8 * t)));
    float2 r = float2(
        fbm(p * 1.8 + 3.0 * q + float2(1.7 + 0.6 * t, 9.2)),
        fbm(p * 1.8 + 3.0 * q + float2(8.3, 2.8 - 0.5 * t))
    );

    float angle = 0.35 * t;
    float c = cos(angle);
    float s = sin(angle);
    float2 turned = float2(c * p.x - s * p.y, s * p.x + c * p.y);
    half3 shapes = detail(turned * 0.55 + (r - 0.5) * 0.5 + 0.5);
    half3 base = wash(p * 0.35 + (q - 0.5) * 0.3 + 0.5);

    half mask = smoothstep(0.3, 0.7, r.x);
    half3 color = mix(base, shapes, 0.5 + 0.4 * mask);
    half luminance = dot(color, half3(0.299, 0.587, 0.114));
    color = luminance + (color - luminance) * 1.4;

    half vignette = 1.0 - 0.4 * dot(p, p);
    color *= (0.8 + 0.4 * glow) * vignette;
    color += 0.12 * glow * mask * shapes;
    color = softClamp(color);
    // Dither: a slow gradient over a whole screen bands visibly in 8 bits.
    color += (hash(coord) - 0.5) / 255.0;
    return half4(color, 1.0);
}
"""

/** Side of the sharper copy; the washed-out one is a quarter of it. */
private const val DETAIL_SIZE = 64
private const val DETAIL_BLUR_PASSES = 1
private const val WASH_SIZE = 16
private const val WASH_BLUR_PASSES = 3
private const val ARTWORK_FADE_MS = 900

/** A full hit triples the flow. */
private const val PULSE_SPEEDUP = 2f

private class PulseLayers(val detail: Bitmap, val wash: Bitmap)

/** [fallbackColors] is what the soft haze draws without a cover; see [AmbientHaze] for [still], [bassLevel], [pace]. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun PulseHaze(
    artworkUri: String?,
    fallbackColors: List<Color>,
    isPlaying: Boolean,
    still: Boolean,
    bassLevel: (() -> Float)?,
    modifier: Modifier = Modifier,
    pace: Float = 1f,
) {
    val context = LocalContext.current
    val motionState = rememberAmbientMotion(isPlaying, still, bassLevel, pace, PULSE_SPEEDUP)
    val shader = remember { compilePulseShader() }
    // Both copies come from one decode, so a track change never pairs two tracks' covers.
    val layers = rememberHazeCover(artworkUri) { uri ->
        loadHazeCover(context, uri, DETAIL_SIZE)?.let { cover ->
            PulseLayers(
                detail = cover.toHazeTexture(DETAIL_SIZE, DETAIL_BLUR_PASSES),
                wash = cover.toHazeTexture(WASH_SIZE, WASH_BLUR_PASSES),
            )
        }
    }
    val motion = remember(motionState) { { motionState.value } }
    val cover = if (shader == null) HazeCover.Missing else layers
    CoverOverSoftHaze(cover, fallbackColors, motion, modifier) { shown, coverModifier ->
        if (shader != null) PulseCanvas(shader, shown, motion, coverModifier)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun PulseCanvas(
    shader: RuntimeShader,
    layers: PulseLayers,
    motion: () -> AmbientMotion,
    modifier: Modifier = Modifier,
) {
    val brush = remember(shader) { ShaderBrush(shader) }
    val crossfade = rememberHazeCrossfade(layers, ARTWORK_FADE_MS)
    val previousDetail = remember(crossfade.previous) { crossfade.previous.detail.toTextureShader() }
    val previousWash = remember(crossfade.previous) { crossfade.previous.wash.toTextureShader() }
    val currentDetail = remember(crossfade.current) { crossfade.current.detail.toTextureShader() }
    val currentWash = remember(crossfade.current) { crossfade.current.wash.toTextureShader() }
    HazeCanvas(modifier) {
        val now = motion()
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", now.time)
        shader.setFloatUniform("glow", now.glow)
        shader.setFloatUniform("artworkMix", crossfade.mix)
        shader.setInputShader("previousDetail", previousDetail)
        shader.setInputShader("currentDetail", currentDetail)
        shader.setInputShader("previousWash", previousWash)
        shader.setInputShader("currentWash", currentWash)
        drawRect(brush)
    }
}

/** AGSL is compiled by the device's own Skia, so a refused shader must cost only the look. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun compilePulseShader(): RuntimeShader? = try {
    RuntimeShader(PULSE_SHADER)
} catch (e: IllegalArgumentException) {
    KitsuLog.e("PulseHaze", "The pulsing haze shader did not compile", e)
    null
}
