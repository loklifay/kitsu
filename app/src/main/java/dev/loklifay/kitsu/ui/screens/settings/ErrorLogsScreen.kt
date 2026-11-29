package dev.loklifay.kitsu.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.AppBarTitle
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.ReleaseFocusWithKeyboard
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.components.common.SingleChoiceSheet
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.ErrorLogsViewModel
import dev.loklifay.kitsu.ui.viewmodels.LogFilter
import dev.loklifay.kitsu.ui.viewmodels.LogPeriod
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The log screen for everything written through `KitsuLog`, grouped by day, with severity and text filters. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ErrorLogsScreen(onNavigateBack: () -> Unit = {}, viewModel: ErrorLogsViewModel = hiltViewModel()) {
    val logs by viewModel.filteredLogs.collectAsStateWithLifecycle()
    val logCount by viewModel.logCount.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val severityCounts by viewModel.severityCounts.collectAsStateWithLifecycle()
    val categories by viewModel.presentCategories.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()

    var showClearDialog by remember { mutableStateOf(false) }
    var expandedLogId by remember { mutableStateOf<Long?>(null) }

    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AppBarTitle(
                        title = stringResource(R.string.logs_title),
                        subtitle = if (filter.isActive) {
                            stringResource(R.string.logs_count_shown, logs.size, logCount)
                        } else {
                            pluralStringResource(R.plurals.logs_entries, logCount, logCount)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.exportLogs(
                                onReady = context::startActivity,
                                onFailed = { context.showToast(R.string.logs_export_failed, ToastType.ERROR) },
                            )
                        },
                        enabled = !isExporting && logCount > 0,
                    ) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_share_2),
                            contentDescription = stringResource(R.string.logs_export),
                        )
                    }
                    IconButton(onClick = { showClearDialog = true }, enabled = logCount > 0) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_trash_2),
                            contentDescription = stringResource(R.string.logs_clear),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
            FilterPanel(
                filter = filter,
                severityCounts = severityCounts,
                categories = categories,
                onQuery = viewModel::setQuery,
                onSeverity = viewModel::setSeverityFilter,
                onCategory = viewModel::setCategoryFilter,
                onPeriod = viewModel::setPeriod,
                onClearFilters = viewModel::clearFilters,
            )

            if (logs.isEmpty()) {
                EmptyState(filtered = filter.isActive)
            } else {
                val days = remember(logs) { logs.groupByDay() }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 16.dp + LocalBottomOverlayPadding.current),
                ) {
                    days.forEach { (dayStart, entries) ->
                        item(key = "day_$dayStart") { DayHeader(dayStart) }
                        items(entries, key = { it.id }) { log ->
                            LogRow(
                                log = log,
                                expanded = expandedLogId == log.id,
                                onToggle = { expandedLogId = if (expandedLogId == log.id) null else log.id },
                                onCopy = { copyToClipboard(context, viewModel.formatLogForShare(log)) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        KitsuDialog(
            onDismiss = { showClearDialog = false },
            title = stringResource(R.string.logs_clear_title),
            confirm = DialogAction(
                label = stringResource(R.string.action_clear),
                destructive = true,
                onClick = {
                    viewModel.clearLogs()
                    showClearDialog = false
                },
            ),
        ) {
            DialogMessage(stringResource(R.string.logs_clear_message))
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun FilterPanel(
    filter: LogFilter,
    severityCounts: Map<String, Int>,
    categories: List<String>,
    onQuery: (String) -> Unit,
    onSeverity: (String?) -> Unit,
    onCategory: (String?) -> Unit,
    onPeriod: (LogPeriod) -> Unit,
    onClearFilters: () -> Unit,
) {
    // Typed text stays local: a round trip through the ViewModel's flow drops fast keystrokes.
    var query by rememberSaveable { mutableStateOf(filter.query) }
    var fieldFocused by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.logs_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        onQuery(it)
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { fieldFocused = it.isFocused },
                )
                ReleaseFocusWithKeyboard(fieldFocused)
            }
            if (filter.isActive) {
                IconButton(
                    onClick = {
                        query = ""
                        onClearFilters()
                    },
                ) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_x),
                        contentDescription = stringResource(R.string.logs_reset_filters),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        PillRow {
            PeriodPill(selected = filter.period, onSelect = onPeriod)
            SEVERITIES.forEach { severity ->
                val count = severityCounts[severity] ?: 0
                if (count == 0 && filter.severity != severity) return@forEach
                LogPill(
                    label = severityLabel(severity),
                    count = count,
                    selected = filter.severity == severity,
                    dot = severityColor(severity),
                ) { onSeverity(severity.takeIf { filter.severity != it }) }
            }
        }

        if (categories.size > 1) {
            PillRow {
                categories.forEach { category ->
                    LogPill(label = categoryLabel(category), selected = filter.category == category) {
                        onCategory(category.takeIf { filter.category != it })
                    }
                }
            }
        }
    }
}

/** The window is one choice out of four, not a set to combine: a pill that opens the choice sheet. */
@Composable
private fun PeriodPill(selected: LogPeriod, onSelect: (LogPeriod) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.logs_period)

    Row(
        modifier = Modifier
            .height(PILL_HEIGHT)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClickLabel = title) { open = true }
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = periodLabel(selected),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(16.dp),
        )
    }

    if (open) {
        SingleChoiceSheet(
            title = title,
            options = LogPeriod.entries.map { it to periodLabel(it) },
            selectedKey = selected,
            onSelect = onSelect,
            onDismiss = { open = false },
            optionIcon = { period ->
                Icon(
                    imageVector = lucide(periodIcon(period)),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            },
        )
    }
}

private fun periodIcon(period: LogPeriod): Int = when (period) {
    LogPeriod.HOUR -> Lucide.drawable.lucide_ic_clock
    LogPeriod.DAY -> Lucide.drawable.lucide_ic_sun
    LogPeriod.WEEK -> Lucide.drawable.lucide_ic_calendar_days
    LogPeriod.ALL -> Lucide.drawable.lucide_ic_infinity
}

@Composable
private fun PillRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun LogPill(label: String, selected: Boolean, count: Int? = null, dot: Color? = null, onClick: () -> Unit) {
    val container = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainer
    val content = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .height(PILL_HEIGHT)
            .clip(CircleShape)
            .background(container)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(modifier = Modifier.size(6.dp).background(dot, CircleShape))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = content)
        if (count != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = content.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun DayHeader(dayStart: Long) {
    SectionLabel(
        text = DateUtils.getRelativeTimeSpanString(dayStart, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS)
            .toString(),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** One entry: the severity is a dot beside the tag. */
@Composable
private fun LogRow(log: ErrorLogEntity, expanded: Boolean, onToggle: () -> Unit, onCopy: () -> Unit) {
    val accent = severityColor(log.severity)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(8.dp).background(accent, CircleShape))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = log.tag ?: categoryLabel(log.category),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = timeFormat.format(Date(log.timestamp)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = log.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(modifier = Modifier.padding(start = 16.dp, top = 10.dp)) {
                log.stackTrace?.let { trace ->
                    Text(
                        text = trace,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(KitsuRadius.M))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${severityLabel(log.severity)} · ${categoryLabel(log.category)} · " +
                            log.appVersion,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onCopy) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_copy),
                            contentDescription = stringResource(R.string.logs_copy),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Entries arrive newest first, so a day is a run of neighbours. */
private fun List<ErrorLogEntity>.groupByDay(): List<Pair<Long, List<ErrorLogEntity>>> {
    val calendar = Calendar.getInstance()
    val days = LinkedHashMap<Long, MutableList<ErrorLogEntity>>()
    forEach { log ->
        calendar.timeInMillis = log.timestamp
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        days.getOrPut(calendar.timeInMillis) { mutableListOf() }.add(log)
    }
    return days.toList()
}

@Composable
private fun EmptyState(filtered: Boolean) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(if (filtered) R.string.logs_empty_filtered_all else R.string.logs_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.logs_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun severityLabel(severity: String) = stringResource(
    when (severity) {
        "FATAL" -> R.string.log_severity_fatal
        "ERROR" -> R.string.log_severity_error
        "WARNING" -> R.string.log_severity_warning
        "INFO" -> R.string.log_severity_info
        else -> R.string.log_severity_debug
    },
)

@Composable
private fun categoryLabel(category: String) = stringResource(
    when (category) {
        "PLAYBACK" -> R.string.log_category_playback
        "FILE_SYSTEM" -> R.string.log_category_file_system
        "DATABASE" -> R.string.log_category_database
        "NETWORK" -> R.string.log_category_network
        "SCANNER" -> R.string.log_category_scanner
        "INTEGRATION" -> R.string.log_category_integration
        else -> R.string.log_category_general
    },
)

@Composable
private fun periodLabel(period: LogPeriod) = stringResource(
    when (period) {
        LogPeriod.HOUR -> R.string.logs_period_hour
        LogPeriod.DAY -> R.string.logs_period_day
        LogPeriod.WEEK -> R.string.logs_period_week
        LogPeriod.ALL -> R.string.logs_period_all
    },
)

@Composable
private fun severityColor(severity: String): Color = when (severity) {
    "FATAL" -> MaterialTheme.colorScheme.error
    "ERROR" -> MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
    "WARNING" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.outline
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("", text))
    context.showToast(R.string.logs_copied, ToastType.SUCCESS)
}

private val SEVERITIES = listOf("FATAL", "ERROR", "WARNING", "INFO", "DEBUG")

private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

private val PILL_HEIGHT = 32.dp
