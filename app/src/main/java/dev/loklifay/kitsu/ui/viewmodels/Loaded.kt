package dev.loklifay.kitsu.ui.viewmodels

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * What a detail screen knows about its subject. A plain nullable cannot tell loading from missing,
 * so a row deleted by a rescan would leave the loader spinning.
 */
sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>

    /** The query answered, and there is no such row. */
    data object Missing : Loaded<Nothing>

    data class Present<T>(val value: T) : Loaded<T>
}

val <T> Loaded<T>.valueOrNull: T? get() = (this as? Loaded.Present)?.value

fun <T : Any> Flow<T?>.asLoaded(): Flow<Loaded<T>> = map { if (it == null) Loaded.Missing else Loaded.Present(it) }
