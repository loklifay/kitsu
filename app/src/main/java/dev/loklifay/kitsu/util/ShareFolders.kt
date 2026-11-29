package dev.loklifay.kitsu.util

import java.io.File
import java.util.UUID

/** A fresh folder under [root] per shared file; the receiver may open it late, so only age past [keepMs] sweeps it. */
fun newShareFolder(root: File, keepMs: Long, nowMs: Long = System.currentTimeMillis()): File {
    root.listFiles().orEmpty().filter { it.lastModified() < nowMs - keepMs }.forEach { it.deleteRecursively() }
    return File(root, UUID.randomUUID().toString()).apply { mkdirs() }
}
