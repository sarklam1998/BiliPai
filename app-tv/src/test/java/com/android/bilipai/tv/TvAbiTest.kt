package com.android.bilipai.tv

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class TvAbiTest {
    private val a32 = "BiliPai-TV-armeabi-v7a.apk"
    private val a64 = "BiliPai-TV-arm64-v8a.apk"
    private val both = listOf(a32, a64)

    private fun feed(artifacts: List<String> = both, assets: List<String> = both.reversed()): String {
        fun hash(name: String) = (if (name == a32) "3" else "6").repeat(64)
        val metadata = buildJsonObject {
            put("appId", TV_APP_ID)
            put("versionName", "0.2.0")
            put("versionCode", 9)
            putJsonArray("artifacts") {
                artifacts.forEach { addJsonObject { put("name", it); put("sha256", hash(it)) } }
            }
        }
        return buildJsonArray {
            addJsonObject {
                put("body", "<!-- tv-build $metadata -->")
                put("draft", false)
                put("prerelease", false)
                put("tag_name", "tv-v0.2.0")
                putJsonArray("assets") {
                    assets.forEach { name ->
                        addJsonObject {
                            put("name", name)
                            put("size", if (name == a32) 32 else 64)
                            put("digest", "sha256:${hash(name)}")
                            put("browser_download_url", "https://untrusted.example/$name")
                        }
                    }
                }
            }
        }.toString()
    }

    private fun check(json: String, abi: TvAbi) = latestTvRelease(json, "0.2.0-beta.6", 8, abi)

    @Test fun `select by OS support with arm64 preferred and no guesses on unsupported devices`() {
        assertEquals(TvAbi.Arm64, TvAbi.preferred(arrayOf("armeabi-v7a", "arm64-v8a")))
        assertEquals(TvAbi.Arm64, TvAbi.preferred(arrayOf("arm64-v8a")))
        assertEquals(TvAbi.Arm32, TvAbi.preferred(arrayOf("armeabi-v7a", "armeabi")))
        assertNull(TvAbi.preferred(arrayOf("x86_64", "armeabi")))
        assertNull(TvAbi.preferred(emptyArray()))
    }

    @Test fun `each ABI uses its own asset size hash and pinned URL regardless of feed order`() {
        for (abi in TvAbi.entries) {
            val release = requireNotNull(check(feed(), abi))
            val arm32 = abi == TvAbi.Arm32
            assertEquals(abi, release.abi)
            assertEquals(if (arm32) 32L else 64L, release.size)
            assertEquals((if (arm32) "3" else "6").repeat(64), release.sha256)
            for (source in TvUpdateSource.entries) {
                val prefix = if (source == TvUpdateSource.Direct) "" else "https://${source.host}/"
                val name = if (arm32) a32 else a64
                assertEquals("${prefix}https://github.com/$TV_REPO/releases/download/tv-v0.2.0/$name",
                    source.downloadUrl(release))
            }
        }
    }

    @Test fun `legacy arm64 releases never reach 32 bit devices and vice versa`() {
        for (abi in TvAbi.entries) {
            val single = listOf(abi.apkName)
            val json = feed(single, single)
            assertNotNull(check(json, abi))
            assertNull(check(json, TvAbi.entries.single { it != abi }))
        }
    }

    @Test fun `reject crossed metadata and missing or duplicate assets`() {
        val crossed = feed(listOf(a32), listOf(a64))
        assertNull(check(crossed, TvAbi.Arm32))
        assertNull(check(crossed, TvAbi.Arm64))
        assertNull(check(feed(assets = both + a32), TvAbi.Arm32))
        assertNull(check(feed(artifacts = both + a64), TvAbi.Arm64))
    }

    @Test fun `verify native libraries even when a signed file was misnamed`(@TempDir dir: File) {
        val apk = File(dir, a32)
        fun pack(vararg abis: TvAbi) {
            ZipOutputStream(apk.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("classes.dex"))
                abis.forEach { zip.putNextEntry(ZipEntry("lib/${it.id}/libexample.so")) }
            }
        }
        pack(TvAbi.Arm32)
        assertTrue(matchesTvAbi(apk, TvAbi.Arm32))
        assertFalse(matchesTvAbi(apk, TvAbi.Arm64))
        pack(TvAbi.Arm32, TvAbi.Arm64)
        assertFalse(matchesTvAbi(apk, TvAbi.Arm32))
        pack()
        assertFalse(matchesTvAbi(apk, TvAbi.Arm32))
    }
}
