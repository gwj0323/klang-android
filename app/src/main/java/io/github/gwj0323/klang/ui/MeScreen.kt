package io.github.gwj0323.klang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.Load
import io.github.gwj0323.klang.cloud.netease.NeteaseAccount
import io.github.gwj0323.klang.cloud.qq.QQAccount
import io.github.gwj0323.klang.data.LocalPlaylist
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.SongSource

/**
 * “我的”：顶部账号卡片，下面一格格的常用入口（我喜欢 / 最近播放 / 本地音乐 / 本地歌单 / 统计 / 音效），
 * 再往下是全部歌单。设置收在右上角的齿轮里。
 */
@Composable
fun MeContent(
    neteaseAccount: NeteaseAccount?,
    qqAccount: QQAccount?,
    neteasePlaylists: Load<List<CloudPlaylist>>,
    qqPlaylists: Load<List<CloudPlaylist>>,
    localPlaylists: List<LocalPlaylist>,
    contentPadding: PaddingValues,
    onLogin: (SongSource) -> Unit,
    onOpenCloudPlaylist: (CloudPlaylist) -> Unit,
    onOpenLocalPlaylist: (LocalPlaylist) -> Unit,
    onRecent: () -> Unit,
    onLocalMusic: () -> Unit,
    onStats: () -> Unit,
    onEffects: () -> Unit,
) {
    val cloudLists = (neteasePlaylists as? Load.Done)?.value.orEmpty() + (qqPlaylists as? Load.Done)?.value.orEmpty()
    val likedCloud = cloudLists.firstOrNull { it.isLiked && it.source == SongSource.NETEASE } ?: cloudLists.firstOrNull { it.isLiked }
    val favorites = localPlaylists.firstOrNull { it.isFavorites }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item { ProfileCard(neteaseAccount, qqAccount, onLogin) }

        item {
            val tiles = listOf(
                Tile("我喜欢", Icons.Default.Favorite, Color(0xFFE5484D)) {
                    if (likedCloud != null) onOpenCloudPlaylist(likedCloud) else favorites?.let(onOpenLocalPlaylist)
                },
                Tile("最近播放", Icons.Default.History, Color(0xFF3E63DD), onRecent),
                Tile("本地音乐", Icons.Default.LibraryMusic, Color(0xFF30A46C), onLocalMusic),
                Tile("本地收藏", Icons.AutoMirrored.Filled.QueueMusic, Color(0xFFF76B15)) { favorites?.let(onOpenLocalPlaylist) },
                Tile("听歌统计", Icons.Default.BarChart, Color(0xFF8E4EC6), onStats),
                Tile("音效", Icons.Default.Equalizer, Color(0xFF0090FF), onEffects),
            )
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { TileCard(it, Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (cloudLists.isNotEmpty() || localPlaylists.any { !it.isFavorites }) {
            item { SectionTitle("我的歌单") }
        }
        items(cloudLists, key = { "c:${it.source.key}:${it.id}" }) { p -> PlaylistRow(p) { onOpenCloudPlaylist(p) } }
        items(localPlaylists.filterNot { it.isFavorites }, key = { "l:${it.id}" }) { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenLocalPlaylist(p) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SongArtwork(p.songs.firstOrNull(), RoundedCornerShape(10.dp), Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("本地歌单 · ${p.songs.size} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class Tile(val label: String, val icon: ImageVector, val color: Color, val onClick: () -> Unit)

@Composable
private fun TileCard(t: Tile, modifier: Modifier) {
    Card(modifier.clickable(onClick = t.onClick), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(t.color), contentAlignment = Alignment.Center) {
                Icon(t.icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(t.label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ProfileCard(ne: NeteaseAccount?, qq: QQAccount?, onLogin: (SongSource) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RemoteArtwork(ne?.avatarUrl, CircleShape, Modifier.size(64.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                ne?.nickname ?: qq?.nickname ?: "未登录",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(ne?.let { "网易云音乐" }, qq?.let { "QQ 音乐" }).joinToString(" · ").ifEmpty { "登录后同步歌单和推荐" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (ne == null || qq == null) {
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ne == null) FilledTonalButton(onClick = { onLogin(SongSource.NETEASE) }) { Text("登录网易云") }
            if (qq == null) FilledTonalButton(onClick = { onLogin(SongSource.QQ) }) { Text("登录 QQ 音乐") }
        }
    }
}
