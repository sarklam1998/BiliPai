package com.android.bilipai.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import coil3.compose.rememberAsyncImagePainter
import com.android.purebilibili.core.network.NetworkModule
import com.android.purebilibili.core.util.FormatUtils
import com.android.purebilibili.data.model.response.VideoshotData
import kotlinx.coroutines.CancellationException

/** Load metadata on first seek. Moving within a sheet only changes the canvas crop. */
@Composable
internal fun TvSeekPreview(bvid: String, cid: Long, targetMs: Long?, durationMs: Long, modifier: Modifier) {
    var sheet by remember(bvid, cid) { mutableStateOf<VideoshotData?>(null) }
    if (targetMs == null || cid <= 0 || bvid.isBlank()) return
    LaunchedEffect(bvid, cid) {
        if (sheet != null) return@LaunchedEffect
        try {
            val response = NetworkModule.api.getVideoshot(bvid, cid)
            sheet = response.data?.takeIf { response.code == 0 && it.isValid }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the time preview usable on network errors.
        }
    }
    val data = sheet ?: return
    val (url, x, y) = data.getPreviewInfo(targetMs, durationMs) ?: return
    key(url) {
        val painter = rememberAsyncImagePainter(FormatUtils.fixImageUrl(url))
        Canvas(modifier.width(192.dp).aspectRatio(data.img_x_size.toFloat() / data.img_y_size)) {
            val frame = size
            clipRect {
                translate(-frame.width * x / data.img_x_size, -frame.height * y / data.img_y_size) {
                    with(painter) { draw(Size(frame.width * data.img_x_len, frame.height * data.img_y_len)) }
                }
            }
        }
    }
}
