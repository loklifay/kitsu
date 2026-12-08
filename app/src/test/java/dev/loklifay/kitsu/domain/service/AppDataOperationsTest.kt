package dev.loklifay.kitsu.domain.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import io.mockk.coEvery
import io.mockk.mockk
import java.util.Base64
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An import writes the library, then its covers, then the settings; a reset must not land in between. */
class AppDataOperationsTest {

    private val events: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Volatile
    private var stored: Preferences = emptyPreferences()

    private val dataStore = mockk<DataStore<Preferences>> {
        coEvery { updateData(any()) } coAnswers {
            firstArg<suspend (Preferences) -> Preferences>().invoke(stored).also {
                stored = it
                events += "import settings"
            }
        }
    }
    private val preferences = mockk<UserPreferencesRepository> {
        coEvery { clearAllPreferences() } coAnswers {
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
    private val operations = AppDataOperations()

    private val importer = SettingsExportService(
        dataStore,
        playlistDao,
        mockk(relaxed = true),
        mockk(relaxed = true),
        mockk<LibraryStateBackup>(relaxed = true) {
            coEvery { restore(any(), any()) } returns LibraryStateRestoreCounts()
        },
        ImmediateTransactions,
        mockk(relaxed = true),
        playlistCovers,
        mockk(relaxed = true),
        operations,
    )
    private val reset = AppDataReset(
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

    private companion object {
        /** Long enough for a reset that ignored the import to have cleared the settings. */
        const val WAIT_MS = 200L

        val BACKUP = """
            {"version":3,"appId":"dev.loklifay.kitsu","exportTimestamp":0,
             "preferences":{"${PreferenceKeys.AMOLED_MODE.name}":"true"},
             "preferenceTypes":{"${PreferenceKeys.AMOLED_MODE.name}":"b"},
             "playlists":[{"name":"Дорога","isSmart":false,
               "cover":"${Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))}"}]}
        """.trimIndent()
    }
}
