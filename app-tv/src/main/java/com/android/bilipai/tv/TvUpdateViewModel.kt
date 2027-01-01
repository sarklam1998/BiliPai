package com.android.bilipai.tv

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class TvUpdatePhase { Idle, Checking, Current, Available, Downloading, Ready, Failed }

internal data class TvUpdateState(
    val source: TvUpdateSource,
    val includeBeta: Boolean,
    val phase: TvUpdatePhase = TvUpdatePhase.Idle,
    val release: TvRelease? = null,
    val bytes: Long = 0L,
    val dialog: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val busy get() = phase == TvUpdatePhase.Downloading || phase == TvUpdatePhase.Checking
    val percent get() = release?.let { (bytes * 100 / it.size).coerceIn(0, 100).toInt() } ?: 0
}

/** Activity scoped so switching TV pages never restarts a transfer or a startup check. */
internal class TvUpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = TvPreferences(application)
    private val mutable = MutableStateFlow(TvUpdateState(prefs.updateSource, prefs.includeBetaUpdates))
    val state = mutable.asStateFlow()
    private var task: Job? = null

    init { check() }

    fun select(source: TvUpdateSource) {
        if (source == mutable.value.source || mutable.value.phase == TvUpdatePhase.Downloading) return
        task?.cancel()
        prefs.updateSource = source
        mutable.value = TvUpdateState(source, mutable.value.includeBeta)
    }

    fun toggleBeta() {
        val current = mutable.value
        if (current.phase == TvUpdatePhase.Downloading) return
        task?.cancel()
        prefs.includeBetaUpdates = !current.includeBeta
        mutable.value = TvUpdateState(current.source, !current.includeBeta)
        check()
    }

    fun check() {
        val current = mutable.value
        if (current.busy) return
        val checking = TvUpdateState(current.source, current.includeBeta, TvUpdatePhase.Checking)
        mutable.value = checking
        task = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val release = TvUpdateRepository.check(app, current.source, current.includeBeta)
                val phase = when {
                    release == null -> TvUpdatePhase.Current
                    withContext(Dispatchers.IO) {
                        val file = TvUpdateRepository.apkFile(app, release)
                        file.isFile && runCatching { TvUpdateRepository.verifyCached(app, release) }.isSuccess
                    } -> TvUpdatePhase.Ready
                    else -> TvUpdatePhase.Available
                }
                ensureActive()
                mutable.value = checking.copy(phase = phase, release = release, dialog = release != null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ensureActive()
                mutable.value = checking.copy(phase = TvUpdatePhase.Failed, error = R.string.tv_update_check_failed)
            }
        }
    }

    fun show() = mutable.update { it.copy(dialog = it.release != null) }
    fun hide() = mutable.update { it.copy(dialog = false) }

    fun download() {
        val current = mutable.value
        val release = current.release ?: return
        if (current.phase != TvUpdatePhase.Available) return
        mutable.value = current.copy(phase = TvUpdatePhase.Downloading, error = null, bytes = 0)
        task = viewModelScope.launch {
            try {
                TvUpdateRepository.download(getApplication(), current.source, release) { count ->
                    if (coroutineContext[Job]?.isActive == true) mutable.update { it.copy(bytes = count) }
                }
                ensureActive()
                mutable.update { it.copy(phase = TvUpdatePhase.Ready) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                val message = if (error is InvalidTvApk) R.string.tv_update_invalid_apk else R.string.tv_update_download_failed
                mutable.update { it.copy(phase = TvUpdatePhase.Available, error = message, bytes = 0) }
            }
        }
    }

    fun cancelDownload() {
        if (mutable.value.phase != TvUpdatePhase.Downloading) return
        task?.cancel()
        mutable.update { it.copy(phase = TvUpdatePhase.Available, bytes = 0) }
    }

    fun installError(@StringRes message: Int, redownload: Boolean = false) {
        mutable.update { it.copy(error = message, phase = if (redownload) TvUpdatePhase.Available else TvUpdatePhase.Ready) }
    }
}
