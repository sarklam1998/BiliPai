@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.android.bilipai.tv

import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Audio and video share one counter. Old transfers cannot contribute to a new source. */
internal class TvMediaMeter {
    private var bytes = AtomicLong()
    private var lastTime = 0L
    private val rate = MutableStateFlow<Long?>(null)
    val bitsPerSecond = rate.asStateFlow()

    // Called on the player thread. Only the atomic counter is shared with loader threads.
    fun start(nowMs: Long): TransferListener {
        val received = AtomicLong()
        bytes = received
        lastTime = nowMs
        rate.value = null
        return object : TransferListener {
            override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
            override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
            override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
            override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                if (isNetwork && bytesTransferred > 0) received.addAndGet(bytesTransferred.toLong())
            }
        }
    }

    fun sample(nowMs: Long, loading: Boolean) {
        val duration = nowMs - lastTime
        if (duration < 1_000L) return
        lastTime = nowMs
        val count = bytes.getAndSet(0)
        rate.value = tvReceiveRate(count, duration, loading)
    }
}

// An idle loader with a full buffer is not a zero-throughput network.
internal fun tvReceiveRate(bytes: Long, elapsedMs: Long, loading: Boolean): Long? =
    if (elapsedMs <= 0L || (bytes == 0L && !loading)) null else bytes * 8_000L / elapsedMs
