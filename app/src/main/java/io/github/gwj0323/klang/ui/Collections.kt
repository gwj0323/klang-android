package io.github.gwj0323.klang.ui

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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            CollectionHero(
                artwork = { SongArtwork(songs.firstOrNull(), RoundedCornerShape(18.dp), it, large = true) },
                title = title,
                subtitle = subtitle,
                songs = songs,
                onPlay = onPlay,
                onShuffle = onShuffle,
            )
        }
        if (songs.isEmpty()) item { EmptyHint("还没有歌曲") }
        itemsIndexed(songs, key = { i, s -> "$i:${s.key}" }) { i, s ->
            SongRow(s, s.key == currentMediaId, { onPlay(songs, i) }, actions)
        }
    }
}

/**
 * 详情页大封面的边长：让封面 + 标题 + 按钮这一块大约占到屏幕上部 2/5，
 * 歌曲列表从屏幕中间附近开始，单手好点。按屏幕高度换算，限制在 128–220dp。
 */
@Composable
fun heroArtSize(): androidx.compose.ui.unit.Dp {
    val h = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    return (h * 0.42f - 64 - 24 - 150).dp.coerceIn(128.dp, 220.dp)
}

/** 歌单 / 合集详情页的页头：居中大封面、标题、副标题，下面一排宽按钮。 */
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
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 4.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        artwork(Modifier.size(heroArtSize()))
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(16.dp))
        CollectionButtons(songs, onPlay, onShuffle, onDownloadAll)
    }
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
