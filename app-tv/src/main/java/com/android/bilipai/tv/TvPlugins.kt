package com.android.bilipai.tv

import android.content.Context
import androidx.annotation.StringRes
import com.android.purebilibili.core.plugin.BuiltinPluginIds
import com.android.purebilibili.core.plugin.PluginRegistry
import com.android.purebilibili.core.plugin.SharedPluginStore
import com.android.purebilibili.data.model.response.SponsorCategory
import com.android.purebilibili.plugin.sdk.Plugin
import com.android.purebilibili.plugin.sdk.PluginCapabilityManifest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val VIDEO_FILTER = "tv_video_filter"
internal const val DANMAKU_FILTER = "tv_danmaku_filter"
internal const val SPONSOR = BuiltinPluginIds.SPONSOR_BLOCK

internal val tvPluginLabels = mapOf(
    SPONSOR to R.string.tv_plugin_sponsor,
    VIDEO_FILTER to R.string.tv_plugin_video,
    DANMAKU_FILTER to R.string.tv_plugin_danmaku,
)

@Serializable
data class TvSponsorOptions(
    val automatic: Boolean = false,
    val categories: Set<String> = setOf(SponsorCategory.SPONSOR),
) {
    fun toggle(category: String) = copy(categories =
        if (category in categories) categories - category else categories + category)
}

data class TvPluginState(
    val enabled: Map<String, Boolean> = emptyMap(),
    val sponsor: TvSponsorOptions = TvSponsorOptions(),
) {
    val videoFilter get() = enabled[VIDEO_FILTER] != false
    val danmakuFilter get() = enabled[DANMAKU_FILTER] != false
    val activeSponsor get() = sponsor.takeIf { enabled[SPONSOR] == true && it.categories.isNotEmpty() }
}

internal class TvPlugin(override val id: String, @StringRes val label: Int, context: Context) : Plugin {
    override val capabilityManifest = PluginCapabilityManifest(
        id, context.getString(label), "1.0", 1, javaClass.name, emptySet()
    )
}

/** Only register built-ins whose effects are connected to TV playback or feeds. */
internal class TvPlugins(
    private val context: Context,
    private val failure: () -> Unit,
    private val publish: (TvPluginState) -> Unit,
) {
    private val store = SharedPluginStore { it == VIDEO_FILTER || it == DANMAKU_FILTER }
    private val registry = PluginRegistry<TvPlugin>(
        readEnabled = { store.isEnabled(context, it) },
        writeEnabled = { id, enabled -> store.setEnabled(context, id, enabled) },
        onFailure = { _, error -> if (error !is CancellationException) failure() },
        onEnabledChanged = { _, _ -> notifyState() },
    )
    private val configLock = Mutex()
    private var options = TvSponsorOptions()

    private fun notifyState() {
        publish(TvPluginState(registry.pluginsFlow.value.associate { it.plugin.id to it.enabled }, options))
    }

    suspend fun load() {
        try {
            store.getConfigJson(context, SPONSOR)?.let {
                val saved = Json.decodeFromString<TvSponsorOptions>(it)
                options = saved.copy(categories = saved.categories.intersect(SponsorCategory.ALL_SKIP_CATEGORIES.toSet()))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure()
        }
        tvPluginLabels.forEach { (id, label) -> registry.register(TvPlugin(id, label, context)) }
        notifyState()
    }

    suspend fun toggle(id: String) {
        val current = registry.pluginsFlow.value.firstOrNull { it.plugin.id == id } ?: return
        registry.setEnabled(id, !current.enabled)
    }

    suspend fun editSponsor(category: String?) = configLock.withLock {
        val next = if (category == null) options.copy(automatic = !options.automatic)
            else options.toggle(category)
        try {
            store.setConfigJson(context, SPONSOR, Json.encodeToString(next))
            options = next
            notifyState()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure()
        }
    }
}
