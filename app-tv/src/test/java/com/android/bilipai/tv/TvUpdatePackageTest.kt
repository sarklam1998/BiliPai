package com.android.bilipai.tv

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvUpdatePackageTest {
    private val release = TvRelease("0.2.0-beta.4", 6, "tv-v0.2.0-beta.4", 100, "a".repeat(64), TvAbi.Arm64)
    private val local = TvPackageIdentity(TV_APP_ID, "0.2.0-beta.3", 5, setOf("signer"))
    private val apk = local.copy(version = release.version, code = release.code)

    @Test fun `a valid update matches the installed package and its signing certificate`() {
        assertTrue(release.accepts(local, apk))
        assertFalse(release.accepts(local, apk.copy(appId = "com.android.purebilibili")))
        assertFalse(release.accepts(local, apk.copy(signers = setOf("different"))))
        assertFalse(release.accepts(local.copy(signers = emptySet()), apk.copy(signers = emptySet())))
    }

    @Test fun `an APK cannot substitute a different release or downgrade the installed build`() {
        assertFalse(release.accepts(local, apk.copy(version = "0.2.0-beta.5")))
        assertFalse(release.accepts(local, apk.copy(code = 7)))
        assertFalse(release.accepts(apk, apk))
        assertFalse(release.accepts(local.copy(version = "0.2.0"), apk))
    }
}
