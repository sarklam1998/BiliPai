package com.android.bilipai.tv

/** Initial entry only. Values are elapsed milliseconds, without account, content or network identifiers. */
internal class TvStartupTiming(enteredMs: Long, private val nowMs: () -> Long) {
    private val entry = enteredMs.takeIf { it > 0L } ?: nowMs()
    private var requestMs = 0L
    private var loadedMs = 0L
    private var preparedMs = 0L
    private var reported = false

    fun requestStarted() {
        requestMs = nowMs()
        loadedMs = 0
        preparedMs = 0
    }
    fun dataReady() { loadedMs = nowMs() }
    fun prepared() { preparedMs = nowMs() }

    fun rendered(): String? {
        if (reported || preparedMs <= 0 || loadedMs < requestMs || preparedMs < loadedMs) return null
        reported = true
        val frame = nowMs()
        return "entryMs=${requestMs - entry} loadMs=${loadedMs - requestMs} " +
            "prepareMs=${preparedMs - loadedMs} renderMs=${frame - preparedMs} totalMs=${frame - entry}"
    }
}
