package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.DashVideo
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvVideoTracksTest {
    private val avc = DashVideo(80, baseUrl = "https://v.bilivideo.com/avc", codecs = "avc1.640028")
    private val hevc = avc.copy(codecs = "hev1.1.6.L120", baseUrl = "https://v.bilivideo.com/hevc")
    private val av1 = avc.copy(codecs = "av01.0.08M.08", baseUrl = "https://v.bilivideo.com/av1")

    @Test fun actualTrackSupportOutranksThePreferredCodec() {
        val result = tvPlayableTracks(listOf(hevc, avc, av1), null) {
            if (it == avc) TvTrackSupport.HARDWARE else TvTrackSupport.SOFTWARE
        }
        assertEquals(listOf(avc), result)
        assertEquals(listOf(hevc), tvPlayableTracks(listOf(avc, hevc), null) {
            if (it == avc) TvTrackSupport.UNSUPPORTED else TvTrackSupport.HARDWARE
        })
    }

    @Test fun av1NeedsConfirmedHardwareInAutomaticMode() {
        val high = av1.copy(id = 120)
        for (support in listOf(TvTrackSupport.SOFTWARE, TvTrackSupport.UNKNOWN)) {
            assertEquals(listOf(avc), tvPlayableTracks(listOf(avc, high), null) { support })
            assertEquals(listOf(high), tvPlayableTracks(listOf(high), "av01") { support })
        }
        assertEquals(listOf(hevc, high), tvPlayableTracks(listOf(hevc, high), null) { TvTrackSupport.HARDWARE })
    }

    @Test fun explicitAvcForDecoderRecoverySurvivesHardwarePreference() {
        val streams = listOf(avc, hevc, av1, av1.copy(codecs = "", codecid = 13))
        fun support(track: DashVideo) = if (track == hevc) TvTrackSupport.HARDWARE else TvTrackSupport.SOFTWARE
        assertEquals(listOf(hevc), tvPlayableTracks(streams, null, ::support))
        assertEquals(listOf(avc, hevc), tvPlayableTracks(streams, "avc1", ::support))
    }

    @Test fun invalidUrlsAndIncompatibleProfilesNeverDisplacePlayableTracks() {
        val invalid = hevc.copy(baseUrl = "")
        val hdr = hevc.copy(id = 120, codecs = "hvc1.2.4.L153.B0")
        val lower = avc.copy(id = 64)
        assertEquals(listOf(lower, avc), tvPlayableTracks(listOf(invalid, lower, avc, hdr), null) {
            when (it) {
                hdr -> TvTrackSupport.UNSUPPORTED
                lower -> TvTrackSupport.HARDWARE
                else -> TvTrackSupport.UNKNOWN
            }
        })
    }

    @Test fun fractionalFpsAndNetworkDefaults() {
        assertEquals(59.94f, frameRateValue("60000/1001")!!, .001f)
        assertEquals(30f, frameRateValue("30"))
        for (bad in listOf("", "1/0", "0", "NaN", "Infinity", "-1", "no")) assertNull(frameRateValue(bad))
        assertEquals(64, tvDefaultQuality(cellular = true))
        assertEquals(80, tvDefaultQuality(cellular = false))
    }
}
