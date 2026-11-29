package dev.loklifay.kitsu.ui.screens.settings.components

import android.net.Uri
import android.provider.DocumentsContract
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The scanner walks paths. A `raw:` document id already is an absolute path; read as `volume:relative`
 * it would give `/storage/raw//storage/...` and the folder setting would match nothing.
 */
class FolderUriPathTest {

    private fun pathOf(docId: String): String? {
        val uri = mockk<Uri>()
        mockkStatic(DocumentsContract::class)
        every { DocumentsContract.getTreeDocumentId(uri) } returns docId
        return uriToPath(uri)
    }

    @Test
    fun `a raw document id is already the path`() {
        assertEquals("/storage/emulated/0/Music", pathOf("raw:/storage/emulated/0/Music"))
    }

    @Test
    fun `a raw id that is not absolute names nothing`() {
        assertNull(pathOf("raw:Music"))
    }

    @Test
    fun `a removable volume keeps its own root`() {
        assertEquals("/storage/1A2B-3C4D/Music", pathOf("1A2B-3C4D:Music"))
    }

    @Test
    fun `a document id without a relative part names nothing`() {
        assertNull(pathOf("primary:"))
    }
}
