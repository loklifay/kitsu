package dev.loklifay.kitsu.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import java.time.Year

@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToLicenses: () -> Unit = {},
    onNavigateToPrivacyPolicy: () -> Unit = {},
) {
    val context = LocalContext.current
    val fromPlayStore = remember { context.installerPackage() == PLAY_STORE_PACKAGE }

    SettingsScaffold(
        title = stringResource(R.string.about_title),
        onNavigateBack = onNavigateBack,
    ) {
        item { AboutHeader(onCopyVersion = { context.copyBuildInfo() }) }

        item {
            SettingsSection(title = stringResource(R.string.about_feedback)) {
                LinkTile(
                    title = stringResource(R.string.about_contact),
                    subtitle = stringResource(R.string.about_contact_desc),
                    icon = Lucide.drawable.lucide_ic_message_square_warning,
                    onClick = { context.openLink(Constants.ISSUES_URL) },
                )

                LinkTile(
                    title = stringResource(R.string.about_rate),
                    subtitle = stringResource(
                        if (fromPlayStore) R.string.about_rate_desc_play else R.string.about_rate_desc_github,
                    ),
                    icon = Lucide.drawable.lucide_ic_star,
                    onClick = { context.openLink(context.rateUrl(fromPlayStore)) },
                )

                LinkTile(
                    title = stringResource(R.string.about_blog),
                    subtitle = stringResource(R.string.about_blog_desc),
                    icon = Lucide.drawable.lucide_ic_send,
                    onClick = { context.openLink(Constants.BLOG_URL) },
                )

                LinkTile(
                    title = stringResource(R.string.about_donate),
                    subtitle = stringResource(R.string.about_donate_desc),
                    icon = Lucide.drawable.lucide_ic_heart,
                    onClick = { context.openLink(Constants.DONATE_URL) },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.about_info)) {
                SettingsTile(
                    title = stringResource(R.string.about_licenses),
                    subtitle = stringResource(R.string.about_licenses_desc),
                    icon = lucide(Lucide.drawable.lucide_ic_scale),
                    onClick = onNavigateToLicenses,
                )

                SettingsTile(
                    title = stringResource(R.string.about_privacy_policy),
                    subtitle = stringResource(R.string.privacy_hero_body),
                    icon = lucide(Lucide.drawable.lucide_ic_shield),
                    onClick = onNavigateToPrivacyPolicy,
                )

                LinkTile(
                    title = stringResource(R.string.about_source_code),
                    subtitle = stringResource(R.string.about_source_code_desc),
                    icon = Lucide.drawable.lucide_ic_code_xml,
                    onClick = { context.openLink(Constants.REPOSITORY_URL) },
                )
            }
        }

        item {
            Text(
                text = stringResource(R.string.about_copyright, copyrightYears(Year.now().value)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 24.dp),
            )
        }
    }
}

@Composable
private fun AboutHeader(onCopyVersion: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val appIcon = remember {
            context.packageManager.getApplicationIcon(context.packageName)
                .toBitmap(ICON_BITMAP_PX, ICON_BITMAP_PX)
                .asImageBitmap()
        }
        Image(
            bitmap = appIcon,
            contentDescription = stringResource(R.string.app_name),
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(KitsuRadius.XXXL)),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.about_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        onClickLabel = stringResource(R.string.action_copy),
                        role = Role.Button,
                        onClick = onCopyVersion,
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.about_version,
                            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_copy),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (BuildConfig.DEBUG) FactPill(text = "debug")
            FactPill(text = APP_LICENSE)
        }
    }
}

/** A row that leaves the app; the arrow marks it. */
@Composable
private fun LinkTile(title: String, subtitle: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    SettingsTile(
        title = title,
        subtitle = subtitle,
        icon = lucide(icon),
        onClick = onClick,
        trailing = {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_arrow_up_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

internal fun Context.openLink(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        KitsuLog.w(TAG, "No app can open $url", e)
    }
}

/** What a bug report needs in one line: the build and the phone it runs on. */
private fun Context.copyBuildInfo() {
    val buildType = if (BuildConfig.DEBUG) "debug" else "release"
    val text = "${getString(R.string.app_name)} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
        "$buildType · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
        "${Build.MANUFACTURER} ${Build.MODEL}"
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(text, text))
    showToast(R.string.file_info_copied, ToastType.SUCCESS)
}

/** A copy from Google Play is rated there; a GitHub release or a local build stars the repository. */
private fun Context.rateUrl(fromPlayStore: Boolean): String = if (fromPlayStore) {
    "https://play.google.com/store/apps/details?id=$packageName"
} else {
    Constants.REPOSITORY_URL
}

private fun Context.installerPackage(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    packageManager.getInstallSourceInfo(packageName).installingPackageName
} else {
    @Suppress("DEPRECATION")
    packageManager.getInstallerPackageName(packageName)
}

/** "2026", or "2026–2027" once the first year is behind. */
internal fun copyrightYears(currentYear: Int): String =
    if (currentYear > FIRST_YEAR) "$FIRST_YEAR–$currentYear" else "$FIRST_YEAR"

/** SPDX identifier of Kitsu's own licence, as `NOTICE` states it. */
internal const val APP_LICENSE = "GPL-3.0-or-later"

private const val FIRST_YEAR = 2026
private const val PLAY_STORE_PACKAGE = "com.android.vending"
private const val ICON_BITMAP_PX = 256

private const val TAG = "AboutScreen"
