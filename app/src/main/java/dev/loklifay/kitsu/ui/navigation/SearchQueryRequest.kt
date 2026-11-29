package dev.loklifay.kitsu.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The query a queue was found with, for the screen "Playing from" leads back to; that screen drops it once applied. */
object SearchQueryRequest {
    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    fun request(target: Target, query: String) {
        _pending.value = Pending(target, query)
    }

    fun consume() {
        _pending.value = null
    }

    enum class Target { SEARCH, LIBRARY }

    data class Pending(val target: Target, val query: String)
}
