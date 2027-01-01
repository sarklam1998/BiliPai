package com.android.bilipai.tv

import com.android.bilipai.tv.ui.detailedCommentTime
import com.android.purebilibili.core.player.SharedPlaybackState
import com.android.purebilibili.data.model.response.ViewInfo
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvPlayerInteractionTest {
    @Test fun returnFromCommentsOrLoginRestoresActivePartSpeedPositionAndPauseState() {
        val route = TvRoute(TvScreen.Player, bvid = "BV1", cid = 2)
        val snapshot = SharedPlaybackState(info = ViewInfo(bvid = "BV1", cid = 4),
            speed = 1.75f, positionMs = 42100, playing = false)
        val restored = route.withPlayerPosition(snapshot)
        assertEquals(4L, restored.cid)
        assertEquals(1.75f, restored.speed)
        assertEquals(42100L, restored.startPositionMs)
        assertTrue(restored.paused)
        assertFalse(route.withPlayerPosition(snapshot.copy(playing = true)).paused)
        assertEquals(route, route.withPlayerPosition(snapshot.copy(info = null)))
    }

    @Test fun detailedCommentsRespectTheDeviceTimeZone() {
        assertEquals("1970-01-01 08:01:01", detailedCommentTime(61, ZoneOffset.ofHours(8)))
        assertEquals("1969-12-31 22:01:01", detailedCommentTime(61, ZoneOffset.ofHours(-2)))
    }
}
