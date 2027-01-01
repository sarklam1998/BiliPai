package com.android.bilipai.tv

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.android.purebilibili.core.network.NetworkModule
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response

internal class InvalidTvApk : IOException()
internal class UpdateHttpError(val status: Int) : IOException()

/** Treat both the mirror and the advertised Content-Length as untrusted. */
internal fun copyTvApk(
    input: InputStream, output: OutputStream?, release: TvRelease, progress: (Long) -> Unit,
) {
    if (release.size !in 1..TV_MAX_APK) throw InvalidTvApk()
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    var lastPercent = -1L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        bytes += count
        if (bytes > release.size) throw InvalidTvApk()
        digest.update(buffer, 0, count)
        output?.write(buffer, 0, count)
        val percent = bytes * 100 / release.size
        if (percent != lastPercent) {
            lastPercent = percent
            progress(bytes)
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    if (bytes != release.size || actual != release.sha256) throw InvalidTvApk()
}

internal object TvUpdateRepository {
    const val feedbackUrl = "https://github.com/$TV_REPO/issues/new"
    private const val MAX_JSON = 2L * 1024 * 1024

    // Keep Bilibili cookies, tokens and API interceptors out of third-party mirror requests.
    private val client by lazy {
        NetworkModule.externalMediaOkHttpClient.newBuilder()
            .followSslRedirects(false)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    private suspend fun <T> request(url: String, apk: Boolean, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder().url(url)
                .header("User-Agent", "BiliPai-TV-Android")
                .header("Cache-Control", "no-cache")
                .header("Accept", if (apk) "application/octet-stream" else "application/vnd.github+json")
                .build()
            val call = client.newCall(request)
            call.timeout().timeout(if (apk) 300L else 30L, TimeUnit.SECONDS)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (it.code != 200) throw UpdateHttpError(it.code)
                            read(it)
                        }
                    }
                    continuation.resumeWith(result)
                }
            })
        }

    suspend fun check(context: Context, source: TvUpdateSource, includeBeta: Boolean): TvRelease? = withContext(Dispatchers.IO) {
        val abi = TvAbi.preferred(Build.SUPPORTED_ABIS) ?: return@withContext null
        val local = context.packageManager.getPackageInfo(context.packageName, 0)
        request(source.releasesUrl, apk = false) { response ->
            val body = response.body
            if (body.contentLength() > MAX_JSON || body.source().request(MAX_JSON + 1)) throw IOException()
            latestTvRelease(body.string(), local.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(local), abi, includeBeta)
        }
    }

    fun apkFile(context: Context, release: TvRelease) =
        File(context.cacheDir, "tv-update/${release.sha256}.apk")

    fun verifyCached(context: Context, release: TvRelease) {
        val file = apkFile(context, release)
        file.inputStream().buffered().use { copyTvApk(it, null, release) {} }
        verifyTvPackage(context, file, release)
    }

    suspend fun download(
        context: Context, source: TvUpdateSource, release: TvRelease, progress: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val apk = apkFile(context, release)
        val dir = requireNotNull(apk.parentFile)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException()
        val temp = File.createTempFile("tv-download-", ".apk", context.cacheDir)
        try {
            request(source.downloadUrl(release), apk = true) { response ->
                val length = response.body.contentLength()
                if (length >= 0 && length != release.size) throw InvalidTvApk()
                temp.outputStream().buffered().use { out ->
                    copyTvApk(response.body.byteStream(), out, release, progress)
                }
            }
            verifyTvPackage(context, temp, release)
            if (!temp.renameTo(apk)) throw IOException()
            dir.listFiles()?.filter { it != apk && it.extension == "apk" }?.forEach { it.delete() }
        } finally {
            temp.delete()
        }
    }
}
