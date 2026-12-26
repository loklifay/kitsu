package dev.loklifay.kitsu.domain.service.update

import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import dev.loklifay.kitsu.BuildConfig
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.remote.api.GitHubApi
import dev.loklifay.kitsu.data.remote.api.GitHubRelease
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.AppRelease
import dev.loklifay.kitsu.domain.model.versionCodeOfTag
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WallClock
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

sealed interface UpdateStage {
    data object Available : UpdateStage
    data class Downloading(val fraction: Float) : UpdateStage
    data object Downloaded : UpdateStage
}

data class UpdateState(
    val release: AppRelease? = null,
    val stage: UpdateStage = UpdateStage.Available,
    val dismissed: Boolean = false,
    val checking: Boolean = false,
)

enum class UpdateCheck { FOUND, UP_TO_DATE, FAILED }

sealed interface UpdateEvent {
    data class Found(val release: AppRelease) : UpdateEvent
    data object Downloaded : UpdateEvent
    data object DownloadFailed : UpdateEvent
    data object InstallFailed : UpdateEvent
}

/** Self-updates from GitHub releases. */
@Singleton
class AppUpdates @Inject constructor(
    private val gitHubApi: GitHubApi,
    private val preferences: UserPreferencesRepository,
    private val downloader: UpdateDownloader,
    private val installer: UpdateInstaller,
    private val clock: WallClock,
    moshi: Moshi,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    val isSupported: Boolean get() = installer.isAllowed

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _events = Channel<UpdateEvent>(Channel.BUFFERED)
    val events: Flow<UpdateEvent> = _events.receiveAsFlow()

    private val releaseAdapter by lazy { moshi.adapter(AppRelease::class.java) }
    private val checks = Mutex()
    private var download: Job? = null
    private var lastAttemptMs: Long? = null

    /** Lazy: widgets and media keys also start the process. */
    private val restoring = scope.launch(start = CoroutineStart.LAZY) { restore() }

    /** Called on every activity start, since a playing process lives for days. */
    fun checkIfDue() {
        if (!isSupported) return
        scope.launch {
            checks.withLock {
                restoring.join()
                if (!preferences.readPreference(PreferenceKeys.UPDATE_AUTO_CHECK, true)) return@launch
                val now = clock.nowMs()
                val lastCheck = preferences.readPreference(PreferenceKeys.UPDATE_LAST_CHECK, 0L)
                if (now - lastCheck in 0 until CHECK_INTERVAL_MS) return@launch
                if (lastAttemptMs?.let { now - it in 0 until RETRY_INTERVAL_MS } == true) return@launch
                if (fetchLatest() == UpdateCheck.FOUND) announce()
            }
        }
    }

    suspend fun check(): UpdateCheck = checks.withLock {
        restoring.join()
        fetchLatest()
    }

    fun download() {
        val release = _state.value.release ?: return
        if (_state.value.stage != UpdateStage.Available) return
        _state.update { it.copy(stage = UpdateStage.Downloading(0f), dismissed = false) }
        val previous = download
        download = scope.launch {
            previous?.join()
            try {
                downloader.download(release) { fraction -> setStage(release, UpdateStage.Downloading(fraction)) }
                setStage(release, UpdateStage.Downloaded)
                _events.trySend(UpdateEvent.Downloaded)
            } catch (e: IOException) {
                KitsuLog.w(TAG, "Downloading ${release.versionName} failed", e)
                setStage(release, UpdateStage.Available)
                _events.trySend(UpdateEvent.DownloadFailed)
            }
        }
    }

    fun cancelDownload() {
        val running = download ?: return
        scope.launch {
            running.cancelAndJoin()
            _state.update { if (it.stage is UpdateStage.Downloading) it.copy(stage = UpdateStage.Available) else it }
        }
    }

    fun install() {
        val release = _state.value.release ?: return
        scope.launch {
            val apk = downloader.downloaded(release)
            if (apk == null) {
                // The system may empty the cache at any time.
                setStage(release, UpdateStage.Available)
                download()
                return@launch
            }
            try {
                installer.install(apk)
            } catch (e: IOException) {
                KitsuLog.w(TAG, "Handing ${release.versionName} to the system failed", e)
                onInstallRefused()
            } catch (e: SecurityException) {
                KitsuLog.w(TAG, "Installing ${release.versionName} is not allowed", e)
                onInstallRefused()
            }
        }
    }

    fun onInstallRefused() {
        _events.trySend(UpdateEvent.InstallFailed)
    }

    fun dismiss() {
        val release = _state.value.release ?: return
        cancelDownload()
        _state.update { it.copy(dismissed = true) }
        scope.launch { preferences.updatePreference(PreferenceKeys.UPDATE_DISMISSED, release.versionCode) }
    }

    private suspend fun restore() {
        val stored = preferences.readPreference(PreferenceKeys.UPDATE_FOUND, "").ifEmpty { null } ?: return
        val release = try {
            releaseAdapter.fromJson(stored)
        } catch (e: IOException) {
            KitsuLog.w(TAG, "The stored update is unreadable", e)
            null
        } catch (e: JsonDataException) {
            KitsuLog.w(TAG, "The stored update has another shape", e)
            null
        }
        adopt(release?.takeIf { it.versionCode > BuildConfig.VERSION_CODE })
    }

    private suspend fun fetchLatest(): UpdateCheck {
        lastAttemptMs = clock.nowMs()
        _state.update { it.copy(checking = true) }
        try {
            val latest = gitHubApi.latestRelease().toAppRelease() ?: return UpdateCheck.FAILED
            preferences.updatePreference(PreferenceKeys.UPDATE_LAST_CHECK, clock.nowMs())
            val newer = latest.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
            adopt(newer)
            return if (newer != null) UpdateCheck.FOUND else UpdateCheck.UP_TO_DATE
        } catch (e: IOException) {
            KitsuLog.i(TAG, "Update check failed: $e")
        } catch (e: HttpException) {
            KitsuLog.w(TAG, "GitHub refused the update check", e)
        } catch (e: JsonDataException) {
            KitsuLog.w(TAG, "GitHub answered the update check in another shape", e)
        } finally {
            _state.update { it.copy(checking = false) }
        }
        return UpdateCheck.FAILED
    }

    private suspend fun adopt(release: AppRelease?) {
        val current = _state.value.release
        if (release != null && release == current) return
        download?.cancelAndJoin()
        val apk = release?.let(downloader::downloaded)
        if (apk == null) downloader.clear()
        val dismissed = release?.versionCode == preferences.readPreference(PreferenceKeys.UPDATE_DISMISSED, 0)
        _state.update {
            UpdateState(
                release = release,
                stage = if (apk != null) UpdateStage.Downloaded else UpdateStage.Available,
                dismissed = dismissed,
                checking = it.checking,
            )
        }
        val stored = release?.let(releaseAdapter::toJson).orEmpty()
        preferences.updatePreference(PreferenceKeys.UPDATE_FOUND, stored)
    }

    private suspend fun announce() {
        val release = _state.value.release ?: return
        if (preferences.readPreference(PreferenceKeys.UPDATE_ANNOUNCED, 0) == release.versionCode) return
        preferences.updatePreference(PreferenceKeys.UPDATE_ANNOUNCED, release.versionCode)
        _events.trySend(UpdateEvent.Found(release))
    }

    /** Ignored when another release has replaced [release] during its download. */
    private fun setStage(release: AppRelease, stage: UpdateStage) =
        _state.update { if (it.release == release) it.copy(stage = stage) else it }

    private companion object {
        const val TAG = "AppUpdates"
        val CHECK_INTERVAL_MS = TimeUnit.DAYS.toMillis(1)
        val RETRY_INTERVAL_MS = TimeUnit.HOURS.toMillis(1)
    }
}

/** Null when the release has no APK with a SHA-256 digest. */
internal fun GitHubRelease.toAppRelease(): AppRelease? {
    val versionCode = versionCodeOfTag(tagName)
    val apk = assets.singleOrNull { it.name.endsWith(".apk") && it.downloadUrl.startsWith("https://") }
    val sha256 = apk?.digest?.takeIf { it.startsWith(SHA256_PREFIX) }?.removePrefix(SHA256_PREFIX)
    if (versionCode == null || apk == null || sha256 == null) {
        KitsuLog.w("AppUpdates", "Release $tagName holds no APK that can be verified")
        return null
    }
    return AppRelease(
        versionName = tagName.removePrefix("v"),
        versionCode = versionCode,
        notes = body.orEmpty(),
        apkUrl = apk.downloadUrl,
        sizeBytes = apk.size,
        sha256 = sha256,
    )
}

private const val SHA256_PREFIX = "sha256:"
