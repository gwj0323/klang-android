package io.github.gwj0323.klang.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.gwj0323.klang.LyricsState
import io.github.gwj0323.klang.lyrics.LrcParser
import io.github.gwj0323.klang.lyrics.LyricLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 播放位置的平滑插值：控制器每 120ms 才报一次进度，逐字高亮需要每帧更新。
 * 两次上报之间按播放速度外推。
 */
@Composable
fun rememberSmoothPosition(positionMs: Long, playing: Boolean, speed: Float): Long {
    val clock = remember { SmoothClock() }
    var frameMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing) {
        // 暂停时把帧时间清零：恢复播放后第一帧重新以当前进度为起点，
        // 否则会拿暂停前的旧帧时间外推，把整段暂停时长算进进度，高亮先往前跳再退回来
        if (!playing) frameMs = 0L
        while (isActive && playing) withFrameMillis { frameMs = it }
    }
    return clock.value(positionMs, frameMs, playing, speed)
}

/**
 * 平滑播放时钟：每帧按播放速度前进，收到真实进度时只做小幅追赶，而且只往前走。
 * 以前的写法在收到新进度的那一帧会用“新进度 + 旧时间戳”多算一截，下一帧又退回去；
 * 真实进度本身也常比外推值慢几十毫秒，于是逐字高亮的边缘每 0.2 秒前后抖一下，看起来像在反复重绘。
 */
private class SmoothClock {
    private var shown = 0L
    private var lastFrame = 0L
    private var reported = Long.MIN_VALUE
    private var reportedAt = 0L

    fun value(pos: Long, frame: Long, playing: Boolean, speed: Float): Long {
        if (!playing || frame == 0L) {
            shown = pos; reported = pos; reportedAt = 0L; lastFrame = 0L
            return pos
        }
        if (lastFrame == 0L) {
            // 刚开始 / 刚恢复播放的第一帧：以当前上报进度为起点
            shown = pos; reported = pos; reportedAt = frame; lastFrame = frame
            return pos
        }
        if (pos != reported) {
            reported = pos
            reportedAt = frame
        }
        val dt = if (lastFrame == 0L) 0L else (frame - lastFrame).coerceIn(0L, 100L)
        lastFrame = frame
        val target = reported + ((frame - reportedAt) * speed).toLong()
        val advanced = shown + (dt * speed).toLong()
        shown = when {
            kotlin.math.abs(target - advanced) > 600 -> target // 拖动进度、切歌：直接跳过去
            else -> maxOf(shown, advanced + (target - advanced) / 8) // 小误差每帧追 1/8，且不倒退
        }
        return shown
    }
}

@Composable
fun LyricsPane(
    lyrics: LyricsState,
    positionMs: Long,
    showTranslation: Boolean,
    showRoma: Boolean,
    onlineHint: String,
    onSeek: (Long) -> Unit,
    onAlign: (LyricLine) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (lyrics) {
        is LyricsState.Ready -> SyncedLyrics(lyrics.lines, positionMs, showTranslation, showRoma, onSeek, onAlign, modifier)
        else -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (lyrics == LyricsState.Loading) "正在查找歌词…" else onlineHint,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: Long,
    showTranslation: Boolean,
    showRoma: Boolean,
    onSeek: (Long) -> Unit,
    onAlign: (LyricLine) -> Unit,
    modifier: Modifier,
) {
    val stable = remember(lines) { StableLineIndex() }
    val active = stable.update(LrcParser.activeIndex(lines, positionMs), positionMs)
    val listState = rememberLazyListState()
    // 用户手动滚动后 3 秒内不自动跟随
    var userScrollAt by remember { mutableLongStateOf(0L) }
    val currentActive by rememberUpdatedState(active)

    // 只认手指拖动：自动滚到当前行时 isScrollInProgress 也会变 true，
    // 以前把它也当成“用户在滚”，行间隔短于 3 秒的快歌里歌词会一直跟不上
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction) userScrollAt = System.currentTimeMillis()
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val topPad = maxHeight * 0.3f
        LaunchedEffect(active, lines) {
            if (active < 0) return@LaunchedEffect
            val since = System.currentTimeMillis() - userScrollAt
            if (since < 3000) {
                delay(3000 - since)
                if (currentActive != active) return@LaunchedEffect
            }
            listState.animateScrollToItem(active)
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topPad, bottom = maxHeight - topPad),
            // 上下边缘渐隐：歌词滚到歌名附近慢慢消失，不会被拦腰切断
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val edge = 56.dp.toPx() / size.height
                    drawRect(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Transparent,
                            edge / 2 to Color.Black,
                            1f - edge to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                    )
                },
        ) {
            itemsIndexed(lines, key = { i, l -> "$i:${l.timeMs}" }) { index, line ->
                val isActive = index == active
                val distance = if (active < 0) 3 else kotlin.math.abs(index - active)
                val scale by animateFloatAsState(if (isActive) 1f else 0.94f, Motion.emphasized(320), label = "scale")
                val alpha by animateFloatAsState(
                    when {
                        isActive -> 1f
                        distance == 1 -> 0.5f
                        else -> 0.32f
                    },
                    Motion.emphasized(320), label = "alpha",
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .combinedClickable(onClick = { onSeek(line.timeMs) }, onLongClick = { onAlign(line) })
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                ) {
                    LyricText(line, positionMs, isActive)
                    if (showTranslation) line.translation?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 4.dp))
                    }
                    if (showRoma) line.roma?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

private val lyricStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)

/**
 * 一行歌词的主文字。普通行就是一段文字（逐行歌词，靠整行的透明度 / 缩放表示当前行）；
 * 带逐字时间的行交给 [KaraokeLine] 逐字点亮。两条路径互不影响：关掉逐字歌词时 words 为空，一律走普通文字。
 */
@Composable
private fun LyricText(line: LyricLine, positionMs: Long, isActive: Boolean) {
    if (line.words.isNullOrEmpty()) {
        Text(line.text, style = lyricStyle, color = Color.White)
    } else {
        KaraokeLine(line, positionMs, isActive, lyricStyle)
    }
}

