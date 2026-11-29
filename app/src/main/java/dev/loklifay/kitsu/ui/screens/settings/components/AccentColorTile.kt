package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.GradientSlider
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberSheetCloser
import dev.loklifay.kitsu.ui.theme.AccentColor
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.contentColorOn
import dev.loklifay.kitsu.ui.theme.currentMotion
import java.util.Locale

private val SWATCH = 40.dp
private val SWATCH_GAP = 10.dp
private const val SELECTED_CORE = 0.72f
private const val DISABLED_ALPHA = 0.38f
private const val LIGHT_LUMINANCE = 0.5f
private val CONTRAST_RANGE = 10f..100f

/** The accent's light or dark variant, whichever the current theme draws with. */
@Composable
private fun AccentColor.shown(customHue: Int, customContrast: Int): Color {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < LIGHT_LUMINANCE
    return if (this == AccentColor.CUSTOM) {
        val (light, dark) = AccentColor.fromHue(customHue.toFloat(), customContrast)
        if (isDark) dark else light
    } else {
        if (isDark) dark else light
    }
}

/** The stored accent as Settings → Appearance and the onboarding offer it; Material You turns it off. */
@Composable
fun ThemeAccentTile(
    theme: ThemePreferences,
    onColorSelect: (AccentColor) -> Unit,
    onCustomApply: (hue: Int, contrast: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    AccentColorTile(
        title = stringResource(R.string.appearance_accent),
        icon = lucide(Lucide.drawable.lucide_ic_palette),
        selectedColor = AccentColor.fromKey(theme.accentColor),
        customHue = theme.customAccentHue,
        customContrast = theme.customAccentContrast,
        onColorSelect = onColorSelect,
        onCustomApply = onCustomApply,
        modifier = modifier,
        enabled = !theme.dynamicColor,
        disabledHint = stringResource(R.string.appearance_accent_dynamic_hint),
    )
}

/** The accent as a swatch strip ending in an eyedropper that wears the user's own colour once chosen. */
@Composable
fun AccentColorTile(
    title: String,
    selectedColor: AccentColor,
    customHue: Int,
    customContrast: Int,
    onColorSelect: (AccentColor) -> Unit,
    onCustomApply: (hue: Int, contrast: Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    disabledHint: String? = null,
) {
    var showMixer by remember { mutableStateOf(false) }
    val presets = AccentColor.entries.filter { it != AccentColor.CUSTOM }
    val scroll = rememberScrollState()
    val stepPx = with(LocalDensity.current) { (SWATCH + SWATCH_GAP).roundToPx() }
    // Bring a colour chosen further along the strip into view when the screen opens.
    LaunchedEffect(Unit) {
        val index = presets.indexOf(selectedColor).takeIf { it >= 0 } ?: presets.size
        scroll.scrollTo((index - 2).coerceAtLeast(0) * stepPx)
    }

    Column(modifier = modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        SettingsTile(
            title = title,
            subtitle = if (enabled) stringResource(selectedColor.labelResId) else disabledHint,
            icon = icon,
            enabled = enabled,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll, enabled = enabled)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .selectableGroup()
                .padding(PaddingValues(horizontal = 16.dp)),
            horizontalArrangement = Arrangement.spacedBy(SWATCH_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            presets.forEach { color ->
                val fill = color.shown(customHue, customContrast)
                Swatch(
                    fill = Brush.linearGradient(listOf(fill, fill)),
                    selected = color == selectedColor,
                    label = stringResource(color.labelResId),
                    enabled = enabled,
                    checkTint = contentColorOn(fill),
                    onClick = { onColorSelect(color) },
                )
            }
            EyedropperSwatch(
                customColor = AccentColor.CUSTOM.shown(customHue, customContrast),
                selected = selectedColor == AccentColor.CUSTOM,
                label = stringResource(R.string.color_custom),
                enabled = enabled,
                onClick = { showMixer = true },
            )
        }
    }

    if (showMixer) {
        CustomAccentSheet(
            initialHue = customHue,
            initialContrast = customContrast,
            onApply = { hue, contrast ->
                onCustomApply(hue, contrast)
                onColorSelect(AccentColor.CUSTOM)
            },
            onDismiss = { showMixer = false },
        )
    }
}

@Composable
private fun Swatch(
    fill: Brush,
    selected: Boolean,
    label: String,
    enabled: Boolean,
    checkTint: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit = {},
) {
    val core by animateFloatAsState(
        targetValue = if (selected) SELECTED_CORE else 1f,
        animationSpec = currentMotion().spec(
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            minimal = snap(),
        ),
        label = "swatch_core",
    )
    val ring by animateFloatAsState(if (selected) 1f else 0f, label = "swatch_ring")
    Box(
        modifier = Modifier
            .size(SWATCH)
            .clip(CircleShape)
            .border(2.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = ring), CircleShape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(SWATCH)
                .graphicsLayer {
                    scaleX = core
                    scaleY = core
                }
                .clip(CircleShape)
                .background(fill),
            contentAlignment = Alignment.Center,
        ) {
            content()
            AnimatedVisibility(
                visible = selected,
                enter = currentMotion().enter(
                    scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                ),
                exit = currentMotion().exit(scaleOut() + fadeOut()),
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_check),
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun EyedropperSwatch(
    customColor: Color,
    selected: Boolean,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val idle = MaterialTheme.colorScheme.surfaceContainerHighest
    val fill = if (selected) customColor else idle
    Swatch(
        fill = if (selected) {
            Brush.linearGradient(listOf(fill, fill))
        } else {
            Brush.sweepGradient(HUE_STOPS.map { it.copy(alpha = 0.35f) })
        },
        selected = false,
        label = label,
        enabled = enabled,
        checkTint = contentColorOn(fill),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .size(if (selected) SWATCH else SWATCH - 6.dp)
                .clip(CircleShape)
                .background(fill)
                .then(
                    if (selected) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_pipette),
                contentDescription = null,
                tint = if (selected) contentColorOn(fill) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private val HUE_STOPS = (0..360 step 30).map { Color.hsl(it.toFloat() % 360f, 0.85f, 0.55f) }

/** Hue and contrast, previewed on real controls tinted with the colour before it is applied. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomAccentSheet(
    initialHue: Int,
    initialContrast: Int,
    onApply: (hue: Int, contrast: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var hue by remember { mutableFloatStateOf(initialHue.toFloat()) }
    var contrast by remember { mutableFloatStateOf(initialContrast.toFloat()) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < LIGHT_LUMINANCE
    val (light, dark) = AccentColor.fromHue(hue, contrast.toInt())
    val preview = if (isDark) dark else light
    val lightness = if (isDark) 0.65f else 0.4f

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = rememberSheetCloser(state, onDismiss)

    KitsuBottomSheet(onDismiss = onDismiss, sheetState = state) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            SheetTitle(stringResource(R.string.color_custom))
            Spacer(modifier = Modifier.height(16.dp))
            AccentPreview(preview)
            Spacer(modifier = Modifier.height(20.dp))
            SliderCaption(stringResource(R.string.color_hue))
            GradientSlider(
                value = hue,
                onValueChange = { hue = it },
                valueRange = 0f..360f,
                brush = Brush.horizontalGradient(HUE_STOPS),
                thumbColor = preview,
                label = stringResource(R.string.color_hue),
            )
            Spacer(modifier = Modifier.height(12.dp))
            SliderCaption(stringResource(R.string.color_contrast))
            GradientSlider(
                value = contrast,
                onValueChange = { contrast = it },
                valueRange = CONTRAST_RANGE,
                brush = Brush.horizontalGradient(
                    listOf(Color.hsl(hue, 0.1f, lightness), Color.hsl(hue, 1f, lightness)),
                ),
                thumbColor = preview,
                label = stringResource(R.string.color_contrast),
            )
            Spacer(modifier = Modifier.height(24.dp))
            DialogActionRow(
                confirm = DialogAction(stringResource(R.string.common_apply)) {
                    onApply(hue.toInt(), contrast.toInt())
                    close()
                },
                dismiss = DialogAction(stringResource(R.string.action_cancel), onClick = close),
            )
        }
    }
}

@Composable
private fun SliderCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

/** A swatch, its hex and a switch drawn by the very theme the colour would produce. */
@Composable
private fun AccentPreview(color: Color) {
    val onColor = contentColorOn(color)
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = color, onPrimary = onColor)) {
        Surface(
            shape = RoundedCornerShape(KitsuRadius.XL),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(color),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_palette),
                        contentDescription = null,
                        tint = onColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF),
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    modifier = Modifier.weight(1f),
                )
                KitsuSwitch(checked = true, onCheckedChange = null)
            }
        }
    }
}
