package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.scanner.ScanMode

/** The library's scan modes, in one place for Settings → Library and the onboarding. */
@Composable
fun scanModeCards(): List<ChoiceCard> = listOf(
    ChoiceCard(
        key = ScanMode.ALL,
        title = stringResource(R.string.scan_mode_all_title),
        description = stringResource(R.string.scan_mode_all_desc),
        icon = Lucide.drawable.lucide_ic_smartphone,
    ),
    ChoiceCard(
        key = ScanMode.FOLDERS_ONLY,
        title = stringResource(R.string.scan_mode_folders_title),
        description = stringResource(R.string.scan_mode_folders_desc),
        icon = Lucide.drawable.lucide_ic_folder_search,
    ),
    ChoiceCard(
        key = ScanMode.APP_FOLDER,
        title = stringResource(R.string.scan_mode_app_title),
        description = stringResource(R.string.scan_mode_app_desc),
        icon = Lucide.drawable.lucide_ic_folder_heart,
    ),
)
