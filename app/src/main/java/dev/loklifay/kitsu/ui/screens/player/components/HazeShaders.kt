package dev.loklifay.kitsu.ui.screens.player.components

/**
 * AGSL shared by the hazes: `hash` for dithering and `fbm`, a value noise of [octaves] each [lacunarity] times finer.
 * The fade is quintic and lattice values are exact integers below 2^24, or the warping turns cell borders into seams.
 */
internal fun hazeNoise(octaves: Int, lacunarity: Float): String = """
float hash(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

// The half-unit offset keeps exact multiples of 289 off the floor's edge even with an inexact division.
float wrap289(float x) {
    return x - 289.0 * floor((x + 0.5) / 289.0);
}

float permute289(float x) {
    return wrap289(wrap289((34.0 * x + 1.0) * x));
}

float lattice(float2 cell) {
    return permute289(permute289(wrap289(cell.x)) + wrap289(cell.y)) / 289.0;
}

float noise(float2 p) {
    float2 cell = floor(p);
    float2 f = p - cell;
    float2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(
        mix(lattice(cell), lattice(cell + float2(1.0, 0.0)), u.x),
        mix(lattice(cell + float2(0.0, 1.0)), lattice(cell + float2(1.0, 1.0)), u.x),
        u.y
    );
}

float fbm(float2 p) {
    float value = 0.0;
    float amplitude = 0.5;
    float2x2 turn = float2x2(0.8, -0.6, 0.6, 0.8);
    for (int i = 0; i < $octaves; i++) {
        value += amplitude * noise(p);
        p = turn * p * $lacunarity;
        amplitude *= 0.5;
    }
    return value;
}
"""

/** AGSL `softClamp(half3)`: 0..1 with rounded corners over [SOFT_CLAMP_KNEE]; a hard clamp leaves visible contours. */
internal val SOFT_CLAMP = """
half3 softClamp(half3 c) {
    half3 low = max($SOFT_CLAMP_KNEE - abs(c), 0.0);
    c = max(c, 0.0) + low * low / (4.0 * $SOFT_CLAMP_KNEE);
    half3 high = max($SOFT_CLAMP_KNEE - abs(c - 1.0), 0.0);
    return min(c, 1.0) - high * high / (4.0 * $SOFT_CLAMP_KNEE);
}
"""

private const val SOFT_CLAMP_KNEE = 0.06f

/**
 * AGSL for stretching a tiny texture over a screen: a cubic B-spline from four bilinear taps, which avoids texel kinks.
 * [fetch] reads one texel-space point, declared before the snippet; taps ease inward so mirroring never seams.
 */
internal fun smoothSampler(name: String, fetch: String): String = """
half3 $name(float2 uv, float size) {
    float reach = 0.5 - 2.0 / size;
    float2 fromCentre = (uv - 0.5) / reach;
    uv = 0.5 + (uv - 0.5) / sqrt(1.0 + fromCentre * fromCentre);
    float2 texel = uv * size - 0.5;
    float2 cell = floor(texel);
    float2 f = texel - cell;
    float2 f2 = f * f;
    float2 f3 = f2 * f;
    float2 w0 = (1.0 - 3.0 * f + 3.0 * f2 - f3) / 6.0;
    float2 w1 = (4.0 - 6.0 * f2 + 3.0 * f3) / 6.0;
    float2 w2 = (1.0 + 3.0 * f + 3.0 * f2 - 3.0 * f3) / 6.0;
    float2 w3 = f3 / 6.0;
    float2 g0 = w0 + w1;
    float2 g1 = w2 + w3;
    float2 h0 = cell - 0.5 + w1 / g0;
    float2 h1 = cell + 1.5 + w3 / g1;
    float3 top = g0.x * float3($fetch(float2(h0.x, h0.y))) + g1.x * float3($fetch(float2(h1.x, h0.y)));
    float3 bottom = g0.x * float3($fetch(float2(h0.x, h1.y))) + g1.x * float3($fetch(float2(h1.x, h1.y)));
    return half3(g0.y * top + g1.y * bottom);
}
"""

/** AGSL `$name(float2 texel)` blending `previous` and `current` by `artworkMix`; skips `previous` once faded. */
internal fun crossfadeFetch(name: String, previous: String, current: String): String = """
half3 $name(float2 texel) {
    half3 now = $current.eval(texel).rgb;
    if (artworkMix >= 1.0) {
        return now;
    }
    return mix($previous.eval(texel).rgb, now, artworkMix);
}
"""
