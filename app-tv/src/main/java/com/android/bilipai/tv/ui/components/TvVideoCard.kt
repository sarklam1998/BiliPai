package com.android.bilipai.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.android.bilipai.tv.ui.LocalTvReduceMotion
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Person
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.android.bilipai.tv.R
import com.android.bilipai.tv.ui.TvUiTokens
import com.android.bilipai.tv.ui.tvFormatProgress
import com.android.bilipai.tv.ui.tvFormatStat
import com.android.purebilibili.core.util.FormatUtils
import com.android.purebilibili.data.model.resolveVideoCardStatsTexts
import com.android.purebilibili.data.model.resolveVideoDisplayProgressState
import com.android.purebilibili.data.model.response.VideoItem

@Composable
internal fun TvVideoCard(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCoverProgress: Boolean = false,
    compact: Boolean = false,
    supportingContent: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val stats = resolveVideoCardStatsTexts(video, { tvFormatStat(context, it) },
        { progress, duration -> tvFormatProgress(context, progress, duration) })
    val progress = if (showCoverProgress) resolveVideoDisplayProgressState(
        serverProgressSec = video.progress, durationSec = video.duration, viewAt = video.view_at,
    ) else null
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    TvAppCard(onClick = onClick, modifier = modifier, video = true, interactionSource = interaction) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, top = 3.dp).aspectRatio(1.6f).clip(RoundedCornerShape(12.dp))) {
            AsyncImage(model = FormatUtils.fixImageUrl(video.pic), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            val showDanmaku = maxWidth >= 188.dp
            val statStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))))
                .padding(start = 7.dp, end = 7.dp, top = 16.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (stats.primaryStatText.isNotBlank()) {
                        Icon(Icons.Outlined.PlayCircleOutline, null, Modifier.size(14.dp), tint = Color.White)
                        Text(stats.primaryStatText, color = Color.White, style = statStyle, maxLines = 1)
                    }
                    if (showDanmaku) stats.secondaryStatText?.takeIf(String::isNotBlank)?.let {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Outlined.Subtitles, null, Modifier.size(14.dp), tint = Color.White)
                        Text(it, color = Color.White, style = statStyle, maxLines = 1)
                    }
                }
                if (video.duration > 0) Text(stats.durationText, color = Color.White, style = statStyle, maxLines = 1)
            }
            if (progress?.showProgressBar == true) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp)
                    .background(Color.White.copy(alpha = 0.26f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress.progressFraction).background(colors.primary))
                }
            }
        }
        val lines = if (compact) 1 else 2
        val scrollTitle = compact && focused && !LocalTvReduceMotion.current
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.title, color = colors.onSurface,
                modifier = if (scrollTitle) Modifier.basicMarquee(iterations = 1, initialDelayMillis = 800) else Modifier,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = if (compact) 14.sp else 15.sp,
                    lineHeight = if (compact) 18.sp else 20.sp, fontWeight = FontWeight.SemiBold),
                minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.Person, null, Modifier.size(15.dp), tint = colors.secondary)
                Text(video.owner.name.ifBlank { stringResource(R.string.tv_unknown_creator) }, Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium, color = colors.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!compact && video.pubdate > 0L) {
                    val date = remember(video.pubdate) {
                        java.time.Instant.ofEpochSecond(video.pubdate).atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd"))
                    }
                    Text(date, style = MaterialTheme.typography.labelMedium, color = colors.secondary)
                }
            }
        }
        supportingContent?.invoke()
    }
}
