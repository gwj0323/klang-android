package io.github.gwj0323.klang.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.launch

/**
 * 平滑进度每收到一次真实进度会轻微回退几十毫秒，正好卡在换句边界时当前句会在两句之间来回跳（看起来是闪）。
 * 这里让句子只往前走；只有进度明显倒退（拖动进度条、上一首）时才允许回到前面的句子。
 */
internal class StableLineIndex {
    private var idx = -1
    private var maxPos = Long.MIN_VALUE
    fun update(raw: Int, pos: Long): Int {
        if (raw >= idx || pos < maxPos - 1000) {
            idx = raw
            if (pos < maxPos - 1000) maxPos = pos
        }
        if (pos > maxPos) maxPos = pos
        return idx
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    vm: MainViewModel,
    onCollapse: () -> Unit,
    onAddToPlaylist: (io.github.gwj0323.klang.model.Song) -> Unit,
    onSearch: (String) -> Unit,
    onOpenEffects: () -> Unit,
    onArtist: (io.github.gwj0323.klang.model.Song) -> Unit = {},
    onAlbum: (io.github.gwj0323.klang.model.Song) -> Unit = {},
) {
    val haptic = rememberHaptics()
    var shareDialog by remember { mutableStateOf(false) }
    val state by vm.player.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val offset by vm.lyricOffset.collectAsStateWithLifecycle()
    val liked by vm.neteaseLiked.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val fm by vm.fmMode.collectAsStateWithLifecycle()
    val sleepAt by vm.sleepAt.collectAsStateWithLifecycle()
    val showTrans by vm.settings.showTranslation.flow.collectAsStateWithLifecycle()
    val showRoma by vm.settings.showRoma.flow.collectAsStateWithLifecycle()
    val onlineLyrics by vm.settings.onlineLyrics.flow.collectAsStateWithLifecycle()
    val song = state.song

    val palette = rememberCoverPalette(song)
    val pager = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val position by vm.position.collectAsStateWithLifecycle()
    val smoothPos = rememberSmoothPosition(position, state.isPlaying, state.speed)

    var menu by remember { mutableStateOf(false) }
    var queueSheet by remember { mutableStateOf(false) }
    var commentsSheet by remember { mutableStateOf(false) }
    var sleepDialog by remember { mutableStateOf(false) }
    var speedDialog by remember { mutableStateOf(false) }
    var offsetDialog by remember { mutableStateOf(false) }
    var qualityDialog by remember { mutableStateOf(false) }

    val isLiked = song?.source == SongSource.NETEASE && liked?.contains(song.id) == true

    // 下拉关闭：在顶栏和封面页上往下拖，页面跟手下移；松手超过 1/5 屏高就收起，否则弹回
    val dragY = remember { androidx.compose.animation.core.Animatable(0f) }
    val dismissPx = with(androidx.compose.ui.platform.LocalDensity.current) { 160.dp.toPx() }
    val dragToDismiss = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = {
                scope.launch {
                    if (dragY.value > dismissPx) {
                        // 收起后整页会随退场动画移出并销毁，不要在动画中途把位移复位（会闪回一帧）
                        onCollapse()
                        kotlinx.coroutines.delay(Motion.COVER_MS + 400L)
                        dragY.snapTo(0f)
                    } else dragY.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.7f))
                }
            },
            onDragCancel = { scope.launch { dragY.animateTo(0f) } },
        ) { change, dy ->
            change.consume()
            scope.launch { dragY.snapTo((dragY.value + dy).coerceAtLeast(0f)) }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .offset { androidx.compose.ui.unit.IntOffset(0, dragY.value.toInt()) }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        FluidBackground(palette, state.isPlaying)

        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // 顶栏
            // 顶部的小横条：提示可以下拉关闭
            Box(Modifier.fillMaxWidth().then(dragToDismiss).padding(top = 6.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 36.dp, height = 5.dp).background(Color.White.copy(alpha = 0.45f), RoundedCornerShape(50)))
            }
            Row(Modifier.fillMaxWidth().then(dragToDismiss).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCollapse) { Icon(Icons.Default.KeyboardArrowDown, "收起", tint = Color.White) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when {
                            fm -> "私人 FM"
                            song?.source == SongSource.NETEASE -> "网易云音乐"
                            song?.source == SongSource.QQ -> "QQ 音乐"
                            else -> "本地音乐"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("封面", "歌词").forEachIndexed { i, label ->
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = if (pager.currentPage == i) 1f else 0.45f),
                                fontWeight = if (pager.currentPage == i) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.clickable { scope.launch { pager.animateScrollToPage(i) } }.padding(4.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "更多", tint = Color.White) }
            }

            HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
                if (page == 0) {
                    Column(Modifier.fillMaxSize().then(dragToDismiss).padding(horizontal = 18.dp), verticalArrangement = Arrangement.Center) {
                        SongArtwork(
                            song,
                            coverShape(visiblePercent = 6f, hiddenPercent = 50f),
                            Modifier.fillMaxWidth().aspectRatio(1f).then(if (song != null) Modifier.sharedCover(song.key) else Modifier)
                                .clickable { scope.launch { pager.animateScrollToPage(1) } },
                            large = true,
                        )
                        Spacer(Modifier.height(24.dp))
                        // 封面页下方显示当前一句歌词
                        val lines = (lyrics as? io.github.gwj0323.klang.LyricsState.Ready)?.lines
                        val stable = remember(lines) { StableLineIndex() }
                        val idx = lines?.let {
                            stable.update(io.github.gwj0323.klang.lyrics.LrcParser.activeIndex(it, smoothPos + offset), smoothPos)
                        } ?: -1
                        // 换句时旧句向上淡出、新句从下方淡入
                        androidx.compose.animation.AnimatedContent(
                            targetState = idx,
                            transitionSpec = {
                                val forward = targetState >= initialState
                                (androidx.compose.animation.slideInVertically(Motion.emphasized(420)) { if (forward) it / 2 else -it / 2 } +
                                    androidx.compose.animation.fadeIn(Motion.decelerate(360, delayMillis = 60))) togetherWith
                                    (androidx.compose.animation.slideOutVertically(Motion.emphasized(420)) { if (forward) -it / 2 else it / 2 } +
                                        androidx.compose.animation.fadeOut(Motion.accelerate(240)))
                            },
                            contentAlignment = Alignment.CenterStart,
                            label = "coverLyric",
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { i ->
                            Text(
                                lines?.getOrNull(i)?.text.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    LyricsPane(
                        lyrics = lyrics,
                        positionMs = smoothPos + offset,
                        showTranslation = showTrans,
                        showRoma = showRoma,
                        onlineHint = if (song?.isLocal == true && !onlineLyrics) "暂无歌词（联网获取已关闭）" else "暂无歌词",
                        onSeek = { vm.seekTo((it - offset).coerceAtLeast(0)) },
                        onAlign = vm::alignLyricLine,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    )
                }
            }

            // 歌名 + 喜欢 / 评论
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        song?.title.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // 云端歌曲：点歌手名进歌手页，点专辑名进专辑页
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val cloudSong = song != null && !song.isLocal
                        Text(
                            song?.artist?.ifEmpty { "未知歌手" }.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).clickable(enabled = cloudSong && song.artist.isNotBlank()) {
                                song?.let(onArtist)
                            },
                        )
                        if (!song?.album.isNullOrEmpty()) {
                            Text(" · ", style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.5f))
                            Text(
                                song.album,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).clickable(enabled = cloudSong && song.cloudAlbumId != null) { onAlbum(song) },
                            )
                        }
                    }
                }
                if (song?.source == SongSource.NETEASE) {
                    if (fm) IconButton(onClick = vm::fmTrashCurrent) { Icon(Icons.Default.ThumbDown, "不喜欢", tint = Color.White.copy(alpha = 0.8f)) }
                    IconButton(onClick = {
                        haptic(HapticKind.Toggle)
                        vm.toggleLike()
                    }) {
                        Icon(
                            if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            "喜欢",
                            tint = if (isLiked) Color(0xFFFF5A6E) else Color.White,
                        )
                    }
                    IconButton(onClick = {
                        vm.loadComments()
                        commentsSheet = true
                    }) { Icon(Icons.Default.ChatBubbleOutline, "评论", tint = Color.White) }
                } else if (song != null) {
                    // 本地 / QQ 歌曲：收藏到本地的“我的收藏”
                    val fav = song.key in favoriteKeys
                    IconButton(onClick = {
                        haptic(HapticKind.Toggle)
                        vm.toggleFavorite(song)
                    }) {
                        Icon(
                            if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            "收藏",
                            tint = if (fav) Color(0xFFFF5A6E) else Color.White,
                        )
                    }
                }
            }

            ImmersiveSeekBar(position, state.durationMs, vm::seekTo)

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::toggleShuffle) {
                    Icon(Icons.Default.Shuffle, "随机", tint = if (state.shuffle) palette.accent else Color.White.copy(alpha = 0.6f))
                }
                Box(Modifier.size(56.dp).bouncyClick(onClick = vm::previous), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SkipPrevious, "上一首", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                // 白色圆形播放键：按下缩小回弹，不用水波纹（水波纹是方形的，会在圆外露出阴影）
                Box(
                    Modifier.size(72.dp).bouncyClick(onClick = {
                        haptic(HapticKind.Tap)
                        vm.togglePlay()
                    }).background(Color.White, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseIcon(state.isPlaying, Color.Black, 40.dp)
                }
                Box(Modifier.size(56.dp).bouncyClick(enabled = state.hasNext, onClick = vm::next), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SkipNext, "下一首", tint = Color.White.copy(alpha = if (state.hasNext) 1f else 0.4f), modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = vm::cycleRepeat) {
                    Icon(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        "循环",
                        tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) palette.accent else Color.White.copy(alpha = 0.6f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = { sleepDialog = true }) {
                    Icon(Icons.Default.Bedtime, "睡眠定时", tint = if (sleepAt > 0) palette.accent else Color.White.copy(alpha = 0.6f))
                }
                IconButton(onClick = { queueSheet = true }) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, "播放队列", tint = Color.White.copy(alpha = 0.8f))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (menu && song != null) {
        PlayerMoreSheet(
            vm = vm,
            song = song,
            onDismiss = { menu = false },
            onAddToPlaylist = { onAddToPlaylist(song) },
            onSearch = { q ->
                onCollapse()
                onSearch(q)
            },
            onSleep = { sleepDialog = true },
            onSpeed = { speedDialog = true },
            onOffset = { offsetDialog = true },
            onAnalyze = {
                vm.analyzeCurrent()
                qualityDialog = true
            },
            onEffects = {
                onCollapse()
                onOpenEffects()
            },
            onArtist = onArtist,
            onAlbum = onAlbum,
            onShareLyric = { shareDialog = true },
        )
    }
    if (shareDialog && song != null) {
        val lines = (lyrics as? io.github.gwj0323.klang.LyricsState.Ready)?.lines.orEmpty()
        val cur = io.github.gwj0323.klang.lyrics.LrcParser.activeIndex(lines, smoothPos + offset)
        LyricShareDialog(song, lines, cur, palette) { shareDialog = false }
    }
    if (queueSheet) QueueSheet(vm) { queueSheet = false }
    if (commentsSheet) CommentsSheet(vm) { commentsSheet = false }
    if (sleepDialog) SleepDialog(sleepAt, onPick = vm::setSleepTimer) { sleepDialog = false }
    if (speedDialog) SpeedDialog(state.speed, onPick = vm::setSpeed) { speedDialog = false }
    if (offsetDialog) OffsetDialog(offset, onNudge = vm::nudgeLyricOffset, onReset = vm::resetLyricOffset) { offsetDialog = false }
    if (qualityDialog) {
        val q by vm.quality.collectAsStateWithLifecycle()
        QualityAnalysisDialog(q) { qualityDialog = false }
    }
}

@Composable
private fun QualityAnalysisDialog(load: io.github.gwj0323.klang.Load<io.github.gwj0323.klang.analysis.AuthResult?>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("音质分析") },
        text = {
            when (load) {
                is io.github.gwj0323.klang.Load.Done -> load.value?.let { r ->
                    Column {
                        Text(r.verdictText, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${r.mime.substringAfter('/').uppercase()} · ${"%.1f".format(r.sampleRate / 1000.0)} kHz · 标称 ${r.claimedBits} 位",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        SpectrumChart(r.spectrumDb, r.nyquistHz, r.cutoffHz)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "平均频谱（0 ~ ${"%.1f".format(r.nyquistHz / 1000)} kHz），结果仅供参考",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                is io.github.gwj0323.klang.Load.Failed -> Text(load.message)
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    LoadingBox(Modifier.fillMaxWidth().height(120.dp))
                    Text("正在解码并分析频谱…", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun SpectrumChart(db: FloatArray, nyquist: Float, cutoff: Float) {
    val line = MaterialTheme.colorScheme.primary
    val mark = MaterialTheme.colorScheme.error
    val grid = MaterialTheme.colorScheme.outlineVariant
    val top = db.maxOrNull() ?: 0f
    val floor = top - 110f
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(160.dp)) {
        // 每 5 kHz 一条竖线
        var f = 5000f
        while (f < nyquist) {
            val x = size.width * f / nyquist
            drawLine(grid, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 1f)
            f += 5000f
        }
        val path = androidx.compose.ui.graphics.Path()
        db.forEachIndexed { i, v ->
            val x = size.width * i / (db.size - 1)
            val y = size.height * (1f - ((v - floor) / (top - floor)).coerceIn(0f, 1f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))
        if (cutoff > 0) {
            val x = size.width * cutoff / nyquist
            drawLine(mark, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 3f)
        }
    }
}

@Composable
private fun ImmersiveSeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1)
    val fraction = dragging ?: (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Column(Modifier.padding(horizontal = 24.dp)) {
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * duration).toLong()) }
                dragging = null
            },
            enabled = durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                formatDuration(if (dragging != null) (fraction * duration).toLong() else positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun SleepDialog(sleepAt: Long, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val left = if (sleepAt > 0) ((sleepAt - android.os.SystemClock.elapsedRealtime()) / 60_000).coerceAtLeast(0) else -1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("睡眠定时") },
        text = {
            Column {
                if (left >= 0) Text("还剩约 ${left + 1} 分钟", modifier = Modifier.padding(bottom = 8.dp))
                listOf(15, 30, 45, 60, 90).forEach { m ->
                    Text(
                        "$m 分钟后暂停",
                        modifier = Modifier.fillMaxWidth().clickable { onPick(m); onDismiss() }.padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        dismissButton = if (sleepAt > 0) ({ TextButton(onClick = { onPick(0); onDismiss() }) { Text("取消定时") } }) else null,
    )
}

@Composable
private fun SpeedDialog(speed: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("播放速度（不变调）") },
        text = {
            Column {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                    Text(
                        "${s}×" + if (s == speed) "  ✓" else "",
                        modifier = Modifier.fillMaxWidth().clickable { onPick(s); onDismiss() }.padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun OffsetDialog(offset: Long, onNudge: (Long) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("歌词时间校准") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        offset > 0 -> "歌词提前 ${offset / 1000.0} 秒"
                        offset < 0 -> "歌词延后 ${-offset / 1000.0} 秒"
                        else -> "未校准"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onNudge(-500) }) { Text("延后 0.5s") }
                    TextButton(onClick = { onNudge(500) }) { Text("提前 0.5s") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onNudge(-100) }) { Text("延后 0.1s") }
                    TextButton(onClick = { onNudge(100) }) { Text("提前 0.1s") }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "在歌词页长按正在唱的那句，可直接对齐",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } },
        dismissButton = { TextButton(onClick = onReset) { Text("重置") } },
    )
}
