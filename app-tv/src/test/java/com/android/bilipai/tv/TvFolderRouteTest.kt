package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.FavFolder
import com.android.purebilibili.data.model.response.FavFolderSource
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvFolderRouteTest {
    @Test fun ownSubscribedAndSeasonEntriesDoNotShareActionsOrCache() {
        val own = FavFolder(id = 19, type = 11, title = "A")
        val other = own.copy(source = FavFolderSource.SUBSCRIBED)
        val collection = other.copy(type = 21)
        assertTrue(own.tvRoute().editableFolder)
        assertFalse(other.tvRoute().editableFolder)
        assertFalse(collection.tvRoute().editableFolder)
        assertNotEquals(collection.tvFolderKey(), other.tvFolderKey())
        assertEquals(3, listOf(own, other, collection).map { it.tvRoute().key }.distinct().size)
        val restored = Json.decodeFromString<TvRoute>(Json.encodeToString(collection.tvRoute()))
        assertTrue(restored.collection)
        assertFalse(restored.editableFolder)
    }

    @Test fun previousFolderAndVideoRoutesCanBeRestored() {
        val restored = Json.decodeFromString<TvRoute>("""{"screen":"Favorites","folderId":42}""")
        assertTrue(restored.editableFolder)
        assertEquals("Favorites::0:0:42:0", restored.key)
        assertFalse(TvRoute(TvScreen.History).editableFolder)
    }
}
