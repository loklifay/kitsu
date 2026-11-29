package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Whether levelling is in effect anywhere: the general ReplayGain setting, or any switched-on output profile
 * overriding it to on. The loudness pass must start for a per-output override too.
 */
@Singleton
class OutputLevelling @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val deviceProfileDao: DeviceProfileDao,
) {
    val active: Flow<Boolean> = combine(
        preferences.playbackPreferences.map { it.replayGain.mode }.distinctUntilChanged(),
        deviceProfileDao.getAllProfiles(),
        ::levellingActive,
    ).distinctUntilChanged()

    suspend fun isActive(): Boolean = levellingActive(
        preferences.playbackPreferences.first().replayGain.mode,
        deviceProfileDao.getAllProfilesList(),
    )
}

fun levellingActive(generalMode: ReplayGainMode, profiles: List<DeviceProfileEntity>): Boolean =
    generalMode != ReplayGainMode.OFF || profiles.any(DeviceProfileEntity::levelsOnItsOwn)

/** A switched-on output whose ReplayGain override is a mode other than off levels on its own. */
val DeviceProfileEntity.levelsOnItsOwn: Boolean
    get() = isActive && OutputPolicy.replayGainOverride(replayGainMode).let { it != null && it != ReplayGainMode.OFF }
