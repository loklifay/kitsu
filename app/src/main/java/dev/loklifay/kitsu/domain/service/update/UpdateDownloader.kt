package dev.loklifay.kitsu.domain.service.update

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.AppRelease
import dev.loklifay.kitsu.util.toHex
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Keeps one APK in the cache. A file without the `.part` suffix has passed the digest check. */
class UpdateDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    httpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    // The shared client's call timeout is too short for an APK on a slow network.
    private val httpClient by lazy { httpClient.newBuilder().callTimeout(0, TimeUnit.SECONDS).build() }

    private val directory: File get() = File(context.cacheDir, "updates")

    fun downloaded(release: AppRelease): File? = fileOf(release).takeIf { it.length() == release.sizeBytes }

    /** [onProgress] receives 0..1. */
    @Throws(IOException::class)
    suspend fun download(release: AppRelease, onProgress: (Float) -> Unit): Unit = withContext(ioDispatcher) {
        clear()
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Cannot create $directory")
        val target = fileOf(release)
        val partial = File(directory, "${target.name}.part")
        try {
            val digest = fetch(release, partial, onProgress)
            if (!digest.equals(release.sha256, ignoreCase = true)) throw IOException("SHA-256 of the APK is $digest")
            if (!partial.renameTo(target)) throw IOException("Cannot rename $partial")
        } finally {
            partial.delete()
        }
    }

    suspend fun clear() {
        withContext(ioDispatcher) { directory.listFiles().orEmpty().forEach { it.delete() } }
    }

    private suspend fun fetch(release: AppRelease, partial: File, onProgress: (Float) -> Unit): String =
        withContext(ioDispatcher) {
            val digest = MessageDigest.getInstance("SHA-256")
            httpClient.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} for the APK")
                val input = response.body.byteStream()
                partial.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var received = 0L
                    var reported = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        received += read
                        if (received > release.sizeBytes) throw IOException("The APK is longer than announced")
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        val percent = received * PERCENT / release.sizeBytes
                        if (percent > reported) {
                            reported = percent
                            onProgress(percent / PERCENT.toFloat())
                        }
                    }
                }
            }
            digest.digest().toHex()
        }

    private fun fileOf(release: AppRelease) = File(directory, "kitsu-${release.versionCode}.apk")

    private companion object {
        const val PERCENT = 100L
    }
}
