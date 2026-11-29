package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.logSpacedFrequencies
import dev.loklifay.kitsu.domain.model.responseCurveDb
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** The parametric equalizer; the chips are the selector TalkBack reads, so the graph has no touch semantics. */
@Composable
fun ParametricEqEditor(
    bands: List<ParametricBand>,
    selectedIndex: Int,
    onSelectBand: (Int) -> Unit,
    onBandChange: (Int, (ParametricBand) -> ParametricBand) -> Unit,
    onAddBand: () -> Unit,
    onRemoveBand: (Int) -> Unit,
    onResetBands: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
) {
    Column(modifier = modifier) {
        caption?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        ResponseCurve(bands = bands, selectedIndex = selectedIndex, onSelectBand = onSelectBand)

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(bands.size) { index ->
                KitsuChip(
                    label = frequencyLabel(bands[index].frequencyHz),
                    selected = index == selectedIndex,
                    onClick = { onSelectBand(index) },
                    role = Role.RadioButton,
                )
            }
        }

        val band = bands.getOrNull(selectedIndex)
        if (band != null) {
            BandControls(band = band, onChange = { onBandChange(selectedIndex, it) })
        }

        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KitsuChip(
                label = stringResource(R.string.eq_band_add),
                selected = false,
                onClick = onAddBand,
                icon = Lucide.drawable.lucide_ic_plus,
                role = Role.Button,
            )
            KitsuChip(
                label = stringResource(R.string.eq_band_remove),
                selected = false,
                onClick = { onRemoveBand(selectedIndex) },
                icon = Lucide.drawable.lucide_ic_trash_2,
                enabled = band != null && bands.size > 1,
                role = Role.Button,
            )
            KitsuChip(
                label = stringResource(R.string.eq_bands_reset),
                selected = false,
                onClick = onResetBands,
                icon = Lucide.drawable.lucide_ic_rotate_ccw,
                role = Role.Button,
            )
        }
    }
}

@Composable
private fun BandControls(band: ParametricBand, onChange: ((ParametricBand) -> ParametricBand) -> Unit) {
    SingleChoiceSettingsTile(
        title = stringResource(R.string.eq_band_shape),
        selectedKey = band.shape.name,
        options = BandShape.entries.map { it.name to shapeLabel(it) },
        onSelect = { name -> onChange { it.copy(shape = BandShape.valueOf(name)) } },
    )
    SliderSettingsTile(
        title = stringResource(R.string.eq_band_frequency),
        value = frequencyToAxis(band.frequencyHz),
        onValueChange = { value -> onChange { it.copy(frequencyHz = axisToFrequency(value)) } },
        valueRange = 0f..1f,
        valueLabel = { frequencyLabel(axisToFrequency(it)) },
    )
    SliderSettingsTile(
        title = stringResource(R.string.eq_band_gain),
        value = band.gainMb.toFloat(),
        onValueChange = { value -> onChange { it.copy(gainMb = value.roundToInt()) } },
        valueRange = ParametricBand.MIN_GAIN_MB.toFloat()..ParametricBand.MAX_GAIN_MB.toFloat(),
        valueLabel = { gainLabel(it.roundToInt()) },
    )
    SliderSettingsTile(
        title = stringResource(R.string.eq_band_q),
        value = band.q,
        onValueChange = { value -> onChange { it.copy(q = value) } },
        valueRange = ParametricBand.MIN_Q..ParametricBand.MAX_Q,
        valueLabel = { Locale.US.let { locale -> String.format(locale, "%.2f", it) } },
    )
}

/** The summed band response on a log axis, drawn for one nominal sample rate; other rates differ only off the axis. */
@Composable
private fun ResponseCurve(bands: List<ParametricBand>, selectedIndex: Int, onSelectBand: (Int) -> Unit) {
    val curveColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = GRID_ALPHA)
    val markerColor = MaterialTheme.colorScheme.secondary
    val description = stringResource(R.string.eq_response_curve)
    val markerRadius = with(LocalDensity.current) { MARKER_RADIUS.toPx() }

    val frequencies = remember { logSpacedFrequencies(CURVE_POINTS, AXIS_MIN_HZ, AXIS_MAX_HZ) }
    val response = remember(bands) { bands.responseCurveDb(frequencies, CURVE_SAMPLE_RATE) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CURVE_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .pointerInput(bands) {
                detectTapGestures { offset -> nearestBand(bands, offset.x / size.width)?.let(onSelectBand) }
            }
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val middle = size.height / 2
        for (line in GRID_HZ) {
            val x = frequencyToAxis(line) * size.width
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = GRID_STROKE)
        }
        drawLine(gridColor, Offset(0f, middle), Offset(size.width, middle), strokeWidth = GRID_STROKE)

        val path = Path()
        response.forEachIndexed { index, db ->
            val x = index.toFloat() / (response.size - 1) * size.width
            val y = middle - (db / AXIS_DB).toFloat() * middle
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, curveColor, style = Stroke(width = CURVE_STROKE))

        bands.forEachIndexed { index, band ->
            val selected = index == selectedIndex
            drawCircle(
                color = if (selected) markerColor else curveColor,
                radius = if (selected) markerRadius else markerRadius * UNSELECTED_MARKER_SCALE,
                center = Offset(
                    x = frequencyToAxis(band.frequencyHz) * size.width,
                    y = middle - (band.gainMb / MILLIBEL_PER_DB / AXIS_DB).toFloat() * middle,
                ),
            )
        }
    }
}

/** Which band a tap at [fraction] of the width belongs to, by frequency alone. */
private fun nearestBand(bands: List<ParametricBand>, fraction: Float): Int? = bands.indices.minByOrNull {
    abs(frequencyToAxis(bands[it].frequencyHz) - fraction)
}

/** The frequency axis is logarithmic, so both the graph and the slider carry 0…1, not hertz. */
private fun frequencyToAxis(hz: Int): Float =
    (ln(hz.toDouble() / AXIS_MIN_HZ) / AXIS_DECADES).toFloat().coerceIn(0f, 1f)

private fun axisToFrequency(fraction: Float): Int =
    (AXIS_MIN_HZ * exp(AXIS_DECADES * fraction.coerceIn(0f, 1f))).roundToInt()

@Composable
private fun shapeLabel(shape: BandShape): String = stringResource(
    when (shape) {
        BandShape.PEAKING -> R.string.eq_band_shape_peaking
        BandShape.LOW_SHELF -> R.string.eq_band_shape_low_shelf
        BandShape.HIGH_SHELF -> R.string.eq_band_shape_high_shelf
    },
)

private fun frequencyLabel(hz: Int) =
    if (hz >= HZ_PER_KHZ) "${(hz / HZ_PER_KHZ.toFloat()).roundToInt()} kHz" else "$hz Hz"

private fun gainLabel(levelMb: Int): String {
    val db = (levelMb / MILLIBEL_PER_DB).roundToInt()
    return if (db > 0) "+$db dB" else "$db dB"
}

private const val AXIS_MIN_HZ = 20
private const val AXIS_MAX_HZ = 20_000
private const val AXIS_DB = 15.0
private const val CURVE_POINTS = 160
private const val CURVE_SAMPLE_RATE = 48_000
private const val CURVE_STROKE = 4f
private const val GRID_STROKE = 1f
private const val GRID_ALPHA = 0.3f
private const val UNSELECTED_MARKER_SCALE = 0.6f
private const val MILLIBEL_PER_DB = 100.0
private const val HZ_PER_KHZ = 1000
private val AXIS_DECADES = ln(AXIS_MAX_HZ.toDouble() / AXIS_MIN_HZ)
private val GRID_HZ = intArrayOf(100, 1_000, 10_000)
private val CURVE_HEIGHT = 180.dp
private val MARKER_RADIUS = 7.dp
