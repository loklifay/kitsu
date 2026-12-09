package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.scanner.LibraryScope
import dev.loklifay.kitsu.data.scanner.countFoldersHiddenBy
import dev.loklifay.kitsu.data.scanner.segmentsBelowVolume
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberSheetCloser
import dev.loklifay.kitsu.ui.components.common.segmentShape

/** Folders phones fill with sounds that are not music; each is a whole-name, case-blind pattern. */
private val RULE_TEMPLATES = listOf(
    "Ringtones",
    "Notifications",
    "Alarms",
    "Recordings",
    "Podcasts?",
    "WhatsApp.*",
    "Telegram.*",
    "Voice.*",
)

/** How many matching folders a rule lists before it only counts the rest. */
private const val LISTED_FOLDERS = 12
private const val TEMPLATES_PER_ROW = 2

/** Edits hidden-folder rules as a draft, saved only on "Save", so a half-typed expression never reaches the scan. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HiddenFolderRulesSheet(
    rules: List<String>,
    libraryFolders: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val draft = remember { mutableStateListOf(*rules.toTypedArray()) }
    var input by remember { mutableStateOf("") }
    val inputRule = remember(input) { input.takeIf { it.isNotBlank() }?.let(LibraryScope::compilePatternOrNull) }
    val inputInvalid = input.isNotBlank() && inputRule == null
    val templates = RULE_TEMPLATES.filter { it !in draft }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = rememberSheetCloser(state, onDismiss)

    KitsuBottomSheet(onDismiss = onDismiss, sheetState = state) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(R.string.library_hidden_rules))
            Text(
                text = stringResource(R.string.library_hidden_rules_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            if (draft.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    draft.forEachIndexed { index, rule ->
                        RuleBlock(
                            rule = rule,
                            libraryFolders = libraryFolders,
                            index = index,
                            count = draft.size,
                            onRemove = { draft.remove(rule) },
                        )
                    }
                }
            }

            if (templates.isNotEmpty()) {
                GroupLabel(stringResource(R.string.library_hidden_rules_templates))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = TEMPLATES_PER_ROW,
                ) {
                    templates.forEach { template ->
                        val matches = LibraryScope.compilePatternOrNull(template)
                            ?.let { countFoldersHiddenBy(it, libraryFolders) } ?: 0
                        TemplateChip(
                            template = template,
                            matches = matches,
                            onClick = { draft.add(template) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            KitsuTextField(
                value = input,
                onValueChange = { input = it },
                label = stringResource(R.string.library_hidden_rules_pattern),
                isError = inputInvalid,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                supportingText = when {
                    inputInvalid -> stringResource(R.string.library_hidden_rules_invalid)

                    inputRule != null -> stringResource(
                        R.string.library_hidden_rules_matches,
                        countFoldersHiddenBy(inputRule, libraryFolders),
                    )

                    else -> null
                },
                trailingIcon = {
                    IconButton(
                        enabled = inputRule != null && input !in draft,
                        onClick = {
                            draft.add(input)
                            input = ""
                        },
                    ) {
                        Icon(lucide(Lucide.drawable.lucide_ic_plus), stringResource(R.string.action_add))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            DialogActionRow(
                confirm = DialogAction(stringResource(R.string.action_save)) {
                    onSave(draft.toList())
                    close()
                },
                dismiss = DialogAction(stringResource(R.string.action_cancel), onClick = close),
            )
        }
    }
}

@Composable
private fun RuleBlock(rule: String, libraryFolders: List<String>, index: Int, count: Int, onRemove: () -> Unit) {
    val regex = remember(rule) { LibraryScope.compilePatternOrNull(rule) }
    val matched = remember(regex, libraryFolders) {
        regex?.let { pattern -> libraryFolders.filter { path -> segmentsBelowVolume(path).any(pattern::matches) } }
    }
    var open by remember { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (open) HALF_TURN else 0f, label = "rule_chevron")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(segmentShape(index, count))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !matched.isNullOrEmpty(), role = Role.Button) { open = !open }
                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rule,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                )
                Text(
                    text = if (matched == null) {
                        stringResource(R.string.library_hidden_rules_invalid)
                    } else {
                        stringResource(R.string.library_hidden_rules_matches, matched.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (matched == null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (!matched.isNullOrEmpty()) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevron),
                )
            }
            IconButton(onClick = onRemove) {
                Icon(lucide(Lucide.drawable.lucide_ic_trash_2), stringResource(R.string.action_remove))
            }
        }
        AnimatedVisibility(
            visible = open && !matched.isNullOrEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                matched.orEmpty().take(LISTED_FOLDERS).forEach { path ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_folder),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = path,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                        )
                    }
                }
                val rest = matched.orEmpty().size - LISTED_FOLDERS
                if (rest > 0) {
                    Text(
                        text = stringResource(R.string.library_hidden_rules_more, rest),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateChip(template: String, matches: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_plus),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = template,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (matches > 0) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$matches",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private const val HALF_TURN = 180f
