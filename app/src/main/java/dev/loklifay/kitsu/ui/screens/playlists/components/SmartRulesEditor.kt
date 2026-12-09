package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.RuleMatch
import dev.loklifay.kitsu.domain.model.RuleOperator
import dev.loklifay.kitsu.domain.model.RuleSortField
import dev.loklifay.kitsu.domain.model.RuleValueKind
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleNode
import dev.loklifay.kitsu.domain.model.defaultValueFor
import dev.loklifay.kitsu.domain.model.operatorsForField
import dev.loklifay.kitsu.domain.model.valueKind
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.RulerPicker
import dev.loklifay.kitsu.ui.components.common.SingleChoiceSheet
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

@Composable
fun ruleFieldLabel(field: RuleField): String = stringResource(
    when (field) {
        RuleField.TITLE -> R.string.rule_field_title
        RuleField.ARTIST -> R.string.rule_field_artist
        RuleField.ALBUM_ARTIST -> R.string.rule_field_album_artist
        RuleField.ALBUM -> R.string.rule_field_album
        RuleField.GENRE -> R.string.rule_field_genre
        RuleField.COMPOSER -> R.string.rule_field_composer
        RuleField.CONDUCTOR -> R.string.rule_field_conductor
        RuleField.WORK -> R.string.rule_field_work
        RuleField.YEAR -> R.string.rule_field_year
        RuleField.PLAY_COUNT -> R.string.rule_field_play_count
        RuleField.DATE_ADDED -> R.string.rule_field_date_added
        RuleField.LAST_PLAYED -> R.string.rule_field_last_played
        RuleField.DURATION -> R.string.rule_field_duration
        RuleField.BITRATE -> R.string.rule_field_bitrate
        RuleField.BPM -> R.string.rule_field_bpm
        RuleField.FORMAT -> R.string.rule_field_format
        RuleField.IS_FAVORITE -> R.string.rule_field_favorite
    },
)

@Composable
fun ruleOperatorLabel(operator: RuleOperator): String = stringResource(
    when (operator) {
        RuleOperator.EQUALS -> R.string.rule_op_equals
        RuleOperator.NOT_EQUALS -> R.string.rule_op_not_equals
        RuleOperator.CONTAINS -> R.string.rule_op_contains
        RuleOperator.NOT_CONTAINS -> R.string.rule_op_not_contains
        RuleOperator.STARTS_WITH -> R.string.rule_op_starts_with
        RuleOperator.ENDS_WITH -> R.string.rule_op_ends_with
        RuleOperator.GREATER_THAN -> R.string.rule_op_greater
        RuleOperator.LESS_THAN -> R.string.rule_op_less
        RuleOperator.BETWEEN -> R.string.rule_op_between
        RuleOperator.IN_LAST_DAYS -> R.string.rule_op_in_last
        RuleOperator.NOT_IN_LAST_DAYS -> R.string.rule_op_not_in_last
    },
)

@Composable
fun sortFieldLabel(field: RuleSortField): String = stringResource(
    when (field) {
        RuleSortField.TITLE -> R.string.rule_field_title
        RuleSortField.ARTIST -> R.string.rule_field_artist
        RuleSortField.ALBUM -> R.string.rule_field_album
        RuleSortField.YEAR -> R.string.rule_field_year
        RuleSortField.PLAY_COUNT -> R.string.rule_field_play_count
        RuleSortField.DATE_ADDED -> R.string.rule_field_date_added
        RuleSortField.LAST_PLAYED -> R.string.rule_field_last_played
        RuleSortField.DURATION -> R.string.rule_field_duration
        RuleSortField.BPM -> R.string.rule_field_bpm
        RuleSortField.RANDOM -> R.string.rule_sort_random
    },
)

/** "ALL rules" / "ANY rule" / "NO rule": the wording used for the outermost group. */
@Composable
fun ruleMatchLabel(match: RuleMatch): String = stringResource(
    when (match) {
        RuleMatch.ALL -> R.string.smart_all_rules
        RuleMatch.ANY -> R.string.smart_any_rule
        RuleMatch.NONE -> R.string.smart_none_rule
    },
)

/** "ALL of" / "ANY of" / "NONE of": the shorter wording that fits a nested group's header. */
@Composable
fun ruleMatchShortLabel(match: RuleMatch): String = stringResource(
    when (match) {
        RuleMatch.ALL -> R.string.smart_match_all_short
        RuleMatch.ANY -> R.string.smart_match_any_short
        RuleMatch.NONE -> R.string.smart_match_none_short
    },
)

/** The rules block of the smart playlist editor; [onRemove] takes a node out by path. */
@Composable
fun SmartRulesEditor(
    ruleGroup: SmartPlaylistRuleGroup,
    onRuleGroupChange: (SmartPlaylistRuleGroup) -> Unit,
    genreSuggestions: List<String>,
    modifier: Modifier = Modifier,
    onRemove: ((RulePath) -> Unit)? = null,
    onTick: () -> Unit = {},
) {
    val remove: (RulePath) -> Unit = onRemove ?: { path ->
        ruleGroup.tree.removeAt(path)?.let { onRuleGroupChange(ruleGroup.withTree(it.group)) }
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        EditorSection(stringResource(R.string.smart_match)) {
            SlidingSegmentedControl(
                options = RuleMatch.entries.map { ruleMatchLabel(it) },
                selectedIndex = ruleGroup.tree.match.ordinal,
                onSelect = { index ->
                    onRuleGroupChange(ruleGroup.withTree(ruleGroup.tree.copy(match = RuleMatch.entries[index])))
                },
            )
            Spacer(modifier = Modifier.height(14.dp))
            RuleChildren(
                group = ruleGroup.tree,
                path = emptyList(),
                genreSuggestions = genreSuggestions,
                onGroupChange = { onRuleGroupChange(ruleGroup.withTree(it)) },
                onRemove = remove,
            )
            Spacer(modifier = Modifier.height(12.dp))
            RuleTemplates(
                onAdd = { rule ->
                    val tree = ruleGroup.tree
                    onRuleGroupChange(ruleGroup.withTree(tree.copy(children = tree.children + rule)))
                },
            )
        }

        EditorSection(stringResource(R.string.smart_sort_by)) {
            ChoiceButton(
                label = sortFieldLabel(ruleGroup.sortField),
                icon = ruleGroup.sortField.icon,
                title = stringResource(R.string.smart_sort_by),
                options = RuleSortField.entries.map { it to sortFieldLabel(it) },
                selected = ruleGroup.sortField,
                optionIcon = { it.icon },
                onSelect = { onRuleGroupChange(ruleGroup.copy(sortField = it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            AnimatedVisibility(visible = ruleGroup.sortField != RuleSortField.RANDOM) {
                SlidingSegmentedControl(
                    options = listOf(stringResource(R.string.smart_asc), stringResource(R.string.smart_desc)),
                    selectedIndex = if (ruleGroup.sortAscending) 0 else 1,
                    onSelect = { onRuleGroupChange(ruleGroup.copy(sortAscending = it == 0)) },
                    icons = listOf(
                        lucide(Lucide.drawable.lucide_ic_arrow_up_narrow_wide),
                        lucide(Lucide.drawable.lucide_ic_arrow_down_wide_narrow),
                    ),
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        EditorSection(stringResource(R.string.smart_limit)) {
            LimitEditor(
                limit = ruleGroup.limit,
                onLimitChange = { onRuleGroupChange(ruleGroup.copy(limit = it)) },
                onTick = onTick,
            )
        }
    }
}

@Composable
private fun EditorSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
        )
        Surface(
            shape = SECTION_SHAPE,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), content = content)
        }
    }
}

@Composable
private fun LimitEditor(limit: Int?, onLimitChange: (Int?) -> Unit, onTick: () -> Unit) {
    val label = stringResource(R.string.smart_limit)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (limit == null) {
                stringResource(R.string.smart_no_limit)
            } else {
                pluralStringResource(R.plurals.tracks_count, limit, limit)
            },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        KitsuSwitch(
            checked = limit != null,
            onCheckedChange = { enabled -> onLimitChange(if (enabled) DEFAULT_LIMIT else null) },
        )
    }
    AnimatedVisibility(visible = limit != null) {
        RulerPicker(
            range = LIMIT_RANGE,
            value = limit ?: DEFAULT_LIMIT,
            onValueChange = { onLimitChange(it) },
            label = label,
            majorEvery = LIMIT_MAJOR,
            onTick = onTick,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** A group's children plus its two add buttons, shared by the root and every nested group. */
@Composable
private fun RuleChildren(
    group: SmartRuleGroup,
    path: RulePath,
    genreSuggestions: List<String>,
    onGroupChange: (SmartRuleGroup) -> Unit,
    onRemove: (RulePath) -> Unit,
) {
    fun replaceChild(index: Int, node: SmartRuleNode) =
        onGroupChange(group.copy(children = group.children.toMutableList().also { it[index] = node }))

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        group.children.forEachIndexed { index, child ->
            when (child) {
                is SmartPlaylistRule -> RuleCard(
                    rule = child,
                    genreSuggestions = genreSuggestions,
                    accentColor = railColor(path.size),
                    onRuleChange = { replaceChild(index, it) },
                    onRemove = { onRemove(path + index) },
                )

                is SmartRuleGroup -> NestedGroupCard(
                    group = child,
                    path = path + index,
                    genreSuggestions = genreSuggestions,
                    onGroupChange = { replaceChild(index, it) },
                    onRemove = onRemove,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = { onGroupChange(group.copy(children = group.children + newRule())) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(lucide(Lucide.drawable.lucide_ic_plus), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.smart_add_rule), maxLines = 1)
            }
            TextButton(
                onClick = {
                    val nested = SmartRuleGroup(match = RuleMatch.ANY, children = listOf(newRule()))
                    onGroupChange(group.copy(children = group.children + nested))
                },
            ) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_brackets),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.smart_add_group), maxLines = 1)
            }
        }
    }
}

/** Ready-made rules for the conditions people reach for most; a tap adds one to the outer group. */
@Composable
private fun RuleTemplates(onAdd: (SmartPlaylistRule) -> Unit) {
    Column {
        Text(
            text = stringResource(R.string.smart_templates),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RULE_TEMPLATES.forEach { template ->
                KitsuChip(
                    label = stringResource(template.label),
                    selected = false,
                    onClick = { onAdd(template.rule) },
                    icon = template.rule.field.icon,
                    role = Role.Button,
                )
            }
        }
    }
}

private class RuleTemplate(val label: Int, val rule: SmartPlaylistRule)

private val RULE_TEMPLATES = listOf(
    RuleTemplate(
        R.string.smart_template_favorites,
        SmartPlaylistRule(RuleField.IS_FAVORITE, RuleOperator.EQUALS, "true"),
    ),
    RuleTemplate(
        R.string.smart_template_recent,
        SmartPlaylistRule(RuleField.DATE_ADDED, RuleOperator.IN_LAST_DAYS, "30"),
    ),
    RuleTemplate(
        R.string.smart_template_forgotten,
        SmartPlaylistRule(RuleField.LAST_PLAYED, RuleOperator.NOT_IN_LAST_DAYS, "90"),
    ),
    RuleTemplate(
        R.string.smart_template_often,
        SmartPlaylistRule(RuleField.PLAY_COUNT, RuleOperator.GREATER_THAN, "9"),
    ),
    RuleTemplate(
        R.string.smart_template_long,
        SmartPlaylistRule(RuleField.DURATION, RuleOperator.GREATER_THAN, "600"),
    ),
)

/** A bracket inside the condition: its own match mode, its own children, removable as a whole. */
@Composable
private fun NestedGroupCard(
    group: SmartRuleGroup,
    path: RulePath,
    genreSuggestions: List<String>,
    onGroupChange: (SmartRuleGroup) -> Unit,
    onRemove: (RulePath) -> Unit,
) {
    RailCard(accent = railColor(path.size), surfaceAlpha = NESTED_SURFACE_ALPHA) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SlidingSegmentedControl(
                options = RuleMatch.entries.map { ruleMatchShortLabel(it) },
                selectedIndex = group.match.ordinal,
                onSelect = { onGroupChange(group.copy(match = RuleMatch.entries[it])) },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onRemove(path) }) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.smart_remove_group),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        RuleChildren(
            group = group,
            path = path,
            genreSuggestions = genreSuggestions,
            onGroupChange = onGroupChange,
            onRemove = onRemove,
        )
    }
}

private fun newRule() = SmartPlaylistRule(
    field = RuleField.GENRE,
    operator = operatorsForField(RuleField.GENRE).first(),
    value = defaultValueFor(RuleField.GENRE),
)

@Composable
private fun RuleCard(
    rule: SmartPlaylistRule,
    genreSuggestions: List<String>,
    accentColor: Color,
    onRuleChange: (SmartPlaylistRule) -> Unit,
    onRemove: () -> Unit,
) {
    val operators = operatorsForField(rule.field)
    RailCard(accent = accentColor, surfaceAlpha = 1f) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChoiceButton(
                label = ruleFieldLabel(rule.field),
                icon = rule.field.icon,
                title = stringResource(R.string.smart_rule_field),
                options = RuleField.entries.map { it to ruleFieldLabel(it) },
                selected = rule.field,
                optionIcon = { it.icon },
                onSelect = { field -> onRuleChange(rule.withField(field)) },
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (operators.size > 1) {
                ChoiceButton(
                    label = ruleOperatorLabel(rule.operator),
                    icon = null,
                    title = ruleFieldLabel(rule.field),
                    options = operators.map { it to ruleOperatorLabel(it) },
                    selected = rule.operator,
                    optionIcon = null,
                    onSelect = { onRuleChange(rule.copy(operator = it)) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            IconButton(onClick = onRemove) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_x),
                    contentDescription = stringResource(R.string.smart_remove_rule),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        RuleValueInput(rule = rule, genreSuggestions = genreSuggestions, onRuleChange = onRuleChange)
    }
}

/** A new field keeps the operator and value when they still make sense for it. */
private fun SmartPlaylistRule.withField(field: RuleField): SmartPlaylistRule {
    val ops = operatorsForField(field)
    return copy(
        field = field,
        operator = if (operator in ops) operator else ops.first(),
        value = if (field.valueKind == this.field.valueKind) value else defaultValueFor(field),
    )
}

@Composable
private fun RailCard(accent: Color, surfaceAlpha: Float, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.L),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = surfaceAlpha),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .padding(start = 10.dp)
                    .width(3.dp)
                    .height(RAIL_HEIGHT)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp), content = content)
        }
    }
}

/** Nesting level colour, cycled so a bracket is visually distinct from the one holding it. */
@Composable
private fun railColor(depth: Int): Color = when (depth % RAIL_COLORS) {
    0 -> MaterialTheme.colorScheme.tertiary
    1 -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.secondary
}

@Composable
private fun RuleValueInput(
    rule: SmartPlaylistRule,
    genreSuggestions: List<String>,
    onRuleChange: (SmartPlaylistRule) -> Unit,
) {
    when (rule.field.valueKind) {
        RuleValueKind.BOOLEAN -> SlidingSegmentedControl(
            options = listOf(stringResource(R.string.rule_value_yes), stringResource(R.string.rule_value_no)),
            selectedIndex = if (rule.value.equals("true", ignoreCase = true)) 0 else 1,
            onSelect = { onRuleChange(rule.copy(value = (it == 0).toString())) },
        )

        RuleValueKind.DATE -> Column {
            NumberField(
                value = rule.value,
                onValueChange = { onRuleChange(rule.copy(value = it)) },
                suffix = stringResource(R.string.rule_unit_days),
                modifier = Modifier.width(VALUE_FIELD_WIDTH),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RECENCY_PRESET_DAYS.forEach { days ->
                    KitsuChip(
                        label = pluralStringResource(R.plurals.rule_days, days, days),
                        selected = rule.value.trim() == days.toString(),
                        onClick = { onRuleChange(rule.copy(value = days.toString())) },
                        role = Role.RadioButton,
                    )
                }
            }
        }

        RuleValueKind.DURATION -> Row(verticalAlignment = Alignment.CenterVertically) {
            DurationField(
                seconds = rule.value,
                onSecondsChange = { onRuleChange(rule.copy(value = it)) },
                modifier = Modifier.width(VALUE_FIELD_WIDTH),
            )
            if (rule.operator == RuleOperator.BETWEEN) {
                BetweenLabel()
                DurationField(
                    seconds = rule.secondValue.orEmpty(),
                    onSecondsChange = { onRuleChange(rule.copy(secondValue = it)) },
                    modifier = Modifier.width(VALUE_FIELD_WIDTH),
                )
            }
        }

        RuleValueKind.NUMBER -> Row(verticalAlignment = Alignment.CenterVertically) {
            NumberField(
                value = rule.value,
                onValueChange = { onRuleChange(rule.copy(value = it)) },
                suffix = if (rule.field == RuleField.BITRATE) stringResource(R.string.rule_unit_kbps) else null,
                modifier = Modifier.width(VALUE_FIELD_WIDTH),
            )
            if (rule.operator == RuleOperator.BETWEEN) {
                BetweenLabel()
                NumberField(
                    value = rule.secondValue.orEmpty(),
                    onValueChange = { onRuleChange(rule.copy(secondValue = it)) },
                    suffix = null,
                    modifier = Modifier.width(VALUE_FIELD_WIDTH),
                )
            }
        }

        RuleValueKind.TEXT -> Column {
            RuleTextField(
                value = rule.value,
                onValueChange = { onRuleChange(rule.copy(value = it)) },
                placeholder = stringResource(R.string.common_value),
                modifier = Modifier.fillMaxWidth(),
            )
            if (rule.field == RuleField.GENRE && genreSuggestions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    genreSuggestions.take(GENRE_SUGGESTIONS).forEach { genre ->
                        KitsuChip(
                            label = genre,
                            selected = rule.value == genre,
                            onClick = { onRuleChange(rule.copy(value = genre)) },
                            role = Role.RadioButton,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BetweenLabel() {
    Text(
        text = stringResource(R.string.common_and),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 10.dp),
    )
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    suffix: String?,
    modifier: Modifier = Modifier,
) {
    RuleTextField(
        value = value,
        onValueChange = onValueChange,
        suffix = suffix,
        inputTransformation = DigitsOnly,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/** A length typed as `m:ss`, stored as seconds; the text stays as typed unless the value changes elsewhere. */
@Composable
private fun DurationField(seconds: String, onSecondsChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberTextFieldState(formatRuleSeconds(seconds.toLongOrNull() ?: 0L))
    val currentOnChange by rememberUpdatedState(onSecondsChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            parseRuleDuration(text)?.let { parsed ->
                if (parsed.toString() != seconds) currentOnChange(parsed.toString())
            }
        }
    }
    LaunchedEffect(seconds) {
        val stored = seconds.toLongOrNull() ?: 0L
        if (parseRuleDuration(state.text.toString()) != stored) {
            state.setTextAndPlaceCursorAtEnd(formatRuleSeconds(stored))
        }
    }
    KitsuTextField(
        state = state,
        placeholder = "0:00",
        inputTransformation = DigitsAndColons,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/**
 * The text lives here and goes up one-way; the rule returns through a StateFlow a dispatch later.
 * An echo of a sent value is skipped, any other change replaces the text.
 */
@Composable
internal fun RuleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    suffix: String? = null,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val state = rememberTextFieldState(value)
    val sent = remember { ArrayDeque<String>() }
    var known by remember { mutableStateOf(value) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text == known) return@collect
            known = text
            sent.addLast(text)
            currentOnValueChange(text)
        }
    }
    LaunchedEffect(value) {
        val echo = sent.indexOf(value)
        if (echo >= 0) {
            repeat(echo + 1) { sent.removeFirst() }
            return@LaunchedEffect
        }
        sent.clear()
        known = value
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }

    KitsuTextField(
        state = state,
        placeholder = placeholder,
        suffix = suffix,
        inputTransformation = inputTransformation,
        keyboardOptions = keyboardOptions,
        modifier = modifier,
    )
}

private object DigitsOnly : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (!asCharSequence().all(Char::isDigit)) revertAllChanges()
    }
}

private object DigitsAndColons : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (!asCharSequence().all { it.isDigit() || it == ':' }) revertAllChanges()
    }
}

/** A compact trigger that reads as a chip and opens the choice as a sheet, icons beside the options. */
@Composable
private fun <T> ChoiceButton(
    label: String,
    @DrawableRes icon: Int?,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    optionIcon: ((T) -> Int)?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(KitsuRadius.TILE),
        color = MaterialTheme.colorScheme.surface,
        onClick = { open = true },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 44.dp).padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = lucide(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                lucide(Lucide.drawable.lucide_ic_chevron_down),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    if (open) {
        SingleChoiceSheet(
            title = title,
            options = options,
            selectedKey = selected,
            onSelect = onSelect,
            onDismiss = { open = false },
            optionIcon = optionIcon?.let { iconOf ->
                { key ->
                    Icon(imageVector = lucide(iconOf(key)), contentDescription = null, modifier = Modifier.size(22.dp))
                }
            },
        )
    }
}

private val SECTION_SHAPE = RoundedCornerShape(KitsuRadius.XXL)
private val RECENCY_PRESET_DAYS = listOf(7, 30, 90, 365)
private const val DEFAULT_LIMIT = 50
private val LIMIT_RANGE = 1..1000
private const val LIMIT_MAJOR = 10
private val VALUE_FIELD_WIDTH = 120.dp
private val RAIL_HEIGHT = 44.dp
private const val GENRE_SUGGESTIONS = 12
private const val NESTED_SURFACE_ALPHA = 0.5f
private const val RAIL_COLORS = 3
