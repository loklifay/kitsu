package dev.loklifay.kitsu.ui.screens.tageditor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.ExtendedTag

/** What an extended tag is called wherever it is shown or edited. */
@get:StringRes
val ExtendedTag.labelRes: Int
    get() = when (this) {
        ExtendedTag.COMPOSER -> R.string.tag_composer
        ExtendedTag.LYRICIST -> R.string.tag_lyricist
        ExtendedTag.CONDUCTOR -> R.string.tag_conductor
        ExtendedTag.ORCHESTRA -> R.string.tag_orchestra
        ExtendedTag.WORK -> R.string.tag_work
        ExtendedTag.MOVEMENT -> R.string.tag_movement
        ExtendedTag.MOVEMENT_NUMBER -> R.string.tag_movement_number
        ExtendedTag.MOVEMENT_COUNT -> R.string.tag_movement_count
        ExtendedTag.BPM -> R.string.tag_bpm
        ExtendedTag.TITLE_SORT -> R.string.tag_title_sort
        ExtendedTag.ARTIST_SORT -> R.string.tag_artist_sort
        ExtendedTag.ALBUM_SORT -> R.string.tag_album_sort
        ExtendedTag.ALBUM_ARTIST_SORT -> R.string.tag_album_artist_sort
        ExtendedTag.COMPOSER_SORT -> R.string.tag_composer_sort
    }

@get:DrawableRes
val ExtendedTag.icon: Int
    get() = when (this) {
        ExtendedTag.COMPOSER -> Lucide.drawable.lucide_ic_feather

        ExtendedTag.LYRICIST -> Lucide.drawable.lucide_ic_pen_line

        ExtendedTag.CONDUCTOR -> Lucide.drawable.lucide_ic_wand

        ExtendedTag.ORCHESTRA -> Lucide.drawable.lucide_ic_users

        ExtendedTag.WORK -> Lucide.drawable.lucide_ic_book_open

        ExtendedTag.MOVEMENT, ExtendedTag.MOVEMENT_NUMBER, ExtendedTag.MOVEMENT_COUNT ->
            Lucide.drawable.lucide_ic_list_music

        ExtendedTag.BPM -> Lucide.drawable.lucide_ic_activity

        ExtendedTag.TITLE_SORT, ExtendedTag.ARTIST_SORT, ExtendedTag.ALBUM_SORT,
        ExtendedTag.ALBUM_ARTIST_SORT, ExtendedTag.COMPOSER_SORT,
        -> Lucide.drawable.lucide_ic_arrow_down_a_z
    }
