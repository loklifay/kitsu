package dev.loklifay.kitsu.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One node of a smart playlist's condition tree: either a single rule or a nested group. */
@Serializable
sealed interface SmartRuleNode

@Serializable
@SerialName("rule")
data class SmartPlaylistRule(
    val field: RuleField,
    val operator: RuleOperator,
    val value: String,
    val secondValue: String? = null,
) : SmartRuleNode

/** A bracket in the condition: [match] decides how its [children] combine. */
@Serializable
@SerialName("group")
data class SmartRuleGroup(val match: RuleMatch = RuleMatch.ALL, val children: List<SmartRuleNode> = emptyList()) :
    SmartRuleNode

@Serializable
enum class RuleMatch {
    ALL,
    ANY,
    NONE,
}

/** A smart playlist's saved definition: the condition tree plus sorting and the track limit. */
@Serializable
data class SmartPlaylistRuleGroup(
    /** Flat rules of the legacy format, read only while [root] is absent. */
    val rules: List<SmartPlaylistRule> = emptyList(),
    val combinator: RuleCombinator = RuleCombinator.AND,
    val root: SmartRuleGroup? = null,
    val sortField: RuleSortField = RuleSortField.DATE_ADDED,
    val sortAscending: Boolean = false,
    val limit: Int? = null,
) {
    /** The condition tree, upgrading a legacy flat rule list on the fly. */
    val tree: SmartRuleGroup
        get() = root ?: SmartRuleGroup(
            match = if (combinator == RuleCombinator.OR) RuleMatch.ANY else RuleMatch.ALL,
            children = rules,
        )

    /** Replaces the tree and drops the legacy list, so the two can never disagree. */
    fun withTree(tree: SmartRuleGroup) = copy(root = tree, rules = emptyList())
}

/** Every rule in the tree, depth first, for compact summaries. */
fun SmartRuleGroup.allRules(): List<SmartPlaylistRule> = children.flatMap { child ->
    when (child) {
        is SmartPlaylistRule -> listOf(child)
        is SmartRuleGroup -> child.allRules()
    }
}

@Serializable
enum class RuleField(val displayName: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM_ARTIST("Album artist"),
    ALBUM("Album"),
    GENRE("Genre"),
    COMPOSER("Composer"),
    CONDUCTOR("Conductor"),
    WORK("Work"),
    YEAR("Year"),
    PLAY_COUNT("Play Count"),
    DATE_ADDED("Date Added"),
    LAST_PLAYED("Last played"),
    DURATION("Duration"),
    BITRATE("Bitrate"),
    BPM("BPM"),
    FORMAT("Format"),
    IS_FAVORITE("Favorite"),
}

@Serializable
enum class RuleOperator(val displayName: String) {
    EQUALS("equals"),
    NOT_EQUALS("not equals"),
    CONTAINS("contains"),
    NOT_CONTAINS("not contains"),
    STARTS_WITH("starts with"),
    ENDS_WITH("ends with"),
    GREATER_THAN(">"),
    LESS_THAN("<"),
    BETWEEN("between"),
    IN_LAST_DAYS("in the last"),
    NOT_IN_LAST_DAYS("not in the last"),
}

@Serializable
enum class RuleCombinator {
    AND,
    OR,
}

@Serializable
enum class RuleSortField(val displayName: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    YEAR("Year"),
    PLAY_COUNT("Play Count"),
    DATE_ADDED("Date Added"),
    LAST_PLAYED("Last played"),
    DURATION("Duration"),
    BPM("BPM"),
    RANDOM("Random"),
}

/** How a rule's value should be entered and interpreted. */
enum class RuleValueKind {
    TEXT,
    NUMBER,

    /** Stored in seconds. */
    DURATION,

    /** Stored as a number of days for the *_IN_LAST_DAYS operators, epoch millis otherwise. */
    DATE,
    BOOLEAN,
}

val RuleField.valueKind: RuleValueKind
    get() = when (this) {
        RuleField.TITLE, RuleField.ARTIST, RuleField.ALBUM_ARTIST,
        RuleField.ALBUM, RuleField.GENRE, RuleField.FORMAT,
        RuleField.COMPOSER, RuleField.CONDUCTOR, RuleField.WORK,
        -> RuleValueKind.TEXT

        RuleField.YEAR, RuleField.PLAY_COUNT, RuleField.BITRATE, RuleField.BPM -> RuleValueKind.NUMBER

        RuleField.DURATION -> RuleValueKind.DURATION

        RuleField.DATE_ADDED, RuleField.LAST_PLAYED -> RuleValueKind.DATE

        RuleField.IS_FAVORITE -> RuleValueKind.BOOLEAN
    }

fun operatorsForField(field: RuleField): List<RuleOperator> = when (field.valueKind) {
    RuleValueKind.TEXT -> listOf(
        RuleOperator.CONTAINS,
        RuleOperator.NOT_CONTAINS,
        RuleOperator.EQUALS,
        RuleOperator.NOT_EQUALS,
        RuleOperator.STARTS_WITH,
        RuleOperator.ENDS_WITH,
    )

    RuleValueKind.NUMBER, RuleValueKind.DURATION -> listOf(
        RuleOperator.GREATER_THAN,
        RuleOperator.LESS_THAN,
        RuleOperator.EQUALS,
        RuleOperator.NOT_EQUALS,
        RuleOperator.BETWEEN,
    )

    RuleValueKind.DATE -> listOf(
        RuleOperator.IN_LAST_DAYS,
        RuleOperator.NOT_IN_LAST_DAYS,
    )

    RuleValueKind.BOOLEAN -> listOf(RuleOperator.EQUALS)
}

/** The starting value of a new rule; it already matches something. */
fun defaultValueFor(field: RuleField): String = when (field.valueKind) {
    RuleValueKind.TEXT -> ""
    RuleValueKind.NUMBER -> if (field == RuleField.YEAR) "2020" else "0"
    RuleValueKind.DURATION -> "180"
    RuleValueKind.DATE -> "30"
    RuleValueKind.BOOLEAN -> "true"
}
