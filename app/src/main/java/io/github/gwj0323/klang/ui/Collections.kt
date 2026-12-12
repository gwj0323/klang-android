package io.github.gwj0323.klang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.model.Song

/** 一组歌的详情页（歌手 / 专辑 / 文件夹 / 本地歌单）。 */
@Composable
fun SongCollectionContent(
    title: String,
    subtitle: String,
    songs: List<Song>,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
) {
    // 混着几个平台的歌（最近播放、本地歌单）才逐行标来源
    val mixed = androidx.compose.runtime.remember(songs) { songs.distinctBy { it.source }.size > 1 }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            CollectionHero(
                artwork = { SongArtwork(songs.firstOrNull(), RectangleShape, it, large = true) },
                title = title,
                subtitle = subtitle,
                songs = songs,
                onPlay = onPlay,
                onShuffle = onShuffle,
            )
        }
        if (songs.isEmpty()) item { EmptyHint("还没有歌曲") }
        itemsIndexed(songs, key = { i, s -> "$i:${s.key}" }) { i, s ->
            SongRow(s, s.key == currentMediaId, { onPlay(songs, i) }, actions, showSource = mixed)
        }
    }
}

/**
 * 详情页大封面的边长：约为屏幕宽度的 58%（太小显得空、和下面的宽按钮不成比例），
 * 同时不超过屏幕高度的 30%，保证歌曲列表仍从屏幕中部开始。
 */
@Composable
fun heroArtSize(): androidx.compose.ui.unit.Dp {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    return minOf(cfg.screenWidthDp * 0.58f, cfg.screenHeightDp * 0.30f).dp.coerceIn(160.dp, 280.dp)
}

/** 沉浸式详情页里，页头把“标题栏该有多实”（0 透明 → 1 实色）写到这里。 */
val LocalHeroProgress = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }

/** 换成大图：网易云 ?param=宽y高、QQ 音乐 R300x300 这类缩略图地址改成 800 像素。 */
fun hiResCover(url: String?): String? = url
    ?.replace(Regex("""\?param=\d+y\d+"""), "?param=800y800")
    ?.replace(Regex("""R\d{2,3}x\d{2,3}M"""), "R800x800M")

/**
 * 歌单 / 合集详情页的页头：封面铺满屏幕顶部（透明标题栏叠在上面），
 * 下半部分渐变到页面底色，标题、副标题和按钮叠在渐变上。
 */
@Composable
fun CollectionHero(
    artwork: @Composable (Modifier) -> Unit,
    title: String,
    subtitle: String,
    songs: List<Song>,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onDownloadAll: ((List<Song>) -> Unit)? = null,
) {
    val bg = MaterialTheme.colorScheme.background
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    // 正方形铺满宽度；很宽的屏幕上不超过屏高的 55%
    val height = minOf(cfg.screenWidthDp.toFloat(), cfg.screenHeightDp * 0.55f).dp
    val progress = LocalHeroProgress.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    val barBottom = statusTop + with(density) { 64.dp.toPx() }
    val fadeRange = with(density) { 120.dp.toPx() }
    // 页头被滚出列表（不再测量）时标题栏应为实色；但离开页面时页头还在顶部，就保持原值，
    // 免得下次进来先闪一帧实色标题栏
    val lastBottom = remember { floatArrayOf(Float.MAX_VALUE) }
    androidx.compose.runtime.DisposableEffect(progress) {
        onDispose { if (lastBottom[0] < barBottom + fadeRange * 2) progress?.floatValue = 1f }
    }

    androidx.compose.foundation.layout.Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .onGloballyPositioned { c ->
                // 页头底边离标题栏还有 120dp 时开始变实，碰到标题栏时完全实色
                val bottom = c.positionInRoot().y + c.size.height
                lastBottom[0] = bottom
                progress?.floatValue = ((barBottom + fadeRange - bottom) / fadeRange).coerceIn(0f, 1f)
            },
    ) {
        artwork(Modifier.fillMaxSize())
        // 顶部淡淡一层底色，状态栏图标和返回键在亮封面上也看得清
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth().height(130.dp).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(bg.copy(alpha = 0.55f), bg.copy(alpha = 0f))),
            ),
        )
        // 下半部分渐变到页面底色，与歌曲列表无缝衔接
        androidx.compose.foundation.layout.Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.62f).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to bg.copy(alpha = 0f),
                    0.45f to bg.copy(alpha = 0.78f),
                    1f to bg,
                ),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(14.dp))
            CollectionButtons(songs, onPlay, onShuffle, onDownloadAll)
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** 播放 / 随机播放两个等宽大按钮，可选一个下载按钮。 */
@Composable
fun CollectionButtons(
    songs: List<Song>,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onDownloadAll: ((List<Song>) -> Unit)? = null,
) {
    val haptic = rememberHaptics()
    val playable = songs.filterNot { it.unavailable }
    val enabled = playable.isNotEmpty()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { haptic(HapticKind.Tap); onPlay(playable, 0) },
            enabled = enabled,
            modifier = Modifier.weight(1f).height(48.dp),
        ) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("播放")
        }
        FilledTonalButton(
            onClick = { haptic(HapticKind.Tap); onShuffle(playable) },
            enabled = enabled,
            modifier = Modifier.weight(1f).height(48.dp),
        ) {
            Icon(Icons.Default.Shuffle, null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("随机播放")
        }
        if (onDownloadAll != null) {
            FilledTonalIconButton(onClick = { onDownloadAll(playable) }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Download, "全部下载", Modifier.size(20.dp))
            }
        }
    }
}
