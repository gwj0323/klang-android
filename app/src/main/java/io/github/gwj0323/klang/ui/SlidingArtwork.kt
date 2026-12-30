package io.github.gwj0323.klang.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import io.github.gwj0323.klang.PlayerUiState
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.withTimeoutOrNull

/** 正在显示的一张封面。[bitmap] 为空时（刚打开页面，或等太久没加载到）交给 [SongArtwork] 自己加载。 */
private class CoverFrame(val song: Song?, val index: Int, val bitmap: ImageBitmap?)

/**
 * 播放页的大封面：下一首从右边滑入、旧封面向左滑出，上一首方向相反。
 * 等新封面加载好才开始滑，途中不会露出灰色占位图。
 */
@Composable
fun SlidingArtwork(state: PlayerUiState, queue: List<Song>, wentBack: () -> Boolean, shape: Shape, modifier: Modifier) {
    val context = LocalContext.current
    val currentWentBack by rememberUpdatedState(wentBack)
    var frame by remember { mutableStateOf(CoverFrame(state.song, state.queueIndex, null)) }
    var back by remember { mutableStateOf(false) }

    LaunchedEffect(state.song?.key) {
        val song = state.song
        if (song?.key != frame.song?.key) {
            // 方向在加载封面之前就定下来；锁屏、耳机切歌没有按钮可看，按队列位置判断
            val goingBack = currentWentBack() || (!state.shuffle && state.queueIndex == frame.index - 1)
            val bitmap = song?.let { withTimeoutOrNull(1500) { ArtworkCache.bitmapFor(context, it) } }
            back = goingBack
            frame = CoverFrame(song, state.queueIndex, bitmap?.asImageBitmap())
        }
        // 先把下一首的封面取好，切过去时马上就能滑
        if (!state.shuffle) queue.getOrNull(state.queueIndex + 1)?.let { ArtworkCache.bitmapFor(context, it) }
    }

    AnimatedContent(
        targetState = frame,
        contentKey = { it.song?.key },
        transitionSpec = {
            val dir = if (back) -1 else 1
            (slideInHorizontally(Motion.emphasized(480)) { it * dir } + fadeIn(Motion.decelerate(300))) togetherWith
                (slideOutHorizontally(Motion.emphasized(480)) { -it * dir } + fadeOut(Motion.decelerate(420))) using
                SizeTransform(clip = false)
        },
        label = "cover",
        modifier = modifier,
    ) { f ->
        if (f.bitmap != null) {
            Image(f.bitmap, null, Modifier.fillMaxSize().clip(shape), contentScale = ContentScale.Crop)
        } else {
            SongArtwork(f.song, shape, Modifier.fillMaxSize(), large = true)
        }
    }
}