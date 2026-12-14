package dev.loklifay.kitsu.service.cast

import android.content.Context
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The engine unwinds for up to its grace period, so a stop lets it go off the caller's thread. */
@OptIn(ExperimentalCoroutinesApi::class)
class CastMediaServerTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    /** The engines started, by port, and the ports whose engine has unwound. */
    private val started = mutableListOf<Int>()
    private val stopped = mutableListOf<Int>()

    private val server = CastMediaServer(scope, dispatcher, mockk()) {
        val port = FIRST_PORT + started.size
        started += port
        RunningServer(HOST, port) { stopped += port }
    }
    private val source = CastSource.LocalFile(File("/music/track.flac"))

    @Test
    fun `a stop leaves the engine to unwind off the caller's thread`() {
        server.start()

        server.stop()

        assertEquals(emptyList<Int>(), stopped)
        scope.testScheduler.runCurrent()
        assertEquals(listOf(FIRST_PORT), stopped)
    }

    @Test
    fun `no address is handed out once a stop is asked for`() {
        server.start()

        server.stop()

        assertNull(server.urlFor(source))
    }

    @Test
    fun `a start right after a stop keeps its own engine running`() {
        server.start()
        server.stop()

        assertTrue(server.start())
        scope.testScheduler.runCurrent()

        assertEquals(listOf(FIRST_PORT), stopped)
        val url = checkNotNull(server.urlFor(source))
        assertTrue(url.startsWith("http://$HOST:${FIRST_PORT + 1}/media/"), url)
    }

    @Test
    fun `releasing the cast side stops the server it started`() {
        server.start()

        CastCoordinator(mockk<Context>(), server, mockk()).release()
        scope.testScheduler.runCurrent()

        assertEquals(listOf(FIRST_PORT), stopped)
        assertNull(server.urlFor(source))
    }

    private companion object {
        const val HOST = "192.168.1.5"
        const val FIRST_PORT = 8092
    }
}
