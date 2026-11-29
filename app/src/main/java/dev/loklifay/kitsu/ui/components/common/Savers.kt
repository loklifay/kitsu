package dev.loklifay.kitsu.ui.components.common

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/** Stored as a plain id list: a few kilobytes even for thousands, well inside the saved-state budget. */
val LongSetSaver: Saver<Set<Long>, Any> = listSaver(
    save = { it.toList() },
    restore = { it.toSet() },
)

/** Enums travel by name, so reordering the constants cannot restore a different one. */
inline fun <reified T : Enum<T>> enumSaver(): Saver<T, Any> = Saver(
    save = { it.name },
    restore = { enumValueOf<T>(it as String) },
)
