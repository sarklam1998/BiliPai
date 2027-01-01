@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/** Normal video profile used by the phone player. Wired TVs use the Wi-Fi thresholds. */
internal data class TvBufferPolicy(val lowRam: Boolean, val cellular: Boolean) {
    val minMs = if (cellular) 12_000 else 10_000
    val maxMs = (if (lowRam) 25_000 else 35_000) + (if (cellular) 5_000 else 0)
    val startMs = if (cellular) 1_000 else 700
    val restartMs = if (cellular) 2_200 else 1_400
    val bytes = (if (lowRam) 16 else 28) * 1024 * 1024
    val backMs = if (lowRam) 5_000 else 15_000

    fun earlyLimitUs(speed: Float): Long {
        val scale = speed.takeIf { it.isFinite() && it > 0 } ?: 1f
        val goalMs = if (cellular) 4_000 else 6_000
        return maxOf((goalMs * scale * 1000).toLong(), (restartMs * scale * 1000).toLong() + 250_000L)
    }
}

internal fun tvLoadControl(context: Context): LoadControl {
    val memory = context.getSystemService(ActivityManager::class.java)
    val network = context.getSystemService(ConnectivityManager::class.java)
    val cellular = network?.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val policy = TvBufferPolicy(memory?.isLowRamDevice == true || Runtime.getRuntime().maxMemory() <= 128L * 1024 * 1024, cellular)
    return TvLoadControl(policy)
}

private class TvLoadControl(private val policy: TvBufferPolicy) : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
    // Media3 takes separate network and local thresholds. The in-memory MPD still streams network bytes.
    policy.minMs, policy.minMs, policy.maxMs, policy.maxMs,
    policy.startMs, policy.startMs, policy.restartMs, policy.restartMs,
    policy.bytes, false, false, policy.backMs, true, emptyMap(),
) {
    private val period = Timeline.Period()

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val id: androidx.media3.exoplayer.source.MediaSource.MediaPeriodId? = parameters.mediaPeriodId
        val early = if (id == null) true else {
            val index = parameters.timeline.getIndexOfPeriod(id.periodUid)
            val duration = if (index == C.INDEX_UNSET) C.TIME_UNSET else parameters.timeline.getPeriod(index, period).durationUs
            duration > 0 && parameters.playbackPositionUs in 0 until duration / 4
        }
        if (early && parameters.bufferedDurationUs >= policy.earlyLimitUs(parameters.playbackSpeed)) return false
        return super.shouldContinueLoading(parameters)
    }
}
