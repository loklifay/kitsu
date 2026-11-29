package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.classicalTitle
import dev.loklifay.kitsu.util.Constants

/** The work and the movement travel as extras, which the player and the queue name a track by. */
internal fun Bundle.putClassical(tags: ExtendedTags) {
    tags.work?.let { putString(Constants.EXTRA_WORK, it) }
    tags.movement?.let { putString(Constants.EXTRA_MOVEMENT, it) }
    tags.movementNumber?.let { putInt(Constants.EXTRA_MOVEMENT_NUMBER, it) }
    tags.movementCount?.let { putInt(Constants.EXTRA_MOVEMENT_COUNT, it) }
}

fun MediaItem.lineTitle(classical: Boolean): String? =
    extendedTags().classicalTitle?.takeIf { classical }?.oneLine ?: mediaMetadata.title?.toString()

fun MediaItem.extendedTags(): ExtendedTags {
    val extras = mediaMetadata.extras
    return ExtendedTags(
        composer = mediaMetadata.composer?.toString(),
        work = extras?.getString(Constants.EXTRA_WORK),
        movement = extras?.getString(Constants.EXTRA_MOVEMENT),
        movementNumber = extras?.getInt(Constants.EXTRA_MOVEMENT_NUMBER)?.takeIf { it > 0 },
        movementCount = extras?.getInt(Constants.EXTRA_MOVEMENT_COUNT)?.takeIf { it > 0 },
    )
}
