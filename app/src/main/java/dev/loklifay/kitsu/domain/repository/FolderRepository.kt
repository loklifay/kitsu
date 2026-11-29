package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.FolderNode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface FolderRepository {
    fun search(query: String): Flow<List<Folder>>
    fun getById(id: Long): Flow<Folder?>
    fun getVisibleSortedByName(): Flow<List<Folder>>
    fun getVisibleSorted(mode: FolderSortMode, descending: Boolean): Flow<List<Folder>>
    fun getVisibleFolderCount(): Flow<Int>

    /** Folder id → the cover the flat list shows for it; folders without a cover are absent. */
    fun observeFlatCovers(): Flow<Map<Long, String>>

    /**
     * Hides the folder and, in the tree, its whole branch. Its tracks stay elsewhere, so no count
     * changes: the tree's totals are computed on read.
     */
    suspend fun setHidden(id: Long, hidden: Boolean)

    fun observeHidden(): Flow<List<Folder>>

    /** The top level of the folder tree, by name. Branches without a track are left out. */
    fun observeRoots(): Flow<List<FolderNode>>

    /** The subfolders of [folderId] that hold tracks somewhere in their branch, by name. */
    fun observeChildren(folderId: Long): Flow<List<FolderNode>>

    /** [folderId] with the totals of its branch; null once the folder is gone. */
    fun observeNode(folderId: Long): Flow<FolderNode?>

    /** Everything in the branch, folder by folder in the tree's order: "play including subfolders". */
    suspend fun tracksUnder(folderId: Long): List<Track>

    /** [tracksUnder] as ids: what playing the branch needs, at any size. */
    suspend fun trackIdsUnder(folderId: Long): LongArray

    /** The folders above this one in the tree, root first; empty for a root. */
    suspend fun ancestors(folderId: Long): List<Folder>
}
