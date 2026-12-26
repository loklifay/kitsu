package dev.loklifay.kitsu.util

import android.content.Context
import android.os.Build

private const val PLAY_STORE_PACKAGE = "com.android.vending"

fun Context.installedFromPlay(): Boolean = installerPackage() == PLAY_STORE_PACKAGE

private fun Context.installerPackage(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    packageManager.getInstallSourceInfo(packageName).installingPackageName
} else {
    @Suppress("DEPRECATION")
    packageManager.getInstallerPackageName(packageName)
}
