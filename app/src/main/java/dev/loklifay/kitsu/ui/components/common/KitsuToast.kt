package dev.loklifay.kitsu.ui.components.common

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.sin
import kotlinx.coroutines.delay

enum class ToastType {
    SUCCESS,
    ERROR,
    WARNING,
    INFO,
}

/**
 * Settings → Behavior can silence each kind.
 * [key] is stored, so it must not be renamed; [ALERT] cannot be silenced.
 */
enum class ToastCategory(val key: String?) {
    CONFIRMATION("confirmation"),
    UNDO("undo"),
    INFO("info"),
    ALERT(null),
    ;

    companion object {
        val silenceable: List<ToastCategory> = entries.filter { it.key != null }

        fun of(type: ToastType): ToastCategory = when (type) {
            ToastType.SUCCESS -> CONFIRMATION
            ToastType.INFO -> INFO
            ToastType.WARNING, ToastType.ERROR -> ALERT
        }

        /** Unknown keys (a newer build's, a hand-edited backup) are skipped. */
        fun decode(stored: String?): Set<ToastCategory> =
            stored.orEmpty().split(SEPARATOR).mapNotNullTo(mutableSetOf()) { key ->
                silenceable.firstOrNull { it.key == key.trim() }
            }

        fun encode(categories: Set<ToastCategory>): String =
            silenceable.filter { it in categories }.joinToString(SEPARATOR) { it.key.orEmpty() }

        private const val SEPARATOR = ","
    }
}

/** Shown as an icon to keep the toast narrow, with [label] beside it when given. Only for reversible operations. */
data class ToastAction(
    @param:DrawableRes val icon: Int,
    val contentDescription: String,
    val label: String? = null,
    val onClick: () -> Unit,
)

/** [onExpired] runs once when the toast leaves without its [action] taken, or at once if [category] is silenced. */
data class ToastData(
    val id: Long = toastIds.incrementAndGet(),
    val message: String,
    val type: ToastType = ToastType.INFO,
    @param:DrawableRes val icon: Int? = null,
    val durationMs: Long = DEFAULT_TOAST_DURATION_MS,
    val action: ToastAction? = null,
    val category: ToastCategory = ToastCategory.of(type),
    val onExpired: (() -> Unit)? = null,
)

const val DEFAULT_TOAST_DURATION_MS = 3500L

// Ids key the host's items; `nanoTime` can repeat within one clock tick, a counter cannot.
private val toastIds = AtomicLong()

private const val UNDO_TOAST_DURATION_MS = 6000L

private const val MAX_TOASTS = 3
private const val ENTER_MS = 260
private const val EXIT_MS = 200
private const val SWIPE_DISMISS_PX = 140f
private const val COLLAPSED_LINES = 2
private const val BORDER_ALPHA = 0.22f
private const val COUNTDOWN_TRACK_ALPHA = 0.15f
private val COUNTDOWN_HEIGHT = 3.dp
private val TOAST_SHAPE = RoundedCornerShape(KitsuRadius.TILE)
private val TOAST_MAX_WIDTH = 560.dp

private const val BADGE_MOTION_MS = 520
private const val BADGE_WAVES = 4f
private const val BADGE_POP = 0.22f
private const val BADGE_TILT_DEGREES = 14f
private val BADGE_SHAKE = 3.dp
private val BADGE_HOP = 3.dp

object ToastManager {
    private val _toasts = mutableStateListOf<ToastData>()

    val toasts: List<ToastData> get() = _toasts

    /** Kept in step with the Behavior setting by `KitsuApplication`. */
    @Volatile
    var silenced: Set<ToastCategory> = emptySet()

    /** Re-times an identical toast instead of stacking a duplicate. */
    fun show(toast: ToastData) {
        if (toast.category in silenced) {
            toast.onExpired?.invoke()
            return
        }
        _toasts.filter { it.message == toast.message && it.type == toast.type }.forEach { dismiss(it.id) }
        if (_toasts.size >= MAX_TOASTS) dismiss(_toasts.first().id)
        _toasts.add(toast)
    }

    fun show(
        message: String,
        type: ToastType = ToastType.INFO,
        @DrawableRes icon: Int? = null,
        durationMs: Long = DEFAULT_TOAST_DURATION_MS,
        action: ToastAction? = null,
        category: ToastCategory = ToastCategory.of(type),
    ) {
        show(
            ToastData(
                message = message,
                type = type,
                icon = icon,
                durationMs = durationMs,
                action = action,
                category = category,
            ),
        )
    }

    /** [onExpired] commits once the chance has passed, or at once when undo toasts are silenced. */
    fun undoable(
        message: String,
        undoDescription: String,
        onExpired: (() -> Unit)? = null,
        labeled: Boolean = false,
        onUndo: () -> Unit,
    ) {
        show(
            ToastData(
                message = message,
                type = ToastType.INFO,
                durationMs = UNDO_TOAST_DURATION_MS,
                action = ToastAction(
                    icon = Lucide.drawable.lucide_ic_undo_2,
                    contentDescription = undoDescription,
                    label = undoDescription.takeIf { labeled },
                    onClick = onUndo,
                ),
                category = ToastCategory.UNDO,
                onExpired = onExpired,
            ),
        )
    }

    fun success(message: String) = show(message, ToastType.SUCCESS)

    fun error(message: String) = show(message, ToastType.ERROR)

    fun warning(message: String) = show(message, ToastType.WARNING)

    fun info(message: String) = show(message, ToastType.INFO)

    fun dismiss(id: Long) {
        val toast = _toasts.firstOrNull { it.id == id } ?: return
        _toasts.remove(toast)
        toast.onExpired?.invoke()
    }

    /** Runs the toast's action and takes it down; its `onExpired` does not run. */
    fun performAction(id: Long) {
        val toast = _toasts.firstOrNull { it.id == id } ?: return
        _toasts.remove(toast)
        toast.action?.onClick?.invoke()
    }
}

/** The system stretches the duration for users who asked for more time to act. */
internal fun ToastData.visibleMillis(accessibility: AccessibilityManager?): Long =
    accessibility?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = durationMs,
        containsIcons = true,
        containsText = true,
        containsControls = action != null,
    ) ?: durationMs

fun Context.showToast(@StringRes messageRes: Int, type: ToastType = ToastType.INFO) {
    ToastManager.show(getString(messageRes), type)
}

/** Hiding is reversible, unlike deleting a file, so only hiding gets undo. */
@Composable
fun rememberHideWithUndo(onHide: (Long) -> Unit, onUnhide: (Long) -> Unit): (Long) -> Unit {
    val message = stringResource(R.string.track_hidden)
    val undoLabel = stringResource(R.string.action_undo)
    return remember(onHide, onUnhide, message, undoLabel) {
        { trackId ->
            onHide(trackId)
            ToastManager.undoable(message, undoLabel) { onUnhide(trackId) }
        }
    }
}

@Composable
fun rememberLibraryHideToggle(onSet: (Long, Boolean) -> Unit): (Track) -> Unit {
    val hiddenMessage = stringResource(R.string.track_hidden_from_library)
    val returnedMessage = stringResource(R.string.track_returned_to_library)
    val undoLabel = stringResource(R.string.action_undo)
    return remember(onSet, hiddenMessage, returnedMessage, undoLabel) {
        { track ->
            if (track.hiddenFromLibrary) {
                onSet(track.id, false)
                ToastManager.show(returnedMessage)
            } else {
                onSet(track.id, true)
                ToastManager.undoable(hiddenMessage, undoLabel) { onSet(track.id, false) }
            }
        }
    }
}

@Composable
fun KitsuToastHost(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ToastManager.toasts.forEach { toast ->
                key(toast.id) {
                    KitsuToastItem(toast = toast)
                }
            }
        }
    }
}

@Composable
private fun KitsuToastItem(toast: ToastData) {
    var visible by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var isTruncated by remember { mutableStateOf(false) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val motion = currentMotion()
    val accessibility = LocalAccessibilityManager.current
    val durationMs = remember(toast.id, accessibility) { toast.visibleMillis(accessibility) }

    // Fraction of the auto-dismiss window still to run; also drives the countdown line.
    val remaining = remember { Animatable(1f) }

    LaunchedEffect(toast.id) { visible = true }

    // A toast under the finger or a long message being read does not auto-dismiss.
    val held = expanded || pressed || dragging
    LaunchedEffect(toast.id, held, durationMs) {
        if (held) return@LaunchedEffect
        val leftMs = (durationMs * remaining.value).toLong().coerceIn(1L, Int.MAX_VALUE.toLong())
        remaining.animateTo(0f, tween(leftMs.toInt(), easing = LinearEasing))
        visible = false
        if (motion != MotionLevel.OFF) delay(EXIT_MS.toLong())
        ToastManager.dismiss(toast.id)
    }

    val accent = toastAccent(toast.type)
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val onContainer = MaterialTheme.colorScheme.onSurface
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.spec(spring()),
        label = "toast_chevron",
    )

    val dismiss = {
        dismissed = true
        ToastManager.dismiss(toast.id)
    }

    AnimatedVisibility(
        visible = visible && !dismissed,
        enter = motion.enter(
            slideInVertically(tween(ENTER_MS)) { -it } + fadeIn(tween(ENTER_MS)) +
                scaleIn(tween(ENTER_MS), initialScale = 0.94f),
        ),
        exit = motion.exit(slideOutVertically(tween(EXIT_MS)) { -it } + fadeOut(tween(EXIT_MS))),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = TOAST_MAX_WIDTH)
                .graphicsLayer {
                    translationX = offsetX
                    alpha = 1f - (offsetX.absoluteValue / size.width).coerceIn(0f, 1f)
                }
                .pointerInput(toast.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            if (offsetX.absoluteValue > SWIPE_DISMISS_PX) dismiss() else offsetX = 0f
                        },
                        onDragCancel = {
                            dragging = false
                            offsetX = 0f
                        },
                        onHorizontalDrag = { change, delta ->
                            change.consume()
                            offsetX += delta
                        },
                    )
                },
            shape = TOAST_SHAPE,
            color = container,
            contentColor = onContainer,
            border = BorderStroke(1.dp, accent.copy(alpha = BORDER_ALPHA)),
            shadowElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { if (isTruncated) expanded = !expanded else dismiss() },
                    )
                    // The surface clips the countdown to its corners, so it follows the rounded top edge;
                    // drawn from a lambda, a tick only repaints.
                    .drawBehind {
                        if (expanded) return@drawBehind
                        val height = COUNTDOWN_HEIGHT.toPx()
                        drawRect(color = accent.copy(alpha = COUNTDOWN_TRACK_ALPHA), size = Size(size.width, height))
                        drawRect(color = accent, size = Size(size.width * remaining.value, height))
                    }
                    .fillMaxWidth()
                    // Keeps the 48 dp touch area Compose gives the 32 dp buttons inside the clip.
                    .padding(start = 12.dp, top = 12.dp, bottom = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToastBadge(toast = toast, accent = accent, moves = motion.decorates)
                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = toast.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = onContainer,
                    maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        // Only meaningful while collapsed; expanded text never overflows.
                        if (!expanded) isTruncated = result.hasVisualOverflow
                    },
                    modifier = Modifier
                        .weight(1f)
                        // Read out as it appears: nothing moves focus to a toast.
                        .semantics {
                            liveRegion = if (toast.type == ToastType.ERROR) {
                                LiveRegionMode.Assertive
                            } else {
                                LiveRegionMode.Polite
                            }
                        },
                )

                toast.action?.let { action ->
                    Spacer(modifier = Modifier.width(6.dp))
                    ToastActionButton(
                        action = action,
                        accent = accent,
                        onClick = {
                            dismissed = true
                            ToastManager.performAction(toast.id)
                        },
                    )
                }

                if (isTruncated) {
                    IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
                            contentDescription = stringResource(
                                if (expanded) R.string.toast_collapse else R.string.toast_expand,
                            ),
                            tint = onContainer.copy(alpha = 0.7f),
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(chevronRotation),
                        )
                    }
                }

                IconButton(onClick = dismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_x),
                        contentDescription = stringResource(R.string.toast_dismiss),
                        tint = onContainer.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ToastActionButton(action: ToastAction, accent: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = accent,
        modifier = Modifier
            .height(36.dp)
            .widthIn(min = 36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (action.label != null) 12.dp else 0.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = lucide(action.icon),
                contentDescription = action.contentDescription.takeIf { action.label == null },
                modifier = Modifier.size(18.dp),
            )
            action.label?.let { label ->
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ToastBadge(toast: ToastData, accent: Color, moves: Boolean) {
    val motion = remember { Animatable(0f) }
    LaunchedEffect(toast.id, moves) {
        if (moves) motion.animateTo(1f, tween(BADGE_MOTION_MS, delayMillis = ENTER_MS / 2, easing = LinearEasing))
    }
    Icon(
        imageVector = lucide(toast.icon ?: defaultIcon(toast.type)),
        contentDescription = null,
        tint = accent,
        modifier = Modifier
            .size(22.dp)
            .graphicsLayer { applyBadgeMotion(toast.type, motion.value) },
    )
}

/** [progress] runs 0 → 1 once; every motion is at rest by its end. */
private fun GraphicsLayerScope.applyBadgeMotion(type: ToastType, progress: Float) {
    val arc = sin(progress * PI.toFloat())
    val wave = sin(progress * PI.toFloat() * BADGE_WAVES) * (1f - progress)
    when (type) {
        ToastType.SUCCESS -> {
            scaleX = 1f + BADGE_POP * arc
            scaleY = 1f + BADGE_POP * arc
        }

        ToastType.ERROR -> translationX = wave * BADGE_SHAKE.toPx()

        ToastType.WARNING -> rotationZ = wave * BADGE_TILT_DEGREES

        ToastType.INFO -> translationY = -BADGE_HOP.toPx() * arc
    }
}

@Composable
private fun toastAccent(type: ToastType): Color {
    // Derived from the surface, not the system setting, so AMOLED/light overrides apply.
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (type) {
        ToastType.SUCCESS -> if (isDark) Color(0xFF6FD68C) else Color(0xFF1B7F3B)
        ToastType.ERROR -> MaterialTheme.colorScheme.error
        ToastType.WARNING -> if (isDark) Color(0xFFFFC46B) else Color(0xFFB35C00)
        ToastType.INFO -> MaterialTheme.colorScheme.primary
    }
}

@DrawableRes
private fun defaultIcon(type: ToastType): Int = when (type) {
    ToastType.SUCCESS -> Lucide.drawable.lucide_ic_circle_check
    ToastType.ERROR -> Lucide.drawable.lucide_ic_circle_alert
    ToastType.WARNING -> Lucide.drawable.lucide_ic_triangle_alert
    ToastType.INFO -> Lucide.drawable.lucide_ic_info
}
