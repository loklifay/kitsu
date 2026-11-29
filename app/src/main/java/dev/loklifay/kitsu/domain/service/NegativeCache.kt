package dev.loklifay.kitsu.domain.service

/** A remembered "nobody has this" is trusted for a day, then the sources are asked again. */
internal fun isStaleNotFound(markedAtMs: Long, nowMs: Long): Boolean = nowMs - markedAtMs > NOT_FOUND_TTL_MS

/** The answer of a "not found" marker written at [markedAtMs]: trusted while fresh, unknown once stale. */
internal fun notFoundSince(markedAtMs: Long, nowMs: Long): CacheLookup<Nothing> =
    if (isStaleNotFound(markedAtMs, nowMs)) CacheLookup.Unknown else CacheLookup.NotFound

/** What a cache of online answers holds: a value, a fresh "no source has it", or nothing to rely on. */
internal sealed interface CacheLookup<out T> {
    data class Hit<T>(val value: T) : CacheLookup<T>
    data object NotFound : CacheLookup<Nothing>
    data object Unknown : CacheLookup<Nothing>
}

private const val NOT_FOUND_TTL_MS = 24 * 60 * 60 * 1000L
