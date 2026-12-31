@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.android.bilipai.tv.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.android.bilipai.tv.R
import com.android.bilipai.tv.TvContentFilters
import com.android.bilipai.tv.TvFilterServer
import com.android.bilipai.tv.ui.components.TvAppButton
import com.android.purebilibili.core.theme.DarkSurfaceElevated
import com.android.purebilibili.core.ui.ContainerLevel
import java.net.Inet4Address
import kotlinx.coroutines.*

private fun localAddress(context: Context): String? {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = cm.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(network) ?: return null
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return null
    return cm.getLinkProperties(network)?.linkAddresses?.map { it.address }
        ?.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
}

@Composable
internal fun TvLanSettings(filters: TvContentFilters, save: (TvContentFilters) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        open = granted
    }
    val source = remember { FocusRequester() }
    TvAppButton({
        if (Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
            != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        else { denied = false; open = true }
    }, Modifier.fillMaxWidth().focusRequester(source)) { Text(stringResource(R.string.tv_lan)) }
    if (denied) Text(stringResource(R.string.tv_lan_unavailable))
    if (!open) return

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) open = false }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    TvDialogFrame({ open = false; source.requestFocus() }) { dismiss ->
        val focus = remember { FocusRequester() }
        val interactive = LocalTvInteractive.current
        val currentSave by rememberUpdatedState(save)
        var url by remember { mutableStateOf<String?>(null) }
        var status by remember { mutableIntStateOf(R.string.tv_processing) }
        LaunchedEffect(interactive) {
            if (!interactive) return@LaunchedEffect
            focus.requestFocus()
            val owner = coroutineContext.job
            var server: TvFilterServer? = null
            try {
                val rules = java.util.concurrent.atomic.AtomicReference(filters)
                url = withContext(Dispatchers.IO) {
                    val address = requireNotNull(localAddress(context))
                    val page = context.assets.open("tv-filters.html").bufferedReader().use { it.readText() }
                    val listener = TvFilterServer(address, page, rules::get) { value ->
                        runBlocking(Dispatchers.Main.immediate) {
                            if (!owner.isActive || !open || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) false
                            else {
                                currentSave(value)
                                rules.set(value)
                                status = R.string.tv_lan_saved
                                true
                            }
                        }
                    }
                    server = listener
                    listener.start(4000, true)
                    listener.qrUrl
                }
                status = R.string.tv_lan_hint
                delay(300_000)
                status = R.string.tv_lan_expired
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = R.string.tv_lan_unavailable
            } finally {
                url = null
                withContext(NonCancellable + Dispatchers.IO) { server?.stop() }
            }
        }
        Column(Modifier.widthIn(max = 530.dp).heightIn(max = 450.dp)
            .tvGlass(TvUiTokens.shape(ContainerLevel.Dialog), DarkSurfaceElevated, sampleBackdrop = false)
            .verticalScroll(rememberScrollState()).padding(TvUiTokens.pagePadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val address = url
            if (address != null) TvLinkQr(address, stringResource(status)) else Text(stringResource(status))
            TvAppButton(dismiss, Modifier.focusRequester(focus)) { Text(stringResource(R.string.tv_action_close)) }
        }
    }
}
