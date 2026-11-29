package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import com.composables.icons.lucide.R as Lucide
import java.util.Locale

/**
 * The glyph a genre wears, looked up by a word or two or three run-together words ("hip-hop", "lo fi") in [keys].
 * The first match wins, so narrower genres precede broad ones; unknown names keep [DEFAULT].
 */
enum class GenreIcon(@param:DrawableRes val drawable: Int, private val keys: Set<String>) {
    LOFI(Lucide.drawable.lucide_ic_coffee, setOf("lofi", "chillhop", "лофи")),
    METAL(
        Lucide.drawable.lucide_ic_hand_metal,
        setOf("metal", "heavymetal", "metalcore", "deathcore", "thrash", "doom", "djent", "grindcore", "метал"),
    ),
    PUNK(Lucide.drawable.lucide_ic_zap, setOf("punk", "hardcore", "posthardcore", "grunge", "панк")),
    HIP_HOP(
        Lucide.drawable.lucide_ic_mic_vocal,
        setOf("hiphop", "rap", "trap", "grime", "drill", "рэп", "реп", "хипхоп"),
    ),
    GAMING(Lucide.drawable.lucide_ic_gamepad_2, setOf("gaming", "game", "games", "videogame", "vgm", "chiptune")),
    ROCK(
        Lucide.drawable.lucide_ic_guitar,
        setOf("rock", "classicrock", "alternative", "indie", "emo", "shoegaze", "britpop", "рок"),
    ),
    ELECTRONIC(
        Lucide.drawable.lucide_ic_audio_waveform,
        setOf(
            "electronic", "electronica", "electro", "edm", "techno", "house", "trance", "dubstep", "dnb",
            "drumbass", "drumnbass", "jungle", "idm", "synthwave", "synthpop", "electropop", "breakbeat",
            "hardstyle", "электроника", "электронная", "электро", "техно", "хаус", "транс",
        ),
    ),
    DISCO(Lucide.drawable.lucide_ic_party_popper, setOf("disco", "dance", "eurodance", "party", "диско")),
    SOUL(Lucide.drawable.lucide_ic_heart, setOf("rb", "rnb", "rhythmblues", "soul", "funk", "neosoul", "соул")),
    JAZZ(Lucide.drawable.lucide_ic_drum, setOf("jazz", "swing", "bebop", "fusion", "джаз")),
    BLUES(Lucide.drawable.lucide_ic_cloud_rain, setOf("blues", "блюз")),
    CLASSICAL(
        Lucide.drawable.lucide_ic_piano,
        setOf(
            "classical", "classic", "orchestra", "orchestral", "symphony", "symphonic", "baroque", "opera",
            "chamber", "piano", "классика", "классическая",
        ),
    ),
    COUNTRY(Lucide.drawable.lucide_ic_wheat, setOf("country", "bluegrass", "americana", "western", "кантри")),
    REGGAE(Lucide.drawable.lucide_ic_tree_palm, setOf("reggae", "ska", "dub", "dancehall", "регги")),
    LATIN(
        Lucide.drawable.lucide_ic_flame,
        setOf("latin", "latino", "salsa", "reggaeton", "bachata", "cumbia", "samba", "bossanova", "tango", "flamenco"),
    ),
    FOLK(Lucide.drawable.lucide_ic_tent_tree, setOf("folk", "acoustic", "singersongwriter", "фолк")),
    WORLD(Lucide.drawable.lucide_ic_globe, setOf("world", "ethnic", "worldmusic", "этника")),
    SOUNDTRACK(
        Lucide.drawable.lucide_ic_clapperboard,
        setOf(
            "soundtrack", "ost", "score", "film", "films", "movie", "movies", "cinema", "animation", "anime",
            "саундтрек", "кино",
        ),
    ),
    AMBIENT(
        Lucide.drawable.lucide_ic_cloud,
        setOf("ambient", "chill", "chillout", "downtempo", "newage", "meditation", "relax", "relaxation", "эмбиент"),
    ),
    POP(Lucide.drawable.lucide_ic_sparkles, setOf("pop", "kpop", "jpop", "europop", "поп", "попса", "эстрада")),
    CHANSON(Lucide.drawable.lucide_ic_mic, setOf("chanson", "vocal", "choir", "acappella", "шансон")),
    RELIGIOUS(Lucide.drawable.lucide_ic_church, setOf("gospel", "christian", "worship", "spiritual")),
    HOLIDAY(Lucide.drawable.lucide_ic_tree_pine, setOf("christmas", "holiday", "xmas", "новогодние")),
    CHILDREN(Lucide.drawable.lucide_ic_baby, setOf("children", "childrens", "kids", "детские", "детская")),
    AUDIOBOOK(Lucide.drawable.lucide_ic_book_audio, setOf("audiobook", "audiobooks", "аудиокнига", "аудиокниги")),
    PODCAST(
        Lucide.drawable.lucide_ic_podcast,
        setOf("podcast", "podcasts", "talk", "spoken", "speech", "interview", "news", "подкаст", "подкасты"),
    ),
    COMEDY(Lucide.drawable.lucide_ic_laugh, setOf("comedy", "humor", "humour", "standup", "юмор")),
    EDUCATION(Lucide.drawable.lucide_ic_graduation_cap, setOf("education", "educational", "howto", "science")),
    PEOPLE(Lucide.drawable.lucide_ic_users, setOf("people", "blogs", "blog", "vlog", "vlogs", "lifestyle")),
    ENTERTAINMENT(Lucide.drawable.lucide_ic_popcorn, setOf("entertainment", "show", "shows", "tv")),
    MUSIC(Lucide.drawable.lucide_ic_music, setOf("music", "songs", "музыка")),
    DEFAULT(Lucide.drawable.lucide_ic_shapes, emptySet()),
    ;

    companion object {
        private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")
        private val CONNECTIVES = setOf("and", "n", "и")
        private const val LONGEST_RUN = 3

        fun of(genre: String): GenreIcon {
            val words = genre.lowercase(Locale.ROOT)
                .replace("'", "")
                .replace("’", "")
                .split(SEPARATORS)
                .filter { it.isNotEmpty() && it !in CONNECTIVES }
            val candidates = (1..LONGEST_RUN).flatMapTo(HashSet()) { run ->
                words.windowed(run) { it.joinToString("") }
            }
            return entries.firstOrNull { icon -> icon.keys.any(candidates::contains) } ?: DEFAULT
        }
    }
}
