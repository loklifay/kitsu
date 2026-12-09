package dev.loklifay.kitsu.ui.screens.settings.components

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogActionRow
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A directory the tree can show. [expandable] decides both the chevron and whether the row toggles. */
internal data class FolderEntry(val path: String, val name: String, val expandable: Boolean)

/** What one directory turned out to hold. [readable] is false when the listing was refused. */
internal data class FolderChildren(val readable: Boolean, val entries: List<FolderEntry>)

internal sealed interface FolderRow {
    val key: String
    val depth: Int

    data class Node(val entry: FolderEntry, override val depth: Int, val expanded: Boolean) : FolderRow {
        override val key: String get() = entry.path
    }

    /** Stands under an expanded directory that holds no subfolders, or could not be read. */
    data class Hint(val path: String, override val depth: Int, val readable: Boolean) : FolderRow {
        override val key: String get() = "hint:$path"
    }
}

/** The expanded tree flattened for the list; an unread directory adds only itself, so "no subfolders" never flashes. */
internal fun flattenFolderTree(
    roots: List<FolderEntry>,
    expanded: Set<String>,
    children: Map<String, FolderChildren>,
): List<FolderRow> {
    val rows = mutableListOf<FolderRow>()

    fun walk(entries: List<FolderEntry>, depth: Int) {
        entries.forEach { entry ->
            val isExpanded = entry.path in expanded
            rows += FolderRow.Node(entry, depth, isExpanded)
            val loaded = if (isExpanded) children[entry.path] else null
            when {
                loaded == null -> Unit
                loaded.entries.isEmpty() -> rows += FolderRow.Hint(entry.path, depth + 1, loaded.readable)
                else -> walk(loaded.entries, depth + 1)
            }
        }
    }

    walk(roots, 0)
    return rows
}

/** The folders the scan takes or leaves out: marked ones as chips, a tree to mark more, the system picker otherwise. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPickerSheet(
    title: String,
    onFoldersChange: (included: List<String>, excluded: List<String>) -> Unit,
    onDismiss: () -> Unit,
    includedFolders: List<String> = emptyList(),
    excludedFolders: List<String> = emptyList(),
    showExclude: Boolean = true,
    showInclude: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val included = remember { mutableStateListOf(*includedFolders.toTypedArray()) }
    val excluded = remember { mutableStateListOf(*excludedFolders.toTypedArray()) }

    // Every directory listing is one IO read cached by path, so recomposition never touches the disk.
    val roots = remember { mutableStateListOf<FolderEntry>() }
    val expandedPaths = remember { mutableStateSetOf<String>() }
    val childrenByPath = remember { mutableStateMapOf<String, FolderChildren>() }
    val requestedPaths = remember { mutableSetOf<String>() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val internalName = stringResource(R.string.folder_picker_internal)
    LaunchedEffect(internalName) {
        val loaded = withContext(Dispatchers.IO) { storageRoots(internalName) }
        roots.clear()
        roots.addAll(loaded)
    }

    // SAF picker: adds to include (folders_only) or exclude (all mode)
    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        uri?.let {
            // Without the persisted grant the tree is unreadable after a restart.
            runCatching {
                context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.onFailure { error -> KitsuLog.w(TAG, "No persistable grant for the picked folder", error) }
            val path = uriToPath(it)
            if (path != null) {
                if (showInclude) {
                    if (path !in included) {
                        included.add(path)
                        onFoldersChange(included.toList(), excluded.toList())
                    }
                } else {
                    if (path !in excluded) {
                        excluded.add(path)
                        onFoldersChange(included.toList(), excluded.toList())
                    }
                }
            }
        }
    }

    fun getMark(path: String): FolderMark = when {
        path in included -> FolderMark.INCLUDED
        path in excluded -> FolderMark.EXCLUDED
        else -> FolderMark.NONE
    }

    fun toggleExpanded(path: String) {
        if (!expandedPaths.remove(path)) expandedPaths.add(path)
        if (!requestedPaths.add(path)) return
        scope.launch {
            childrenByPath[path] = withContext(Dispatchers.IO) { readSubfolders(path) }
        }
    }

    fun toggleInclude(path: String) {
        when {
            path in included -> {
                included.remove(path)
            }

            else -> {
                excluded.remove(path)
                included.add(path)
            }
        }
        onFoldersChange(included.toList(), excluded.toList())
    }

    fun toggleExclude(path: String) {
        when {
            path in excluded -> {
                excluded.remove(path)
            }

            else -> {
                included.remove(path)
                excluded.add(path)
            }
        }
        onFoldersChange(included.toList(), excluded.toList())
    }

    val rows by remember { derivedStateOf { flattenFolderTree(roots, expandedPaths, childrenByPath) } }

    KitsuBottomSheet(onDismiss = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(title)

            if (showInclude && included.isNotEmpty()) {
                MarkedFolders(
                    label = stringResource(R.string.folder_picker_marked_included),
                    paths = included,
                    mark = FolderMark.INCLUDED,
                    onRemove = ::toggleInclude,
                )
            }
            if (showExclude && excluded.isNotEmpty()) {
                MarkedFolders(
                    label = stringResource(R.string.folder_picker_marked_excluded),
                    paths = excluded,
                    mark = FolderMark.EXCLUDED,
                    onRemove = ::toggleExclude,
                )
            }

            FilledTonalButton(
                onClick = { safLauncher.launch(null) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_folder_search),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.folder_picker_system))
            }

            GroupLabel(stringResource(R.string.folder_picker_or_tree))

            // At most 400 dp, and less when the sheet is shorter than that (sideways it is).
            Surface(
                shape = RoundedCornerShape(KitsuRadius.XL),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                // Animates the sheet height so it does not jump while the rows below slide.
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                        .heightIn(max = 400.dp),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    items(rows, key = { it.key }, contentType = { it::class }) { row ->
                        when (row) {
                            is FolderRow.Node -> FolderTreeNode(
                                entry = row.entry,
                                depth = row.depth,
                                isExpanded = row.expanded,
                                mark = getMark(row.entry.path),
                                onToggleExpand = { toggleExpanded(row.entry.path) },
                                onToggleInclude = if (showInclude) ::toggleInclude else null,
                                onToggleExclude = if (showExclude) ::toggleExclude else null,
                                modifier = Modifier.animateItem(),
                            )

                            is FolderRow.Hint -> FolderTreeHint(
                                depth = row.depth,
                                readable = row.readable,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }

            DialogActionRow(
                confirm = DialogAction(stringResource(R.string.action_done), onClick = onDismiss),
                dismiss = null,
            )
        }
    }
}

/** The folders already marked one way, each removable in place. */
@Composable
private fun MarkedFolders(label: String, paths: List<String>, mark: FolderMark, onRemove: (String) -> Unit) {
    val tint = if (mark == FolderMark.EXCLUDED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val removeLabel = stringResource(R.string.action_remove)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GroupLabel(label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            paths.forEach { path ->
                Row(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(CircleShape)
                        .background(tint.copy(alpha = CHIP_TINT))
                        .clickable(role = Role.Button, onClickLabel = removeLabel) { onRemove(path) }
                        .padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = path.trimEnd('/').substringAfterLast('/'),
                        style = MaterialTheme.typography.labelLarge,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 200.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_x),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderTreeNode(
    entry: FolderEntry,
    depth: Int,
    isExpanded: Boolean,
    mark: FolderMark,
    onToggleExpand: () -> Unit,
    onToggleInclude: ((String) -> Unit)?,
    onToggleExclude: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = entry.expandable, onClick = onToggleExpand)
            .padding(start = (ROW_START_DP + depth * INDENT_DP).dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.expandable) {
            Icon(
                imageVector = if (isExpanded) {
                    lucide(Lucide.drawable.lucide_ic_chevron_down)
                } else {
                    lucide(Lucide.drawable.lucide_ic_chevron_right)
                },
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Spacer(modifier = Modifier.size(20.dp))
        }

        Spacer(modifier = Modifier.width(4.dp))

        Icon(
            imageVector = if (isExpanded) {
                lucide(Lucide.drawable.lucide_ic_folder_open)
            } else {
                lucide(Lucide.drawable.lucide_ic_folder)
            },
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = when (mark) {
                FolderMark.INCLUDED -> MaterialTheme.colorScheme.primary
                FolderMark.EXCLUDED -> MaterialTheme.colorScheme.error
                FolderMark.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = entry.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            color = when (mark) {
                FolderMark.INCLUDED -> MaterialTheme.colorScheme.primary
                FolderMark.EXCLUDED -> MaterialTheme.colorScheme.error
                FolderMark.NONE -> MaterialTheme.colorScheme.onSurface
            },
        )

        if (onToggleInclude != null) {
            MarkToggle(
                marked = mark == FolderMark.INCLUDED,
                icon = lucide(Lucide.drawable.lucide_ic_circle_check),
                markedTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.folder_picker_include),
                onToggle = { onToggleInclude(entry.path) },
            )
        }

        if (onToggleExclude != null) {
            MarkToggle(
                marked = mark == FolderMark.EXCLUDED,
                icon = lucide(Lucide.drawable.lucide_ic_ban),
                markedTint = MaterialTheme.colorScheme.error,
                label = stringResource(R.string.folder_picker_exclude),
                onToggle = { onToggleExclude(entry.path) },
            )
        }
    }
}

/** A glyph that lights up when on. Not an `IconButton`: that one overwrites the checkbox role. */
@Composable
private fun MarkToggle(marked: Boolean, icon: ImageVector, markedTint: Color, label: String, onToggle: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .toggleable(value = marked, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (marked) markedTint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = UNMARKED_ALPHA),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun FolderTreeHint(depth: Int, readable: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = if (readable) {
            stringResource(R.string.folder_picker_no_subfolders)
        } else {
            stringResource(R.string.folder_picker_no_access)
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (readable) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
        },
        modifier = modifier
            .padding(start = (ROW_START_DP + depth * INDENT_DP + HINT_EXTRA_INDENT_DP).dp)
            .padding(vertical = 8.dp),
    )
}

/** Directories only, hidden ones dropped. Null means the path could not be listed at all. */
private fun File.subdirectories(): List<File>? = try {
    listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
} catch (_: SecurityException) {
    null
}

/** A directory nothing can be read from is assumed expandable, so the user can try. */
private fun File.hasSubdirectory(): Boolean = subdirectories()?.isNotEmpty() ?: true

private fun readSubfolders(path: String): FolderChildren {
    val subdirs = File(path).subdirectories() ?: return FolderChildren(readable = false, entries = emptyList())
    return FolderChildren(
        readable = true,
        entries = subdirs
            .sortedBy { it.name.lowercase() }
            .map { FolderEntry(it.absolutePath, it.name, it.hasSubdirectory()) },
    )
}

/** Internal storage plus whatever else is mounted under /storage, SD cards mostly. */
private fun storageRoots(internalName: String): List<FolderEntry> {
    val internal = Environment.getExternalStorageDirectory()
    val volumes = File("/storage").subdirectories()
        ?.filter { it.name != "emulated" && it.name != "self" }
        ?.sortedBy { it.name }
        .orEmpty()
    return buildList {
        add(FolderEntry(internal.absolutePath, internalName, internal.hasSubdirectory()))
        volumes.forEach { add(FolderEntry(it.absolutePath, "SD: ${it.name}", it.hasSubdirectory())) }
    }
}

/**
 * The filesystem path behind a tree uri, since the scanner walks paths. `raw:` is already absolute;
 * reading it as `volume:relative` would give `/storage/raw//storage/emulated/0/Music` and match nothing.
 */
internal fun uriToPath(uri: Uri): String? {
    val docId = DocumentsContract.getTreeDocumentId(uri)
    val volume = docId.substringBefore(':', missingDelimiterValue = "")
    val relative = docId.substringAfter(':', missingDelimiterValue = "")
    return when {
        volume == "raw" -> relative.takeIf { it.startsWith("/") }
        relative.isEmpty() -> null
        volume == "primary" -> "${Environment.getExternalStorageDirectory().absolutePath}/$relative"
        else -> "/storage/$volume/$relative"
    }
}

private const val ROW_START_DP = 8
private const val INDENT_DP = 20
private const val HINT_EXTRA_INDENT_DP = 28
private const val CHIP_TINT = 0.12f
private const val UNMARKED_ALPHA = 0.45f

private const val TAG = "FolderPicker"
