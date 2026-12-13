package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity

/** The bookmark in the trimmed file: a zone keeps what is left of it; null when nothing is. */
internal fun AudioBookmarkEntity.carriedThrough(plan: TrimPlan): AudioBookmarkEntity? {
    val startUs = positionMs * TrimPlan.MICROS_PER_MILLI
    val endUs = endPositionMs?.takeIf { it > positionMs }?.times(TrimPlan.MICROS_PER_MILLI)
    if (endUs == null) {
        return plan.mapPosition(startUs)?.let {
            copy(positionMs = it / TrimPlan.MICROS_PER_MILLI, endPositionMs = null)
        }
    }
    return plan.mapSpan(startUs, endUs)?.let {
        copy(positionMs = it.first / TrimPlan.MICROS_PER_MILLI, endPositionMs = it.last / TrimPlan.MICROS_PER_MILLI)
    }
}
