package dev.loklifay.kitsu.domain.service.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.squareup.moshi.Moshi
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.remote.api.GitHubApi
import dev.loklifay.kitsu.data.remote.api.GitHubAsset
import dev.loklifay.kitsu.data.remote.api.GitHubRelease
import dev.loklifay.kitsu.util.toHex
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdatesTest {

    @TempDir
    lateinit var cacheDir: File

    private var now = TimeUnit.DAYS.toMillis(20_000)
    private val dataStore = InMemoryDataStore()
    private val preferences = UserPreferencesRepository(dataStore, mockk())
    private val installer = mockk<UpdateInstaller>(relaxed = true)
    private val gitHubApi = mockk<GitHubApi>()

    @BeforeEach
    fun setUp() {
        every { installer.isAllowed } returns true
        coEvery { gitHubApi.latestRelease(any()) } returns release(NEWER)
    }

    @Test
    fun `a newer release is found and announced once`() = runTest {
        val updates = updates()

        updates.checkIfDue()
        runCurrent()

        val found = updates.events.first() as? UpdateEvent.Found
        assertEquals("9999.1.2", found?.release?.versionName)
        assertEquals(found?.release, updates.state.value.release)
        now += DAY_MS
        updates.checkIfDue()
        runCurrent()
        coVerify(exactly = 2) { gitHubApi.latestRelease(any()) }
        assertEquals(99_990_102, preferences.readPreference(PreferenceKeys.UPDATE_ANNOUNCED, 0))
    }

    @Test
    fun `the daily check waits a day after the last answer`() = runTest {
        val updates = updates()

        updates.checkIfDue()
        runCurrent()
        now += DAY_MS - 1
        updates.checkIfDue()
        runCurrent()

        coVerify(exactly = 1) { gitHubApi.latestRelease(any()) }
    }

    @Test
    fun `a failed check is retried after an hour, not on every return to the app`() = runTest {
        coEvery { gitHubApi.latestRelease(any()) } throws IOException("offline")
        val updates = updates()

        repeat(2) {
            updates.checkIfDue()
            runCurrent()
        }
        now += TimeUnit.HOURS.toMillis(1)
        updates.checkIfDue()
        runCurrent()

        coVerify(exactly = 2) { gitHubApi.latestRelease(any()) }
    }

    @Test
    fun `nothing is asked with the switch off or in a copy from Google Play`() = runTest {
        preferences.updatePreference(PreferenceKeys.UPDATE_AUTO_CHECK, false)
        updates().checkIfDue()
        runCurrent()
        preferences.updatePreference(PreferenceKeys.UPDATE_AUTO_CHECK, true)
        every { installer.isAllowed } returns false
        updates().checkIfDue()
        runCurrent()

        coVerify(exactly = 0) { gitHubApi.latestRelease(any()) }
    }

    @Test
    fun `an older release leaves nothing to offer`() = runTest {
        coEvery { gitHubApi.latestRelease(any()) } returns release("v2020.1.1")
        val updates = updates()

        assertEquals(UpdateCheck.UP_TO_DATE, updates.check())
        assertNull(updates.state.value.release)
    }

    @Test
    fun `later holds across a restart and ends with the next version`() = runTest {
        updates().run {
            check()
            dismiss()
            runCurrent()
        }

        val restarted = updates()
        assertEquals(UpdateCheck.FOUND, restarted.check())
        assertTrue(restarted.state.value.dismissed)
        coEvery { gitHubApi.latestRelease(any()) } returns release("v9999.2.1")
        restarted.check()

        assertFalse(restarted.state.value.dismissed)
    }

    @Test
    fun `a downloaded update is still there after a restart`() = runTest {
        val updates = updates()
        updates.check()
        updates.download()
        runCurrent()
        assertEquals(UpdateStage.Downloaded, updates.state.value.stage)

        val restarted = updates()
        restarted.check()
        restarted.install()
        runCurrent()

        assertEquals(UpdateStage.Downloaded, restarted.state.value.stage)
        coVerify { installer.install(match { it.readBytes().contentEquals(APK) }) }
    }

    @Test
    fun `an APK that does not match its digest is thrown away`() = runTest {
        coEvery { gitHubApi.latestRelease(any()) } returns release(NEWER, digest = "sha256:" + "0".repeat(64))
        val updates = updates()
        updates.check()

        updates.download()
        runCurrent()

        assertEquals(UpdateStage.Available, updates.state.value.stage)
        assertEquals(UpdateEvent.DownloadFailed, updates.events.first())
        assertEquals(emptyList<File>(), File(cacheDir, "updates").listFiles().orEmpty().toList())
    }

    @Test
    fun `a release without a digest is not offered`() = runTest {
        coEvery { gitHubApi.latestRelease(any()) } returns release(NEWER, digest = null)

        assertEquals(UpdateCheck.FAILED, updates().check())
    }

    private fun TestScope.updates(): AppUpdates {
        val context = mockk<Context> { every { cacheDir } returns this@AppUpdatesTest.cacheDir }
        val httpClient = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(APK.toResponseBody()).build()
        }.build()
        val downloader = UpdateDownloader(context, httpClient, StandardTestDispatcher(testScheduler))
        return AppUpdates(
            gitHubApi,
            preferences,
            downloader,
            installer,
            { now },
            Moshi.Builder().build(),
            backgroundScope,
        )
    }

    private fun release(tag: String, digest: String? = "sha256:$APK_SHA256") = GitHubRelease(
        tagName = tag,
        body = "### New",
        assets = listOf(
            GitHubAsset("SHA256SUMS.txt", 1, digest, "https://github.com/sums"),
            GitHubAsset("kitsu.apk", APK.size.toLong(), digest, "https://github.com/kitsu.apk"),
        ),
    )

    private class InMemoryDataStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private companion object {
        const val NEWER = "v9999.1.2"
        val DAY_MS = TimeUnit.DAYS.toMillis(1)
        val APK = ByteArray(100_000) { it.toByte() }
        val APK_SHA256 = MessageDigest.getInstance("SHA-256").digest(APK).toHex()
    }
}
