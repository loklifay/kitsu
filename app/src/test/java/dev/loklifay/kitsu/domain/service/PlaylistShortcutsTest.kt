package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.content.pm.ShortcutManager
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistShortcutsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var playlists: PlaylistDao
    private lateinit var service: PlaylistShortcutService

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-shortcuts", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        playlists = database.playlistDao()
        service = PlaylistShortcutService(context, playlists)
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the menu holds the pinned playlist and the latest three, smart ones included`() = runBlocking {
        givenPlaylist("Pinned", updatedAt = 1, isPinned = true)
        givenPlaylist("Oldest", updatedAt = 2)
        givenPlaylist("Older", updatedAt = 3)
        givenPlaylist("Smart", updatedAt = 4, isSmart = true)
        givenPlaylist("Latest", updatedAt = 5)

        follow()

        assertMenu("Pinned", "Latest", "Smart", "Older")
        assertEquals(
            listOf("Pinned", "Latest", "Smart", "Older"),
            playlists.observeShortcutPlaylists(4).first().map { it.name },
        )
    }

    @Test
    fun `a rename, a delete and its undo reach the menu`() = runBlocking {
        val id = givenPlaylist("Road")
        follow()
        assertMenu("Road")

        playlists.updatePlaylistInfo(id, "Sea", null)
        assertMenu("Sea")
        playlists.setDeleted(id, true)
        assertMenu()
        playlists.setDeleted(id, false)

        assertMenu("Sea")
    }

    @Test
    fun `a full reset empties the menu and disables the pinned icon`() = runBlocking {
        val id = givenPlaylist("Road")
        givenPlaylist("Sea")
        assertTrue(service.pinToHomeScreen(id))
        follow()
        assertMenu("Sea")

        withContext(Dispatchers.IO) { database.clearAllTables() }

        assertMenu()
        eventually("the pinned icon still opens a deleted playlist") { !pinnedIconWorks() }
        assertTrue("a new playlist took the id a pinned icon names", givenPlaylist("New") > id)
    }

    @Test
    fun `a pinned icon works while its playlist can be brought back`() = runBlocking {
        val id = givenPlaylist("Road")
        givenPlaylist("Sea")
        service.pinToHomeScreen(id)
        follow()
        assertMenu("Sea")

        playlists.setDeleted(id, true)
        delay(SETTLE_MS)
        assertTrue(pinnedIconWorks())
        playlists.purge(id)

        eventually("the pinned icon still opens a deleted playlist") { !pinnedIconWorks() }
    }

    private suspend fun givenPlaylist(
        name: String,
        updatedAt: Long = 1,
        isPinned: Boolean = false,
        isSmart: Boolean = false,
    ) = playlists.insert(PlaylistEntity(name = name, updatedAt = updatedAt, isPinned = isPinned, isSmart = isSmart))

    private fun follow() {
        scope.launch { service.followPlaylists() }
    }

    /** Robolectric keeps no order and omits a pinned playlist from the menu. */
    private suspend fun assertMenu(vararg names: String) {
        withTimeoutOrNull(TIMEOUT_MS) { while (menu() != names.toSet()) delay(POLL_MS) }
        assertEquals(names.toSet(), menu())
    }

    private suspend fun eventually(message: String, condition: () -> Boolean) {
        withTimeoutOrNull(TIMEOUT_MS) { while (!condition()) delay(POLL_MS) }
        assertTrue(message, condition())
    }

    private fun menu() = ShortcutManagerCompat.getDynamicShortcuts(context).map { it.shortLabel }.toSet()

    /** Robolectric reports a disabled shortcut only by refusing its result intent. */
    private fun pinnedIconWorks(): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java)
        return runCatching { manager.createShortcutResultIntent(manager.pinnedShortcuts.single()) }.isSuccess
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val POLL_MS = 10L
        const val SETTLE_MS = 300L
    }
}
