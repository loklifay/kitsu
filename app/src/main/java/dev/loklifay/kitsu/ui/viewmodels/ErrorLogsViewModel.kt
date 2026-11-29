package dev.loklifay.kitsu.ui.viewmodels

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import dev.loklifay.kitsu.data.search.toCaseFoldingGlob
import dev.loklifay.kitsu.domain.service.ErrorLoggingService
import dev.loklifay.kitsu.util.KitsuLog
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ErrorLogsViewModel @Inject constructor(private val errorLoggingService: ErrorLoggingService) : ViewModel() {

    private val _filter = MutableStateFlow(LogFilter())
    val filter: StateFlow<LogFilter> = _filter.asStateFlow()

    /** Every narrowing happens in SQL before the cap, so older matches are not hidden. */
    val filteredLogs: StateFlow<List<ErrorLogEntity>> = _filter
        .flatMapLatest { filter ->
            errorLoggingService.observeFiltered(
                severity = filter.severity,
                category = filter.category,
                since = filter.since(System.currentTimeMillis()),
                glob = filter.glob(),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logCount: StateFlow<Int> = errorLoggingService.getLogCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** How many entries each severity holds in the whole log, for the chips. */
    val severityCounts: StateFlow<Map<String, Int>> = errorLoggingService.observeSeverityCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Only the categories that occur in the log. */
    val presentCategories: StateFlow<List<String>> = errorLoggingService.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    fun setSeverityFilter(severity: String?) {
        _filter.update { it.copy(severity = severity) }
    }

    fun setCategoryFilter(category: String?) {
        _filter.update { it.copy(category = category) }
    }

    fun setPeriod(period: LogPeriod) {
        _filter.update { it.copy(period = period) }
    }

    fun setQuery(query: String) {
        _filter.update { it.copy(query = query) }
    }

    fun clearFilters() {
        _filter.value = LogFilter()
    }

    fun clearLogs() {
        viewModelScope.launch {
            errorLoggingService.clearLogs()
        }
    }

    /** [onFailed] when the log file could not be written, e.g. with the cache partition full. */
    fun exportLogs(onReady: (Intent) -> Unit, onFailed: () -> Unit) {
        viewModelScope.launch {
            _isExporting.value = true
            try {
                onReady(errorLoggingService.exportLogs())
            } catch (e: IOException) {
                KitsuLog.w(TAG, "Log export failed", e)
                onFailed()
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun formatLogForShare(log: ErrorLogEntity): String = errorLoggingService.formatForCopy(log)
}

private const val TAG = "ErrorLogs"

/** How far back the log screen is looking. */
enum class LogPeriod(val windowMs: Long?) {
    HOUR(60 * 60 * 1000L),
    DAY(24 * 60 * 60 * 1000L),
    WEEK(7 * 24 * 60 * 60 * 1000L),
    ALL(null),
}

/** What the log screen is currently showing. */
data class LogFilter(
    val severity: String? = null,
    val category: String? = null,
    val period: LogPeriod = LogPeriod.ALL,
    val query: String = "",
) {
    val isActive: Boolean
        get() = severity != null || category != null || period != LogPeriod.ALL || query.isNotBlank()

    /** The oldest timestamp the period keeps, as of [nowMs]. */
    fun since(nowMs: Long): Long = period.windowMs?.let { nowMs - it } ?: 0L

    /** The query as a case-folding pattern over the message and the tag; null when there is none. */
    fun glob(): String? = query.trim().takeIf { it.isNotEmpty() }?.let { "*" + it.toCaseFoldingGlob() + "*" }
}
