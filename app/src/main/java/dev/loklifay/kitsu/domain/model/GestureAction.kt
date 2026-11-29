package dev.loklifay.kitsu.domain.model

/** What a gesture does; [key] is the stored value and matches the headset buttons' keys where they overlap. */
enum class GestureAction(val key: String) {
    NONE("none"),
    NEXT("next"),
    PREVIOUS("previous"),
    PLAY_PAUSE("play_pause"),
    PAUSE("pause"),
    SEEK_BACK("seek_back"),
    SEEK_FORWARD("seek_forward"),
    FAVORITE("favorite"),
    SHUFFLE("shuffle"),
}

/**
 * Shake offers no play/pause: the accelerometer is not held through a pause. A swipe offers only the
 * track change in its own direction, as the covers slide that way.
 */
enum class Gesture(val default: GestureAction, val choices: List<GestureAction>) {
    SHAKE(
        GestureAction.NONE,
        listOf(
            GestureAction.NONE,
            GestureAction.NEXT,
            GestureAction.PREVIOUS,
            GestureAction.PAUSE,
            GestureAction.FAVORITE,
            GestureAction.SHUFFLE,
        ),
    ),

    /** [GestureAction.PAUSE] here lasts until the phone is turned back over. */
    FLIP(GestureAction.NONE, listOf(GestureAction.NONE, GestureAction.PAUSE, GestureAction.NEXT)),
    SWIPE_LEFT(
        GestureAction.NEXT,
        listOf(
            GestureAction.NEXT,
            GestureAction.NONE,
            GestureAction.PLAY_PAUSE,
            GestureAction.SEEK_FORWARD,
            GestureAction.FAVORITE,
            GestureAction.SHUFFLE,
        ),
    ),
    SWIPE_RIGHT(
        GestureAction.PREVIOUS,
        listOf(
            GestureAction.PREVIOUS,
            GestureAction.NONE,
            GestureAction.PLAY_PAUSE,
            GestureAction.SEEK_BACK,
            GestureAction.FAVORITE,
            GestureAction.SHUFFLE,
        ),
    ),
    DOUBLE_TAP_LEFT(
        GestureAction.SEEK_BACK,
        listOf(
            GestureAction.SEEK_BACK,
            GestureAction.NONE,
            GestureAction.PREVIOUS,
            GestureAction.PLAY_PAUSE,
            GestureAction.FAVORITE,
            GestureAction.SHUFFLE,
        ),
    ),
    DOUBLE_TAP_RIGHT(
        GestureAction.SEEK_FORWARD,
        listOf(
            GestureAction.SEEK_FORWARD,
            GestureAction.NONE,
            GestureAction.NEXT,
            GestureAction.PLAY_PAUSE,
            GestureAction.FAVORITE,
            GestureAction.SHUFFLE,
        ),
    ),
    ;

    /** A stored key this gesture does not offer reads as [fallback]. */
    fun actionFor(key: String?, fallback: GestureAction = default): GestureAction =
        choices.firstOrNull { it.key == key } ?: fallback
}
