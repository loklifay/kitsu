package dev.loklifay.kitsu.service.session

/**
 * Where page [page] of [pageSize] items starts: a negative argument asks for nothing, and an offset past
 * `Int.MAX_VALUE` is past the end, not an overflow into the middle of the list.
 */
internal class BrowsePage(page: Int, pageSize: Int) {
    val limit: Int = pageSize.coerceAtLeast(0)
    val offset: Int = (page.coerceAtLeast(0).toLong() * limit).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

internal fun <T> List<T>.page(page: BrowsePage): List<T> = drop(page.offset).take(page.limit)
