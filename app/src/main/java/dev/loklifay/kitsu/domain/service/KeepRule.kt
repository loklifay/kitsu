package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.Track

/** Which copy of a duplicate group stays when the others are deleted in one go. */
enum class KeepRule {
    BEST_QUALITY,
    IN_FOLDER,
    SHORTEST_PATH,
    LONGEST_PATH,
    OLDEST,
    NEWEST,
}

/**
 * The copy [rule] keeps in [group], or null when it names no single winner; such a group is left alone.
 */
fun keptCopy(group: List<Track>, rule: KeepRule, folder: String? = null): Track? = when (rule) {
    KeepRule.BEST_QUALITY -> group.soleMaxBy { (it.bitrate ?: 0).toLong() to it.fileSize }
    KeepRule.IN_FOLDER -> folder?.let { root -> group.filter { it.filePath.isInside(root) }.singleOrNull() }
    KeepRule.SHORTEST_PATH -> group.soleMaxBy { 0L to -it.filePath.length.toLong() }
    KeepRule.LONGEST_PATH -> group.soleMaxBy { 0L to it.filePath.length.toLong() }
    KeepRule.OLDEST -> group.soleMaxBy { 0L to -it.dateAdded }
    KeepRule.NEWEST -> group.soleMaxBy { 0L to it.dateAdded }
}

/** Every copy [rule] would delete across [groups]; each group keeps its winner, groups without one keep all. */
fun copiesToDelete(groups: List<List<Track>>, rule: KeepRule, folder: String? = null): Set<Long> =
    groups.flatMap { group ->
        val kept = keptCopy(group, rule, folder) ?: return@flatMap emptyList()
        group.filter { it.id != kept.id }.map { it.id }
    }.toSet()

/** The folders holding copies, most copies first, as the choices for [KeepRule.IN_FOLDER]. */
fun copyFolders(groups: List<List<Track>>): List<String> = groups.flatten()
    .mapNotNull { track -> track.filePath.substringBeforeLast('/', missingDelimiterValue = "").ifEmpty { null } }
    .groupingBy { it }
    .eachCount()
    .entries
    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    .map { it.key }

private fun String.isInside(folder: String): Boolean = startsWith(folder.trimEnd('/') + "/")

private fun List<Track>.soleMaxBy(score: (Track) -> Pair<Long, Long>): Track? {
    val comparator = compareBy<Pair<Long, Long>>({ it.first }, { it.second })
    val best = maxOfWithOrNull(comparator) { score(it) } ?: return null
    return singleOrNull { score(it) == best }
}
