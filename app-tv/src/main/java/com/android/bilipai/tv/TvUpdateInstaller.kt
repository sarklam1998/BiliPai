package com.android.bilipai.tv

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

class TvUpdateFileProvider : FileProvider()

@Suppress("DEPRECATION")
private fun PackageInfo.identity(): TvPackageIdentity {
    val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    return TvPackageIdentity(packageName, versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(this),
        signers.orEmpty().map { it.toCharsString() }.toSet())
}

/** Require the exact signing identity of the installed TV app, including on Android 8.x. */
@Suppress("DEPRECATION")
internal fun verifyTvPackage(context: Context, file: File, release: TvRelease) {
    if (!file.isFile || file.length() != release.size) throw InvalidTvApk()
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val packages = context.packageManager
    val local = packages.getPackageInfo(context.packageName, flags)
    val remote = packages.getPackageArchiveInfo(file.absolutePath, flags) ?: throw InvalidTvApk()
    if (!release.accepts(local.identity(), remote.identity())) throw InvalidTvApk()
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
