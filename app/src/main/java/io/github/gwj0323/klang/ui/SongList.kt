package io.github.gwj0323.klang.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radio
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.R
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource

/** 列表里对一首歌能做的事。 */
data class SongActions(
    val onPlayNext: (Song) -> Unit,
    val onAddToQueue: (Song) -> Unit,
    val onAddToPlaylist: (Song) -> Unit,
    val isFavorite: (Song) -> Boolean,
    val onToggleFavorite: (Song) -> Unit,
    /** 在歌单详情里：从这个歌单移除。 */
    val onRemove: ((Song) -> Unit)? = null,
    val removeLabel: String = "从歌单移除",
    /** 云端歌曲：查看歌手 / 专辑、相似歌曲电台、下载。 */
    val onArtist: ((Song) -> Unit)? = null,
    val onAlbum: ((Song) -> Unit)? = null,
    val onRadio: ((Song) -> Unit)? = null,
    val onDownload: ((Song) -> Unit)? = null,
    val isDownloaded: (Song) -> Boolean = { false },
)

@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    actions: SongActions?,
    index: Int? = null,
    /** 整个列表都来自同一平台时不用每行重复标平台名。 */
    showSource: Boolean = true,
) {
    val unknownArtist = stringResource(R.string.unknown_artist)
    var menu by remember { mutableStateOf(false) }
    val haptic = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = if (actions != null) ({
                haptic(HapticKind.LongPress)
                menu = true
            }) else null)
            // 没版权的歌整行变淡（仍可长按查看操作）
            .alpha(if (song.unavailable) 0.4f else 1f)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        SongArtwork(song, RoundedCornerShape(8.dp), Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (actions?.isDownloaded?.invoke(song) == true) {
                    Icon(Icons.Default.DownloadDone, "已下载", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 4.dp).size(14.dp))
                }
                if (showSource) SourceBadge(song.source)
                if (song.vip) TagBadge("VIP", Color(0xFFE0A100))
                if (song.unavailable) TagBadge("无版权", MaterialTheme.colorScheme.error)
                Text(
                    text = listOf(song.artist.ifEmpty { unknownArtist }, song.album).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isCurrent) {
            Icon(Icons.Default.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        } else if (song.durationMs > 0) {
            Text(
                text = formatDuration(song.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (actions != null) {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
    if (menu && actions != null) SongActionSheet(song, actions) { menu = false }
}

/** 一首歌的操作面板（长按歌曲或点“更多”时从底部弹出）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionSheet(song: Song, actions: SongActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SongArtwork(song, RoundedCornerShape(10.dp), Modifier.size(56.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(song.artist.ifEmpty { "未知歌手" }, song.album).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 4.dp))
        @Composable
        fun item(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, action: () -> Unit) {
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { Icon(icon, null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    action()
                },
            )
        }
        if (!song.unavailable) {
            item(Icons.Default.QueuePlayNext, stringResource(R.string.play_next)) { actions.onPlayNext(song) }
            item(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.add_to_queue)) { actions.onAddToQueue(song) }
        }
        item(Icons.AutoMirrored.Filled.PlaylistAdd, "添加到歌单") { actions.onAddToPlaylist(song) }
        val fav = actions.isFavorite(song)
        item(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (fav) "取消收藏" else "收藏") { actions.onToggleFavorite(song) }
        if (!song.isLocal) {
            actions.onRadio?.let { f -> item(Icons.Default.Radio, "相似歌曲电台") { f(song) } }
            if (!song.unavailable) actions.onDownload?.let { f ->
                if (actions.isDownloaded(song)) item(Icons.Default.DownloadDone, "已下载") {}
                else item(Icons.Default.Download, "下载") { f(song) }
            }
            if (song.source == SongSource.BILIBILI) {
                // B 站：歌手名是从标题里认出来的，点进去其实是投稿的 UP 主；“专辑”是这个视频的全部分 P
                actions.onArtist?.let { f -> item(Icons.Default.Person, "UP 主主页") { f(song) } }
                if (song.cloudAlbumId != null) actions.onAlbum?.let { f -> item(Icons.Default.Album, "这个视频的全部分 P") { f(song) } }
            } else {
                if (song.artist.isNotBlank()) actions.onArtist?.let { f -> item(Icons.Default.Person, "歌手：${song.artist}") { f(song) } }
                if (song.cloudAlbumId != null && song.album.isNotBlank()) actions.onAlbum?.let { f -> item(Icons.Default.Album, "专辑：${song.album}") { f(song) } }
            }
        }
        actions.onRemove?.let { remove -> item(Icons.Default.Delete, actions.removeLabel) { remove(song) } }
        Spacer(Modifier.height(24.dp))
    }
}

/** 小标签（VIP / 无版权）。 */
@Composable
fun TagBadge(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .padding(end = 6.dp)
            .border(0.8.dp, color.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = 3.dp),
    )
}

/** 云端歌曲名前的小标记。 */
@Composable
fun SourceBadge(source: SongSource) {
    val label = when (source) {
        SongSource.NETEASE -> "网易云"
        SongSource.QQ -> "QQ"
        SongSource.BILIBILI -> "B站"
        SongSource.LOCAL -> return
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(end = 6.dp),
    )
}

@Composable
fun CenterMessage(
    modifier: Modifier,
    title: String,
    body: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (!body.isNullOrEmpty()) {
            Spacer(Modifier.size(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.size(20.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}
