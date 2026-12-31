package com.android.bilipai.tv

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

@Suppress("DEPRECATION")
private fun PackageInfo.currentSigners(): Set<Signature> =
    if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners.orEmpty().toSet()
    else signatures.orEmpty().toSet()

/** Require the exact signing identity of the installed TV app, including on Android 8.x. */
@Suppress("DEPRECATION")
internal fun verifyTvPackage(context: Context, file: File, release: TvRelease) {
    if (!file.isFile || file.length() != release.size) throw InvalidTvApk()
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val packages = context.packageManager
    val local = packages.getPackageInfo(context.packageName, flags)
    val remote = packages.getPackageArchiveInfo(file.absolutePath, flags) ?: throw InvalidTvApk()
    val trusted = local.currentSigners()
    if (remote.packageName != TV_APP_ID || remote.packageName != local.packageName ||
        remote.versionName != release.version || PackageInfoCompat.getLongVersionCode(remote) != release.code ||
        !release.newerThan(local.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(local)) ||
        trusted.isEmpty() || trusted != remote.currentSigners()) throw InvalidTvApk()
}

internal fun tvInstallPermissionIntent(context: Context) = Intent(
    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)
)

internal fun tvInstallIntent(context: Context, release: TvRelease): Intent {
    val apk = TvUpdateRepository.apkFile(context, release)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        clipData = ClipData.newRawUri("APK", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
