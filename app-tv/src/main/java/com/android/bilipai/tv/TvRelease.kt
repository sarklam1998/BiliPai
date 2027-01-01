package com.android.bilipai.tv

import com.android.purebilibili.core.network.policy.GithubMirrorSource
import com.android.purebilibili.core.network.policy.resolveGithubMirrorUrl
import com.android.purebilibili.data.repository.ReleaseVersionPolicy
import kotlinx.serialization.json.*

internal const val TV_REPO = "sarklam1998/BiliPai"
internal const val TV_MAX_APK = 160L * 1024 * 1024
internal const val TV_APP_ID = "com.android.bilipai.tv"

internal enum class TvAbi(val id: String) {
    Arm64("arm64-v8a"), Arm32("armeabi-v7a");

    val apkName = "BiliPai-TV-$id.apk"

    companion object {
        // Some TVs have a 64-bit CPU running a 32-bit Android image. Trust the OS ABI list.
        fun preferred(supported: Array<String>) = entries.firstOrNull { it.id in supported }
    }
}

enum class TvUpdateSource(val host: String) {
    Direct(""), GhProxyOrg("gh-proxy.org"), GhProxyCom("gh-proxy.com");

    private val prefix get() = if (this == Direct) "" else "https://$host/"
    // The shared mirror policy handles release assets. Only this fixed API endpoint is proxied here.
    val releasesUrl get() = prefix + "https://api.github.com/repos/$TV_REPO/releases?per_page=20"

    internal fun downloadUrl(release: TvRelease): String {
        val tag = release.tag
        require(tagPattern.matches(tag))
        val original = "https://github.com/$TV_REPO/releases/download/$tag/${release.abi.apkName}"
        if (this == Direct) return original
        return requireNotNull(resolveGithubMirrorUrl(GithubMirrorSource.CUSTOM, prefix, original))
    }

    companion object {
        fun saved(host: String?) = entries.firstOrNull { it.host == host } ?: Direct
    }
}

private val tagPattern = Regex("""(?:tv-)?v?[0-9][A-Za-z0-9._-]{0,79}""")
private val versionPattern = Regex("""[vV]?\d{1,8}(?:\.\d{1,8}){2}(?:-(?:alpha|beta|rc)\.?\d{1,8})?""", RegexOption.IGNORE_CASE)
private val digestPattern = Regex("[0-9a-fA-F]{64}")

internal data class TvRelease(
    val version: String,
    val code: Long,
    val tag: String,
    val size: Long,
    val sha256: String,
    val abi: TvAbi,
) {
    fun newerThan(versionName: String, versionCode: Long) =
        code > versionCode && versionPattern.matches(version) &&
            ReleaseVersionPolicy.isRemoteNewer(versionName, version)
}

internal fun tvReleaseMetadata(body: String): JsonObject? {
    val json = body.substringAfterLast("<!-- tv-build ", "").substringBefore(" -->", "")
    return runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull()
}

private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

private fun parseRelease(release: JsonObject, abi: TvAbi, includeBeta: Boolean): TvRelease? {
    if (release.text("draft") != "false") return null
    val tag = release.text("tag_name")?.takeIf(tagPattern::matches) ?: return null
    val metadata = tvReleaseMetadata(release.text("body") ?: return null) ?: return null
    if (metadata.text("appId") != TV_APP_ID) return null
    val version = metadata.text("versionName") ?: return null
    // Older Beta builds were published without GitHub's prerelease flag.
    val isBeta = version.contains("-beta", ignoreCase = true)
    if (isBeta) {
        if (!includeBeta) return null
    } else if ('-' in version || release.text("prerelease") != "false") {
        return null
    }
    val code = metadata.text("versionCode")?.toLongOrNull()?.takeIf { it in 1..2_100_000_000L } ?: return null
    val artifact = (metadata["artifacts"] as? JsonArray)?.filterIsInstance<JsonObject>()
        ?.singleOrNull { it.text("name") == abi.apkName } ?: return null
    val asset = (release["assets"] as? JsonArray)?.filterIsInstance<JsonObject>()
        ?.singleOrNull { it.text("name") == abi.apkName } ?: return null
    // Never follow a URL from an untrusted mirror. Construct the URL from the known repo and tag.
    val size = asset.text("size")?.toLongOrNull()?.takeIf { it in 1..TV_MAX_APK } ?: return null
    val declared = artifact.text("sha256")
    val github = asset.text("digest")?.removePrefix("sha256:")
    if (declared != null && github != null && !declared.equals(github, ignoreCase = true)) return null
    val digest = (declared ?: github)?.takeIf(digestPattern::matches) ?: return null
    return TvRelease(version, code, tag, size, digest.lowercase(), abi)
}

internal fun latestTvRelease(
    json: String, localVersion: String, localCode: Long, abi: TvAbi, includeBeta: Boolean = false,
): TvRelease? =
    Json.parseToJsonElement(json).jsonArray.filterIsInstance<JsonObject>()
        .mapNotNull { parseRelease(it, abi, includeBeta) }
        .filter { it.newerThan(localVersion, localCode) }
        .maxByOrNull { it.code }

internal data class TvPackageIdentity(
    val appId: String, val version: String, val code: Long, val signers: Set<String>,
)

internal fun TvRelease.accepts(local: TvPackageIdentity, apk: TvPackageIdentity) =
    local.appId == TV_APP_ID && apk.appId == local.appId &&
        apk.version == version && apk.code == code && newerThan(local.version, local.code) &&
        local.signers.isNotEmpty() && apk.signers == local.signers
