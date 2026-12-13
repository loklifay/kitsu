package dev.loklifay.kitsu.data.playlist

import dev.loklifay.kitsu.data.search.foldForMatching
import dev.loklifay.kitsu.domain.model.Track
import kotlin.math.abs

enum class MatchConfidence { HIGH, MEDIUM, NONE }

/** An imported entry paired with its match; [alternatives] are the runners-up when the best is uncertain. */
data class ImportMatch(
    val entry: ImportedEntry,
    val track: Track?,
    val confidence: MatchConfidence,
    val alternatives: List<Track> = emptyList(),
)

/**
 * Matches imported entries in five passes, from certain to plausible: exact path, normalised path, file name,
 * folded artist + title, token overlap; the metadata passes serve CSVs that have no paths.
 */
class TrackMatcher(library: List<Track>) {

    /** A cue image is one path for all its tracks, so a path names a list. */
    private val byPath: Map<String, List<Track>> = library.groupBy { it.filePath }

    // The fallback indexes are built on first use, so an import that matches by exact path never folds the library.
    private val byNormalizedPath: Map<String, List<Track>> by lazy { library.groupBy { it.filePath.normalizePath() } }

    private val byFileName: Map<String, List<Track>> by lazy { library.groupBy { it.filePath.fileNameOf() } }

    private val byArtistTitle: Map<String, List<Track>> by lazy {
        library.groupBy { "${it.artist.foldForMatching()}|${it.title.foldForMatching()}" }
    }

    /** Folded once per track: scoring runs for every imported entry against every candidate. */
    private class Candidate(val track: Track, val titleTokens: Set<String>, val artistTokens: Set<String>)

    /** token -> tracks whose title contains it, so scoring sees only plausible candidates. */
    private val byTitleToken: Map<String, List<Candidate>> by lazy {
        buildMap<String, MutableList<Candidate>> {
            for (track in library) {
                val candidate = Candidate(
                    track = track,
                    titleTokens = track.title.foldForMatching().tokens(),
                    artistTokens = (track.artist + " " + track.albumArtist.orEmpty()).foldForMatching().tokens(),
                )
                for (token in candidate.titleTokens) {
                    if (token.length >= MIN_TOKEN_LENGTH) getOrPut(token) { mutableListOf() }.add(candidate)
                }
            }
        }
    }

    fun match(entry: ImportedEntry): ImportMatch {
        exactPathMatch(entry)?.let { return ImportMatch(entry, it, MatchConfidence.HIGH) }
        fileNameMatch(entry)?.let { return ImportMatch(entry, it, MatchConfidence.HIGH) }
        metadataMatch(entry)?.let { return it }
        return scoredMatch(entry)
    }

    fun matchAll(entries: List<ImportedEntry>): List<ImportMatch> = entries.map(::match)

    private fun exactPathMatch(entry: ImportedEntry): Track? {
        val path = entry.filePath?.takeIf { it.isNotBlank() } ?: return null
        val sameFile = byPath[path] ?: byNormalizedPath[path.normalizePath()] ?: return null
        val candidates = sameFile.filter { it.isCueTrackOf(entry) }
        return candidates.singleOrNull() ?: candidates.cueTrackByTitle(entry)
    }

    /** Without a kept number, the track of a cue image is told by its title. */
    private fun List<Track>.cueTrackByTitle(entry: ImportedEntry): Track? {
        val title = entry.title?.foldForMatching()?.takeIf { it.isNotEmpty() } ?: return null
        return singleOrNull { it.title.foldForMatching() == title }
    }

    /** A kept cue number names one track of the image: never the whole file, never another of its tracks. */
    private fun Track.isCueTrackOf(entry: ImportedEntry): Boolean =
        entry.cueTrack == null || cue?.number == entry.cueTrack

    /** A unique file name is as good as a path; an ambiguous one is left to the metadata passes. */
    private fun fileNameMatch(entry: ImportedEntry): Track? {
        val name = entry.filePath?.fileNameOf()?.takeIf { it.isNotBlank() } ?: return null
        return byFileName[name]?.filter { it.isCueTrackOf(entry) }?.singleOrNull()?.takeIf { it.canBe(entry) }
    }

    /**
     * Equal names are settled by the album, then by a length within [CLOSE_DURATION_MS]; names alone that still
     * fit several tracks are left for the user to confirm.
     */
    private fun metadataMatch(entry: ImportedEntry): ImportMatch? {
        val title = entry.title?.foldForMatching()?.takeIf { it.isNotEmpty() } ?: return null
        val artist = entry.artist?.foldForMatching()?.takeIf { it.isNotEmpty() } ?: return null
        val candidates = byArtistTitle["$artist|$title"].orEmpty().filter { it.canBe(entry) }
        return if (candidates.isEmpty()) null else settle(entry, candidates)
    }

    private fun settle(entry: ImportedEntry, candidates: List<Track>): ImportMatch {
        val album = entry.album?.foldForMatching()?.takeIf { it.isNotEmpty() }
        val sameAlbum = candidates.filter { album != null && it.album?.foldForMatching() == album }
        val narrowed = sameAlbum.ifEmpty { candidates }
        val settled = narrowed.singleOrNull() ?: narrowed.singleOrNull { it.isCloseTo(entry.durationMs) }
        if (settled != null) return ImportMatch(entry, settled, MatchConfidence.HIGH)

        val ranked = narrowed.sortedBy { it.distanceFrom(entry.durationMs) } + (candidates - narrowed.toSet())
        return ImportMatch(
            entry = entry,
            track = ranked.first(),
            confidence = MatchConfidence.MEDIUM,
            alternatives = ranked.drop(1).take(MAX_ALTERNATIVES),
        )
    }

    /** A length known on both sides and [WRONG_DURATION_MS] apart is another recording, whatever the names say. */
    private fun Track.canBe(entry: ImportedEntry): Boolean =
        distanceFrom(entry.durationMs) < WRONG_DURATION_MS && !isOtherCueTrackThan(entry)

    /** False for a standalone file, as an image can be split into files. */
    private fun Track.isOtherCueTrackThan(entry: ImportedEntry): Boolean =
        entry.cueTrack != null && cue != null && cue.number != entry.cueTrack

    private fun Track.isCloseTo(expectedMs: Long?): Boolean =
        expectedMs != null && expectedMs > 0 && duration > 0 && distanceFrom(expectedMs) <= CLOSE_DURATION_MS

    /** Zero when either length is unknown: no evidence either way. */
    private fun Track.distanceFrom(expectedMs: Long?): Long =
        if (expectedMs == null || expectedMs <= 0 || duration <= 0) 0L else abs(duration - expectedMs)

    /** Several certain scores are settled like equal names, exact titles first. */
    private fun scoredMatch(entry: ImportedEntry): ImportMatch {
        val titleTokens = entry.title?.foldForMatching()?.tokens().orEmpty()
        if (titleTokens.isEmpty()) return ImportMatch(entry, null, MatchConfidence.NONE)

        val artistTokens = entry.artist?.foldForMatching()?.tokens().orEmpty()
        val candidates = titleTokens.flatMap { byTitleToken[it].orEmpty() }.distinct()
            .filterNot { it.track.isOtherCueTrackThan(entry) }
        if (candidates.isEmpty()) return ImportMatch(entry, null, MatchConfidence.NONE)

        val ranked = candidates
            .map { it to score(it, titleTokens, artistTokens, entry.durationMs) }
            .filter { it.second >= MEDIUM_THRESHOLD }
            .sortedByDescending { it.second }
        val best = ranked.firstOrNull() ?: return ImportMatch(entry, null, MatchConfidence.NONE)

        val certain = ranked.filter { it.second >= HIGH_THRESHOLD }.map { it.first }
        val settled = if (certain.isEmpty()) {
            ImportMatch(entry, best.first.track, MatchConfidence.MEDIUM)
        } else {
            settle(entry, certain.filter { it.titleTokens == titleTokens }.ifEmpty { certain }.map { it.track })
        }
        val others = settled.alternatives + ranked.map { it.first.track }
        return settled.copy(alternatives = others.distinct().filter { it != settled.track }.take(MAX_ALTERNATIVES))
    }

    private fun score(
        candidate: Candidate,
        titleTokens: Set<String>,
        artistTokens: Set<String>,
        durationMs: Long?,
    ): Float {
        val titleScore = containment(titleTokens, candidate.titleTokens)
        if (titleScore == 0f) return 0f

        // A missing artist on either side is no evidence, not a mismatch.
        val artistScore = if (artistTokens.isEmpty()) {
            titleScore
        } else {
            containment(artistTokens, candidate.artistTokens)
        }

        val base = titleScore * TITLE_WEIGHT + artistScore * ARTIST_WEIGHT
        return base * durationFactor(durationMs, candidate.track.duration)
    }

    /** How much of the smaller token set the other one covers, tolerant of "- Remastered 2011". */
    private fun containment(left: Set<String>, right: Set<String>): Float {
        if (left.isEmpty() || right.isEmpty()) return 0f
        val shared = left.count { it in right }
        return shared.toFloat() / minOf(left.size, right.size)
    }

    private fun durationFactor(expectedMs: Long?, actualMs: Long): Float = when {
        expectedMs == null || expectedMs <= 0 || actualMs <= 0 -> 1f
        abs(expectedMs - actualMs) <= CLOSE_DURATION_MS -> DURATION_BONUS
        abs(expectedMs - actualMs) >= WRONG_DURATION_MS -> DURATION_PENALTY
        else -> 1f
    }

    private fun String.tokens(): Set<String> = split(' ').filter { it.isNotEmpty() }.toSet()

    /** Windows separators and drive letters removed, so the two sides can be compared at all. */
    private fun String.normalizePath(): String = replace('\\', '/').substringAfter(':').trimStart('/').lowercase()

    private fun String.fileNameOf(): String = substringAfterLast('/').substringAfterLast('\\').lowercase()

    private companion object {
        const val MIN_TOKEN_LENGTH = 2
        const val TITLE_WEIGHT = 0.65f
        const val ARTIST_WEIGHT = 0.35f
        const val HIGH_THRESHOLD = 0.92f
        const val MEDIUM_THRESHOLD = 0.55f
        const val MAX_ALTERNATIVES = 4
        const val CLOSE_DURATION_MS = 3_000L
        const val WRONG_DURATION_MS = 20_000L
        const val DURATION_BONUS = 1.08f
        const val DURATION_PENALTY = 0.6f
    }
}
