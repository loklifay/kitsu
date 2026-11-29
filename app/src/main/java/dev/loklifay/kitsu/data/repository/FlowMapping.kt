package dev.loklifay.kitsu.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Maps each list on [Dispatchers.Default]; without it the mapping runs on the collector's thread, often main.
 */
internal fun <E, D> Flow<List<E>>.mapListToDomain(transform: (E) -> D): Flow<List<D>> =
    map { list -> list.map(transform) }.flowOn(Dispatchers.Default)
