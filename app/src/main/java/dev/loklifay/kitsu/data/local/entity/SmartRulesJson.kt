package dev.loklifay.kitsu.data.local.entity

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.serialization.json.Json

object SmartRulesJson {
    private const val TAG = "SmartRulesJson"
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(group: SmartPlaylistRuleGroup): String = json.encodeToString(SmartPlaylistRuleGroup.serializer(), group)

    /** Null for unreadable rules; logged, since the playlist then silently matches nothing. */
    fun decode(text: String): SmartPlaylistRuleGroup? = try {
        json.decodeFromString(SmartPlaylistRuleGroup.serializer(), text)
    } catch (e: IllegalArgumentException) {
        KitsuLog.w(TAG, "Unreadable smart playlist rules", e, category = ErrorCategory.DATABASE)
        null
    }
}
