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
import java.util.zip.ZipFile

class TvUpdateFileProvider : FileProvider()

@Suppress("DEPRECATION")
private fun PackageInfo.identity(): TvPackageIdentity {
    val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    return TvPackageIdentity(packageName, versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(this),
        signers.orEmpty().map { it.toCharsString() }.toSet())
}

// A signed APK can still have been uploaded under the wrong asset name.
internal fun matchesTvAbi(file: File, abi: TvAbi): Boolean = ZipFile(file).use { apk ->
    val packaged = apk.entries().asSequence().map { it.name }
        .filter { it.startsWith("lib/") && it.endsWith(".so") }
        .map { it.substringAfter("lib/").substringBefore('/') }.toSet()
    packaged == setOf(abi.id)
}

/** Require the exact signing identity of the installed TV app, including on Android 7.x and 8.x. */
@Suppress("DEPRECATION")
internal fun verifyTvPackage(context: Context, file: File, release: TvRelease) {
    if (!file.isFile || file.length() != release.size) throw InvalidTvApk()
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val packages = context.packageManager
    val local = packages.getPackageInfo(context.packageName, flags)
    val remote = packages.getPackageArchiveInfo(file.absolutePath, flags) ?: throw InvalidTvApk()
    val minSdk = remote.applicationInfo?.minSdkVersion ?: throw InvalidTvApk()
    if (minSdk > Build.VERSION.SDK_INT || !release.accepts(local.identity(), remote.identity())) throw InvalidTvApk()
    if (release.abi.id !in Build.SUPPORTED_ABIS || !matchesTvAbi(file, release.abi)) throw InvalidTvApk()
}

@Suppress("DEPRECATION")
internal fun canInstallTvUpdate(context: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        // Android 7.x has a single Unknown sources switch under Security.
        Settings.Secure.getInt(context.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1
    }
}.getOrDefault(false)

internal fun tvInstallPermissionIntent(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
    } else {
        Intent(Settings.ACTION_SECURITY_SETTINGS)
    }

internal fun tvInstallIntent(context: Context, release: TvRelease): Intent {
    val apk = TvUpdateRepository.apkFile(context, release)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        clipData = ClipData.newRawUri("APK", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
