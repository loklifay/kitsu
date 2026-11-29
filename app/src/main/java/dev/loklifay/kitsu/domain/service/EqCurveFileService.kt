package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.EqCurve
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.clamped
import dev.loklifay.kitsu.domain.model.decodeEqCurve
import dev.loklifay.kitsu.domain.model.encodeEqCurve
import dev.loklifay.kitsu.domain.model.parseAutoEqParametric
import dev.loklifay.kitsu.util.displayNameOf
import dev.loklifay.kitsu.util.readCapped
import dev.loklifay.kitsu.util.requireOutputStream
import dev.loklifay.kitsu.util.userFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a loaded file turned out to be: the whole sound, or only an equalizer correction. */
sealed interface ImportedCurve {
    val name: String

    data class Kitsu(val curve: EqCurve) : ImportedCurve {
        override val name: String get() = curve.name
    }

    /** An AutoEQ `ParametricEQ.txt` says nothing about channels, so it replaces only the bands. */
    data class AutoEq(val bands: List<ParametricBand>, override val name: String) : ImportedCurve
}

/**
 * Writes and reads one curve as a standalone file, so a headphone setting can be handed to someone else.
 * Separate from the `.ks` backup, which holds the whole app and is written for this device.
 */
@Singleton
class EqCurveFileService @Inject constructor(@param:ApplicationContext private val context: Context) {

    suspend fun export(uri: Uri, curve: EqCurve): Boolean = userFile(TAG, "Curve export") {
        context.contentResolver.requireOutputStream(uri).use { it.write(encodeEqCurve(curve).toByteArray()) }
    } != null

    /** Null when the file cannot be read or is neither a curve nor an AutoEQ correction. */
    suspend fun import(uri: Uri): ImportedCurve? {
        val text = userFile(TAG, "Curve import") {
            context.contentResolver.openInputStream(uri)?.use { it.readCapped(MAX_CURVE_BYTES).decodeToString() }
        } ?: return null
        decodeEqCurve(text)?.let { return ImportedCurve.Kitsu(it.playable()) }
        return parseAutoEqParametric(text)?.let { bands ->
            ImportedCurve.AutoEq(bands.map(ParametricBand::clamped), autoEqName(uri))
        }
    }

    /** AutoEQ names its files `<model> ParametricEQ.txt`, so the model is the name. */
    private suspend fun autoEqName(uri: Uri): String = withContext(Dispatchers.IO) {
        context.displayNameOf(uri).orEmpty().substringBeforeLast('.').removeSuffix(AUTOEQ_SUFFIX).trim()
    }

    private companion object {
        const val TAG = "EqCurveFile"
        const val AUTOEQ_SUFFIX = "ParametricEQ"

        /** A curve is a few hundred bytes and an AutoEQ file a few kilobytes; anything far past is not one. */
        const val MAX_CURVE_BYTES = 256L * 1024
    }
}

/**
 * A curve from a file, made one the equalizer can play and edit: exactly ten graphic levels (derived
 * from the parametric bands when the file has none) and every number inside its range.
 */
internal fun EqCurve.playable(): EqCurve {
    val bands = parametricBands.map(ParametricBand::clamped)
    val levels = if (bandLevels.isEmpty() && bands.isNotEmpty()) EqualizerManager.graphicLevelsOf(bands) else bandLevels
    return copy(
        eqMode = eqMode.takeIf { it == AudioEffectsService.EQ_MODE_PARAMETRIC } ?: AudioEffectsService.EQ_MODE_GRAPHIC,
        bandLevels = EqualizerManager.tenBandLevels(levels),
        parametricBands = bands,
    )
}
