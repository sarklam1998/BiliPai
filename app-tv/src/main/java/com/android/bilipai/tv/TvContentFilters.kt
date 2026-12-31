package com.android.bilipai.tv

import com.android.purebilibili.data.model.response.VideoItem
import kotlinx.serialization.Serializable

@Serializable
data class TvContentFilters(
    val titles: String = "",
    val creators: String = "",
    val danmaku: String = "",
) {
    fun filterFeed(items: List<VideoItem>): List<VideoItem> {
        if (titles.isBlank() && creators.isBlank()) return items
        val titleBlocked = keywordMatcher(titles)
        val creatorBlocked = keywordMatcher(creators)
        return items.filterNot { titleBlocked(it.title) || creatorBlocked(it.owner.name) }
    }
}

internal fun keywordMatcher(input: String): (String) -> Boolean {
    val words = input.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() && it != "=" }.distinct()
    val (exact, partial) = words.partition { it.startsWith('=') }
    val full = exact.map { it.drop(1).trim() }.toSet()
    return { text -> full.any { it.equals(text, ignoreCase = true) } || partial.any { text.contains(it, ignoreCase = true) } }
}
