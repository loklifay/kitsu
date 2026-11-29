package dev.loklifay.kitsu.domain.model

import androidx.annotation.DrawableRes
import com.composables.icons.lucide.R as Lucide

/**
 * The glyphs a queue or a playlist can wear. [key] is what the database stores, so it must never
 * change once shipped; a blank or unknown key reads as [DEFAULT].
 */
enum class CollectionIcon(val key: String, @param:DrawableRes val drawable: Int) {
    LIST_MUSIC("list-music", Lucide.drawable.lucide_ic_list_music),
    MUSIC("music", Lucide.drawable.lucide_ic_music),
    MUSIC_2("music-2", Lucide.drawable.lucide_ic_music_2),
    DISC("disc-3", Lucide.drawable.lucide_ic_disc_3),
    HEADPHONES("headphones", Lucide.drawable.lucide_ic_headphones),
    RADIO("radio", Lucide.drawable.lucide_ic_radio),
    MIC("mic-vocal", Lucide.drawable.lucide_ic_mic_vocal),
    GUITAR("guitar", Lucide.drawable.lucide_ic_guitar),
    PIANO("piano", Lucide.drawable.lucide_ic_piano),
    DRUM("drum", Lucide.drawable.lucide_ic_drum),
    HEART("heart", Lucide.drawable.lucide_ic_heart),
    STAR("star", Lucide.drawable.lucide_ic_star),
    SPARKLES("sparkles", Lucide.drawable.lucide_ic_sparkles),
    FLAME("flame", Lucide.drawable.lucide_ic_flame),
    ZAP("zap", Lucide.drawable.lucide_ic_zap),
    MOON("moon", Lucide.drawable.lucide_ic_moon),
    SUN("sun", Lucide.drawable.lucide_ic_sun),
    SUNRISE("sunrise", Lucide.drawable.lucide_ic_sunrise),
    RAIN("cloud-rain", Lucide.drawable.lucide_ic_cloud_rain),
    SNOWFLAKE("snowflake", Lucide.drawable.lucide_ic_snowflake),
    COFFEE("coffee", Lucide.drawable.lucide_ic_coffee),
    DUMBBELL("dumbbell", Lucide.drawable.lucide_ic_dumbbell),
    BIKE("bike", Lucide.drawable.lucide_ic_bike),
    CAR("car", Lucide.drawable.lucide_ic_car),
    PLANE("plane", Lucide.drawable.lucide_ic_plane),
    TRAIN("train-front", Lucide.drawable.lucide_ic_train_front),
    HOUSE("house", Lucide.drawable.lucide_ic_house),
    BRIEFCASE("briefcase", Lucide.drawable.lucide_ic_briefcase),
    BOOK("book-open", Lucide.drawable.lucide_ic_book_open),
    GRADUATION("graduation-cap", Lucide.drawable.lucide_ic_graduation_cap),
    GAMEPAD("gamepad-2", Lucide.drawable.lucide_ic_gamepad_2),
    PARTY("party-popper", Lucide.drawable.lucide_ic_party_popper),
    GIFT("gift", Lucide.drawable.lucide_ic_gift),
    TREE("tree-pine", Lucide.drawable.lucide_ic_tree_pine),
    MOUNTAIN("mountain", Lucide.drawable.lucide_ic_mountain),
    WAVES("waves", Lucide.drawable.lucide_ic_waves),
    LEAF("leaf", Lucide.drawable.lucide_ic_leaf),
    BED("bed", Lucide.drawable.lucide_ic_bed),
    BABY("baby", Lucide.drawable.lucide_ic_baby),
    DOG("dog", Lucide.drawable.lucide_ic_dog),
    AUDIO_LINES("audio-lines", Lucide.drawable.lucide_ic_audio_lines),
    AUDIO_WAVEFORM("audio-waveform", Lucide.drawable.lucide_ic_audio_waveform),
    DISC_ALBUM("disc-album", Lucide.drawable.lucide_ic_disc_album),
    CASSETTE("cassette-tape", Lucide.drawable.lucide_ic_cassette_tape),
    RADIO_TOWER("radio-tower", Lucide.drawable.lucide_ic_radio_tower),
    SPEAKER("speaker", Lucide.drawable.lucide_ic_speaker),
    DRUMSTICK("drumstick", Lucide.drawable.lucide_ic_drumstick),
    MIC_PLAIN("mic", Lucide.drawable.lucide_ic_mic),
    MUSIC_3("music-3", Lucide.drawable.lucide_ic_music_3),
    MUSIC_4("music-4", Lucide.drawable.lucide_ic_music_4),
    HEART_PULSE("heart-pulse", Lucide.drawable.lucide_ic_heart_pulse),
    SMILE("smile", Lucide.drawable.lucide_ic_smile),
    LAUGH("laugh", Lucide.drawable.lucide_ic_laugh),
    FROWN("frown", Lucide.drawable.lucide_ic_frown),
    CAKE("cake", Lucide.drawable.lucide_ic_cake),
    WINE("wine", Lucide.drawable.lucide_ic_wine),
    BEER("beer", Lucide.drawable.lucide_ic_beer),
    MARTINI("martini", Lucide.drawable.lucide_ic_martini),
    PIZZA("pizza", Lucide.drawable.lucide_ic_pizza),
    FLOWER("flower-2", Lucide.drawable.lucide_ic_flower_2),
    SPROUT("sprout", Lucide.drawable.lucide_ic_sprout),
    CLOUD_SUN("cloud-sun", Lucide.drawable.lucide_ic_cloud_sun),
    UMBRELLA("umbrella", Lucide.drawable.lucide_ic_umbrella),
    RAINBOW("rainbow", Lucide.drawable.lucide_ic_rainbow),
    WIND("wind", Lucide.drawable.lucide_ic_wind),
    MOON_STAR("moon-star", Lucide.drawable.lucide_ic_moon_star),
    CROWN("crown", Lucide.drawable.lucide_ic_crown),
    GEM("gem", Lucide.drawable.lucide_ic_gem),
    ROCKET("rocket", Lucide.drawable.lucide_ic_rocket),
    PALETTE("palette", Lucide.drawable.lucide_ic_palette),
    FILM("film", Lucide.drawable.lucide_ic_film),
    TV("tv", Lucide.drawable.lucide_ic_tv),
    TROPHY("trophy", Lucide.drawable.lucide_ic_trophy),
    FOOTPRINTS("footprints", Lucide.drawable.lucide_ic_footprints),
    TENT("tent", Lucide.drawable.lucide_ic_tent),
    COMPASS("compass", Lucide.drawable.lucide_ic_compass),
    GLOBE("globe", Lucide.drawable.lucide_ic_globe),
    SHIP("ship", Lucide.drawable.lucide_ic_ship),
    PALM("tree-palm", Lucide.drawable.lucide_ic_tree_palm),
    MOUNTAIN_SNOW("mountain-snow", Lucide.drawable.lucide_ic_mountain_snow),
    BIRD("bird", Lucide.drawable.lucide_ic_bird),
    CAT("cat", Lucide.drawable.lucide_ic_cat),
    FISH("fish", Lucide.drawable.lucide_ic_fish),
    LAMP("lamp", Lucide.drawable.lucide_ic_lamp),
    LAPTOP("laptop", Lucide.drawable.lucide_ic_laptop),
    BRAIN("brain", Lucide.drawable.lucide_ic_brain),
    GHOST("ghost", Lucide.drawable.lucide_ic_ghost),
    INFINITY("infinity", Lucide.drawable.lucide_ic_infinity),
    ;

    companion object {
        val DEFAULT = LIST_MUSIC

        fun of(key: String): CollectionIcon = entries.firstOrNull { it.key == key } ?: DEFAULT

        /** A playlist that was never given an icon keeps the glyph of its kind. */
        fun forPlaylist(key: String, isSmart: Boolean): CollectionIcon = when {
            key.isNotBlank() -> of(key)
            isSmart -> SPARKLES
            else -> DEFAULT
        }
    }
}
