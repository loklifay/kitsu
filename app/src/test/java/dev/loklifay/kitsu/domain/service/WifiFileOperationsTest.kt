package dev.loklifay.kitsu.domain.service

import android.database.sqlite.SQLiteException
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.RetagOrigin
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.LibraryScopeLock
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.CappedInputStream
import dev.loklifay.kitsu.util.InputTooLargeException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Web client operations that must be refused: a folder name that walks out of its parent (uploads
 * write into the created row) and a move onto a name the target folder already has.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WifiFileOperationsTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val fileMutations = FileMutations()
    private val relocatedFiles = RelocatedFiles()
    private val deletedTracks = DeletedTracks()
    private val graphWriter = mockk<LibraryGraphWriter>(relaxed = true)

    /** Runs between the check of a name and its rename, which replaces an existing file as on Android. */
    private var beforeRename: (File) -> Unit = {}
    private var sameVolume = true
    private val nameClaims = NameClaims { file, target ->
        beforeRename(file)
        val renamed = sameVolume || file.parentFile == target.parentFile
        if (renamed) Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        renamed
    }
    private val fileOperations = WifiFileOperations(
        context = mockk(relaxed = true) { every { getExternalFilesDirs(null) } returns emptyArray() },
        trackDao = trackDao,
        folderDao = folderDao,
        graphWriter = graphWriter,
        transactions = ImmediateTransactions,
        scopeLock = LibraryScopeLock(),
        fileMutations = fileMutations,
        nameClaims = nameClaims,
        trackDeletion = mockk(relaxed = true),
        deletedTracks = deletedTracks,
        folderMoves = mockk(relaxed = true),
        relocatedFiles = relocatedFiles,
        localLyrics = LocalLyrics(fileMutations),
    )

    private lateinit var storageRoot: File
    private lateinit var musicDir: File

    @BeforeEach
    fun setUp() {
        storageRoot = File.createTempFile("kitsu-wifi", "").also {
            it.delete()
            it.mkdirs()
        }
        musicDir = File(storageRoot, "Music").also { it.mkdirs() }
        coEvery { folderDao.getByIdOnce(PARENT_ID) } returns folderRow(musicDir, PARENT_ID)
        coEvery { folderDao.getByPath(any()) } returns null
        coEvery { folderDao.insert(any()) } returns NEW_FOLDER_ID
        coEvery { trackDao.moveFile(any(), any(), any()) } returns 1
    }

    @AfterEach
    fun tearDown() {
        storageRoot.deleteRecursively()
    }

    @Test
    fun `a folder named as the parent directory is refused rather than created`() = runTest {
        assertNull(fileOperations.createFolder(PARENT_ID, ".."))
        assertNull(fileOperations.createFolder(PARENT_ID, " . "))

        coVerify(exactly = 0) { folderDao.insert(any()) }
    }

    @Test
    fun `a folder name carrying a path keeps only its last segment`() = runTest {
        val created = fileOperations.createFolder(PARENT_ID, "../../escaped")

        assertEquals(File(musicDir, "escaped").absolutePath, created?.path)
        assertEquals(musicDir.absolutePath, created?.parentPath)
        assertTrue(File(musicDir, "escaped").isDirectory)
    }

    @Test
    fun `an ordinary name lands in the parent under the id the insert returned`() = runTest {
        val created = fileOperations.createFolder(PARENT_ID, "Live sets")

        assertEquals(NEW_FOLDER_ID, created?.id)
        assertEquals("Live sets", created?.name)
        assertTrue(File(musicDir, "Live sets").isDirectory)
    }

    @Test
    fun `a folder named as a file that lies there is refused`() = runTest {
        val notes = File(musicDir, "Notes").also { it.writeText("mine") }

        assertNull(fileOperations.createFolder(PARENT_ID, "Notes"))

        assertEquals("mine", notes.readText())
        coVerify(exactly = 0) { folderDao.insert(any()) }
    }

    @Test
    fun `an existing folder is reused`() = runTest {
        val existing = File(musicDir, "Live sets").also { it.mkdirs() }
        coEvery { folderDao.getByPath(existing.absolutePath) } returns folderRow(existing, TARGET_FOLDER_ID)

        assertEquals(TARGET_FOLDER_ID, fileOperations.createFolder(PARENT_ID, "Live sets")?.id)
    }

    @Test
    fun `deleting a folder a file took the place of keeps the file and drops the row`() = runTest {
        val notes = File(musicDir, "Notes").also { it.writeText("mine") }
        coEvery { folderDao.getByIdOnce(TARGET_FOLDER_ID) } returns folderRow(notes, TARGET_FOLDER_ID)
        coEvery { folderDao.getUnder(notes.absolutePath) } returns listOf(folderRow(notes, TARGET_FOLDER_ID))

        assertTrue(fileOperations.deleteFolder(TARGET_FOLDER_ID))

        assertEquals("mine", notes.readText())
        coVerify { folderDao.deleteByIds(listOf(TARGET_FOLDER_ID)) }
    }

    @Test
    fun `the queue hears once of the tracks a folder delete really removed`() = runTest {
        val folder = File(musicDir, "Album").also { it.mkdirs() }
        val gone = File(folder, "gone.mp3").also { it.writeText("audio") }
        // Outside the folder, so it survives the delete.
        val kept = File(musicDir, "kept.mp3").also { it.writeText("audio") }
        coEvery { folderDao.getByIdOnce(TARGET_FOLDER_ID) } returns folderRow(folder, TARGET_FOLDER_ID)
        coEvery { trackDao.getUnder(folder.absolutePath) } returns
            listOf(trackRow(gone), trackRow(kept).copy(id = OTHER_TRACK_ID))
        val events = mutableListOf<Set<Long>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { deletedTracks.events.toList(events) }

        fileOperations.deleteFolder(TARGET_FOLDER_ID)

        assertEquals(listOf(setOf(TRACK_ID)), events)
    }

    @Test
    fun `a move onto a name the target already holds leaves that file alone`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        val occupied = File(targetDir, "nightcall.mp3").also { it.writeText("original") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        val moved = fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertEquals(0, moved)
        assertEquals("original", occupied.readText())
        assertTrue(source.exists())
        coVerify(exactly = 0) { trackDao.moveFile(any(), any(), any()) }
    }

    @Test
    fun `a move into a folder with no such name goes through`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        val moved = fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertEquals(1, moved)
        assertFalse(source.exists())
        assertEquals("incoming", File(targetDir, "nightcall.mp3").readText())
        coVerify { trackDao.moveFile(TRACK_ID, File(targetDir, "nightcall.mp3"), TARGET_FOLDER_ID) }
        coVerify(exactly = 0) { trackDao.update(any()) }
    }

    @Test
    fun `a move waits for a rewrite of the file to finish`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        val rewriteDone = CompletableDeferred<Unit>()
        launch { fileMutations.of(source) { rewriteDone.await() } }
        runCurrent()

        val move = async { fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID)) }
        runCurrent()
        assertTrue(source.exists())

        rewriteDone.complete(Unit)
        assertEquals(1, move.await())
        assertFalse(source.exists())
    }

    @Test
    fun `a move whose row is gone by the time it follows puts the file back`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        coEvery { trackDao.moveFile(any(), any(), any()) } returns 0

        val moved = fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertEquals(0, moved)
        assertTrue(source.exists())
        assertFalse(File(targetDir, "nightcall.mp3").exists())
    }

    @Test
    fun `the queue hears of a batch of moves once`() = runTest {
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        for (id in listOf(TRACK_ID, OTHER_TRACK_ID)) {
            val source = File(musicDir, "track-$id.mp3").also { it.writeText("incoming") }
            coEvery { trackDao.getTrackById(id) } returns trackRow(source).copy(id = id)
        }
        val events = mutableListOf<Relocation>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { relocatedFiles.events.toList(events) }

        fileOperations.moveTracks(listOf(TRACK_ID, OTHER_TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertEquals(listOf(Relocation.Tracks(setOf(TRACK_ID, OTHER_TRACK_ID))), events)
    }

    @Test
    fun `albums follow a batch of moves once, for the tracks that moved`() = runTest {
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        coEvery { trackDao.getTrackById(OTHER_TRACK_ID) } returns null
        val origin = RetagOrigin(albumIds = setOf(1L))
        coEvery { graphWriter.originOf(listOf(TRACK_ID, OTHER_TRACK_ID)) } returns origin

        fileOperations.moveTracks(listOf(TRACK_ID, OTHER_TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        coVerify(exactly = 1) { graphWriter.onTracksMoved(setOf(TRACK_ID), origin) }
    }

    @Test
    fun `a rename stores only the new location, not a row read before the file moved`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        assertTrue(fileOperations.renameTrack(TRACK_ID, "Nightcall (Live)"))

        coVerify { trackDao.moveFile(TRACK_ID, File(musicDir, "Nightcall (Live).mp3"), PARENT_ID) }
        coVerify(exactly = 0) { trackDao.update(any()) }
    }

    @Test
    fun `a rename whose row cannot be stored puts the file back`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        coEvery { trackDao.moveFile(any(), any(), any()) } throws SQLiteException("disk I/O error")

        assertThrows(SQLiteException::class.java) {
            runBlocking { fileOperations.renameTrack(TRACK_ID, "Nightcall (Live)") }
        }

        assertTrue(source.exists())
        assertFalse(File(musicDir, "Nightcall (Live).mp3").exists())
    }

    @Test
    fun `a rename takes the track's lrc along whatever its case`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        File(musicDir, "Nightcall.LRC").writeText("[00:05.00]Своё")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        assertTrue(fileOperations.renameTrack(TRACK_ID, "Nightcall (Live)"))

        assertEquals(listOf("Nightcall (Live).lrc", "Nightcall (Live).mp3"), musicDir.list()?.sorted())
        assertEquals("[00:05.00]Своё", File(musicDir, "Nightcall (Live).lrc").readText())
    }

    @Test
    fun `a move takes the track's lrc into the target folder`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        File(musicDir, "nightcall.lrc").writeText("[00:05.00]Своё")
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertEquals(emptyList<String>(), musicDir.list()?.toList())
        assertEquals(listOf("nightcall.lrc", "nightcall.mp3"), targetDir.list()?.sorted())
        assertEquals("[00:05.00]Своё", File(targetDir, "nightcall.lrc").readText())
    }

    @Test
    fun `an lrc already under the new name is kept and the track's own stays behind`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        val own = File(musicDir, "nightcall.lrc").also { it.writeText("[00:05.00]Своё") }
        val theirs = File(musicDir, "NIGHTCALL (LIVE).lrc").also { it.writeText("[00:06.00]Чужое") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        assertTrue(fileOperations.renameTrack(TRACK_ID, "Nightcall (Live)"))

        assertEquals("[00:05.00]Своё", own.readText())
        assertEquals("[00:06.00]Чужое", theirs.readText())
        assertEquals(
            listOf("NIGHTCALL (LIVE).lrc", "Nightcall (Live).mp3", "nightcall.lrc"),
            musicDir.list()?.sorted(),
        )
    }

    @Test
    fun `a move put back because its row is gone leaves the lrc where it was`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        val lrc = File(musicDir, "nightcall.lrc").also { it.writeText("[00:05.00]Своё") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        coEvery { trackDao.moveFile(any(), any(), any()) } returns 0

        fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertTrue(lrc.exists())
        assertEquals(emptyList<String>(), targetDir.list()?.toList())
    }

    @Test
    fun `a rename of a track with no lrc leaves only the audio`() = runTest {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("incoming") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        assertTrue(fileOperations.renameTrack(TRACK_ID, "Nightcall (Live)"))

        assertEquals(listOf("Nightcall (Live).mp3"), musicDir.list()?.toList())
    }

    @Test
    fun `an upload onto a name the folder holds is numbered instead of overwriting`() = runTest {
        val existing = File(musicDir, "nightcall.mp3").also { it.writeText("original") }

        val saved = fileOperations.saveToDisk("incoming".byteInputStream(), musicDir, "nightcall.mp3")

        assertEquals(File(musicDir, "nightcall 2.mp3").absolutePath, saved)
        assertEquals("original", existing.readText())
        assertEquals("incoming", File(musicDir, "nightcall 2.mp3").readText())
    }

    /** The rename would move the open file away under the upload, which then publishes into a folder that is gone. */
    @Test
    fun `a folder rename waits for an upload into it to finish`() = runTest {
        var renameGotIn = true
        val arriving = object : InputStream() {
            private val bytes = "incoming".byteInputStream()
            override fun read(): Int = bytes.read()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                renameGotIn = runBlocking {
                    withTimeoutOrNull(LOCK_PROBE_MS) { fileMutations.ofTree(musicDir) { true } } ?: false
                }
                return bytes.read(buffer, offset, length)
            }
        }

        val saved = fileOperations.saveToDisk(arriving, musicDir, "nightcall.mp3")

        assertFalse(renameGotIn)
        assertEquals(File(musicDir, "nightcall.mp3").absolutePath, saved)
    }

    @Test
    fun `a staged upload a killed process left behind is swept by the next upload`() = runTest {
        val abandoned = File(musicDir, ".kitsu-upload-dead.part").also {
            it.writeText("half")
            it.setLastModified(System.currentTimeMillis() - TWO_DAYS_MS)
        }

        fileOperations.saveToDisk("incoming".byteInputStream(), musicDir, "nightcall.mp3")

        assertFalse(abandoned.exists())
        assertEquals(listOf("nightcall.mp3"), musicDir.list()?.toList())
    }

    @Test
    fun `an upload the folder already holds byte for byte is reported as a duplicate`() {
        File(musicDir, "nightcall.mp3").writeText("original")

        val duplicates = fileOperations.duplicatesIn(
            musicDir,
            listOf(
                UploadCandidate("nightcall.mp3", "original".length.toLong()),
                UploadCandidate("nightcall.mp3", 1L),
                UploadCandidate("odd look.mp3", 8L),
            ),
        )

        assertEquals(listOf("nightcall.mp3"), duplicates)
    }

    /** Numbered on arrival, the new sheet would still name `CDImage.flac` and cut the image already there. */
    @Test
    fun `a cue batch sharing a base name with the folder's audio or sheets conflicts whatever the size`() {
        File(musicDir, "CDImage.wav").writeText("another album")
        File(musicDir, "notes.txt").writeText("not music")

        val conflicts = fileOperations.cueConflictsIn(
            musicDir,
            listOf(
                UploadCandidate("CDImage.flac", 1L),
                UploadCandidate("CDImage.cue", 1L),
                UploadCandidate("notes.mp3", 1L),
            ),
        )

        assertEquals(listOf("CDImage.flac", "CDImage.cue"), conflicts)
    }

    @Test
    fun `a batch without a cue sheet never conflicts`() {
        File(musicDir, "nightcall.mp3").writeText("original")

        assertEquals(
            emptyList<String>(),
            fileOperations.cueConflictsIn(musicDir, listOf(UploadCandidate("nightcall.mp3", 1L))),
        )
    }

    @Test
    fun `an upload that breaks off leaves no partial file behind`() = runTest {
        val broken = object : InputStream() {
            private var sent = false
            override fun read(): Int = throw IOException("client went away")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (sent) throw IOException("client went away")
                sent = true
                buffer[offset] = 1
                return 1
            }
        }

        assertNull(fileOperations.saveToDisk(broken, musicDir, "nightcall.mp3"))
        assertEquals(emptyList<String>(), musicDir.list()?.toList())
    }

    /** The client is told the file is too large, not that the upload broke off. */
    @Test
    fun `an upload past the cap fails as too large and leaves no partial file behind`() {
        val oversized = CappedInputStream("incoming".byteInputStream(), limit = 3L)

        assertThrows(InputTooLargeException::class.java) {
            runBlocking { fileOperations.saveToDisk(oversized, musicDir, "nightcall.mp3") }
        }

        assertEquals(emptyList<String>(), musicDir.list()?.toList())
    }

    /** The second upload picks its name while the first is still arriving: both must land, whole and apart. */
    @Test
    fun `two uploads of one name at once end up as two whole files`() {
        val firstStarted = CountDownLatch(1)
        val secondDone = CountDownLatch(1)
        val first = object : InputStream() {
            private val bytes = "first upload".byteInputStream()
            override fun read(): Int = bytes.read()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                firstStarted.countDown()
                secondDone.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)
                return bytes.read(buffer, offset, length)
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val firstSaved = executor.submit<String?> {
            runBlocking { fileOperations.saveToDisk(first, musicDir, "nightcall.mp3") }
        }
        firstStarted.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)

        val secondSaved = runBlocking {
            fileOperations.saveToDisk("second upload".byteInputStream(), musicDir, "nightcall.mp3")
        }
        secondDone.countDown()
        val saved = listOfNotNull(firstSaved.get(LATCH_WAIT_SECONDS, TimeUnit.SECONDS), secondSaved)
        executor.shutdown()

        assertEquals(2, saved.toSet().size)
        assertEquals(setOf("first upload", "second upload"), saved.map { File(it).readText() }.toSet())
        assertEquals(setOf("nightcall.mp3", "nightcall 2.mp3"), musicDir.list()?.toSet())
    }

    @Test
    fun `an upload finishing while a move takes its name is numbered, and both files stay whole`() {
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("moved") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        lateinit var upload: CompletableFuture<String?>
        beforeRename = { file -> if (file == source) upload = started { upload("uploaded", targetDir) } }

        val moved = runBlocking {
            fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))
        }
        upload.get(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)

        assertEquals(1, moved)
        assertEquals("moved", File(targetDir, "nightcall.mp3").readText())
        assertEquals("uploaded", File(targetDir, "nightcall 2.mp3").readText())
    }

    @Test
    fun `a rename to the name an upload is taking is refused, and both files stay whole`() {
        val source = File(musicDir, "demo.mp3").also { it.writeText("renamed") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        lateinit var rename: CompletableFuture<Boolean>
        beforeRename = { file ->
            if (file != source) rename = started { fileOperations.renameTrack(TRACK_ID, "nightcall") }
        }

        val saved = runBlocking { upload("uploaded", musicDir) }

        assertFalse(rename.get(LATCH_WAIT_SECONDS, TimeUnit.SECONDS))
        assertEquals("uploaded", File(requireNotNull(saved)).readText())
        assertEquals("renamed", source.readText())
    }

    @Test
    fun `a move to another volume leaves a file that took the name meanwhile alone`() = runTest {
        sameVolume = false
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("moved") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        val taken = File(targetDir, "nightcall.mp3")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)
        beforeRename = { file -> if (file == source) taken.writeText("uploaded") }

        val moved = fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID))

        assertEquals(0, moved)
        assertEquals("moved", source.readText())
        assertEquals("uploaded", taken.readText())
        assertEquals(listOf("nightcall.mp3"), targetDir.list()?.toList())
    }

    @Test
    fun `a move to another volume carries the file whole`() = runTest {
        sameVolume = false
        val source = File(musicDir, "nightcall.mp3").also { it.writeText("moved") }
        val targetDir = File(storageRoot, "Albums").also { it.mkdirs() }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns trackRow(source)

        assertEquals(1, fileOperations.moveTracks(listOf(TRACK_ID), folderRow(targetDir, TARGET_FOLDER_ID)))

        assertFalse(source.exists())
        assertEquals("moved", File(targetDir, "nightcall.mp3").readText())
        assertEquals(listOf("nightcall.mp3"), targetDir.list()?.toList())
    }

    @Test
    fun `a volume root and the folders directly in it are never renamed or deleted`() {
        val root = File("/storage/emulated/0")

        assertFalse(WifiFileOperations.isEditableFolder(root, listOf(root)))
        assertFalse(WifiFileOperations.isEditableFolder(File(root, "Music"), listOf(root)))
        assertTrue(WifiFileOperations.isEditableFolder(File(root, "Music/Live sets"), listOf(root)))
    }

    @Test
    fun `a rename keeps a dot inside the title and takes the extension off only when it matches`() {
        assertEquals("Mr. Brightside", WifiFileOperations.baseNameOf("Mr. Brightside", "mp3"))
        assertEquals("Mr. Brightside", WifiFileOperations.baseNameOf("Mr. Brightside.MP3", "mp3"))
        assertEquals("Vol. 2.flac", WifiFileOperations.baseNameOf("Vol. 2.flac", "mp3"))
    }

    private suspend fun upload(text: String, dir: File): String? =
        fileOperations.saveToDisk(text.byteInputStream(), dir, "nightcall.mp3")

    /** Runs [block] on another thread with time to finish, which it cannot do while the name is claimed. */
    private fun <T> started(block: suspend () -> T): CompletableFuture<T> {
        val running = CompletableFuture.supplyAsync { runBlocking { block() } }
        try {
            running.get(LOCK_PROBE_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            return running
        }
        return running
    }

    private fun folderRow(dir: File, id: Long) = FolderEntity(
        id = id,
        path = dir.absolutePath,
        name = dir.name,
        parentPath = dir.parent,
    )

    private fun trackRow(file: File) = TrackEntity(
        id = TRACK_ID,
        title = file.nameWithoutExtension,
        artist = "Kavinsky",
        duration = 200_000L,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = file.length(),
        folderId = PARENT_ID,
    )

    private companion object {
        const val PARENT_ID = 3L
        const val TARGET_FOLDER_ID = 7L
        const val NEW_FOLDER_ID = 11L
        const val TRACK_ID = 42L
        const val OTHER_TRACK_ID = 43L
        const val LATCH_WAIT_SECONDS = 5L
        const val LOCK_PROBE_MS = 200L
        const val TWO_DAYS_MS = 2L * 24 * 60 * 60 * 1000
    }
}
