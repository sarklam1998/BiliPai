package com.android.bilipai.tv

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvDownloadTest {
    private val apk = ByteArray(190_001) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val release = TvRelease("0.2.0-beta.4", 6, "v0.2.0-beta.4", apk.size.toLong(), hash, TvAbi.Arm64)

    @Test fun `download and cached verification check identical bytes`() {
        val progress = mutableListOf<Long>()
        val output = ByteArrayOutputStream()
        copyTvApk(apk.inputStream(), output, release) { progress.add(it) }
        assertArrayEquals(apk, output.toByteArray())
        assertTrue(progress.size > 1 && progress.zipWithNext().all { it.first < it.second })
        assertEquals(release.size, progress.last())
        copyTvApk(output.toByteArray().inputStream(), null, release) {}
    }

    @Test fun `reject short long corrupt and oversized packages`() {
        for (bad in listOf(release.copy(size = 0), release.copy(size = TV_MAX_APK + 1),
            release.copy(size = release.size - 1), release.copy(size = release.size + 1),
            release.copy(sha256 = "0".repeat(64)))) {
            assertThrows(InvalidTvApk::class.java) { copyTvApk(apk.inputStream(), null, bad) {} }
        }
    }
}
