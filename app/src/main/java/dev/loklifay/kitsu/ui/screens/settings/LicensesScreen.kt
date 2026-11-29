package dev.loklifay.kitsu.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.util.Constants

/** Kitsu's own licence, then the bundled components' notices, grouped by license since a group shares its terms. */
@Composable
fun LicensesScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    SettingsScaffold(
        title = stringResource(R.string.about_licenses),
        onNavigateBack = onNavigateBack,
    ) {
        item {
            AppLicenseCard(
                onReadLicense = { context.openLink(GPL_URL) },
                onOpenSource = { context.openLink(Constants.REPOSITORY_URL) },
            )
        }
        item {
            Text(
                text = stringResource(R.string.about_licenses_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            )
        }
        item {
            LicenseGroup(
                license = stringResource(R.string.about_license_apache2),
                icon = Lucide.drawable.lucide_ic_feather,
                components = APACHE_COMPONENTS,
                onReadLicense = { context.openLink(APACHE_URL) },
            )
        }
        item {
            LicenseGroup(
                license = stringResource(R.string.about_license_mit_isc),
                icon = Lucide.drawable.lucide_ic_shapes,
                components = MIT_ISC_COMPONENTS,
            )
        }
        item {
            LicenseGroup(
                license = stringResource(R.string.about_license_lgpl),
                icon = Lucide.drawable.lucide_ic_book_open,
                components = LGPL_COMPONENTS,
            )
        }
        item {
            LicenseGroup(
                license = stringResource(R.string.about_license_public_domain),
                icon = Lucide.drawable.lucide_ic_globe,
                components = PUBLIC_DOMAIN_COMPONENTS,
            )
        }
        item {
            LicenseGroup(
                license = stringResource(R.string.about_license_android_sdk),
                icon = Lucide.drawable.lucide_ic_smartphone,
                components = ANDROID_SDK_COMPONENTS,
                onReadLicense = { context.openLink(ANDROID_SDK_TERMS_URL) },
            )
        }
    }
}

@Composable
private fun AppLicenseCard(onReadLicense: () -> Unit, onOpenSource: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XXL),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_scale),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                FactPill(text = APP_LICENSE)
            }
            Text(
                text = stringResource(R.string.about_license_app_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = stringResource(R.string.about_license_app_exception),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LinkPill(
                    label = stringResource(R.string.about_license_read_gpl),
                    icon = Lucide.drawable.lucide_ic_book_open,
                    onClick = onReadLicense,
                )
                LinkPill(
                    label = stringResource(R.string.about_source_code),
                    icon = Lucide.drawable.lucide_ic_code_xml,
                    onClick = onOpenSource,
                )
            }
        }
    }
}

@Composable
private fun LicenseGroup(
    license: String,
    @DrawableRes icon: Int,
    components: List<String>,
    onReadLicense: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(KitsuRadius.M))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(icon),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = license,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                FactPill(text = components.size.toString())
            }
            components.forEach { component ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(start = 13.dp, top = 8.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                    Spacer(modifier = Modifier.width(26.dp))
                    Text(
                        text = component,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onReadLicense != null) {
                LinkPill(
                    label = stringResource(R.string.about_license_read),
                    icon = Lucide.drawable.lucide_ic_arrow_up_right,
                    onClick = onReadLicense,
                    modifier = Modifier.padding(start = 44.dp),
                )
            }
        }
    }
}

@Composable
private fun LinkPill(label: String, @DrawableRes icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = lucide(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Taken from the POM of each artifact in the Gradle cache. */
private val APACHE_COMPONENTS = listOf(
    "AndroidX — Activity, Core, Compose, Lifecycle, Navigation, Room, Paging, DataStore, WorkManager, Glance, " +
        "Palette, MediaRouter, SplashScreen, ProfileInstaller, Hilt",
    "AndroidX Media3 — ExoPlayer, Session, Cast",
    "Dagger Hilt",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization",
    "Coil",
    "OkHttp, Retrofit, Moshi",
    "Ktor",
    "ZXing Core",
    "Reorderable",
)

/** The glyphs are Lucide's (ISC, the Feather-derived ones MIT); the Android packaging is MIT. */
private val MIT_ISC_COMPONENTS = listOf("Lucide icons, packaged by Composables (icons-lucide-android)")

private val LGPL_COMPONENTS = listOf("jaudiotagger", "SoX noise-shaping filters")

private val PUBLIC_DOMAIN_COMPONENTS = listOf("Country flags from flagcdn.com (Flagpedia)")

private val ANDROID_SDK_COMPONENTS = listOf("Google Play services — Cast Framework")

private const val GPL_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
private const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
private const val ANDROID_SDK_TERMS_URL = "https://developer.android.com/studio/terms"
