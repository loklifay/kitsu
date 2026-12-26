package dev.loklifay.kitsu.domain.service.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.service.UpdateInstallReceiver
import dev.loklifay.kitsu.util.installedFromPlay
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Session results arrive in [UpdateInstallReceiver]. */
class UpdateInstaller @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /** Google Play forbids self-updates. */
    val isAllowed: Boolean by lazy { !context.installedFromPlay() }

    @Throws(IOException::class)
    suspend fun install(apk: File) = withContext(ioDispatcher) {
        val installer = context.packageManager.packageInstaller
        // A session whose confirmation dialog was never answered stays open.
        installer.mySessions.forEach { installer.abandonSession(it.sessionId) }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite(APK_ENTRY, 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            session.commit(statusIntent(sessionId).intentSender)
        }
    }

    private fun statusIntent(sessionId: Int): PendingIntent {
        // The installer adds the status extras to this intent.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context,
            sessionId,
            Intent(context, UpdateInstallReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
    }

    private companion object {
        const val APK_ENTRY = "kitsu.apk"
    }
}
