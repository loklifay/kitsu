package dev.loklifay.kitsu.domain.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.domain.repository.TrackRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * An import writes the library, then its covers, then the settings; a reset must not land in between, and
 * an export must not read the data halfway through either.
 */
class AppDataOperationsTest {

    private val events: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Volatile
    private var stored: Preferences = emptyPreferences()

    private val dataStore = mockk<DataStore<Preferences>> {
        every { data } answers { flowOf(stored) }
        coEvery { updateData(any()) } coAnswers {
            firstArg<suspend (Preferences) -> Preferences>().invoke(stored).also {
                stored = it
                events += "import settings"
            }
        }
    }
    private val preferences = mockk<UserPreferencesRepository> {
        coEvery { clearAllPreferences(any()) } coAnswers {
            stored = emptyPreferences()
            events += "reset"
        }
    }
    private val coverReached = CompletableDeferred<Unit>()
    private val coverGate = CompletableDeferred<Unit>()
    private val playlistCovers = mockk<PlaylistCoverService> {
        coEvery { restoreCover(any(), any()) } coAnswers {
            events += "cover"
            coverReached.complete(Unit)
            coverGate.await()
            null
        }
    }
    private val playlistDao = mockk<PlaylistDao>(relaxed = true) {
        coEvery { getByName(any()) } returns null
        coEvery { insert(any()) } returns 42L
    }
    private val exportReached = CompletableDeferred<Unit>()
    private val exportGate = CompletableDeferred<Unit>()
    private val trackRepository = mockk<TrackRepository> {
        coEvery { getTrackList(includeHidden = true) } coAnswers {
            exportReached.complete(Unit)
            exportGate.await()
            emptyList()
        }
    }
    private val exported = object : ByteArrayOutputStream() {
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (size() == 0) events += "export"
            super.write(b, off, len)
        }
    }
    private val operations = AppDataOperations()

    private val importer = SettingsExportService(
        dataStore,
        playlistDao,
        trackRepository,
        mockk(relaxed = true),
        mockk<LibraryStateBackup>(relaxed = true) {
            coEvery { restore(any(), any()) } returns LibraryStateRestoreCounts()
            coEvery { collect(any()) } returns LibraryStateExport()
        },
        ImmediateTransactions,
        mockk(relaxed = true),
        playlistCovers,
        mockk(relaxed = true),
        operations,
        mockk(relaxed = true),
    )
    private val reset = resetOf(preferences)

    private fun resetOf(preferences: UserPreferencesRepository) = AppDataReset(
        context = mockk(relaxed = true),
        database = mockk(relaxed = true),
        preferences = preferences,
        playbackManager = mockk(relaxed = true),
        fileMutations = mockk(relaxed = true),
        artworkCache = mockk(relaxed = true),
        remoteArtwork = mockk(relaxed = true),
        playlistCovers = playlistCovers,
        waveforms = mockk(relaxed = true),
        externalMedia = mockk(relaxed = true),
        errorLogging = mockk(relaxed = true),
        widgets = mockk(relaxed = true),
        autoScan = mockk(relaxed = true),
        sleepTimer = mockk(relaxed = true),
        wifiTransfer = mockk(relaxed = true),
        scrobbler = mockk(relaxed = true),
        operations = operations,
    )

    @Test
    fun `a reset asked for during an import waits for it and has the last word`() = runTest {
        val importing = async(Dispatchers.Default) { importer.importFromStream(BACKUP.byteInputStream()) }
        coverReached.await()

        val resetting = async(Dispatchers.Default) { reset.resetPreferences() }
        withContext(Dispatchers.Default) { delay(WAIT_MS) }
        assertEquals(listOf("cover"), events.toList())
        assertEquals(AppDataOperation.Import, operations.busy.value)

        coverGate.complete(Unit)
        assertInstanceOf(ImportResult.Success::class.java, importing.await())
        resetting.await()

        assertEquals(listOf("cover", "import settings", "reset"), events.toList())
        assertEquals(emptyPreferences(), stored)
        assertNull(operations.busy.value)
    }

    @Test
    fun `a settings reset leaves the player's queue the active one`() = runTest {
        stored = preferencesOf(PreferenceKeys.ACTIVE_QUEUE_ID to 2L, PreferenceKeys.AMOLED_MODE to true)

        resetOf(UserPreferencesRepository(dataStore, mockk())).resetPreferences()

        assertEquals(preferencesOf(PreferenceKeys.ACTIVE_QUEUE_ID to 2L), stored)
    }

    @Test
    fun `an export asked for during an import writes what the import left`() = runTest {
        exportGate.complete(Unit)
        val importing = async(Dispatchers.Default) { importer.importFromStream(BACKUP.byteInputStream()) }
        coverReached.await()

        val exporting = async(Dispatchers.Default) { importer.exportToStream(exported) }
        withContext(Dispatchers.Default) { delay(WAIT_MS) }
        assertEquals(listOf("cover"), events.toList())

        coverGate.complete(Unit)
        importing.await()
        assertEquals(ExportResult.WRITTEN, exporting.await())

        assertEquals(listOf("cover", "import settings", "export"), events.toList())
        assertTrue(exported.toString(Charsets.UTF_8).contains(PreferenceKeys.AMOLED_MODE.name))
        assertNull(operations.busy.value)
    }

    @Test
    fun `a reset asked for during an export waits for the file to be written`() = runTest {
        val exporting = async(Dispatchers.Default) { importer.exportToStream(exported) }
        exportReached.await()

        val resetting = async(Dispatchers.Default) { reset.resetPreferences() }
        withContext(Dispatchers.Default) { delay(WAIT_MS) }
        assertEquals(emptyList<String>(), events.toList())
        assertEquals(AppDataOperation.Export, operations.busy.value)

        exportGate.complete(Unit)
        assertEquals(ExportResult.WRITTEN, exporting.await())
        resetting.await()

        assertEquals(listOf("export", "reset"), events.toList())
        assertNull(operations.busy.value)
    }

    @Test
    fun `the backup an operation writes first does not wait for that operation`() = runTest {
        exportGate.complete(Unit)

        val written = withContext(Dispatchers.Default) {
            withTimeout(DEADLOCK_MS) {
                operations.run(AppDataOperation.ResetAll) { importer.exportToStream(exported) }
            }
        }

        assertEquals(ExportResult.WRITTEN, written)
        assertEquals(listOf("export"), events.toList())
    }

    private companion object {
        /** Long enough for a reset that ignored the import to have cleared the settings. */
        const val WAIT_MS = 200L

        /** Bounds a backup that waits for its own operation, which would otherwise hang the run. */
        const val DEADLOCK_MS = 5_000L

        val BACKUP = """
            {"version":3,"appId":"dev.loklifay.kitsu","exportTimestamp":0,
             "preferences":{"${PreferenceKeys.AMOLED_MODE.name}":"true"},
             "preferenceTypes":{"${PreferenceKeys.AMOLED_MODE.name}":"b"},
             "playlists":[{"name":"Дорога","isSmart":false,
               "cover":"${Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))}"}]}
        """.trimIndent()
    }
}
