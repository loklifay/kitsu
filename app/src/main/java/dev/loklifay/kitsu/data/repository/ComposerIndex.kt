package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.ComposerRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.composersOf
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The composers a library's tags name; spellings whose COMPOSERSORT folds to one key are one composer.
 * A sort tag counts only where the tag names a single composer, since it sorts the whole tag.
 */
internal class ComposerIndex(rows: List<ComposerRow>) {

    val composers: List<ComposerWithCount>

    private val canonicalOf: Map<String, String>
    private val tagsOf: Map<String, Set<String>>

    init {
        val spellingCounts = LinkedHashMap<String, Int>()
        val sortVotes = HashMap<String, MutableMap<String, Int>>()
        for (row in rows) {
            val names = composersOf(row.composer)
            names.forEach { spellingCounts[it] = (spellingCounts[it] ?: 0) + row.trackCount }
            val sort = row.composerSort
            if (names.size == 1 && sort != null) {
                val votes = sortVotes.getOrPut(names.single()) { HashMap() }
                votes[sort] = (votes[sort] ?: 0) + row.trackCount
            }
        }
        val sortOf = sortVotes.mapValues { (_, votes) -> votes.maxBy { it.value }.key }
        val groups = spellingCounts.keys.groupBy { spelling ->
            sortOf[spelling]?.let { SORT_KEY + it.toSortKey() } ?: (NAME_KEY + spelling)
        }.values
        canonicalOf = groups.flatMap { spellings ->
            val canonical = spellings.maxBy { spellingCounts.getValue(it) }
            spellings.map { it to canonical }
        }.toMap()

        val counts = LinkedHashMap<String, Int>()
        val tags = HashMap<String, MutableSet<String>>()
        for (row in rows) {
            // A tag naming two spellings of one composer still counts its tracks once.
            for (composer in composersOfTag(row.composer)) {
                counts[composer] = (counts[composer] ?: 0) + row.trackCount
                tags.getOrPut(composer) { LinkedHashSet() } += row.composer
            }
        }
        tagsOf = tags
        val spellingsOf = groups.associateBy { spellings -> canonicalOf.getValue(spellings.first()) }
        composers = counts.map { (composer, count) ->
            val spellings = spellingsOf.getValue(composer)
            ComposerWithCount(
                name = composer,
                sortName = sortOf[composer] ?: spellings.firstNotNullOfOrNull(sortOf::get),
                trackCount = count,
                spellings = spellings,
            )
        }
    }

    /** The composer a spelling belongs to; a name the index does not know is its own. */
    fun canonical(spelling: String): String = canonicalOf[spelling] ?: spelling

    fun composersOfTag(tag: String?): List<String> = composersOf(tag).map(::canonical).distinct()

    /** Every tag naming a composer one of whose spellings [matches] accepts. */
    fun tagsOfComposersMatching(matches: (String) -> Boolean): List<String> =
        composers.filter { it.spellings.any(matches) }.flatMap { tagsNaming(it.name) }.distinct()

    /** Every tag, as written, that names [composer] in any spelling. */
    fun tagsNaming(composer: String): List<String> = tagsOf[canonical(composer)].orEmpty().toList()

    private companion object {
        const val SORT_KEY = "sort:"
        const val NAME_KEY = "name:"
    }
}

/** The tags that name [composer] in any spelling, re-read as the library's composer tags change. */
internal fun TrackDao.observeTagsNaming(composer: String): Flow<List<String>> =
    observeComposerRows().distinctUntilChanged()
        .map { rows -> ComposerIndex(rows).tagsNaming(composer) }
        .distinctUntilChanged()
