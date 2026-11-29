package dev.loklifay.kitsu.domain.model

/** What a work heading needs to know of a row: its WORK tag, album and disc (an untagged disc is 1). */
data class WorkSpot(val work: String?, val albumId: Long?, val disc: Int)

/**
 * Where a list names the work its movements belong to: the index of the first row of each run sharing
 * a WORK tag, a run starting over on a new disc or album. Rows without one get none.
 */
fun workStarts(rows: List<WorkSpot>): Map<Int, String> = rows.withIndex().mapNotNull { (index, row) ->
    val work = row.work ?: return@mapNotNull null
    val previous = rows.getOrNull(index - 1)
    val continues = previous != null &&
        previous.work == work &&
        previous.albumId == row.albumId &&
        previous.disc == row.disc
    if (continues) null else index to work
}.toMap()
