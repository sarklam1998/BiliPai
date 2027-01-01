package com.android.bilipai.tv.ui

import androidx.compose.ui.res.stringResource
import com.android.bilipai.tv.R
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import com.android.bilipai.tv.TvPlaybackOptions
import com.android.purebilibili.danmaku.engine.DanmakuItem
import com.android.purebilibili.danmaku.engine.DANMAKU_LAYER_TOP
import com.android.purebilibili.danmaku.engine.DANMAKU_LAYER_BOTTOM
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.android.purebilibili.core.player.SharedPlaybackSession
import com.android.purebilibili.core.player.SharedPlaybackState
import com.android.purebilibili.danmaku.engine.DanmakuRenderConfig
import com.android.purebilibili.danmaku.engine.DanmakuRenderView
import com.android.purebilibili.danmaku.engine.DanmakuWindow
import com.android.purebilibili.danmaku.parser.DanmakuParser
import com.android.purebilibili.data.repository.DanmakuContentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** 盒子友好的默认密度：半屏显示带，降低低性能设备的渲染与轨道压力。 */
internal const val TV_DANMAKU_DEFAULT_DISPLAY_AREA = 0.5f

internal const val TV_DANMAKU_BASE_TEXT_SIZE_DP = 20f

private const val TV_DANMAKU_LINE_HEIGHT_MULTIPLIER = 1.6f
private const val TV_DANMAKU_STROKE_WIDTH_PX = 1.5f
private const val TV_DANMAKU_DEFAULT_OPACITY = 0.85f
private const val TV_DANMAKU_SCROLL_DURATION_MS = 7_000L
private const val TV_DANMAKU_PINNED_DURATION_MS = 4_000L
private const val TV_DANMAKU_SEEK_THRESHOLD_MS = 2_000L
private const val TV_DANMAKU_DRIFT_SYNC_INTERVAL_MS = 5_000L

/**
 * TV 弹幕渲染设置：遥控器档位选择（不提供连续滑杆），持久化于 [com.android.bilipai.tv.TvPreferences]。
 * 默认值即此前的写死值，行为对老用户不变。public：经 public 的 TvAppViewModel/TvUiState 暴露。
 */
data class TvDanmakuSettings(
    val displayArea: Float = TV_DANMAKU_DEFAULT_DISPLAY_AREA,
    val textSizeDp: Float = TV_DANMAKU_BASE_TEXT_SIZE_DP,
    val opacity: Float = TV_DANMAKU_DEFAULT_OPACITY,
    val speedScale: Float = 1f,
    val spacing: Int = 1,
) {
    companion object {
        val TEXT_SIZE_OPTIONS = listOf(16f, 20f, 26f)
        val AREA_OPTIONS = listOf(0.25f, 0.5f, 0.75f)
        val OPACITY_OPTIONS = listOf(0.6f, 0.85f, 1f)
        val SPEED_OPTIONS = listOf(0.8f, 1f, 1.25f)
    }
}

@Composable
internal fun tvDanmakuSizeLabel(textSizeDp: Float): String = stringResource(
    when (textSizeDp) {
        in 0f..17f -> R.string.tv_danmaku_size_small
        in 17f..23f -> R.string.tv_danmaku_size_standard
        else -> R.string.tv_danmaku_size_large
    }
)

@Composable
internal fun tvDanmakuAreaLabel(displayArea: Float): String = stringResource(
    when {
        displayArea <= 0.25f -> R.string.tv_danmaku_area_compact
        displayArea <= 0.5f -> R.string.tv_danmaku_area_standard
        else -> R.string.tv_danmaku_area_loose
    }
)

@Composable
internal fun tvDanmakuOpacityLabel(opacity: Float): String = stringResource(
    when {
        opacity <= 0.7f -> R.string.tv_danmaku_opacity_light
        opacity <= 0.9f -> R.string.tv_danmaku_opacity_standard
        else -> R.string.tv_danmaku_opacity_opaque
    }
)

@Composable
internal fun tvDanmakuSpeedLabel(speedScale: Float): String = stringResource(
    when {
        speedScale <= 0.9f -> R.string.tv_danmaku_speed_slow
        speedScale <= 1.05f -> R.string.tv_danmaku_speed_standard
        else -> R.string.tv_danmaku_speed_fast
    }
)

internal fun resolveTvDanmakuTextSizePx(density: Float, textSizeDp: Float = TV_DANMAKU_BASE_TEXT_SIZE_DP): Float =
    textSizeDp * density

/** TV 弹幕行数下限（与手机端 resolveDanmakuMinimumVisibleLines 对齐）。 */
internal fun resolveTvDanmakuMinimumLines(displayArea: Float): Int = when {
    displayArea <= 0.25f -> 2
    displayArea <= 0.5f -> 3
    displayArea <= 0.75f -> 5
    else -> 6
}

/** 半屏带内的可见行数：估算行距并受视口行预算约束（镜像手机端算法）。 */
internal fun resolveTvDanmakuLineCount(viewportHeightPx: Int, displayArea: Float, textSizePx: Float): Int {
    val area = displayArea.coerceIn(0f, 1f)
    val visibleHeightPx = viewportHeightPx * area
    if (visibleHeightPx <= 0f || textSizePx <= 0f) return 0
    val lineHeightPx = textSizePx * TV_DANMAKU_LINE_HEIGHT_MULTIPLIER
    val estimatedLineHeight = (textSizePx + TV_DANMAKU_STROKE_WIDTH_PX + 12f) * TV_DANMAKU_LINE_HEIGHT_MULTIPLIER
    val estimated = if (estimatedLineHeight > 0f) (visibleHeightPx / estimatedLineHeight).toInt() else 0
    val budget = if (visibleHeightPx >= lineHeightPx) {
        ((visibleHeightPx - lineHeightPx) / lineHeightPx).toInt() + 1
    } else {
        0
    }
    return estimated.coerceAtLeast(resolveTvDanmakuMinimumLines(area)).coerceAtMost(budget).coerceAtLeast(0)
}

private fun buildTvDanmakuRenderConfig(
    viewportHeightPx: Int,
    density: Float,
    playSpeedPercent: Int,
    settings: TvDanmakuSettings = TvDanmakuSettings(),
): DanmakuRenderConfig {
    val textSizePx = resolveTvDanmakuTextSizePx(density, settings.textSizeDp)
    return DanmakuRenderConfig(
        alpha = (settings.opacity * 255).toInt(),
        textSizePx = textSizePx,
        strokeWidthPx = TV_DANMAKU_STROKE_WIDTH_PX,
        strokeColor = android.graphics.Color.BLACK,
        // 速度档位越大滚动越快：时长按 speedScale 反比缩放，钳制在引擎可接受范围。
        scrollDurationMs = (TV_DANMAKU_SCROLL_DURATION_MS / settings.speedScale).toLong().coerceIn(2_000L, 30_000L),
        lineHeightPx = textSizePx * TV_DANMAKU_LINE_HEIGHT_MULTIPLIER,
        lineMarginPx = 0f,
        lineCount = resolveTvDanmakuLineCount(viewportHeightPx, settings.displayArea, textSizePx).let { lines ->
            when (settings.spacing) {
                0 -> (lines + 1) / 2
                2 -> (lines * 1.3f).toInt()
                else -> lines
            }
        },
        topMarginPx = 0f,
        bottomMarginPx = 0f,
        pinnedDurationMs = TV_DANMAKU_PINNED_DURATION_MS,
        playSpeedPercent = playSpeedPercent.coerceIn(10, 400),
    )
}

/**
 * TV 弹幕覆盖层。渲染器、解析器与读取缓存全部来自共享模块（:danmaku-engine、:core-data），
 * 这里只做遥控器语境的编排：被动覆盖层不抢焦点，播放/暂停/seek/倍速同步到引擎。
 * 高级弹幕（BAS）与指令弹幕是手机端 Overlay 能力，TV 暂不渲染。
 */
@Composable
internal fun TvDanmakuOverlay(
    blocked: String,
    options: TvPlaybackOptions,
    session: SharedPlaybackSession,
    state: SharedPlaybackState,
    cid: Long,
    settings: TvDanmakuSettings = TvDanmakuSettings(),
    modifier: Modifier = Modifier,
) {
    var renderView by remember { mutableStateOf<DanmakuRenderView?>(null) }
    var loadedCid by remember { mutableLongStateOf(0L) }
    val player = session.player

    AndroidView(
        factory = { context ->
            // PlayerView uses SurfaceView. With this combination the shared renderer can draw on
            // its own Choreographer thread on Android 11+, leaving the main thread for the OSD.
            DanmakuRenderView(context, usesIndependentSurface = android.os.Build.VERSION.SDK_INT >= 30).apply {
                // 被动覆盖层：触摸与焦点全部让给遥控器导航
                setRendererTouchable(false)
                isFocusable = false
                isClickable = false
                isLongClickable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                renderView = this
            }
        },
        onRelease = { view ->
            if (renderView === view) renderView = null
            view.releaseRenderer()
        },
        modifier = modifier,
    )

    // Each file covers six minutes. Start with the active one and cross a boundary only near a seek or transition.
    val window = tvDanmakuWindow(state.positionMs, state.durationMs)
    val parsed = remember(cid, options.dmWeight > 0) { mutableStateMapOf<Int, List<DanmakuItem>>() }
    LaunchedEffect(cid, window, options.dmWeight > 0) {
        if (cid <= 0L) return@LaunchedEffect
        parsed.keys.toList().filterNot(window::contains).forEach { parsed.remove(it) }
        for (index in window) {
            if (index in parsed) continue
            try {
                val bytes = DanmakuContentRepository.getDanmakuSegment(cid, index, requireWeights = options.dmWeight > 0)
                    ?: continue
                parsed[index] = withContext(Dispatchers.Default) {
                    val segment = DanmakuParser.parseProtobuf(listOf(bytes))
                    if (segment.serverDisabled) emptyList() else segment.standardList
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A missing comment segment must never interrupt playback.
            }
        }
    }
    val chunks = window.sorted().mapNotNull { index -> parsed[index]?.let { index to it } }
    LaunchedEffect(renderView, cid, chunks, blocked, options.dmTypes, options.dmWeight) {
        val view = renderView ?: return@LaunchedEffect
        val engine = view.engine
        if (loadedCid != cid) engine.clear()
        val items = withContext(Dispatchers.Default) {
            val matches = com.android.bilipai.tv.keywordMatcher(blocked)
            chunks.flatMap { it.second }.filter { item ->
                val flag = when (item.layerType) {
                    DANMAKU_LAYER_TOP -> 2
                    DANMAKU_LAYER_BOTTOM -> 4
                    else -> 1
                }
                options.dmTypes and flag != 0 && item.weight >= options.dmWeight &&
                    (blocked.isBlank() || !matches(item.mergedOriginalText ?: item.text.orEmpty()))
            }
        }
        if (items.isEmpty()) { engine.clear(); loadedCid = 0; return@LaunchedEffect }
        engine.updateConfig(
            buildTvDanmakuRenderConfig(
                viewportHeightPx = view.height,
                density = view.resources.displayMetrics.density,
                playSpeedPercent = (player.playbackParameters.speed * 100).toInt(),
                settings = settings,
            )
        )
        engine.replaceWindow(
            DanmakuWindow(
                anchorSegment = window.first(),
                segmentIndices = chunks.map { it.first },
                items = items,
            ),
            player.currentPosition,
        )
        loadedCid = cid
        if (player.isPlaying) engine.start(player.currentPosition) else engine.pause()
    }

    // 播放/暂停联动
    LaunchedEffect(renderView, loadedCid, cid, state.playing) {
        val engine = renderView?.engine ?: return@LaunchedEffect
        if (loadedCid == 0L || loadedCid != cid) return@LaunchedEffect
        if (state.playing) {
            engine.synchronizeTo(player.currentPosition)
            engine.start(player.currentPosition)
        } else {
            engine.pause()
        }
    }

    // seek 检测：位置突跳超过阈值时重建引擎时间线锚点（首帧位置只记录不触发）
    var lastPositionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(renderView, loadedCid, cid, state.positionMs) {
        val engine = renderView?.engine ?: return@LaunchedEffect
        if (loadedCid == 0L || loadedCid != cid) return@LaunchedEffect
        val current = state.positionMs
        if (lastPositionMs != 0L && kotlin.math.abs(current - lastPositionMs) > TV_DANMAKU_SEEK_THRESHOLD_MS) {
            engine.seekTo(current)
        }
        lastPositionMs = current
    }

    // 漂移校正与倍速配置跟进；引擎对相同配置幂等
    LaunchedEffect(renderView, loadedCid, cid, state.playing, settings) {
        val view = renderView ?: return@LaunchedEffect
        if (!state.playing || loadedCid == 0L || loadedCid != cid) return@LaunchedEffect
        while (isActive) {
            delay(TV_DANMAKU_DRIFT_SYNC_INTERVAL_MS)
            if (!isActive) break
            view.engine.synchronizeTo(player.currentPosition)
            view.engine.updateConfig(
                buildTvDanmakuRenderConfig(
                    viewportHeightPx = view.height,
                    density = view.resources.displayMetrics.density,
                    playSpeedPercent = (player.playbackParameters.speed * 100).toInt(),
                    settings = settings,
                )
            )
        }
    }

    // 设置档位变更热更新：引擎幂等，立即重放当前渲染配置（含暂停态）。
    LaunchedEffect(renderView, loadedCid, cid, settings) {
        val view = renderView ?: return@LaunchedEffect
        if (loadedCid == 0L || loadedCid != cid) return@LaunchedEffect
        view.engine.updateConfig(
            buildTvDanmakuRenderConfig(
                viewportHeightPx = view.height,
                density = view.resources.displayMetrics.density,
                playSpeedPercent = (player.playbackParameters.speed * 100).toInt(),
                settings = settings,
            )
        )
    }
}

internal fun tvDanmakuWindow(positionMs: Long, durationMs: Long): List<Int> {
    if (durationMs <= 0) return emptyList()
    val length = DanmakuContentRepository.DANMAKU_SEGMENT_DURATION_MS
    val position = positionMs.coerceIn(0, durationMs - 1)
    val segment = (position / length).toInt() + 1
    return when {
        position % length < 10_000 && segment > 1 -> listOf(segment, segment - 1)
        position % length >= length - 20_000 && segment * length < durationMs -> listOf(segment, segment + 1)
        else -> listOf(segment)
    }
}
