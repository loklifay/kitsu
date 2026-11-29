package dev.loklifay.kitsu.util

/** Lucene AND over the non-blank fields; quotes are dropped, not escaped: MusicBrainz indexes titles without them. */
internal fun musicBrainzQuery(vararg fields: Pair<String, String?>): String = fields
    .filter { (_, value) -> !value.isNullOrBlank() }
    .joinToString(" AND ") { (field, value) -> "$field:\"${value.orEmpty().replace('"', ' ')}\"" }
