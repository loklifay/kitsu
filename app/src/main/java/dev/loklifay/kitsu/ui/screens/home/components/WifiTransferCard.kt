package dev.loklifay.kitsu.ui.screens.home.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.NetworkAddress
import dev.loklifay.kitsu.domain.service.NetworkInterfaceType
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.KitsuSecureTextField
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.filteringInput
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberNotificationPermission
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.WifiTransferViewModel
import dev.loklifay.kitsu.ui.viewmodels.WifiTransferViewModel.Companion.MAX_PIN_LENGTH
import dev.loklifay.kitsu.util.KitsuLog

/**
 * Wi-Fi transfer entry on Home. Expanded, it holds the server's prerequisites (full access, PIN, the public API)
 * and, once it runs, the addresses with the QR code and the API's tokens.
 */
@Composable
fun WifiTransferCard(modifier: Modifier = Modifier, viewModel: WifiTransferViewModel = hiltViewModel()) {
    val withNotifications = rememberNotificationPermission()
    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val qrBitmap by viewModel.qrBitmap.collectAsStateWithLifecycle()
    val addresses by viewModel.addresses.collectAsStateWithLifecycle()
    val pinTooShort by viewModel.pinTooShort.collectAsStateWithLifecycle()
    val startError by viewModel.startError.collectAsStateWithLifecycle()

    val fullAccess by viewModel.fullAccess.collectAsStateWithLifecycle()
    val folderEdits by viewModel.folderEdits.collectAsStateWithLifecycle()
    val api by viewModel.api.collectAsStateWithLifecycle()
    val tokens by viewModel.tokens.collectAsStateWithLifecycle()
    val tokensLastUsed by viewModel.tokensLastUsed.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var tokensOpen by rememberSaveable { mutableStateOf(false) }
    // Opens once the server comes up, so the address and QR code are there without a second tap.
    var wasRunning by remember { mutableStateOf(serverState.isRunning) }
    LaunchedEffect(serverState.isRunning) {
        if (serverState.isRunning && !wasRunning) expanded = true
        wasRunning = serverState.isRunning
    }
    val motion = currentMotion()
    // Why the switch will not move, where its description would be.
    val blockedReason = when {
        serverState.isRunning -> null
        addresses.isEmpty() -> R.string.wifi_no_network
        pinTooShort -> R.string.wifi_pin_too_short
        else -> null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(KitsuRadius.XXL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                // The switch is centred on the text block: pinned to the top, its 48 dp target looks slipped.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = lucide(
                            if (serverState.isRunning) {
                                Lucide.drawable.lucide_ic_wifi
                            } else {
                                Lucide.drawable.lucide_ic_wifi_off
                            },
                        ),
                        contentDescription = null,
                        tint = if (serverState.isRunning) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_wifi_transfer),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(blockedReason ?: R.string.home_wifi_transfer_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (blockedReason != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    KitsuSwitch(
                        checked = serverState.isRunning,
                        onCheckedChange = { start ->
                            // The running server lives in a notification, so that is asked for first.
                            if (start) withNotifications(viewModel::startServer) else viewModel.stopServer()
                        },
                        enabled = serverState.isRunning || blockedReason == null,
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = motion.enter(expandVertically() + fadeIn()),
                    exit = motion.exit(shrinkVertically() + fadeOut()),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (serverState.isRunning) {
                            RunningDetails(
                                addresses = serverState.addresses,
                                port = serverState.port,
                                qrBitmap = qrBitmap,
                                fullAccess = serverState.fullAccess,
                                tokenCount = tokens.size.takeIf { serverState.apiEnabled },
                                onOpenTokens = { tokensOpen = true },
                            )
                        } else if (addresses.isNotEmpty()) {
                            ServerOptions(
                                fullAccess = fullAccess,
                                onFullAccessChange = viewModel::setFullAccess,
                                folderEdits = folderEdits,
                                onFolderEditsChange = viewModel::setFolderEdits,
                                api = api,
                                onApiChange = viewModel::setApi,
                                hasAllFilesAccess = viewModel::hasAllFilesAccess,
                                pin = viewModel.pin,
                                onGeneratePin = viewModel::generatePin,
                                pinTooShort = pinTooShort,
                                startError = startError,
                            )
                        }
                        val shown = if (serverState.isRunning) serverState.addresses else addresses
                        if (shown.none { it.type == NetworkInterfaceType.USB }) UsbTetheringHint()
                    }
                }
            }

            ExpandStrip(expanded = expanded, animate = motion != MotionLevel.OFF, onToggle = { expanded = !expanded })
        }
    }

    val serverUrl = serverState.primaryUrl
    if (tokensOpen && serverState.apiEnabled && serverUrl != null) {
        WifiApiTokensSheet(
            tokens = tokens,
            lastUsed = tokensLastUsed,
            serverUrl = serverUrl,
            onCreate = { name, scopes -> viewModel.createToken(name, scopes) },
            onRevoke = viewModel::revokeToken,
            onDismiss = { tokensOpen = false },
        )
    }
}

/**
 * The expand handle: a full-width strip along the bottom edge, clear of the switch.
 * The chevron rotates, as on the settings cards.
 */
@Composable
private fun ExpandStrip(expanded: Boolean, animate: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(
        targetValue = if (expanded) HALF_TURN else 0f,
        animationSpec = if (animate) tween(CHEVRON_MS) else snap(),
        label = "wifi_chevron",
    )
    val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = STRIP_HEIGHT)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand),
                onClick = onToggle,
            )
            .semantics { stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
            contentDescription = stringResource(R.string.home_wifi_transfer),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(STRIP_ICON).rotate(turn),
        )
    }
}

private val STRIP_HEIGHT = 48.dp
private const val HALF_TURN = 180f
private const val CHEVRON_MS = 200
private val STRIP_ICON = 20.dp

@Composable
private fun ColumnScope.RunningDetails(
    addresses: List<NetworkAddress>,
    port: Int,
    qrBitmap: Bitmap?,
    fullAccess: Boolean,
    tokenCount: Int?,
    onOpenTokens: () -> Unit,
) {
    ActionGroup {
        val usbLabel = stringResource(R.string.wifi_address_usb)
        for (address in addresses) {
            AddressRow(
                address = "http://${address.ip}:$port",
                label = usbLabel.takeIf { address.type == NetworkInterfaceType.USB },
            )
        }
    }

    if (qrBitmap != null) {
        Surface(
            shape = RoundedCornerShape(KitsuRadius.XL),
            color = Color.White,
            modifier = Modifier
                .size(QR_SIZE)
                .align(Alignment.CenterHorizontally),
        ) {
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.wifi_qr_code),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
            )
        }
        Text(
            text = stringResource(R.string.wifi_scan_qr),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }

    Row(
        modifier = Modifier.align(Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(
                if (fullAccess) Lucide.drawable.lucide_ic_lock_open else Lucide.drawable.lucide_ic_lock,
            ),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(if (fullAccess) R.string.wifi_full_access else R.string.wifi_read_only),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // Null while the server runs without the public API.
    if (tokenCount != null) {
        ActionGroup {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_key_round),
                label = stringResource(R.string.wifi_api_tokens),
                subtitle = if (tokenCount == 0) {
                    stringResource(R.string.wifi_api_tokens_none)
                } else {
                    pluralStringResource(R.plurals.wifi_api_tokens_active, tokenCount, tokenCount)
                },
                onClick = onOpenTokens,
                trailing = {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

/**
 * How to serve a computer that shares no network with the phone: a cable and USB tethering.
 * Shown until a USB address appears.
 */
@Composable
private fun UsbTetheringHint() {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.L))
            .clickable(role = Role.Button) { openTetheringSettings(context) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_usb),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.wifi_usb_title),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.wifi_usb_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * The tethering screen has no public action. The hidden one comes first: on One UI it opens
 * Samsung's own screen (`SecTetherSettingsActivity`), while AOSP's activity by name is the plain one.
 */
private fun openTetheringSettings(context: Context) {
    val candidates = listOf(
        Intent(ACTION_TETHER_SETTINGS),
        Intent().setClassName(SETTINGS_PACKAGE, "$SETTINGS_PACKAGE.Settings\$TetherSettingsActivity"),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
            // The next, more general screen.
        } catch (_: SecurityException) {
            // An activity that exists but is not exported to other apps.
        }
    }
}

private const val SETTINGS_PACKAGE = "com.android.settings"
private const val ACTION_TETHER_SETTINGS = "android.settings.TETHER_SETTINGS"

/** A served address: tap copies it, since it is typed into another device's browser. */
@Composable
private fun AddressRow(address: String, label: String? = null) {
    val context = LocalContext.current
    val resources = LocalResources.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText(address, address))
                context.showToast(R.string.file_info_copied, ToastType.SUCCESS)
            }
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = address,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (label != null) {
            Spacer(Modifier.width(8.dp))
            FactPill(text = label)
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_copy),
            contentDescription = stringResource(R.string.action_copy),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        IconButton(
            onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, address)
                }
                context.startActivity(Intent.createChooser(intent, resources.getString(R.string.wifi_share_address)))
            },
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_share_2),
                contentDescription = stringResource(R.string.wifi_share_address),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ServerOptions(
    fullAccess: Boolean,
    onFullAccessChange: (Boolean) -> Unit,
    folderEdits: Boolean,
    onFolderEditsChange: (Boolean) -> Unit,
    api: Boolean,
    onApiChange: (Boolean) -> Unit,
    hasAllFilesAccess: () -> Boolean,
    pin: TextFieldState,
    onGeneratePin: () -> Unit,
    pinTooShort: Boolean,
    startError: Boolean,
) {
    // The server ignores both switches without a PIN, so they are shown off.
    val pinSet = pin.text.isNotEmpty() && !pinTooShort
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ActionGroup {
            val interactions = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = fullAccess && pinSet,
                        enabled = pinSet,
                        role = Role.Switch,
                        interactionSource = interactions,
                        indication = LocalIndication.current,
                        onValueChange = onFullAccessChange,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.wifi_full_access_toggle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (pinSet) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            if (pinSet) R.string.wifi_full_access_desc else R.string.wifi_full_access_needs_pin,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                KitsuSwitch(
                    checked = fullAccess && pinSet,
                    onCheckedChange = null,
                    enabled = pinSet,
                    interactionSource = interactions,
                )
            }
            if (fullAccess && pinSet) {
                AllFilesAccessPrompt(hasAllFilesAccess)
                OptionSwitchRow(
                    title = stringResource(R.string.wifi_folder_edits_toggle),
                    description = stringResource(R.string.wifi_folder_edits_desc),
                    checked = folderEdits,
                    onCheckedChange = onFolderEditsChange,
                )
            }
        }

        // Tokens carry their own rights, so the API needs neither the PIN nor full access.
        ActionGroup {
            OptionSwitchRow(
                title = stringResource(R.string.wifi_api_toggle),
                description = stringResource(R.string.wifi_api_desc),
                checked = api,
                onCheckedChange = onApiChange,
            )
        }

        var pinVisible by rememberSaveable { mutableStateOf(false) }
        KitsuSecureTextField(
            state = pin,
            revealed = pinVisible,
            inputTransformation = remember { filteringInput(MAX_PIN_LENGTH, Char::isLetterOrDigit) },
            isError = pinTooShort,
            label = stringResource(R.string.wifi_pin_label),
            placeholder = stringResource(R.string.wifi_pin_hint),
            supportingText = stringResource(if (pinTooShort) R.string.wifi_pin_too_short else R.string.wifi_pin_desc),
            leadingIcon = lucide(Lucide.drawable.lucide_ic_key_round),
            trailingIcon = {
                Row {
                    IconButton(onClick = { pinVisible = !pinVisible }) {
                        Icon(
                            imageVector = lucide(
                                if (pinVisible) Lucide.drawable.lucide_ic_eye_off else Lucide.drawable.lucide_ic_eye,
                            ),
                            contentDescription = stringResource(
                                if (pinVisible) R.string.wifi_pin_hide else R.string.wifi_pin_show,
                            ),
                        )
                    }
                    IconButton(
                        onClick = {
                            onGeneratePin()
                            pinVisible = true
                        },
                    ) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_wand_sparkles),
                            contentDescription = stringResource(R.string.wifi_pin_generate),
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        if (startError) {
            Text(
                text = stringResource(R.string.wifi_start_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun OptionSwitchRow(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                interactionSource = interactions,
                indication = LocalIndication.current,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        KitsuSwitch(checked = checked, onCheckedChange = null, interactionSource = interactions)
    }
}

/** Offers the "all files" grant when it is missing: uploads land in a default folder without it. */
@Composable
private fun AllFilesAccessPrompt(hasAllFilesAccess: () -> Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

    val context = LocalContext.current
    val checkAccess by rememberUpdatedState(hasAllFilesAccess)
    var granted by remember { mutableStateOf(hasAllFilesAccess()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = checkAccess()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (granted) return

    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Text(
            text = stringResource(R.string.wifi_all_files_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(
            onClick = {
                openAllFilesAccessSettings(context)
            },
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Text(stringResource(R.string.wifi_all_files_grant))
        }
    }
}

/** The app's own page first; some builds offer only the list of every app. */
private fun openAllFilesAccessSettings(context: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${context.packageName}".toUri()),
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent)
            return
        } catch (e: ActivityNotFoundException) {
            KitsuLog.w(TAG, "No screen for ${intent.action}", e)
        }
    }
}

private const val TAG = "WifiTransferCard"

private val QR_SIZE = 184.dp
