package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.ReplyItem
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvCommentActionsTest {
    private val root = ReplyItem(rpid = 51, like = 5, count = 1)
    private val child = ReplyItem(rpid = 52, root = 51)
    private val discussion = TvCommentsState(items = listOf(root), count = 2, focusedRpid = 51,
        sub = TvSubRepliesState(root, listOf(child), totalCount = 1))

    @Test fun replyUsesThreadRootAndActualParent() {
        assertEquals(TvReplyTarget(51, 51), root.replyTarget())
        assertEquals(TvReplyTarget(51, 52), child.replyTarget())
        assertEquals(TvReplyTarget(51, 52), child.copy(root = 0).replyTarget(51))
    }

    @Test fun likeMirrorsOpenThreadAndCannotUnderflow() {
        val liked = discussion.withLike(51, true)
        assertEquals(6, liked.items.single().like)
        assertEquals(liked.items.single(), liked.sub!!.root)
        assertEquals(liked, liked.withLike(51, true))
        assertEquals(discussion, liked.withLike(51, false))
        assertEquals(0, discussion.withLike(52, false).sub!!.items.single().like)
        assertEquals(1, discussion.withLike(52, true).sub!!.items.single().action)
    }

    @Test fun postAndReplyKeepThreadAndListConsistent() {
        val sent = ReplyItem(rpid = 53, root = 51)
        val updated = discussion.withReply(child.replyTarget(), sent)
        assertEquals(2, updated.items.single().rcount)
        assertEquals(2, updated.sub!!.totalCount)
        assertEquals(listOf(sent, child), updated.sub.items)
        assertEquals(51L, updated.focusedRpid)
        assertEquals(updated, updated.withReply(child.replyTarget(), sent))
        val top = discussion.copy(sub = null).withReply(TvReplyTarget(), sent.copy(root = 0))
        assertEquals(53L, top.focusedRpid)
        assertEquals(3, top.count)
    }
}
