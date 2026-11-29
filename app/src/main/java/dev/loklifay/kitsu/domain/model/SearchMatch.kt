package dev.loklifay.kitsu.domain.model

/**
 * How a hit was reached. The weight keeps a literal match ahead of one that only worked after the
 * query was rewritten, so "kino" still lists «Kino» above «Кино».
 */
enum class MatchSource(val weight: Float) {
    EXACT(1f),
    LAYOUT(0.8f),
    TRANSLIT(0.75f),
    SUBSTRING(0.65f),
    TYPO(0.5f),
}

data class TrackMatch(val track: Track, val source: MatchSource)
