package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.ReplyItem

/** The API distinguishes the thread id from the exact reply being answered. */
internal data class TvReplyTarget(val root: Long = 0, val parent: Long = 0)

internal fun ReplyItem.replyTarget(threadId: Long? = null) =
    TvReplyTarget(threadId ?: root.takeIf { it > 0 } ?: rpid, rpid)

internal fun TvCommentsState.withLike(id: Long, liked: Boolean): TvCommentsState {
    fun update(item: ReplyItem): ReplyItem {
        if (item.rpid != id || (item.action == 1) == liked) return item
        return item.copy(action = if (liked) 1 else 0, like = (item.like + if (liked) 1 else -1).coerceAtLeast(0))
    }
    return copy(items = items.map(::update), sub = sub?.copy(root = update(sub.root), items = sub.items.map(::update)))
}

internal fun TvCommentsState.withReply(target: TvReplyTarget, sent: ReplyItem): TvCommentsState {
    if (target.root == 0L) {
        if (items.any { it.rpid == sent.rpid }) return this
        return copy(items = listOf(sent) + items, count = count + 1, focusedRpid = sent.rpid)
    }
    val thread = sub?.takeIf { it.root.rpid == target.root }
    if (thread?.items?.any { it.rpid == sent.rpid } == true) return this
    fun update(item: ReplyItem) = if (item.rpid != target.root) item
        else item.copy(rcount = maxOf(item.rcount, item.count) + 1)
    return copy(items = items.map(::update), count = count + 1,
        sub = thread?.copy(root = update(thread.root), items = listOf(sent) + thread.items,
            totalCount = thread.totalCount + 1) ?: sub)
}
