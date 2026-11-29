package dev.loklifay.kitsu.domain.model

data class Folder(
    val id: Long = 0,
    val path: String,
    val name: String,
    val parentPath: String? = null,
    val trackCount: Int = 0,
    val isHidden: Boolean = false,
    val isExcluded: Boolean = false,
)

/**
 * A folder as the tree shows it: [folder] carries its own tracks in `trackCount`, the rest counts its
 * whole branch: its subfolders too, except hidden ones.
 */
data class FolderNode(
    val folder: Folder,
    val branchTrackCount: Int,
    val branchDurationMs: Long,
    val dateModified: Long,
    /** Up to four distinct covers from the branch, for the 2×2 mosaic. */
    val coverUris: List<String> = emptyList(),
)
