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
    // Mobile's resilient profile keeps the first-frame gate low but refills more before resuming.
    val minMs = 20_000
    val maxMs = if (lowRam) 35_000 else 50_000
    val startMs = if (cellular) 1_000 else 700
    val restartMs = 2_500
    val bytes = (if (lowRam) 28 else 40) * 1024 * 1024
    val backMs = if (lowRam) 0 else 3_000
}

internal fun tvCellular(context: Context): Boolean {
    val network = context.getSystemService(ConnectivityManager::class.java) ?: return false
    return network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
}

internal fun tvDefaultQuality(cellular: Boolean): Int = if (cellular) 64 else 80

internal fun tvLoadControl(context: Context): LoadControl {
    val memory = context.getSystemService(ActivityManager::class.java)
    val cellular = tvCellular(context)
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

/**
 * Count transitions from real playback to an empty buffer. Polling the same pause, a cold
 * start or a seek must not look like repeated starvation. Long stalls have their own deadline.
 */
internal class TvRebufferWindow {
    private var armed = false
    private var count = 0
    private var firstMs = 0L

    fun reset() {
        count = 0
        armed = false
    }

    fun sample(nowMs: Long, playing: Boolean, waiting: Boolean, active: Boolean): Boolean {
        if (!active) {
            reset()
            return false
        }
        if (playing) armed = true
        if (!armed || !waiting) return false
        armed = false
        if (count == 0 || nowMs - firstMs > 30_000L) {
            firstMs = nowMs
            count = 0
        }
        if (++count < 3) return false
        reset()
        return true
    }
}
