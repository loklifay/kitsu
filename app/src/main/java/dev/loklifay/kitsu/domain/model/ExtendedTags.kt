package dev.loklifay.kitsu.domain.model

/** The tags beyond the common ones; read in the background after a scan, so a fresh row holds none yet. */
data class ExtendedTags(
    val composer: String? = null,
    val lyricist: String? = null,
    val conductor: String? = null,
    val orchestra: String? = null,
    val work: String? = null,
    val movement: String? = null,
    val movementNumber: Int? = null,
    val movementCount: Int? = null,
    val bpm: Int? = null,
    val titleSort: String? = null,
    val artistSort: String? = null,
    val albumSort: String? = null,
    val albumArtistSort: String? = null,
    val composerSort: String? = null,
) {
    operator fun get(tag: ExtendedTag): String? = toMap()[tag]

    /** Every tag held, as the text a tag field carries; the inverse of [of]. */
    fun toMap(): Map<ExtendedTag, String> = listOf(
        ExtendedTag.COMPOSER to composer,
        ExtendedTag.LYRICIST to lyricist,
        ExtendedTag.CONDUCTOR to conductor,
        ExtendedTag.ORCHESTRA to orchestra,
        ExtendedTag.WORK to work,
        ExtendedTag.MOVEMENT to movement,
        ExtendedTag.MOVEMENT_NUMBER to movementNumber,
        ExtendedTag.MOVEMENT_COUNT to movementCount,
        ExtendedTag.BPM to bpm,
        ExtendedTag.TITLE_SORT to titleSort,
        ExtendedTag.ARTIST_SORT to artistSort,
        ExtendedTag.ALBUM_SORT to albumSort,
        ExtendedTag.ALBUM_ARTIST_SORT to albumArtistSort,
        ExtendedTag.COMPOSER_SORT to composerSort,
    ).mapNotNull { (tag, value) -> value?.let { tag to it.toString() } }.toMap()

    /** A movement as a track list shows it under its work: "II. Andante", or the name alone. */
    val movementLabel: String?
        get() {
            val name = movement ?: return null
            val number = movementNumber?.toRomanNumeral() ?: return name
            return "$number. $name"
        }

    companion object {
        /** Blank values and numbers that do not read as one are left out, as a missing tag is. */
        fun of(values: Map<ExtendedTag, String>): ExtendedTags {
            fun text(tag: ExtendedTag) = values[tag]?.trim()?.ifEmpty { null }
            fun number(tag: ExtendedTag) = text(tag)?.let(::parseTagNumber)
            return ExtendedTags(
                composer = text(ExtendedTag.COMPOSER),
                lyricist = text(ExtendedTag.LYRICIST),
                conductor = text(ExtendedTag.CONDUCTOR),
                orchestra = text(ExtendedTag.ORCHESTRA),
                work = text(ExtendedTag.WORK),
                movement = text(ExtendedTag.MOVEMENT),
                movementNumber = number(ExtendedTag.MOVEMENT_NUMBER),
                movementCount = number(ExtendedTag.MOVEMENT_COUNT),
                bpm = number(ExtendedTag.BPM),
                titleSort = text(ExtendedTag.TITLE_SORT),
                artistSort = text(ExtendedTag.ARTIST_SORT),
                albumSort = text(ExtendedTag.ALBUM_SORT),
                albumArtistSort = text(ExtendedTag.ALBUM_ARTIST_SORT),
                composerSort = text(ExtendedTag.COMPOSER_SORT),
            )
        }
    }
}

/**
 * One editable extended tag. [numeric] ones are whole numbers; [albumWide] ones are usually the same
 * across an album, which is what the batch editor offers.
 */
enum class ExtendedTag(val numeric: Boolean = false, val albumWide: Boolean = false) {
    COMPOSER(albumWide = true),
    LYRICIST,
    CONDUCTOR(albumWide = true),
    ORCHESTRA(albumWide = true),
    WORK(albumWide = true),
    MOVEMENT,
    MOVEMENT_NUMBER(numeric = true),
    MOVEMENT_COUNT(numeric = true),
    BPM(numeric = true),
    TITLE_SORT,
    ARTIST_SORT,
    ALBUM_SORT(albumWide = true),
    ALBUM_ARTIST_SORT(albumWide = true),
    COMPOSER_SORT,
}

/**
 * A tag number as taggers write it: "3", "3/5", "120.5" (BPM in Vorbis comments), or a Roman
 * numeral for a movement ("IV"). Null for anything else and for zero.
 */
fun parseTagNumber(value: String): Int? {
    val head = value.trim().substringBefore('/').trim()
    val number = head.toIntOrNull()
        ?: head.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { Math.round(it).toInt() }
        ?: head.fromRomanNumeral()
    return number?.takeIf { it > 0 }
}

/** MusicBrainz identifiers of a track; the lists keep the order the tag gives. */
data class MusicBrainzIds(
    val recordingId: String? = null,
    val releaseTrackId: String? = null,
    val releaseId: String? = null,
    val releaseGroupId: String? = null,
    val artistIds: List<String> = emptyList(),
    val albumArtistIds: List<String> = emptyList(),
    val workIds: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = recordingId == null &&
            releaseTrackId == null &&
            releaseId == null &&
            releaseGroupId == null &&
            artistIds.isEmpty() &&
            albumArtistIds.isEmpty() &&
            workIds.isEmpty()
}

/**
 * The composers a COMPOSER tag names: several are joined by ";" (how a repeated Vorbis field or an
 * ID3v2.4 multi-value reads back) or by " / ". A bare "/" is part of a name, as in an artist credit.
 */
fun composersOf(tag: String?): List<String> =
    tag?.split(";", " / ")?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct().orEmpty()

/** A movement under its work, which the player shows for a track tagged with both. */
data class ClassicalTitle(val work: String, val movement: String) {
    /** For a single line: "Symphony No. 5 — II. Andante". */
    val oneLine: String get() = "$work — $movement"
}

val ExtendedTags.classicalTitle: ClassicalTitle?
    get() = work?.let { work -> movementLabel?.let { ClassicalTitle(work, it) } }

/** The title, or work and movement when [classical]. */
fun Track.lineTitle(classical: Boolean): String = extended.classicalTitle?.takeIf { classical }?.oneLine ?: title

/** The names lists sort and index by: the sort tag where the file has one. */
val Track.titleSortName: String get() = extended.titleSort ?: title
val Track.artistSortName: String get() = extended.artistSort ?: artist
val Track.albumSortName: String? get() = extended.albumSort ?: album

private val ROMAN_VALUES = listOf(
    1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
    50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
)

private const val MAX_ROMAN = 3999

internal fun Int.toRomanNumeral(): String {
    if (this !in 1..MAX_ROMAN) return toString()
    var rest = this
    return buildString {
        for ((value, symbol) in ROMAN_VALUES) {
            while (rest >= value) {
                append(symbol)
                rest -= value
            }
        }
    }
}

private fun String.fromRomanNumeral(): Int? {
    val upper = uppercase()
    if (upper.isEmpty() || upper.any { it !in "MDCLXVI" }) return null
    val digits = upper.map { char -> ROMAN_VALUES.first { it.second == char.toString() }.first }
    val value = digits.indices.sumOf { index ->
        val digit = digits[index]
        if (index + 1 < digits.size && digits[index + 1] > digit) -digit else digit
    }
    // "IIII" or "VX" would decode to something; only the canonical spelling counts.
    return value.takeIf { it in 1..MAX_ROMAN && it.toRomanNumeral() == upper }
}
