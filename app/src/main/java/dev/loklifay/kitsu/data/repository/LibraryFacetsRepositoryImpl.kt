package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.search.buildSearchPlan
import dev.loklifay.kitsu.data.search.runPasses
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.repository.LibraryFacetsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class LibraryFacetsRepositoryImpl @Inject constructor(private val trackDao: TrackDao) : LibraryFacetsRepository {

    override fun observeYearRange(): Flow<IntRange?> = trackDao.observeYearBounds()
        .map { bounds ->
            val first = bounds.minYear ?: return@map null
            val last = bounds.maxYear ?: return@map null
            first..last
        }
        .distinctUntilChanged()

    override suspend fun countMatches(query: String, filters: AdvancedSearchFilters): Int {
        val plan = buildSearchPlan(query)
        if (plan.isBlank) return 0
        val sql = filters.toSql()
        val found = HashSet<Long>()
        plan.runPasses(
            isDone = { false },
            isEmpty = { found.isEmpty() },
            fts = { variant -> found += trackDao.searchFtsIdsFiltered(variant.match, sql) },
            glob = { found += trackDao.searchGlobIdsFiltered(plan.globPattern, plan.fieldScope, sql) },
        )
        return found.size
    }
}
