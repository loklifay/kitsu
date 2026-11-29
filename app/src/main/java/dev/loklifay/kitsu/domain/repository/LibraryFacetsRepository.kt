package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import kotlinx.coroutines.flow.Flow

/** The library seen from above: the ranges and counts the search filters offer. */
interface LibraryFacetsRepository {
    /** The oldest through the newest year of the visible library; null when no track carries one. */
    fun observeYearRange(): Flow<IntRange?>

    /**
     * How many tracks the search finds for [query] under [filters], through the same passes and the
     * same SQL as the list, but without its display limit. Zero for a blank query, as the search.
     */
    suspend fun countMatches(query: String, filters: AdvancedSearchFilters): Int
}
