package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.RadioStationDao
import dev.loklifay.kitsu.data.local.entity.RadioStationEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.isPlayableStreamUrl
import dev.loklifay.kitsu.domain.model.streamHost
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * The saved streams. The url is the identity: adding an existing one renames its row.
 */
@Singleton
class RadioRepository @Inject constructor(private val radioStationDao: RadioStationDao) {

    fun observeStations(): Flow<List<RadioStation>> = radioStationDao.observeAll().mapListToDomain { it.toDomain() }

    suspend fun getStation(stationId: Long): RadioStation? = radioStationDao.getById(stationId)?.toDomain()

    /** Returns the station's id, or null when the URL is not something the player can open. */
    suspend fun addStation(name: String, url: String): Long? {
        val trimmedUrl = url.trim()
        if (!isPlayableStreamUrl(trimmedUrl)) return null
        val label = name.trim().ifBlank { streamHost(trimmedUrl) }
        val inserted = radioStationDao.insert(
            RadioStationEntity(name = label, url = trimmedUrl, sortOrder = radioStationDao.nextSortOrder()),
        )
        if (inserted != -1L) return inserted

        val existing = radioStationDao.idOf(trimmedUrl) ?: return null
        radioStationDao.update(existing, label, trimmedUrl)
        // The same stream deleted a moment ago still owns the url: adding it again brings it back.
        radioStationDao.setDeleted(existing, false)
        return existing
    }

    /** False when the URL is not playable or another station already has it. */
    suspend fun updateStation(stationId: Long, name: String, url: String): Boolean {
        val trimmedUrl = url.trim()
        if (!isPlayableStreamUrl(trimmedUrl)) return false
        return radioStationDao.updateUnlessTaken(stationId, name.trim().ifBlank { streamHost(trimmedUrl) }, trimmedUrl)
    }

    /** Hides the station and keeps it for [restore]; null when there is no such station. */
    suspend fun softDelete(stationId: Long): RadioStation? {
        val station = radioStationDao.getById(stationId) ?: return null
        radioStationDao.setDeleted(stationId, true)
        return station.toDomain()
    }

    suspend fun restore(stationId: Long) = radioStationDao.setDeleted(stationId, false)

    /** False when the station was restored, re-added or is gone already. */
    suspend fun purge(stationId: Long): Boolean = radioStationDao.purge(stationId) > 0

    suspend fun purgeDeleted(keep: Set<Long> = emptySet()): List<Long> =
        radioStationDao.getDeletedIds().filter { it !in keep && purge(it) }

    suspend fun reorder(stationIds: List<Long>) = radioStationDao.reorder(stationIds)

    suspend fun markPlayed(stationId: Long, timestamp: Long) = radioStationDao.markPlayed(stationId, timestamp)
}
