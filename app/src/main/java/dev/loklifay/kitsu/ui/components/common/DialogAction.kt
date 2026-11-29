package dev.loklifay.kitsu.ui.components.common

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable

/** [busy] swaps the label for a spinner; [icon], a Lucide drawable, is drawn before the label. */
@Immutable
data class DialogAction(
    val label: String,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val busy: Boolean = false,
    @param:DrawableRes val icon: Int? = null,
    val onClick: () -> Unit,
)
