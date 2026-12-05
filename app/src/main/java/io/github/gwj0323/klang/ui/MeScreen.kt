package io.github.gwj0323.klang.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.Load
import io.github.gwj0323.klang.cloud.bili.BiliAccount
import io.github.gwj0323.klang.cloud.netease.NeteaseAccount
import io.github.gwj0323.klang.cloud.qq.QQAccount
import io.github.gwj0323.klang.data.LocalPlaylist
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.SongSource

/**
 * “我的”：顶部渐变账号卡片，两张大入口（我喜欢 / 最近播放），
 * 下面是 iOS 风格的分组列表（资料库、我的歌单）。设置收在右上角的齿轮里。
 */
@Composable
fun MeContent(
    neteaseAccount: NeteaseAccount?,
    qqAccount: QQAccount?,
    neteasePlaylists: Load<List<CloudPlaylist>>,
    qqPlaylists: Load<List<CloudPlaylist>>,
    biliAccount: BiliAccount? = null,
    biliPlaylists: Load<List<CloudPlaylist>> = Load.Idle,
    localPlaylists: List<LocalPlaylist>,
    contentPadding: PaddingValues,
    onLogin: (SongSource) -> Unit,
    onOpenCloudPlaylist: (CloudPlaylist) -> Unit,
    onOpenLocalPlaylist: (LocalPlaylist) -> Unit,
    onRecent: () -> Unit,
    onLocalMusic: () -> Unit,
    onPlaylists: () -> Unit,
    onStats: () -> Unit,
    onEffects: () -> Unit,
    downloadCount: Int = 0,
    onDownloads: () -> Unit = {},
) {
    val cloudLists = (neteasePlaylists as? Load.Done)?.value.orEmpty() + (qqPlaylists as? Load.Done)?.value.orEmpty() +
        (biliPlaylists as? Load.Done)?.value.orEmpty()
    val likedCloud = cloudLists.firstOrNull { it.isLiked && it.source == SongSource.NETEASE } ?: cloudLists.firstOrNull { it.isLiked }
    val favorites = localPlaylists.firstOrNull { it.isFavorites }
    val playlistCount = cloudLists.size + localPlaylists.size

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item { ProfileHeader(neteaseAccount, qqAccount, biliAccount, onLogin) }

        item {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroTile(
                    title = "我喜欢",
                    subtitle = likedCloud?.let { "${it.trackCount} 首" } ?: favorites?.let { "${it.songs.size} 首" } ?: "收藏的歌曲",
                    icon = Icons.Default.Favorite,
                    colors = listOf(Color(0xFFE5484D), Color(0xFFF2709C)),
                    modifier = Modifier.weight(1f),
                ) { if (likedCloud != null) onOpenCloudPlaylist(likedCloud) else favorites?.let(onOpenLocalPlaylist) }
                HeroTile(
                    title = "最近播放",
                    subtitle = "接着听",
                    icon = Icons.Default.History,
                    colors = listOf(Color(0xFF3E63DD), Color(0xFF5EB1EF)),
                    modifier = Modifier.weight(1f),
                    onClick = onRecent,
                )
            }
        }

        item { GroupHeader("资料库") }
        // 歌单统一放在曲库的“歌单”页，这里只留入口
        item { GroupRow(0, 6, "本地音乐", icon = Icons.Outlined.LibraryMusic, iconColor = Color(0xFF30A46C), chevron = true, onClick = onLocalMusic) }
        item {
            GroupRow(
                1, 6, "歌单", icon = Icons.AutoMirrored.Outlined.QueueMusic, iconColor = Color(0xFFE5484D),
                value = playlistCount.takeIf { it > 0 }?.let { "$it 个" }, chevron = true, onClick = onPlaylists,
            )
        }
        item {
            GroupRow(
                2, 6, "本地收藏", icon = Icons.Outlined.FavoriteBorder, iconColor = Color(0xFFF76B15),
                value = favorites?.songs?.size?.let { "$it 首" }, chevron = true,
            ) { favorites?.let(onOpenLocalPlaylist) }
        }
        item {
            GroupRow(
                3, 6, "下载管理", icon = Icons.Outlined.Download, iconColor = Color(0xFF12A594),
                value = downloadCount.takeIf { it > 0 }?.let { "$it 首" }, chevron = true, onClick = onDownloads,
            )
        }
        item { GroupRow(4, 6, "听歌统计", icon = Icons.Outlined.Insights, iconColor = Color(0xFF8E4EC6), chevron = true, onClick = onStats) }
        item { GroupRow(5, 6, "音效与均衡器", icon = Icons.Outlined.Equalizer, iconColor = Color(0xFF0090FF), chevron = true, onClick = onEffects) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HeroTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    colors: List<Color>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .height(104.dp)
            .bouncyClick(pressedScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(colors))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Column {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

@Composable
private fun ProfileHeader(ne: NeteaseAccount?, qq: QQAccount?, bili: BiliAccount?, onLogin: (SongSource) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            // 和上面的“我的”大标题拉开一点距离
            .padding(start = 16.dp, end = 16.dp, top = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer)))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RemoteArtwork(ne?.avatarUrl ?: bili?.avatarUrl, CircleShape, Modifier.size(64.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ne?.nickname ?: qq?.nickname ?: bili?.nickname ?: "未登录",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (ne == null && qq == null && bili == null) "登录后同步歌单" else "已连接的音乐平台",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.75f),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ServicePill("网易云", connected = ne != null, Modifier.weight(1f)) { onLogin(SongSource.NETEASE) }
            ServicePill("QQ 音乐", connected = qq != null, Modifier.weight(1f)) { onLogin(SongSource.QQ) }
            ServicePill("B站", connected = bili != null, Modifier.weight(1f)) { onLogin(SongSource.BILIBILI) }
        }
    }
}

/** 平台状态胶囊：已登录显示对勾，未登录点一下去登录。 */
@Composable
private fun ServicePill(name: String, connected: Boolean, modifier: Modifier, onLogin: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .height(40.dp)
            .bouncyClick(enabled = !connected, pressedScale = 0.95f, onClick = onLogin)
            .clip(RoundedCornerShape(50))
            .background(if (connected) scheme.surface.copy(alpha = 0.55f) else scheme.primary)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (connected) {
            Icon(Icons.Default.CheckCircle, null, tint = scheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Box {
            Text(
                if (connected) name else "登录$name",
                style = MaterialTheme.typography.labelLarge,
                color = if (connected) scheme.onSurface else scheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
