package com.android.purebilibili.core.plugin

import android.content.Context
import com.android.purebilibili.core.store.SettingsManager
import kotlinx.coroutines.flow.Flow

/** Keep the phone's pre-existing SponsorBlock preference in its original store. */
object PluginStore : SharedPluginStore() {
    override fun isEnabledFlow(context: Context, pluginId: String): Flow<Boolean> =
        if (pluginId == BuiltinPluginIds.SPONSOR_BLOCK) SettingsManager.getSponsorBlockEnabled(context)
        else super.isEnabledFlow(context, pluginId)

    override suspend fun setEnabled(context: Context, pluginId: String, enabled: Boolean) {
        if (pluginId == BuiltinPluginIds.SPONSOR_BLOCK) SettingsManager.persistSponsorBlockEnabled(context, enabled)
        else super.setEnabled(context, pluginId, enabled)
    }
}
