package dev.loklifay.kitsu

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration as ResourceConfiguration
import android.os.Build
import android.os.LocaleList
import androidx.compose.ui.AndroidComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.AutoScanSchedule
import dev.loklifay.kitsu.data.scanner.LoudnessAnalysisWorker
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.data.scanner.WaveformGenerationWorker
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.AppIconManager
import dev.loklifay.kitsu.domain.service.ArtworkCacheService
import dev.loklifay.kitsu.domain.service.DeleteJournal
import dev.loklifay.kitsu.domain.service.ErrorLoggingService
import dev.loklifay.kitsu.domain.service.ExtendedTagsSync
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.domain.service.MediaScannerService
import dev.loklifay.kitsu.domain.service.OutputLevelling
import dev.loklifay.kitsu.domain.service.PendingDeletions
import dev.loklifay.kitsu.domain.service.PlaylistShortcutService
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.replace.InterruptedWrites
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.ui.components.common.ToastCategory
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.viewmodels.drawsWaveform
import dev.loklifay.kitsu.util.AppLanguage
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.LanguageSync
import dev.loklifay.kitsu.util.MediaAccess
import dev.loklifay.kitsu.util.languageSyncOf
import dev.loklifay.kitsu.widget.WidgetPublisher
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@HiltAndroidApp
class KitsuApplication :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var errorLoggingService: ErrorLoggingService

    @Inject
    lateinit var hapticService: HapticService

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var autoScanSchedule: AutoScanSchedule

    @Inject
    lateinit var appIconManager: AppIconManager

    @Inject
    lateinit var widgetPublisher: WidgetPublisher

    @Inject
    lateinit var mediaAccess: MediaAccess

    @Inject
    lateinit var playbackHistoryDao: PlaybackHistoryDao

    @Inject
    lateinit var playlistRepository: PlaylistRepository

    @Inject
    lateinit var playlistShortcutService: PlaylistShortcutService

    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    lateinit var artworkCacheService: ArtworkCacheService

    @Inject
    lateinit var libraryGraphWriter: LibraryGraphWriter

    @Inject
    lateinit var albumTagProbe: AlbumTagProbe

    @Inject
    lateinit var pendingDeletions: PendingDeletions

    @Inject
    lateinit var mediaScannerService: MediaScannerService

    @Inject
    lateinit var extendedTagsSync: ExtendedTagsSync

    @Inject
    lateinit var interruptedWrites: InterruptedWrites

    @Inject
    lateinit var deleteJournal: DeleteJournal

    @Inject
    lateinit var playbackManager: Lazy<PlaybackManager>

    @Inject
    lateinit var replayGainState: ReplayGainState

    @Inject
    lateinit var outputLevelling: OutputLevelling

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val appOpened = AtomicBoolean(false)

    private val languageLock = Mutex()

    private var shownLocales: LocaleList? = null

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    /** Without this Coil builds a second, unconfigured loader beside the injected one. */
    override fun newImageLoader(context: Context): ImageLoader = imageLoader

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrapApplication(base))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // Compose 1.12 plays a system click and focus-navigation sound on every interaction by
        // default. Set before the first composition; a music player must not click over playback.
        AndroidComposeUiFlags.isInteractionSoundEffectsEnabled = false
        shownLocales = resources.configuration.locales
        createNotificationChannels()
        errorLoggingService.installCrashHandler()
        errorLoggingService.installLogSink()
        applicationScope.launch(Dispatchers.IO) { errorLoggingService.cleanupOldLogs() }
        // Every process start: a file damaged mid-write may be played from a widget before the UI opens.
        applicationScope.launch(Dispatchers.IO) { interruptedWrites.settle() }
        settleInterruptedDeletes()
        applicationScope.launch(Dispatchers.IO) { artworkCacheService.migrateLegacyCache() }
        observePreferences()
        autoScanSchedule.start()
        initPrivacyAutoClear()
    }

    /**
     * Library launch work, once per process when the app is opened: `onCreate` also runs for widget
     * updates, media keys and Android Auto, none of which should scan the library.
     */
    fun onAppOpened() {
        if (!appOpened.compareAndSet(false, true)) return
        initWaveformCache()
        initLoudnessAnalysis()
        extendedTagsSync.start()
        if (hasMediaPermission()) {
            applicationScope.launch(Dispatchers.IO) {
                detachFolderNamedAlbumsOnce()
                splitEmbeddedCueImagesOnce()
            }
        }
        applicationScope.launch(Dispatchers.IO) {
            runCatching { pendingDeletions.purgeLeftovers() }
                .onFailure { KitsuLog.w("KitsuApplication", "Purging deleted rows failed", it) }
        }
        applicationScope.launch(Dispatchers.IO) {
            val scans = hasMediaPermission() &&
                "on_start" in userPreferencesRepository.scannerPreferences.first().effectiveAutoScanModes
            // A scan re-evaluates the smart playlists itself when it finishes.
            if (scans) MediaScanWorker.enqueueStartupScan(this@KitsuApplication)
            runCatching {
                if (!scans) playlistRepository.refreshAllSmartPlaylists()
                playlistShortcutService.refreshDynamicShortcuts()
            }.onFailure { KitsuLog.w("KitsuApplication", "Smart playlist refresh failed", it) }
        }
    }

    private suspend fun detachFolderNamedAlbumsOnce() {
        val key = PreferenceKeys.FOLDER_NAMED_ALBUMS_CHECKED
        if (userPreferencesRepository.readPreference(key, false)) return
        runCatching { libraryGraphWriter.detachFolderNamedAlbums(albumTagProbe) }
            .onSuccess { detached ->
                KitsuLog.i("KitsuApplication", "Folder-named albums taken off $detached tracks")
                userPreferencesRepository.updatePreference(key, true)
            }
            .onFailure { KitsuLog.w("KitsuApplication", "Folder-named album check failed", it) }
    }

    private suspend fun splitEmbeddedCueImagesOnce() {
        val key = PreferenceKeys.EMBEDDED_CUE_SHEETS_CHECKED
        if (userPreferencesRepository.readPreference(key, false)) return
        val request = userPreferencesRepository.scannerPreferences.first().toScanRequest()
        // Left unchecked while sheets are off, so turning them on later still finds these images.
        if (!request.readCueSheets) return
        runCatching { mediaScannerService.splitEmbeddedCueImages(request) }
            .onSuccess { split ->
                KitsuLog.i("KitsuApplication", "FLAC images with a cue sheet inside read again: $split")
                userPreferencesRepository.updatePreference(key, true)
            }
            .onFailure { KitsuLog.w("KitsuApplication", "Embedded cue sheet check failed", it) }
    }

    /** Wave-shaped progress bars need a decoded waveform per track; the worker skips cached ones. */
    private fun initWaveformCache() {
        userPreferencesRepository.appearancePreferences
            .map { drawsWaveform(it.progressBarStyle) }
            .distinctUntilChanged()
            .onEach { if (it) WaveformGenerationWorker.enqueue(this) }
            .launchIn(applicationScope)
    }

    /**
     * Levelling needs a loudness measurement for untagged files (or every file, when measurements come
     * first). Turning levelling off stops a running pass; switching the source restarts it.
     */
    private fun initLoudnessAnalysis() {
        var lastSource: LoudnessSource? = null
        combine(
            outputLevelling.active,
            userPreferencesRepository.playbackPreferences.map { it.loudnessSource }.distinctUntilChanged(),
            ::Pair,
        )
            .distinctUntilChanged()
            .onEach { (on, source) ->
                val switched = lastSource != null && lastSource != source
                lastSource = source
                if (!on || switched) LoudnessAnalysisWorker.cancel(this)
                if (on) LoudnessAnalysisWorker.enqueue(this)
            }
            .launchIn(applicationScope)
    }

    /**
     * Per-app locales from API 33, a system locale change on every level. Below 33 a new in-app choice leaves
     * this process's Application context as it was built: it takes effect at the next process start.
     */
    override fun onConfigurationChanged(newConfig: ResourceConfiguration) {
        super.onConfigurationChanged(newConfig)
        val locales = resources.configuration.locales
        if (locales == shownLocales) return
        shownLocales = locales
        applicationScope.launch {
            syncLanguage(userPreferencesRepository.languagePreferences.first().appLanguage)
            createNotificationChannels()
            widgetPublisher.refreshLanguage(locales.toLanguageTags())
        }
    }

    /** Keeps the stored choice, the cache component contexts read and the system's per-app locales in agreement. */
    private suspend fun syncLanguage(stored: String) = languageLock.withLock {
        when (val sync = languageSyncOf(stored, AppLanguage.synced(this), AppLanguage.systemChoice(this))) {
            LanguageSync.InSync -> Unit
            is LanguageSync.Apply -> {
                AppLanguage.handToSystem(this, sync.choice)
                AppLanguage.remember(this, sync.choice)
            }
            is LanguageSync.Follow -> {
                AppLanguage.remember(this, sync.choice)
                userPreferencesRepository.updatePreference(PreferenceKeys.APP_LANGUAGE, sync.choice)
            }
        }
    }

    private fun observePreferences() {
        // Every process: a settings import changes the language without the UI open.
        userPreferencesRepository.languagePreferences
            .map { it.appLanguage }
            .distinctUntilChanged()
            .onEach(::syncLanguage)
            .launchIn(applicationScope)
        // Every process, not only an opened app: a media key alone starts playback that levels.
        userPreferencesRepository.playbackPreferences
            .map { it.loudnessSource }
            .distinctUntilChanged()
            .onEach(replayGainState::useSource)
            .launchIn(applicationScope)
        userPreferencesRepository.behaviorPreferences
            .map { it.hapticFeedback }
            .onEach { enabled -> hapticService.isEnabled = enabled }
            .launchIn(applicationScope)
        userPreferencesRepository.behaviorPreferences
            .map { ToastCategory.decode(it.mutedToasts) }
            .distinctUntilChanged()
            .onEach { silenced -> ToastManager.silenced = silenced }
            .launchIn(applicationScope)
        // Values that act outside the app (launcher icon, widget background) are applied here, so an
        // import or a reset takes effect like a change made on screen.
        userPreferencesRepository.appearancePreferences
            .map { it.appIcon }
            .distinctUntilChanged()
            .onEach { key -> appIconManager.setIcon(AppIconManager.AppIcon.fromKey(key)) }
            .launchIn(applicationScope)
        userPreferencesRepository.appearancePreferences
            .map { it.widgetTransparency }
            .distinctUntilChanged()
            .onEach { percent -> widgetPublisher.setBackgroundTransparency(percent) }
            .launchIn(applicationScope)
        // The first value is the look the widgets were last drawn in; every later one is a change.
        combine(
            userPreferencesRepository.appearancePreferences.map { it.widgetTheme to it.widgetColorSource },
            userPreferencesRepository.themePreferences,
            ::Pair,
        )
            .distinctUntilChanged()
            .drop(1)
            .onEach { widgetPublisher.refreshLook() }
            .launchIn(applicationScope)
    }

    private fun hasMediaPermission(): Boolean = mediaAccess.granted.value

    /** Without media access every file reads as missing, so a leftover delete waits for it. */
    private fun settleInterruptedDeletes() {
        if (!hasMediaPermission()) return
        applicationScope.launch {
            runCatching { withContext(Dispatchers.IO) { deleteJournal.reconcile() } }
                .onSuccess { if (it.isNotEmpty()) playbackManager.get().queue.removals.removeTracksById(it) }
                .onFailure { KitsuLog.w("KitsuApplication", "Settling interrupted deletes failed", it) }
        }
    }

    private fun initPrivacyAutoClear() {
        applicationScope.launch(Dispatchers.IO) {
            val privacyPrefs = userPreferencesRepository.privacyPreferences.first()
            val cutoffMs = when (privacyPrefs.autoClearHistory) {
                "weekly" -> System.currentTimeMillis() - TimeUnit.DAYS.toMillis(DAYS_IN_WEEK)
                "monthly" -> System.currentTimeMillis() - TimeUnit.DAYS.toMillis(DAYS_IN_MONTH)
                else -> return@launch
            }
            playbackHistoryDao.deleteOlderThan(cutoffMs)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)

            val scanChannel = NotificationChannel(
                Constants.SCAN_NOTIFICATION_CHANNEL_ID,
                getString(R.string.notification_channel_scan),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_scan_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(scanChannel)
        }
    }
}

private const val DAYS_IN_WEEK = 7L
private const val DAYS_IN_MONTH = 30L
