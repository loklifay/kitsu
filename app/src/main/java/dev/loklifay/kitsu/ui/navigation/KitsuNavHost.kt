package dev.loklifay.kitsu.ui.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.unveilIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion

@Composable
internal fun KitsuNavHost(
    navController: NavHostController,
    startDestination: Any,
    tabs: List<BottomNavItem<*>>,
    builder: NavGraphBuilder.() -> Unit,
) {
    val motion = currentMotion()
    val axisOffsetPx = with(LocalDensity.current) { SHARED_AXIS_OFFSET.roundToPx() }

    // Forward means deeper into a tab or a tab further along the bar.
    fun AnimatedContentTransitionScope<NavBackStackEntry>.forward(): Boolean {
        val from = tabs.indexOfTab(initialState.destination)
        val to = tabs.indexOfTab(targetState.destination)
        return from < 0 || to < 0 || from == to || to > from
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { motion.enter(sharedAxisIn(forward = forward(), axisOffsetPx)) },
        exitTransition = { motion.exit(sharedAxisOut(forward = forward(), axisOffsetPx)) },
        popEnterTransition = { motion.enter(uncovered(FastOutSlowInEasing)) },
        popExitTransition = { motion.exit(liftedOff(FastOutSlowInEasing)) },
        // Unset, these default to a scale-out that ignores the motion level.
        predictivePopEnterTransition = { motion.enter(uncovered(LinearEasing)) },
        predictivePopExitTransition = { motion.exit(liftedOff(LinearEasing)) },
        builder = builder,
    )
}

/** Opaque, as the previous screen lies under it on the way back. [modifier] applies to the content only. */
@Suppress("ModifierNotUsedAtRoot") // The background must not get the content's insets.
@Composable
internal fun AnimatedContentScope.NavScreen(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val lifts = currentMotion() == MotionLevel.FULL
    val corner by transition.animateDp(transitionSpec = { tween(CARD_CORNER_MS) }, label = "cardCorner") { state ->
        if (lifts && state == EnterExitState.PostExit) KitsuRadius.XXXXL else 0.dp
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (corner > 0.dp) {
                    shape = RoundedCornerShape(corner)
                    clip = true
                    shadowElevation = (corner / CARD_CORNER_TO_ELEVATION).toPx()
                }
            }
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(modifier = modifier) { content() }
    }
}

private fun uncovered(easing: Easing): EnterTransition =
    unveilIn(tween(CARD_MS, easing = easing), initialColor = Color.Black.copy(alpha = CARD_VEIL_ALPHA))

private fun liftedOff(easing: Easing): ExitTransition =
    slideOutHorizontally(tween(CARD_MS, easing = easing)) { fullWidth -> fullWidth }

/** Material's shared X axis: the outgoing screen fades out before the incoming one fades in. */
private fun sharedAxisIn(forward: Boolean, offsetPx: Int): EnterTransition {
    val slide = slideInHorizontally(tween(SHARED_AXIS_MS, easing = FastOutSlowInEasing)) {
        if (forward) offsetPx else -offsetPx
    }
    return slide + fadeIn(
        tween(SHARED_AXIS_FADE_IN_MS, delayMillis = SHARED_AXIS_FADE_OUT_MS, easing = LinearOutSlowInEasing),
    )
}

private fun sharedAxisOut(forward: Boolean, offsetPx: Int): ExitTransition {
    val slide = slideOutHorizontally(tween(SHARED_AXIS_MS, easing = FastOutSlowInEasing)) {
        if (forward) -offsetPx else offsetPx
    }
    return slide + fadeOut(tween(SHARED_AXIS_FADE_OUT_MS, easing = FastOutLinearInEasing))
}

private const val CARD_MS = 340
private const val CARD_CORNER_MS = 50
private const val CARD_VEIL_ALPHA = 0.5f
private const val CARD_CORNER_TO_ELEVATION = 4

private val SHARED_AXIS_OFFSET = 30.dp
private const val SHARED_AXIS_MS = 300
private const val SHARED_AXIS_FADE_OUT_MS = 90
private const val SHARED_AXIS_FADE_IN_MS = SHARED_AXIS_MS - SHARED_AXIS_FADE_OUT_MS
