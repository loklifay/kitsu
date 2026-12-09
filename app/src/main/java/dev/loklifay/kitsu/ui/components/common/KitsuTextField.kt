package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first

@Composable
fun KitsuTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    suffix: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = LocalTextStyle.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    var focused by remember { mutableStateOf(false) }
    ReleaseFocusWithKeyboard(focused)
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        enabled = enabled,
        textStyle = textStyle,
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
        trailingIcon = trailingIcon,
        suffix = suffix?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        shape = FIELD_SHAPE,
        colors = kitsuTextFieldColors(),
    )
}

/**
 * Only this form can keep the label minimized over an empty field ([alwaysMinimizeLabel]):
 * Material3 1.5 has `labelPosition` on the state overload alone.
 */
@Composable
fun KitsuTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    suffix: String? = null,
    alwaysMinimizeLabel: Boolean = false,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    ReleaseFocusWithKeyboard(focused)
    TextField(
        state = state,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        enabled = enabled,
        labelPosition = TextFieldLabelPosition.Inside(alwaysMinimizeLabel),
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
        trailingIcon = trailingIcon,
        suffix = suffix?.let { { Text(it) } },
        inputTransformation = inputTransformation,
        keyboardOptions = keyboardOptions,
        lineLimits = TextFieldLineLimits.SingleLine,
        shape = FIELD_SHAPE,
        colors = kitsuTextFieldColors(),
    )
}

/** A secret field over [state], shown in the clear while [revealed]. */
@Composable
fun KitsuSecureTextField(
    state: TextFieldState,
    revealed: Boolean,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    var focused by remember { mutableStateOf(false) }
    ReleaseFocusWithKeyboard(focused)
    SecureTextField(
        state = state,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
        trailingIcon = trailingIcon,
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        inputTransformation = inputTransformation,
        textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions = keyboardOptions,
        shape = FIELD_SHAPE,
        colors = kitsuTextFieldColors(),
    )
}

/** Keeps only the characters [accepts] takes, typed or pasted, up to [maxLength]. */
fun filteringInput(maxLength: Int, accepts: (Char) -> Boolean): InputTransformation = InputTransformation {
    val kept = asCharSequence().filter(accepts).take(maxLength)
    if (kept.length != length) replace(0, length, kept)
}

@Composable
fun ClearTextButton(onClear: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClear, modifier = modifier) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_x),
            contentDescription = stringResource(R.string.action_clear),
            modifier = Modifier.size(20.dp),
        )
    }
}

fun clearTextTrailing(text: CharSequence, onClear: () -> Unit): (@Composable () -> Unit)? = if (text.isEmpty()) {
    null
} else {
    { ClearTextButton(onClear) }
}

/** Back hides the keyboard but leaves the field focused; this drops the focus with it. */
@Composable
internal fun ReleaseFocusWithKeyboard(focused: Boolean) {
    val focusManager = LocalFocusManager.current
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        // Waits for the keyboard: focus lands a few frames before it appears.
        snapshotFlow { ime.getBottom(density) > 0 }
            .dropWhile { visible -> !visible }
            .first { visible -> !visible }
        focusManager.clearFocus()
    }
}

@Composable
private fun kitsuTextFieldColors(): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return TextFieldDefaults.colors(
        focusedContainerColor = scheme.surfaceContainerHighest,
        unfocusedContainerColor = scheme.surfaceContainerHigh,
        disabledContainerColor = scheme.surfaceContainerHigh.copy(alpha = DISABLED_ALPHA),
        errorContainerColor = scheme.errorContainer.copy(alpha = ERROR_TINT),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
    )
}

private val FIELD_SHAPE = RoundedCornerShape(KitsuRadius.L)
private const val DISABLED_ALPHA = 0.5f
private const val ERROR_TINT = 0.45f
