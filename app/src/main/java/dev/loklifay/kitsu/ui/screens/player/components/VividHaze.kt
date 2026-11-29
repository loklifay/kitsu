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

/** Three blurred cover copies at different scales drift over a noise-bent plane; the most colourful wins. */
private val VIVID_SHADER = """
uniform float2 resolution;
uniform float time;
uniform float glow;
uniform float artworkMix;
uniform shader previous;
uniform shader current;
${hazeNoise(octaves = 3, lacunarity = 2.02f)}
$SOFT_CLAMP
${crossfadeFetch("artTexel", previous = "previous", current = "current")}
${smoothSampler("artSmooth", "artTexel")}
half3 art(float2 uv) {
    return artSmooth(uv, $TEXTURE_SIZE.0);
}

void addLayer(float2 p, float scale, float speed, float phase, float2 offset, half weight,
           inout half3 sum, inout half total) {
    float angle = time * speed + phase;
    float c = cos(angle);
    float s = sin(angle);
    float2 uv = float2(c * p.x - s * p.y, s * p.x + c * p.y) / scale + offset + 0.5;
    half3 sampled = art(uv);
    half chroma = max(sampled.r, max(sampled.g, sampled.b)) - min(sampled.r, min(sampled.g, sampled.b));
    half w = weight * (chroma + 0.08) * (chroma + 0.08);
    sum += sampled * w;
    total += w;
}

half4 main(float2 coord) {
    float2 uv = coord / resolution;
    float aspect = resolution.x / resolution.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);
    float2 warp = float2(
        fbm(p * 1.6 + float2(time * 0.05, -time * 0.04)),
        fbm(p * 1.6 + float2(5.2 - time * 0.04, 1.3 + time * 0.05))
    ) - 0.5;
    p += warp * 0.35;

    half3 sum = half3(0.0);
    half total = 0.0;
    addLayer(p, 0.9, 0.035, 0.0, float2(0.0, 0.0), 0.5, sum, total);
    addLayer(p, 1.5, -0.05, 2.1, float2(0.18, -0.12), 0.3, sum, total);
    addLayer(p, 2.2, 0.07, 4.2, float2(-0.15, 0.2), 0.2, sum, total);
    half3 color = sum / max(total, 0.0001);

    half luminance = dot(color, half3(0.299, 0.587, 0.114));
    color = luminance + (color - luminance) * 1.45;
    color = softClamp((color - 0.5) * 1.15 + 0.5);
    color += 0.06 * (1.0 - color);
    color = softClamp(color * (1.0 + 0.15 * glow));
    // Dither: a slow gradient over a whole screen bands visibly in 8 bits.
    color += (hash(coord) - 0.5) / 255.0;
    return half4(color, 1.0);
}
"""

private const val TEXTURE_SIZE = 48
private const val TEXTURE_BLUR_PASSES = 3
private const val ARTWORK_FADE_MS = 1_200

/** [fallbackColors] is what the soft haze draws without a cover; see [AmbientHaze] for [still], [bassLevel], [pace]. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun VividHaze(
    artworkUri: String?,
    fallbackColors: List<Color>,
    isPlaying: Boolean,
    still: Boolean,
    bassLevel: (() -> Float)?,
    modifier: Modifier = Modifier,
    pace: Float = 1f,
) {
    val context = LocalContext.current
    val motionState = rememberAmbientMotion(isPlaying, still, bassLevel, pace)
    val shader = remember { compileVividShader() }
    val texture = rememberHazeCover(artworkUri) { uri ->
        loadHazeCover(context, uri, TEXTURE_SIZE)?.toHazeTexture(TEXTURE_SIZE, TEXTURE_BLUR_PASSES)
    }
    val motion = remember(motionState) { { motionState.value } }
    val cover = if (shader == null) HazeCover.Missing else texture
    CoverOverSoftHaze(cover, fallbackColors, motion, modifier) { shown, coverModifier ->
        if (shader != null) VividCanvas(shader, shown, motion, coverModifier)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun VividCanvas(
    shader: RuntimeShader,
    texture: Bitmap,
    motion: () -> AmbientMotion,
    modifier: Modifier = Modifier,
) {
    val brush = remember(shader) { ShaderBrush(shader) }
    val crossfade = rememberHazeCrossfade(texture, ARTWORK_FADE_MS)
    val previousShader = remember(crossfade.previous) { crossfade.previous.toTextureShader() }
    val currentShader = remember(crossfade.current) { crossfade.current.toTextureShader() }
    HazeCanvas(modifier) {
        val now = motion()
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", now.time)
        shader.setFloatUniform("glow", now.glow)
        shader.setFloatUniform("artworkMix", crossfade.mix)
        shader.setInputShader("previous", previousShader)
        shader.setInputShader("current", currentShader)
        drawRect(brush)
    }
}

/** AGSL is compiled by the device's own Skia, so a refused shader must cost only the look. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun compileVividShader(): RuntimeShader? = try {
    RuntimeShader(VIVID_SHADER)
} catch (e: IllegalArgumentException) {
    KitsuLog.e(TAG, "The vivid haze shader did not compile", e)
    null
}

private const val TAG = "VividHaze"
