package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters

/** [AdvancedSearchFilters] as the bind values of the search queries' shared filter clause. */
internal data class TrackSearchSql(
    val genres: List<String>,
    val yearFrom: Int?,
    val yearTo: Int?,
    val minDurationMs: Long?,
    val maxDurationMs: Long?,
)

internal fun AdvancedSearchFilters.toSql() = TrackSearchSql(
    genres = genres.toList(),
    yearFrom = yearRange?.first,
    yearTo = yearRange?.last,
    minDurationMs = durationRangeMs?.first,
    maxDurationMs = durationRangeMs?.last,
)

internal suspend fun TrackDao.searchFtsFiltered(
    match: String,
    limit: Int,
    filters: TrackSearchSql,
): List<TrackEntity> = with(filters) {
    searchFts(match, limit, genres, genres.isEmpty(), yearFrom, yearTo, minDurationMs, maxDurationMs)
}

internal suspend fun TrackDao.searchGlobFiltered(
    pattern: String,
    limit: Int,
    scope: String?,
    filters: TrackSearchSql,
): List<TrackEntity> = with(filters) {
    searchGlob(pattern, limit, scope, genres, genres.isEmpty(), yearFrom, yearTo, minDurationMs, maxDurationMs)
}

internal suspend fun TrackDao.searchFtsIdsFiltered(match: String, filters: TrackSearchSql): List<Long> =
    with(filters) { searchFtsIds(match, genres, genres.isEmpty(), yearFrom, yearTo, minDurationMs, maxDurationMs) }

internal suspend fun TrackDao.searchGlobIdsFiltered(
    pattern: String,
    scope: String?,
    filters: TrackSearchSql,
): List<Long> = with(filters) {
    searchGlobIds(pattern, scope, genres, genres.isEmpty(), yearFrom, yearTo, minDurationMs, maxDurationMs)
}
