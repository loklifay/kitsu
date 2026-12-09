package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.RuleOperator
import dev.loklifay.kitsu.domain.model.RuleSortField
import dev.loklifay.kitsu.domain.model.RuleValueKind
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import dev.loklifay.kitsu.domain.model.allRules
import dev.loklifay.kitsu.domain.model.valueKind
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.util.formatDuration

@get:DrawableRes
val RuleField.icon: Int
    get() = when (this) {
        RuleField.TITLE -> Lucide.drawable.lucide_ic_type
        RuleField.ARTIST -> Lucide.drawable.lucide_ic_user_round
        RuleField.ALBUM_ARTIST -> Lucide.drawable.lucide_ic_users_round
        RuleField.ALBUM -> Lucide.drawable.lucide_ic_disc_3
        RuleField.GENRE -> Lucide.drawable.lucide_ic_guitar
        RuleField.COMPOSER -> Lucide.drawable.lucide_ic_feather
        RuleField.CONDUCTOR -> Lucide.drawable.lucide_ic_wand
        RuleField.WORK -> Lucide.drawable.lucide_ic_book_open
        RuleField.YEAR -> Lucide.drawable.lucide_ic_calendar
        RuleField.PLAY_COUNT -> Lucide.drawable.lucide_ic_hash
        RuleField.DATE_ADDED -> Lucide.drawable.lucide_ic_calendar_plus
        RuleField.LAST_PLAYED -> Lucide.drawable.lucide_ic_history
        RuleField.DURATION -> Lucide.drawable.lucide_ic_clock
        RuleField.BITRATE -> Lucide.drawable.lucide_ic_gauge
        RuleField.BPM -> Lucide.drawable.lucide_ic_activity
        RuleField.FORMAT -> Lucide.drawable.lucide_ic_file_music
        RuleField.IS_FAVORITE -> Lucide.drawable.lucide_ic_heart
    }

@get:DrawableRes
val RuleSortField.icon: Int
    get() = when (this) {
        RuleSortField.TITLE -> Lucide.drawable.lucide_ic_type
        RuleSortField.ARTIST -> Lucide.drawable.lucide_ic_user_round
        RuleSortField.ALBUM -> Lucide.drawable.lucide_ic_disc_3
        RuleSortField.YEAR -> Lucide.drawable.lucide_ic_calendar
        RuleSortField.PLAY_COUNT -> Lucide.drawable.lucide_ic_hash
        RuleSortField.DATE_ADDED -> Lucide.drawable.lucide_ic_calendar_plus
        RuleSortField.LAST_PLAYED -> Lucide.drawable.lucide_ic_history
        RuleSortField.DURATION -> Lucide.drawable.lucide_ic_clock
        RuleSortField.BPM -> Lucide.drawable.lucide_ic_activity
        RuleSortField.RANDOM -> Lucide.drawable.lucide_ic_shuffle
    }

/** What a rule says, reduced to the parts a sentence is built from; the words come from resources. */
sealed interface RuleStatement {
    /** "Favourite: yes". */
    data class Flag(val value: Boolean) : RuleStatement

    /** "in the last 30 days" / "not in the last 30 days". */
    data class Recency(val days: Int, val within: Boolean) : RuleStatement

    /** A comparison: [symbol] is one of `=`, `≠`, `>`, `<`; [value] is already formatted. */
    data class Compare(val symbol: String, val value: String) : RuleStatement

    /** "from [low] to [high]", both formatted and in order. */
    data class Range(val low: String, val high: String) : RuleStatement

    /** A text match: [operator] names it, [value] is taken literally. */
    data class Text(val operator: RuleOperator, val value: String) : RuleStatement
}

/** The plain reading of a rule, kept apart from the strings so it can be tested without resources. */
fun SmartPlaylistRule.statement(): RuleStatement = when (field.valueKind) {
    RuleValueKind.BOOLEAN -> RuleStatement.Flag(value.equals("true", ignoreCase = true))

    RuleValueKind.DATE -> RuleStatement.Recency(
        days = value.trim().toIntOrNull() ?: 0,
        within = operator != RuleOperator.NOT_IN_LAST_DAYS,
    )

    RuleValueKind.TEXT -> RuleStatement.Text(operator, value)

    RuleValueKind.NUMBER, RuleValueKind.DURATION -> numericStatement()
}

private fun SmartPlaylistRule.numericStatement(): RuleStatement {
    val format: (String) -> String = if (field.valueKind == RuleValueKind.DURATION) {
        { raw -> formatRuleSeconds(raw.trim().toLongOrNull() ?: 0L) }
    } else {
        { raw -> raw.trim().ifEmpty { "0" } }
    }
    if (operator == RuleOperator.BETWEEN) {
        val first = value.trim().toLongOrNull() ?: 0L
        val second = secondValue?.trim()?.toLongOrNull() ?: first
        return RuleStatement.Range(format(minOf(first, second).toString()), format(maxOf(first, second).toString()))
    }
    val symbol = when (operator) {
        RuleOperator.GREATER_THAN -> ">"
        RuleOperator.LESS_THAN -> "<"
        RuleOperator.NOT_EQUALS -> "≠"
        else -> "="
    }
    return RuleStatement.Compare(symbol, format(value))
}

/** A rule's duration value, stored in seconds, as the player shows a length: `3:05`, `1:02:00`. */
fun formatRuleSeconds(seconds: Long): String = (seconds.coerceAtLeast(0) * MILLIS_PER_SECOND).formatDuration()

/** Reads `m:ss`, `h:mm:ss` or bare minutes; null while unreadable, so the field keeps the text. */
fun parseRuleDuration(text: String): Long? {
    val parts = text.trim().split(':')
    if (parts.size > MAX_TIME_PARTS || parts.any { part -> part.isEmpty() || !part.all(Char::isDigit) }) return null
    val numbers = parts.map { it.toLongOrNull() ?: return null }
    return when (numbers.size) {
        1 -> numbers[0] * SECONDS_PER_MINUTE
        2 -> numbers[0] * SECONDS_PER_MINUTE + numbers[1]
        else -> numbers[0] * SECONDS_PER_HOUR + numbers[1] * SECONDS_PER_MINUTE + numbers[2]
    }
}

@Composable
fun ruleSummary(rule: SmartPlaylistRule): String {
    val field = ruleFieldLabel(rule.field)
    val body = when (val statement = rule.statement()) {
        is RuleStatement.Flag ->
            stringResource(if (statement.value) R.string.rule_value_yes else R.string.rule_value_no)

        is RuleStatement.Recency -> stringResource(
            if (statement.within) R.string.rule_summary_within else R.string.rule_summary_not_within,
            pluralStringResource(R.plurals.rule_days, statement.days, statement.days),
        )

        is RuleStatement.Compare -> "${statement.symbol} ${statement.value}${unitSuffix(rule.field)}"

        is RuleStatement.Range ->
            stringResource(R.string.rule_summary_range, statement.low, statement.high) + unitSuffix(rule.field)

        is RuleStatement.Text -> "${ruleOperatorLabel(statement.operator)} «${statement.value}»"
    }
    return stringResource(R.string.rule_summary, field, body)
}

@Composable
private fun unitSuffix(field: RuleField): String =
    if (field == RuleField.BITRATE) " " + stringResource(R.string.rule_unit_kbps) else ""

/** The rules at a glance; nested brackets are one pill and never spelled out, so the summary cannot misstate them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartRulePills(ruleGroup: SmartPlaylistRuleGroup, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ruleGroup.tree.children.forEach { node ->
            when (node) {
                is SmartPlaylistRule -> RulePill(node.field.icon, ruleSummary(node))

                is SmartRuleGroup -> RulePill(
                    Lucide.drawable.lucide_ic_brackets,
                    "${ruleMatchShortLabel(node.match)} · ${node.allRules().size}",
                )
            }
        }
        val arrow = if (ruleGroup.sortField == RuleSortField.RANDOM) {
            ""
        } else if (ruleGroup.sortAscending) {
            " ↑"
        } else {
            " ↓"
        }
        RulePill(ruleGroup.sortField.icon, sortFieldLabel(ruleGroup.sortField) + arrow)
        ruleGroup.limit?.let { limit ->
            RulePill(Lucide.drawable.lucide_ic_list_ordered, pluralStringResource(R.plurals.tracks_count, limit, limit))
        }
    }
}

@Composable
private fun RulePill(@DrawableRes icon: Int, text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = lucide(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val MILLIS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
private const val MAX_TIME_PARTS = 3
