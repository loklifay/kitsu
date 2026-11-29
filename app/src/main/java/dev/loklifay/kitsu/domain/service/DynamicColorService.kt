package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.util.KeyedMutex
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Palette colours of a cover, cached by artwork URI. */
@Singleton
class DynamicColorService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val imageLoader: ImageLoader,
) {
    private val cache = object : android.util.LruCache<String, ArtworkColors>(MAX_CACHE_SIZE) {}
    private val extracting = KeyedMutex<String>()

    suspend fun extractColors(artworkUri: String?): ArtworkColors {
        if (artworkUri == null) return ArtworkColors.DEFAULT

        cache.get(artworkUri)?.let { return it }

        // Several screens ask for the same cover at once; the first decodes it, the rest read the cache.
        return extracting.withLock(artworkUri) { cache.get(artworkUri) ?: extract(artworkUri) }
    }

    private suspend fun extract(artworkUri: String): ArtworkColors {
        // Quantising the pixels is CPU work.
        return withContext(Dispatchers.Default) {
            @Suppress("TooGenericExceptionCaught") // a cover Coil or Palette cannot read just keeps the default colours
            try {
                val bitmap = loadBitmap(artworkUri) ?: return@withContext ArtworkColors.DEFAULT
                val palette = Palette.from(bitmap).generate()
                val colors = buildArtworkColors(palette)
                cache.put(artworkUri, colors)
                colors
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.i(TAG, "No colours from $artworkUri: ${e.message}")
                ArtworkColors.DEFAULT
            }
        }
    }

    private suspend fun loadBitmap(uriString: String): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(uriString)
            .size(Size(PALETTE_BITMAP_SIZE, PALETTE_BITMAP_SIZE))
            .allowHardware(false)
            .build()
        return imageLoader.execute(request).image?.toBitmap()
    }

    private fun buildArtworkColors(palette: Palette): ArtworkColors {
        val vibrant = palette.vibrantSwatch
        val darkVibrant = palette.darkVibrantSwatch
        val lightVibrant = palette.lightVibrantSwatch
        val muted = palette.mutedSwatch
        val darkMuted = palette.darkMutedSwatch
        val dominant = palette.dominantSwatch

        val primarySwatch = vibrant ?: muted ?: dominant
        val primary = primarySwatch?.rgb?.let { Color(it) } ?: ArtworkColors.DEFAULT.primary

        val gradientStart = (darkVibrant ?: darkMuted ?: dominant)
            ?.rgb?.let { Color(it) } ?: ArtworkColors.DEFAULT.gradientStart
        val gradientEnd = (darkMuted ?: darkVibrant ?: dominant)
            ?.rgb?.let { Color(it) } ?: ArtworkColors.DEFAULT.gradientEnd

        val onPrimary = primarySwatch?.titleTextColor?.let { Color(it) } ?: Color.White

        val secondary = (lightVibrant ?: vibrant ?: muted)
            ?.rgb?.let { Color(it) } ?: primary.copy(alpha = 0.7f)

        return ArtworkColors(
            primary = primary,
            onPrimary = onPrimary,
            secondary = secondary,
            gradientStart = gradientStart,
            gradientEnd = gradientEnd,
            ambient = ambientColors(palette.swatches.map { AmbientSwatch(it.rgb, it.population) }),
            isDefault = false,
        )
    }

    companion object {
        private const val TAG = "DynamicColorService"
        private const val MAX_CACHE_SIZE = 30

        /** Palette downscales anything larger to 112x112 itself. */
        private const val PALETTE_BITMAP_SIZE = 112
    }
}

data class ArtworkColors(
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    /** Exactly [AMBIENT_COLOR_COUNT] colours the ambient player background blends. */
    val ambient: List<Color> = DEFAULT_AMBIENT,
    val isDefault: Boolean = true,
) {
    companion object {
        const val AMBIENT_COLOR_COUNT = 5

        private val DEFAULT_AMBIENT = listOf(
            Color(0xFF5A5A5A),
            Color(0xFF2A2A2A),
            Color(0xFF808080),
            Color(0xFF3A3A3A),
            Color(0xFF6A6A6A),
        )

        val DEFAULT = ArtworkColors(
            primary = Color(0xFFBBBBBB),
            onPrimary = Color.White,
            secondary = Color(0xFF888888),
            gradientStart = Color(0xFF1A1A1A),
            gradientEnd = Color(0xFF0D0D0D),
        )
    }
}

internal data class AmbientSwatch(val rgb: Int, val population: Int)

/** Squared RGB distance below which two swatches read as the same colour in the blend. */
private const val AMBIENT_MIN_DISTANCE_SQUARED = 40 * 40

/**
 * The most common colours of the artwork, skipping near-duplicates, padded by repetition to
 * [ArtworkColors.AMBIENT_COLOR_COUNT] because the shader takes a fixed number of them.
 */
internal fun ambientColors(swatches: List<AmbientSwatch>): List<Color> {
    val picked = mutableListOf<Int>()
    for (swatch in swatches.sortedByDescending { it.population }) {
        if (picked.size == ArtworkColors.AMBIENT_COLOR_COUNT) break
        if (picked.none { rgbDistanceSquared(it, swatch.rgb) < AMBIENT_MIN_DISTANCE_SQUARED }) picked += swatch.rgb
    }
    if (picked.isEmpty()) return ArtworkColors.DEFAULT.ambient
    return List(ArtworkColors.AMBIENT_COLOR_COUNT) { Color(picked[it % picked.size]) }
}

@Suppress("MagicNumber") // channel shifts of a packed ARGB int
private fun rgbDistanceSquared(first: Int, second: Int): Int {
    val red = (first shr 16 and 0xFF) - (second shr 16 and 0xFF)
    val green = (first shr 8 and 0xFF) - (second shr 8 and 0xFF)
    val blue = (first and 0xFF) - (second and 0xFF)
    return red * red + green * green + blue * blue
}
