package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.FolderCoverRow
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.FolderNodeRow
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.search.substringGlob
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.FolderNode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.FolderRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class FolderRepositoryImpl @Inject constructor(private val folderDao: FolderDao) : FolderRepository {

    override fun search(query: String): Flow<List<Folder>> =
        folderDao.search(substringGlob(query)).mapListToDomain { it.toDomain() }

    override fun getById(id: Long): Flow<Folder?> = folderDao.getById(id).map { it?.toDomain() }

    override fun getVisibleSortedByName(): Flow<List<Folder>> =
        folderDao.getVisibleSortedByName().mapListToDomain { it.toDomain() }

    override fun getVisibleSorted(mode: FolderSortMode, descending: Boolean): Flow<List<Folder>> =
        folderDao.getVisibleSorted(mode, descending).mapListToDomain { it.toDomain() }

    override fun getVisibleFolderCount(): Flow<Int> = folderDao.getVisibleFolderCount()

    override fun observeFlatCovers(): Flow<Map<Long, String>> =
        folderDao.observeFlatCovers().map { rows -> rows.associate { it.folderId to it.artworkUri } }
            .flowOn(Dispatchers.Default)

    override suspend fun setHidden(id: Long, hidden: Boolean) = folderDao.setHidden(id, hidden)

    override fun observeHidden(): Flow<List<Folder>> = folderDao.observeHidden().mapListToDomain { it.toDomain() }

    override fun observeRoots(): Flow<List<FolderNode>> =
        withCovers(folderDao.observeRootNodes(), folderDao.observeRootCovers())

    override fun observeChildren(folderId: Long): Flow<List<FolderNode>> =
        withCovers(folderDao.observeChildNodes(folderId), folderDao.observeChildCovers(folderId))

    override fun observeNode(folderId: Long): Flow<FolderNode?> =
        withCovers(folderDao.observeNode(folderId).map { listOfNotNull(it) }, folderDao.observeNodeCovers(folderId))
            .map { it.firstOrNull() }

    override suspend fun ancestors(folderId: Long): List<Folder> {
        val chain = ArrayDeque<Folder>()
        var current = folderDao.getByIdOnce(folderId) ?: return emptyList()
        // An excluded parent is outside the library, so the tree starts below it, as ROOT_C says.
        while (true) {
            val parent = current.parentPath?.let { folderDao.getByPath(it) }?.takeUnless { it.isExcluded } ?: break
            chain.addFirst(parent.toDomain())
            current = parent
        }
        return chain.toList()
    }

    override suspend fun tracksUnder(folderId: Long): List<Track> {
        val rows = folderDao.getTracksUnder(folderId)
        return withContext(Dispatchers.Default) { rows.inTreeOrder { it.filePath }.map { it.toDomain() } }
    }

    override suspend fun trackIdsUnder(folderId: Long): LongArray {
        val rows = folderDao.getTrackPathsUnder(folderId)
        return withContext(Dispatchers.Default) { rows.inTreeOrder { it.filePath }.map { it.id }.toLongArray() }
    }

    /** Rows that come folder by folder in bytewise path order, put in the tree's: by each folder's sort key. */
    private inline fun <T> List<T>.inTreeOrder(crossinline path: (T) -> String): List<T> {
        val folderKeys = HashMap<String, List<String>>()
        return sortedWith { first, second ->
            val firstFolder = path(first).substringBeforeLast('/')
            val secondFolder = path(second).substringBeforeLast('/')
            val firstKey = folderKeys.getOrPut(firstFolder) { firstFolder.pathSortKey() }
            val secondKey = folderKeys.getOrPut(secondFolder) { secondFolder.pathSortKey() }
            compareSegments(firstKey, secondKey)
        }
    }

    private fun withCovers(
        nodes: Flow<List<FolderNodeRow>>,
        covers: Flow<List<FolderCoverRow>>,
    ): Flow<List<FolderNode>> = combine(nodes, covers) { rows, coverRows ->
        val coversByFolder = coverRows.groupBy({ it.folderId }, { it.artworkUri })
        rows.map { row ->
            FolderNode(
                folder = row.folder.toDomain(),
                branchTrackCount = row.subtreeTrackCount,
                branchDurationMs = row.subtreeDuration,
                dateModified = row.folder.dateModified,
                coverUris = coversByFolder[row.folder.id].orEmpty().take(MOSAIC_TILES),
            )
        }
    }.flowOn(Dispatchers.Default)

    private companion object {
        const val MOSAIC_TILES = 4
    }
}

/** A folder's names from the top as sort keys, so a parent sorts before its children. */
private fun String.pathSortKey(): List<String> = split('/').filter { it.isNotEmpty() }.map { it.toSortKey() }

private fun compareSegments(first: List<String>, second: List<String>): Int {
    for (index in 0 until minOf(first.size, second.size)) {
        val order = first[index].compareTo(second[index])
        if (order != 0) return order
    }
    return first.size.compareTo(second.size)
}
