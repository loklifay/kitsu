package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.SettingsSearchRequest
import dev.loklifay.kitsu.ui.screens.settings.SettingsTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Which screen this is, so a search hit meant for another one does not flash a tile here. */
    searchTarget: SettingsTarget? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val bottomOverlayPadding = LocalBottomOverlayPadding.current

    // A search hit hands over a title; a tile not yet composed is reached by walking the list a screen at a time.
    // Dropped after the flash so it cannot fire on a later screen.
    val resources = LocalResources.current
    val pending by SettingsSearchRequest.pending.collectAsStateWithLifecycle()
    val request = pending?.takeIf { it.target == searchTarget }
    var anchor by remember(request) { mutableStateOf(request?.title) }
    val listState = rememberLazyListState()
    val hit = remember(anchor) { anchor?.let(::SettingsSearchHit) }
    LaunchedEffect(hit) {
        if (hit == null) return@LaunchedEffect
        withFrameNanos {}
        while (!hit.found && listState.canScrollForward) {
            if (hit.opening) {
                // Walking on while a card opens for the hit would scroll its tile away before it is placed.
                snapshotFlow { hit.opening }.first { !it }
                withFrameNanos {}
                continue
            }
            listState.scrollBy(listState.layoutInfo.viewportSize.height * SEEK_STEP)
            withFrameNanos {}
        }
        val parent = request?.parent
        when {
            hit.found -> delay(SEARCH_HIGHLIGHT_MS)

            parent != null && hit.title != parent -> {
                ToastManager.show(resources.getString(R.string.settings_search_under, parent), ToastType.INFO)
                listState.scrollToItem(0)
                anchor = parent
                return@LaunchedEffect
            }

            else -> ToastManager.show(resources.getString(R.string.settings_search_unavailable), ToastType.INFO)
        }
        SettingsSearchRequest.consume()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = title) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = actions,
            )
        },
    ) { innerPadding ->
        val layoutDir = LocalLayoutDirection.current
        val cover = SettingsListCover(
            top = innerPadding.calculateTopPadding(),
            bottom = innerPadding.calculateBottomPadding() + bottomOverlayPadding,
        )
        SideEffect { hit?.cover = cover }
        CompositionLocalProvider(LocalSettingsSearchTarget provides hit) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDir),
                    end = innerPadding.calculateEndPadding(layoutDir),
                    top = cover.top,
                    bottom = cover.bottom,
                ),
            ) {
                content()
            }
        }
    }
}

private const val SEARCH_HIGHLIGHT_MS = 2_500L

/** Less than a screen, so the step never jumps a short tile out of the composed range unseen. */
private const val SEEK_STEP = 0.8f
