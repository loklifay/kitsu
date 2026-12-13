package dev.loklifay.kitsu.ui.screens.home.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.text.format.DateUtils
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.ApiScope
import dev.loklifay.kitsu.domain.service.ApiToken
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuCheckbox
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import kotlinx.coroutines.delay

/**
 * The public API's tokens while the server runs: each copied for an AI agent with the address, or revoked, with
 * when it last called ([lastUsed], by token id).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiApiTokensSheet(
    tokens: List<ApiToken>,
    lastUsed: Map<String, Long>,
    serverUrl: String,
    onCreate: (name: String, scopes: Set<ApiScope>) -> Unit,
    onRevoke: (id: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DateUtils.MINUTE_IN_MILLIS)
            nowMs = System.currentTimeMillis()
        }
    }
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_key_round),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                SheetTitle(stringResource(R.string.wifi_api_tokens))
            }
            Text(
                text = stringResource(R.string.wifi_api_sheet_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            if (tokens.isEmpty()) {
                GroupLabel(stringResource(R.string.wifi_api_tokens_none))
            } else {
                GroupLabel(pluralStringResource(R.plurals.wifi_api_tokens_active, tokens.size, tokens.size))
                ActionGroup {
                    tokens.forEach { token ->
                        TokenRow(
                            token = token,
                            lastUsedText = lastUsedText(lastUsed[token.id], nowMs),
                            serverUrl = serverUrl,
                            onRevoke = { onRevoke(token.id) },
                        )
                    }
                }
            }

            GroupLabel(stringResource(R.string.wifi_api_new_token))
            NewTokenForm(nextNumber = tokens.size + 1, onCreate = onCreate)
        }
    }
}

@Composable
private fun TokenRow(token: ApiToken, lastUsedText: String, serverUrl: String, onRevoke: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scopeNames = ApiScope.entries.filter { it in token.scopes }.map { stringResource(it.label) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = token.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = scopeNames.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = lastUsedText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = {
                context.copySecret(resources.getString(R.string.wifi_api_copy_for_ai_text, serverUrl, token.secret))
                context.showToast(R.string.wifi_api_copied, ToastType.SUCCESS)
            },
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_copy),
                contentDescription = stringResource(R.string.wifi_api_copy_for_ai),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onRevoke) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_trash_2),
                contentDescription = stringResource(R.string.wifi_api_revoke),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun NewTokenForm(nextNumber: Int, onCreate: (name: String, scopes: Set<ApiScope>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var scopes by rememberSaveable { mutableStateOf(setOf(ApiScope.READ, ApiScope.LYRICS)) }
    val defaultName = stringResource(R.string.wifi_api_token_default_name, nextNumber)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KitsuTextField(
            value = name,
            onValueChange = { name = it.take(MAX_NAME_LENGTH) },
            label = stringResource(R.string.wifi_api_token_name),
            placeholder = defaultName,
            modifier = Modifier.fillMaxWidth(),
        )
        ActionGroup {
            ApiScope.entries.forEach { scope ->
                ScopeRow(
                    scope = scope,
                    checked = scope in scopes,
                    onCheckedChange = { checked -> scopes = if (checked) scopes + scope else scopes - scope },
                )
            }
        }
        Button(
            onClick = {
                onCreate(name.ifBlank { defaultName }, scopes)
                name = ""
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_plus),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.wifi_api_create))
        }
    }
}

/** The time is only refreshed once a minute, so anything under a minute old is "just now". */
@Composable
private fun lastUsedText(lastUsedMs: Long?, nowMs: Long): String = when {
    lastUsedMs == null -> stringResource(R.string.wifi_api_token_never_used)

    nowMs - lastUsedMs < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.wifi_api_token_used_now)

    else -> stringResource(
        R.string.wifi_api_token_last_used,
        DateUtils.getRelativeTimeSpanString(lastUsedMs, nowMs, DateUtils.MINUTE_IN_MILLIS).toString(),
    )
}

/** Reading comes with every token, so its box is shown ticked and cannot be cleared. */
@Composable
private fun ScopeRow(scope: ApiScope, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val always = scope == ApiScope.READ
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked || always,
                enabled = !always,
                role = Role.Checkbox,
                interactionSource = interactions,
                indication = LocalIndication.current,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(scope.label), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(scope.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        KitsuCheckbox(
            checked = checked || always,
            onCheckedChange = null,
            enabled = !always,
            interactionSource = interactions,
        )
    }
}

private val ApiScope.label: Int
    get() = when (this) {
        ApiScope.READ -> R.string.wifi_api_scope_read
        ApiScope.LYRICS -> R.string.wifi_api_scope_lyrics
        ApiScope.TAGS -> R.string.wifi_api_scope_tags
        ApiScope.PLAYLISTS -> R.string.wifi_api_scope_playlists
        ApiScope.FILES -> R.string.wifi_api_scope_files
    }

private val ApiScope.description: Int
    get() = when (this) {
        ApiScope.READ -> R.string.wifi_api_scope_read_desc
        ApiScope.LYRICS -> R.string.wifi_api_scope_lyrics_desc
        ApiScope.TAGS -> R.string.wifi_api_scope_tags_desc
        ApiScope.PLAYLISTS -> R.string.wifi_api_scope_playlists_desc
        ApiScope.FILES -> R.string.wifi_api_scope_files_desc
    }

/** Marked sensitive, so Android 13+ does not show the token in its clipboard preview. */
private fun Context.copySecret(text: String) {
    val clip = ClipData.newPlainText(getString(R.string.wifi_api_tokens), text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

private const val MAX_NAME_LENGTH = 40
