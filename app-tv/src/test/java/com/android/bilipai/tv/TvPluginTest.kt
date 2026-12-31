package com.android.bilipai.tv

import com.android.purebilibili.core.plugin.PluginRegistry
import com.android.purebilibili.data.model.response.Owner
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.plugin.sdk.Plugin
import com.android.purebilibili.plugin.sdk.PluginCapabilityManifest
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvPluginTest {
    @Test fun `switches bypass rules while preserving UID and exact match filters`() {
        val input = listOf(VideoItem(title = "news"), VideoItem(owner = Owner(mid = 17)), VideoItem(title = "newspaper"))
        val rules = TvContentFilters(titles = "=news", mids = "8,17", danmaku = "=spoiler")
        val state = TvUiState(filters = rules)
        assertEquals(listOf(input.last()), state.filterVideos(input))
        val disabled = state.copy(plugins = TvPluginState(mapOf(VIDEO_FILTER to false, DANMAKU_FILTER to false)))
        assertEquals(input, disabled.filterVideos(input))
        assertFalse(disabled.plugins.danmakuFilter)
        assertEquals(rules, disabled.filters)
    }

    @Test fun `plugin registry restores persisted state and rolls back a failed change`() = runTest {
        var active = false
        var failed = false
        val plugin = object : Plugin {
            override val capabilityManifest = PluginCapabilityManifest("test","test","1",1,"test",emptySet())
            override suspend fun onEnable() { active = true }
            override suspend fun onDisable() { active = false }
        }
        val registry = PluginRegistry<Plugin>({ true }, { _, _ -> error("disk") }, { _, _ -> failed = true }, { _, _ -> })
        registry.register(plugin)
        registry.register(plugin)
        assertTrue(active)
        registry.setEnabled("test",false)
        assertTrue(failed && active && registry.pluginsFlow.value.single().enabled)
    }
}
