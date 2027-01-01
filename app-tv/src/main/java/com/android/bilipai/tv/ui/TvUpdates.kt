@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvRelease
import com.android.bilipai.tv.TvScreen
import com.android.bilipai.tv.TvUpdatePhase
import com.android.bilipai.tv.TvUpdateRepository
import com.android.bilipai.tv.TvUpdateSource
import com.android.bilipai.tv.TvUpdateState
import com.android.bilipai.tv.TvUpdateViewModel
import com.android.bilipai.tv.tvInstallIntent
import com.android.bilipai.tv.tvInstallPermissionIntent
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.core.ui.ContainerLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun TvUpdateSource.label() =
    if (this == TvUpdateSource.Direct) stringResource(R.string.tv_update_direct) else host

@Composable
internal fun TvUpdateSettings(model: TvUpdateViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var chooseSource by remember { mutableStateOf(false) }
    val sourceFocus = remember { FocusRequester() }
    val row = Modifier.fillMaxWidth()
    TvAppButton({ chooseSource = true }, row.focusRequester(sourceFocus),
        enabled = state.phase != TvUpdatePhase.Downloading) {
        Text(stringResource(R.string.tv_update_source_format, state.source.label()))
    }
    if (chooseSource) {
        TvChoiceDialog(stringResource(R.string.tv_update_source),
            TvUpdateSource.entries.map { it to it.label() },
            onDismiss = { chooseSource = false; sourceFocus.requestFocus() },
            onChoose = model::select, selectedValue = state.source)
    }
    TvAppButton(model::toggleBeta, row.semantics {
        role = Role.Switch
        toggleableState = ToggleableState(state.includeBeta)
    }, enabled = state.phase != TvUpdatePhase.Downloading) {
        Text(stringResource(R.string.tv_update_include_beta) + "  " +
            stringResource(if (state.includeBeta) R.string.tv_state_on else R.string.tv_state_off))
    }
    TvAppButton(model::check, row, isLoading = state.busy) { Text(stringResource(R.string.tv_action_check_update)) }
    if (state.phase == TvUpdatePhase.Current) Text(stringResource(R.string.tv_update_none))
    if (state.phase == TvUpdatePhase.Failed) Text(stringResource(R.string.tv_update_check_failed), color = MaterialTheme.colorScheme.error)
    state.release?.let { release ->
        TvAppButton(model::show, row) { Text(stringResource(R.string.tv_update_new_version, release.version)) }
        if (state.phase == TvUpdatePhase.Downloading) TvUpdateProgress(state)
    }
}

@Composable
private fun TvUpdateProgress(state: TvUpdateState) {
    val total = state.release?.size ?: return
    val mib = 1024f * 1024
    Text(stringResource(R.string.tv_update_progress, state.percent, state.bytes / mib, total / mib))
    Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(state.percent / 100f).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
internal fun TvUpdateHost(screen: TvScreen, model: TvUpdateViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(false) }

    fun launchInstaller(release: TvRelease) {
        if (installing) return
        installing = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { TvUpdateRepository.verifyCached(context, release) }
                if (model.state.value.release != release || !model.state.value.dialog) return@launch
                try {
                    context.startActivity(tvInstallIntent(context, release))
                    model.hide()
                } catch (_: RuntimeException) {
                    model.installError(R.string.tv_update_installer_missing)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                model.installError(R.string.tv_update_invalid_apk, redownload = true)
            } finally {
                installing = false
            }
        }
    }

    fun allowed() = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Some TV ROMs always return RESULT_CANCELED, even after granting access.
        val current = model.state.value
        if (current.dialog && current.phase == TvUpdatePhase.Ready && current.release != null) {
            if (allowed()) launchInstaller(current.release)
            else model.installError(R.string.tv_update_permission)
        }
    }
    // Do not interrupt playback, QR login or a detail page with the startup prompt.
    if (!state.dialog || (screen != TvScreen.Home && screen != TvScreen.Settings)) return
    val release = state.release ?: return
    val focus = remember { FocusRequester() }
    TvDialogFrame(model::hide) { dismiss ->
        val interactive = LocalTvInteractive.current
        LaunchedEffect(interactive) { if (interactive) focus.requestFocus() }
        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().heightIn(max = 440.dp)
            .tvGlass(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated, sampleBackdrop = false)
            .verticalScroll(rememberScrollState()).padding(TvUiTokens.pagePadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.tv_update_new_version, release.version), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.tv_update_package, state.source.label(), release.size / 1048576f))
            if (state.phase == TvUpdatePhase.Downloading) TvUpdateProgress(state)
            if (state.phase == TvUpdatePhase.Ready) Text(stringResource(R.string.tv_update_verified))
            state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvAppButton(onClick = {
                    when (state.phase) {
                        TvUpdatePhase.Available -> model.download()
                        TvUpdatePhase.Downloading -> model.cancelDownload()
                        TvUpdatePhase.Ready -> if (allowed()) launchInstaller(release) else {
                            try {
                                permission.launch(tvInstallPermissionIntent(context))
                            } catch (_: RuntimeException) {
                                // Some TV builds expose only the general security settings.
                                try {
                                    permission.launch(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS))
                                } catch (_: RuntimeException) {
                                    model.installError(R.string.tv_update_permission)
                                }
                            }
                        }
                        else -> Unit
                    }
                }, modifier = Modifier.focusRequester(focus), isLoading = installing) {
                    Text(stringResource(when (state.phase) {
                        TvUpdatePhase.Downloading -> R.string.tv_update_cancel
                        TvUpdatePhase.Ready -> R.string.tv_update_install
                        else -> R.string.tv_update_download
                    }))
                }
                TvAppButton(dismiss) {
                    Text(stringResource(if (state.phase == TvUpdatePhase.Downloading) R.string.tv_update_background else R.string.tv_update_later))
                }
            }
        }
    }
}
