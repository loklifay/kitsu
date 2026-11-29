package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.search.toCaseFoldingGlob
import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.RuleMatch
import dev.loklifay.kitsu.domain.model.RuleOperator
import dev.loklifay.kitsu.domain.model.RuleSortField
import dev.loklifay.kitsu.domain.model.RuleValueKind
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleNode
import dev.loklifay.kitsu.domain.model.valueKind
import java.util.concurrent.TimeUnit

internal data class SmartPlaylistQuery(val sql: String, val args: List<Any>)

/**
 * Builds the query that selects a smart playlist's tracks as one WHERE clause, so a large library is never
 * materialised to be filtered. [composers] lets a composer rule match every spelling its sort tag ties together.
 */
internal fun buildSmartQuery(
    group: SmartPlaylistRuleGroup,
    nowMs: Long,
    composers: ComposerIndex? = null,
    columns: String = "tracks.*",
): SmartPlaylistQuery {
    val args = mutableListOf<Any>()
    val condition = group.tree.toSql(SqlContext(args, nowMs, composers))
    val order = group.sortField.sqlExpression
    val builder = StringBuilder(
        "SELECT $columns FROM tracks LEFT JOIN track_stats ON track_stats.track_id = tracks.id " +
            "WHERE is_hidden = 0 AND ($condition)",
    )

    builder.append(" ORDER BY ").append(order)
    if (group.sortField != RuleSortField.RANDOM) {
        builder.append(if (group.sortAscending) " ASC" else " DESC")
    }
    group.limit?.let { builder.append(" LIMIT ").append(it.coerceAtLeast(0)) }

    return SmartPlaylistQuery(builder.toString(), args)
}

private class SqlContext(val args: MutableList<Any>, val nowMs: Long, val composers: ComposerIndex?)

private fun SmartRuleNode.toSql(context: SqlContext): String = when (this) {
    is SmartRuleGroup -> toSql(context)
    is SmartPlaylistRule -> toSql(context)
}

private fun SmartRuleGroup.toSql(context: SqlContext): String {
    val parts = children.map { "(${it.toSql(context)})" }
    // An empty group matches everything, which is what an editor with no rules yet should do.
    if (parts.isEmpty()) return ALWAYS_TRUE
    return when (match) {
        RuleMatch.ALL -> parts.joinToString(" AND ")
        RuleMatch.ANY -> parts.joinToString(" OR ")
        RuleMatch.NONE -> "NOT (" + parts.joinToString(" OR ") + ")"
    }
}

private fun SmartPlaylistRule.toSql(context: SqlContext): String = when (field.valueKind) {
    RuleValueKind.TEXT -> textCondition(context.args, context.composers)
    RuleValueKind.NUMBER, RuleValueKind.DURATION -> numberCondition(context.args)
    RuleValueKind.DATE -> dateCondition(context.args, context.nowMs)
    RuleValueKind.BOOLEAN -> booleanCondition(context.args)
}

private fun SmartPlaylistRule.textCondition(args: MutableList<Any>, composers: ComposerIndex?): String {
    val column = field.textExpression
    val pattern = when (operator) {
        RuleOperator.CONTAINS, RuleOperator.NOT_CONTAINS -> "*${value.toCaseFoldingGlob()}*"
        RuleOperator.STARTS_WITH -> "${value.toCaseFoldingGlob()}*"
        RuleOperator.ENDS_WITH -> "*${value.toCaseFoldingGlob()}"
        else -> value.toCaseFoldingGlob()
    }
    val negated = operator == RuleOperator.NOT_CONTAINS || operator == RuleOperator.NOT_EQUALS
    if (field == RuleField.ARTIST) {
        // "Artist is B" finds "A feat. B" too: the credit as tagged, or any one artist it names.
        args += pattern
        args += pattern
        val matches = "($column GLOB ? OR EXISTS (SELECT 1 FROM track_artists ta " +
            "JOIN artists a ON a.id = ta.artist_id WHERE ta.track_id = tracks.id AND a.name GLOB ?))"
        return if (negated) "NOT $matches" else matches
    }
    if (field == RuleField.COMPOSER && composers != null) {
        // Tags naming any spelling tied to the matched composer, gathered here since SQL cannot split them.
        // Inlined, not bound: SQLite before 3.32 takes 999 variables at most.
        val tags = composers.tagsOfComposersMatching(::matchesText).filterNot { '\u0000' in it }.take(MAX_SPELLING_TAGS)
        if (tags.isNotEmpty()) {
            args += pattern
            val matches = "($column GLOB ? OR $column IN (${tags.joinToString(", ", transform = ::sqlText)}))"
            return if (negated) "NOT $matches" else matches
        }
    }
    args += pattern
    return if (negated) "$column NOT GLOB ?" else "$column GLOB ?"
}

private fun SmartPlaylistRule.numberCondition(args: MutableList<Any>): String {
    val column = field.numberExpression
    val first = normalizedNumber(value) ?: return ALWAYS_FALSE
    if (operator == RuleOperator.BETWEEN) {
        val second = secondValue?.let(::normalizedNumber) ?: return ALWAYS_FALSE
        args += minOf(first, second)
        args += maxOf(first, second)
        return "$column BETWEEN ? AND ?"
    }
    args += first
    return when (operator) {
        RuleOperator.GREATER_THAN -> "$column > ?"
        RuleOperator.LESS_THAN -> "$column < ?"
        RuleOperator.NOT_EQUALS -> "$column <> ?"
        else -> "$column = ?"
    }
}

private fun SmartPlaylistRule.dateCondition(args: MutableList<Any>, nowMs: Long): String {
    val inLast = operator != RuleOperator.NOT_IN_LAST_DAYS
    val days = value.toLongOrNull() ?: return if (inLast) ALWAYS_FALSE else ALWAYS_TRUE
    args += nowMs - TimeUnit.DAYS.toMillis(days)
    if (field != RuleField.LAST_PLAYED) {
        return if (inLast) "date_added >= ?" else "date_added < ?"
    }
    // A track that was never played matches "not in the last N days" and nothing else.
    return if (inLast) {
        "(track_stats.last_played_at IS NOT NULL AND track_stats.last_played_at >= ?)"
    } else {
        "(track_stats.last_played_at IS NULL OR track_stats.last_played_at < ?)"
    }
}

private fun SmartPlaylistRule.booleanCondition(args: MutableList<Any>): String {
    args += if (value.equals("true", ignoreCase = true)) 1L else 0L
    return if (operator == RuleOperator.NOT_EQUALS) "is_favorite <> ?" else "is_favorite = ?"
}

/** Durations are entered in seconds and bitrates in kbps; the columns hold ms and bps. */
private fun SmartPlaylistRule.normalizedNumber(raw: String): Long? {
    val number = raw.toLongOrNull() ?: return null
    return if (field.valueKind == RuleValueKind.DURATION) TimeUnit.SECONDS.toMillis(number) else number
}

private val RuleField.textExpression: String
    get() = when (this) {
        RuleField.TITLE -> "title"
        RuleField.ARTIST -> "artist"
        RuleField.ALBUM_ARTIST -> "COALESCE(album_artist, artist)"
        RuleField.ALBUM -> "COALESCE(album, '')"
        RuleField.GENRE -> "COALESCE(genre, '')"
        RuleField.COMPOSER -> "COALESCE(composer, '')"
        RuleField.CONDUCTOR -> "COALESCE(conductor, '')"
        RuleField.WORK -> "COALESCE(work, '')"
        else -> FILE_EXTENSION_EXPRESSION
    }

private val RuleField.numberExpression: String
    get() = when (this) {
        RuleField.YEAR -> "COALESCE(year, 0)"
        RuleField.PLAY_COUNT -> "COALESCE(track_stats.play_count, 0)"
        RuleField.BITRATE -> "(COALESCE(bitrate, 0) / $BITS_PER_KBIT)"
        RuleField.BPM -> "COALESCE(bpm, 0)"
        else -> "duration"
    }

// Text is ordered by the Kotlin-folded sort keys: SQLite's own case folding knows ASCII only.
private val RuleSortField.sqlExpression: String
    get() = when (this) {
        RuleSortField.YEAR -> "COALESCE(year, 0)"
        RuleSortField.PLAY_COUNT -> "COALESCE(track_stats.play_count, 0)"
        RuleSortField.DATE_ADDED -> "date_added"
        RuleSortField.LAST_PLAYED -> "COALESCE(track_stats.last_played_at, 0)"
        RuleSortField.DURATION -> "duration"
        RuleSortField.BPM -> "COALESCE(bpm, 0)"
        RuleSortField.RANDOM -> "RANDOM()"
        RuleSortField.TITLE -> "title_key"
        RuleSortField.ARTIST -> "artist_key"
        RuleSortField.ALBUM -> "COALESCE(album_key, '')"
    }

/** Everything after the last dot of the file name, matching `substringAfterLast('.', "")`. */
private const val FILE_EXTENSION_EXPRESSION =
    "CASE WHEN INSTR(file_name, '.') = 0 THEN '' " +
        "ELSE REPLACE(file_name, RTRIM(file_name, REPLACE(file_name, '.', '')), '') END"

/** What the rule asks of one spelling, folded as the GLOB pattern folds case. */
private fun SmartPlaylistRule.matchesText(spelling: String): Boolean {
    val text = spelling.lowercase()
    val wanted = value.lowercase()
    return when (operator) {
        RuleOperator.CONTAINS, RuleOperator.NOT_CONTAINS -> wanted in text
        RuleOperator.STARTS_WITH -> text.startsWith(wanted)
        RuleOperator.ENDS_WITH -> text.endsWith(wanted)
        else -> text == wanted
    }
}

/** A string as an SQL literal: quotes doubled is all a single-quoted literal needs. */
private fun sqlText(value: String): String = "'" + value.replace("'", "''") + "'"

/** Caps the spellings listed so the statement stays under SQLite's length limit. */
private const val MAX_SPELLING_TAGS = 500

private const val ALWAYS_TRUE = "1"
private const val ALWAYS_FALSE = "0"
private const val BITS_PER_KBIT = 1000
