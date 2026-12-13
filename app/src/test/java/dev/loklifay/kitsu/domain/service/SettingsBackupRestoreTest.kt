package dev.loklifay.kitsu.domain.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.encodeStringList
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackPath
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Playlist entries travel as file paths because row ids mean other songs on another phone; backups
 * in the previous `trackIds` format must still open.
 */
class SettingsBackupRestoreTest {

    private val library = listOf(
        track(1, "Группа крови", "Кино", "/storage/emulated/0/Music/Кино/01 Группа крови.mp3"),
        track(2, "Штиль", "Ария", "/storage/emulated/0/Music/Ария/Штиль.mp3"),
    )

    private val dataStore = mockk<DataStore<Preferences>>()
    private val playlistDao = mockk<PlaylistDao>(relaxed = true)
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val trackRepository = mockk<TrackRepository> {
        coEvery { getTrackList(includeHidden = true) } returns library
    }
    private val playlistRepository = mockk<PlaylistRepository>(relaxed = true)
    private val playlistCovers = mockk<PlaylistCoverService>(relaxed = true)
    private val libraryStateBackup = mockk<LibraryStateBackup>(relaxed = true) {
        coEvery { restore(any(), any()) } returns LibraryStateRestoreCounts()
        coEvery { collect(any()) } returns LibraryStateExport()
    }
    private val userLyrics = mockk<UserLyrics>(relaxed = true)

    /** What the import last handed the store. */
    private var written: Preferences? = null

    private val service = SettingsExportService(
        dataStore,
        playlistDao,
        trackRepository,
        playlistRepository,
        libraryStateBackup,
        ImmediateTransactions,
        mockk(relaxed = true),
        playlistCovers,
        userLyrics,
        AppDataOperations(),
        LibraryScopeImpact(trackDao),
    )

    @Test
    fun `a playlist comes back with the tracks its paths point at`() = runTest {
        val entries = slot<List<PlaylistTrackEntity>>()
        coEvery { playlistDao.addTracksToPlaylist(capture(entries)) } returns emptyList()

        val result = restore(
            """{"filePath":"${library[0].filePath}"},{"filePath":"${library[1].filePath}"}""",
        )

        assertEquals(2, result.tracksRestored)
        assertEquals(0, result.tracksMissing)
        assertEquals(listOf(1L, 2L), entries.captured.map { it.trackId })
        assertEquals(listOf(0, 1), entries.captured.map { it.position })
    }

    /** The count is the only thing that can explain a playlist that came back shorter. */
    @Test
    fun `a path this library does not have is counted as missing`() = runTest {
        val result = restore(
            """{"filePath":"${library[0].filePath}"},{"filePath":"/storage/emulated/0/Music/gone.mp3"}""",
        )

        assertEquals(1, result.tracksRestored)
        assertEquals(1, result.tracksMissing)
    }

    @Test
    fun `metadata finds a track the backup lists under an old path`() = runTest {
        val result = restore(
            """{"filePath":"/old/card/x.mp3","title":"Штиль","artist":"Ария"}""",
        )

        assertEquals(1, result.tracksRestored)
        assertEquals(0, result.tracksMissing)
    }

    @Test
    fun `a playlist that already exists is left alone`() = runTest {
        coEvery { playlistDao.getByName("Дорога") } returns PlaylistEntity(id = 7, name = "Дорога")

        val result = restore("""{"filePath":"${library[0].filePath}"}""")

        assertEquals(0, result.playlistsRestored)
        assertEquals(0, result.tracksRestored)
        coVerify(exactly = 0) { playlistDao.addTracksToPlaylist(any()) }
    }

    /** A backup in the previous format: its `trackIds` field is unknown, not fatal. */
    @Test
    fun `a file from the previous format still opens`() = runTest {
        val json = """
            {"version":1,"appId":"dev.loklifay.kitsu","preferences":{},
             "playlists":[{"name":"Дорога","isSmart":false,"trackIds":[4,5,6]}],
             "exportTimestamp":0}
        """.trimIndent()

        val result = service.importFromStream(json.byteInputStream()) as ImportResult.Success

        assertEquals(1, result.playlistsRestored)
        assertEquals(0, result.tracksRestored)
    }

    @Test
    fun `a playlist comes back with its icon, and a file without one reads as the default`() = runTest {
        val inserted = mutableListOf<PlaylistEntity>()
        coEvery { playlistDao.insert(capture(inserted)) } returns 42L
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","preferences":{},
             "playlists":[{"name":"Дорога","icon":"car"},{"name":"Старый"}],
             "exportTimestamp":0}
        """.trimIndent()

        service.importFromStream(json.byteInputStream())

        assertEquals(listOf("car", ""), inserted.map { it.icon })
    }

    /** A full reset deletes the picked cover and forgets the pin and the order; only the backup can bring them back. */
    @Test
    fun `a playlist comes back pinned, in its place and order, with the cover the user picked`() = runTest {
        val inserted = mutableListOf<PlaylistEntity>()
        coEvery { playlistDao.insert(capture(inserted)) } returns 42L
        val cover = java.util.Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","preferences":{},
             "playlists":[{"name":"Дорога","pinned":true,"sortOrder":3,"sortMode":"title","cover":"$cover"}],
             "exportTimestamp":0}
        """.trimIndent()

        service.importFromStream(json.byteInputStream())

        val restored = inserted.single()
        assertEquals(Triple(true, 3, "title"), Triple(restored.isPinned, restored.sortOrder, restored.sortMode))
        coVerify(exactly = 1) { playlistCovers.restoreCover(byteArrayOf(1, 2, 3), 42L) }
    }

    @Test
    fun `a playlist comes back with the date each entry was added, a repeated track's entries included`() = runTest {
        givenStoredPlaylist(PlaylistEntity(id = 7, name = "Дорога", sortMode = "added"))
        coEvery { playlistDao.getAllEntries(7) } returns listOf(2L to 300L, 1L to 100L, 2L to 200L)
            .mapIndexed { index, (trackId, addedAt) ->
                PlaylistTrackEntity(playlistId = 7, trackId = trackId, position = index, addedAt = addedAt)
            }
        val file = export()
        val entries = slot<List<PlaylistTrackEntity>>()
        coEvery { playlistDao.addTracksToPlaylist(capture(entries)) } returns emptyList()

        service.importFromStream(file.inputStream())

        assertEquals(listOf(2L to 300L, 1L to 100L, 2L to 200L), entries.captured.map { it.trackId to it.addedAt })
    }

    @Test
    fun `an export takes as many bytes as an import does and not one more`() = runTest {
        val size = export().size.toLong()

        assertEquals(ExportResult.WRITTEN, service.exportToStream(ByteArrayOutputStream(), maxBytes = size))
        assertInstanceOf(
            ImportResult.Success::class.java,
            service.importFromStream(export().inputStream(), maxBytes = size),
        )

        assertEquals(ExportResult.TOO_LARGE, service.exportToStream(ByteArrayOutputStream(), maxBytes = size - 1))
        assertEquals(ImportResult.Error, service.importFromStream(export().inputStream(), maxBytes = size - 1))
    }

    @Test
    fun `a cover that cannot be read fails the export`() = runTest {
        givenStoredPlaylist(PlaylistEntity(id = 7, name = "Дорога", coverUri = "file:///covers/7.jpg"))
        coEvery { playlistCovers.coverBytes("file:///covers/7.jpg") } throws IOException("EIO")

        assertEquals(ExportResult.FAILED, service.exportToStream(ByteArrayOutputStream()))
    }

    @Test
    fun `a cover that could not be written is reported and filled in by the next import`() = runTest {
        coEvery { playlistCovers.restoreCover(any(), any()) } returns null
        assertEquals(1, importCovers("Дорога").coversFailed)

        givenStoredPlaylist(PlaylistEntity(id = 7, name = "Дорога"))
        coEvery { playlistCovers.restoreCover(any(), 7) } returns "file:///covers/7.jpg"
        val second = importCovers("Дорога")

        assertEquals(0, second.coversFailed)
        assertEquals(0, second.playlistsRestored)
        coVerify(exactly = 1) { playlistCovers.restoreCover(byteArrayOf(1), 7) }
    }

    @Test
    fun `a cover already here stays`() = runTest {
        givenStoredPlaylist(PlaylistEntity(id = 7, name = "Дорога", coverUri = "file:///covers/7.jpg"))

        importCovers("Дорога")

        coVerify(exactly = 0) { playlistCovers.restoreCover(any(), any()) }
    }

    @Test
    fun `a name two playlists share, here or in the file, gets no cover`() = runTest {
        givenStoredPlaylist(PlaylistEntity(id = 7, name = "Дорога"))
        importCovers("Дорога", "Дорога")

        givenStoredPlaylist(PlaylistEntity(id = 7, name = "Дорога"), PlaylistEntity(id = 8, name = "Дорога"))
        importCovers("Дорога")

        coVerify(exactly = 0) { playlistCovers.restoreCover(any(), any()) }
    }

    @Test
    fun `a restored smart playlist is filled right away, not at the next scan`() = runTest {
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","preferences":{},
             "playlists":[{"name":"Рок","isSmart":true,"smartRules":"{}"}],
             "exportTimestamp":0}
        """.trimIndent()

        service.importFromStream(json.byteInputStream())

        coVerify(exactly = 1) { playlistRepository.refreshAllSmartPlaylists() }
    }

    @Test
    fun `a file from another app is refused`() = runTest {
        val json = """{"version":2,"appId":"com.example.other","preferences":{},"playlists":[],"exportTimestamp":0}"""

        assertInstanceOf(ImportResult.Error::class.java, service.importFromStream(json.byteInputStream()))
    }

    /** A value under a key of another type would break every reader of that setting, at every start. */
    @Test
    fun `a value whose type is not its key's is skipped and the rest come back`() = runTest {
        val json = """
            # Kitsu Settings Export v3
            {"version":3,"appId":"dev.loklifay.kitsu","playlists":[],"exportTimestamp":0,
             "preferences":{"theme_mode":"1","amoled_mode":"true","custom_accent_hue":"abc"},
             "preferenceTypes":{"theme_mode":"i","amoled_mode":"b","custom_accent_hue":"i"}}
        """.trimIndent()

        val result = service.importFromStream(json.byteInputStream()) as ImportResult.Success

        assertEquals(1, result.prefsRestored)
        assertEquals(true, written?.get(PreferenceKeys.AMOLED_MODE))
        assertNull(written?.get(PreferenceKeys.THEME_MODE))
        assertNull(written?.get(PreferenceKeys.CUSTOM_ACCENT_HUE))
    }

    /** A hue of -1 is a well-typed Int that `Color.hsl` throws on, at every start. */
    @Test
    fun `a number outside what the app can set is skipped`() = runTest {
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","playlists":[],"exportTimestamp":0,
             "preferences":{"custom_accent_hue":"-1","ui_scale":"115"},
             "preferenceTypes":{"custom_accent_hue":"i","ui_scale":"i"}}
        """.trimIndent()

        service.importFromStream(json.byteInputStream())

        assertNull(written?.get(PreferenceKeys.CUSTOM_ACCENT_HUE))
        assertEquals(115, written?.get(PreferenceKeys.UI_SCALE))
    }

    /** A file older than v3 wrote no types: the key's own type reads the text, not a guess at it. */
    @Test
    fun `an untyped value is read as its key's type`() = runTest {
        val json = """
            {"version":2,"appId":"dev.loklifay.kitsu","playlists":[],"exportTimestamp":0,
             "preferences":{"theme_mode":"1","custom_accent_hue":"200","amoled_mode":"yes"}}
        """.trimIndent()

        service.importFromStream(json.byteInputStream())

        assertEquals("1", written?.get(PreferenceKeys.THEME_MODE))
        assertEquals(200, written?.get(PreferenceKeys.CUSTOM_ACCENT_HUE))
        assertNull(written?.get(PreferenceKeys.AMOLED_MODE))
    }

    @Test
    fun `scan folders that would cost this library a track stay out, the rest of the settings come in`() = runTest {
        givenLibraryAt("Phone")

        val result = importScope(
            """"scan_mode":"folders_only","scan_folders":"${storedFolder("Card")}","amoled_mode":"true"""",
        )

        assertEquals(true, result.scanScopeKept)
        assertEquals(1, result.prefsRestored)
        assertNull(written?.get(PreferenceKeys.SCAN_MODE))
        assertNull(written?.get(PreferenceKeys.SCAN_FOLDERS))
        assertEquals(true, written?.get(PreferenceKeys.AMOLED_MODE))
    }

    @Test
    fun `scan folders that hold the whole library come in`() = runTest {
        givenLibraryAt("Phone")

        val result = importScope(""""scan_mode":"folders_only","scan_folders":"${storedFolder("Phone")}"""")

        assertEquals(false, result.scanScopeKept)
        assertEquals("folders_only", written?.get(PreferenceKeys.SCAN_MODE))
    }

    @Test
    fun `length limits that exclude each other never come in, even with nothing to lose`() = runTest {
        val result = importScope(""""min_track_duration":"600","max_track_duration":"1"""")

        assertEquals(true, result.scanScopeKept)
        assertNull(written?.get(PreferenceKeys.MIN_TRACK_DURATION))
        assertNull(written?.get(PreferenceKeys.MAX_TRACK_DURATION))
    }

    @Test
    fun `an empty library takes any consistent scope`() = runTest {
        val result = importScope(
            """"scan_mode":"folders_only","scan_folders":"${storedFolder("Card")}","min_track_duration":"60"""",
        )

        assertEquals(false, result.scanScopeKept)
        assertEquals(60, written?.get(PreferenceKeys.MIN_TRACK_DURATION))
    }

    @Test
    fun `a library restore that fails leaves the settings as they were`() = runTest {
        val failing = SettingsExportService(
            dataStore,
            playlistDao,
            trackRepository,
            playlistRepository,
            mockk<LibraryStateBackup> { coEvery { restore(any(), any()) } throws IllegalStateException("disk full") },
            ImmediateTransactions,
            mockk(relaxed = true),
            playlistCovers,
            userLyrics,
            AppDataOperations(),
            LibraryScopeImpact(trackDao),
        )
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","playlists":[],"exportTimestamp":0,
             "preferences":{"amoled_mode":"true"},"preferenceTypes":{"amoled_mode":"b"}}
        """.trimIndent()

        assertInstanceOf(ImportResult.Error::class.java, failing.importFromStream(json.byteInputStream()))
        coVerify(exactly = 0) { dataStore.updateData(any()) }
        coVerify(exactly = 0) { userLyrics.announce(any()) }
    }

    /** The import writes the lyrics tables directly, so a panel showing one of those tracks learns of it here. */
    @Test
    fun `own lyrics a backup brought in are announced once the import is in`() = runTest {
        coEvery { libraryStateBackup.restore(any(), any()) } returns
            LibraryStateRestoreCounts(lyricsTrackIds = setOf(1L))
        val json = """{"version":3,"appId":"dev.loklifay.kitsu","playlists":[],"exportTimestamp":0,"preferences":{}}"""

        service.importFromStream(json.byteInputStream())

        coVerify { userLyrics.announce(setOf(1L)) }
    }

    /** The smart playlists' rows are derived: the next scan fills them, and the import itself went through. */
    @Test
    fun `a smart playlist refresh that fails does not undo a finished import`() = runTest {
        coEvery { playlistRepository.refreshAllSmartPlaylists() } throws IllegalStateException("rules")
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","preferences":{},
             "playlists":[{"name":"Рок","isSmart":true,"smartRules":"{}"}],
             "exportTimestamp":0}
        """.trimIndent()

        assertInstanceOf(ImportResult.Success::class.java, service.importFromStream(json.byteInputStream()))
    }

    private suspend fun export(): ByteArray = ByteArrayOutputStream().also { service.exportToStream(it) }.toByteArray()

    private fun givenStoredPlaylist(vararg stored: PlaylistEntity) {
        coEvery { playlistDao.getAllPlaylistsList() } returns stored.toList()
    }

    /** Imports a file whose playlists [names] carry the covers 1, 2 and on. */
    private suspend fun importCovers(vararg names: String): ImportResult.Success {
        val stored = playlistDao.getAllPlaylistsList()
        coEvery { playlistDao.getByName(any()) } answers { stored.firstOrNull { it.name == firstArg<String>() } }
        val playlists = names.withIndex().joinToString { (index, name) ->
            val cover = java.util.Base64.getEncoder().encodeToString(byteArrayOf((index + 1).toByte()))
            """{"name":"$name","cover":"$cover"}"""
        }
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","preferences":{},"playlists":[$playlists],"exportTimestamp":0}
        """.trimIndent()
        return service.importFromStream(json.byteInputStream()) as ImportResult.Success
    }

    private suspend fun restore(tracksJson: String): ImportResult.Success {
        val json = """
            {"version":2,"appId":"dev.loklifay.kitsu","preferences":{},
             "playlists":[{"name":"Дорога","isSmart":false,"tracks":[$tracksJson]}],
             "exportTimestamp":0}
        """.trimIndent()
        return service.importFromStream(json.byteInputStream()) as ImportResult.Success
    }

    private suspend fun importScope(preferences: String): ImportResult.Success {
        val json = """
            {"version":3,"appId":"dev.loklifay.kitsu","playlists":[],"exportTimestamp":0,"preferences":{$preferences}}
        """.trimIndent()
        return service.importFromStream(json.byteInputStream()) as ImportResult.Success
    }

    private fun folder(name: String) = listOf("", "storage", "emulated", "0", name).joinToString(File.separator)

    /** A folder list as DataStore holds it, escaped into the backup's JSON. */
    private fun storedFolder(name: String) =
        encodeStringList(listOf(folder(name))).replace("\\", "\\\\").replace("\"", "\\\"")

    private fun givenLibraryAt(name: String) {
        coEvery { trackDao.getAllTrackPaths() } returns listOf(TrackPath(1, folder(name) + File.separator + "a.mp3"))
    }

    private fun track(id: Long, title: String, artist: String, path: String) = Track(
        id = id,
        title = title,
        artist = artist,
        duration = 200_000,
        filePath = path,
        fileName = path.substringAfterLast('/'),
        fileSize = 0,
    )

    init {
        coEvery { playlistDao.getByName(any()) } returns null
        coEvery { playlistDao.insert(any()) } returns 42L
        every { dataStore.data } returns flowOf(emptyPreferences())
        coEvery { playlistCovers.coverBytes(any()) } returns null
        coEvery { dataStore.updateData(any()) } coAnswers {
            firstArg<suspend (Preferences) -> Preferences>().invoke(emptyPreferences()).also { written = it }
        }
    }
}
