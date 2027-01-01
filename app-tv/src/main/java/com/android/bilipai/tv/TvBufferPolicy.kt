@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl

/** Keep a forward reserve throughout the video. Retaining old keyframes costs too much on low-RAM TVs. */
internal data class TvBufferPolicy(val lowRam: Boolean, val cellular: Boolean) {
    val minMs = if (lowRam) 10_000 else 15_000
    val maxMs = when {
        cellular -> if (lowRam) 30_000 else 40_000
        else -> if (lowRam) 25_000 else 35_000
    }
    // Same initial/rebuffer gates as the mobile player. Ethernet uses the Wi-Fi policy.
    val startMs = if (cellular) 1_000 else 700
    val restartMs = if (cellular) 2_200 else 1_400
    val bytes = (if (lowRam) 16 else 32) * 1024 * 1024
    val backMs = if (lowRam) 0 else 3_000
}

internal fun tvLoadControl(context: Context): LoadControl {
    val memory = context.getSystemService(ActivityManager::class.java)
    val network = context.getSystemService(ConnectivityManager::class.java)
    val cellular = network?.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val policy = TvBufferPolicy(memory?.isLowRamDevice == true || Runtime.getRuntime().maxMemory() <= 128L * 1024 * 1024, cellular)
    return DefaultLoadControl.Builder()
        .setBufferDurationsMs(policy.minMs, policy.maxMs, policy.startMs, policy.restartMs)
        .setTargetBufferBytes(policy.bytes)
        .setPrioritizeTimeOverSizeThresholds(false)
        .setBackBuffer(policy.backMs, false)
        .build()
}

/** Measured in elapsed time, independent of slow history uploads. A new seek starts a fresh window. */
internal class TvBufferWatch {
    private var position = -1L
    private var since = 0L
    private var progress = 0L
    private var highWater = 0L

    fun stalled(now: Long, waiting: Boolean, positionMs: Long, bufferedMs: Long): Boolean {
        if (!waiting || position != positionMs) {
            position = if (waiting) positionMs else -1L
            since = now
            progress = now
            highWater = bufferedMs
            return false
        }
        if (bufferedMs > highWater) {
            highWater = bufferedMs
            progress = now
        }
        return now - progress >= 10_000L || now - since >= 20_000L
    }
}
