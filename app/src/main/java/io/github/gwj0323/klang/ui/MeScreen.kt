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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.graphics.Color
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
 * “我的”：顶部账号卡片，两张带封面的入口（我喜欢 / 最近播放），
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
    recent: List<io.github.gwj0323.klang.model.Song>,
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
    onSettings: () -> Unit = {},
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
                CoverTile(
                    title = "我喜欢",
                    subtitle = likedCloud?.let { "${it.trackCount} 首" } ?: favorites?.let { "${it.songs.size} 首" } ?: "收藏的歌曲",
                    modifier = Modifier.weight(1f),
                    cover = { m ->
                        if (likedCloud?.coverUrl.isNullOrEmpty()) SongArtwork(favorites?.songs?.firstOrNull(), CoverTileShape, m)
                        else RemoteArtwork(likedCloud?.coverUrl, CoverTileShape, m)
                    },
                ) { if (likedCloud != null) onOpenCloudPlaylist(likedCloud) else favorites?.let(onOpenLocalPlaylist) }
                CoverTile(
                    title = "最近播放",
                    subtitle = recent.firstOrNull()?.title ?: "还没有记录",
                    modifier = Modifier.weight(1f),
                    cover = { m -> SongArtwork(recent.firstOrNull(), CoverTileShape, m) },
                    onClick = onRecent,
                )
            }
        }

        // 我的音乐：歌和歌单在哪儿（歌单统一放在曲库的“歌单”页，这里只留入口）
        item { GroupHeader("我的音乐") }
        item {
            GroupRow(
                0, 4, "歌单", icon = Icons.AutoMirrored.Outlined.QueueMusic, iconColor = Color(0xFFE5484D),
                value = playlistCount.takeIf { it > 0 }?.let { "$it 个" }, chevron = true, onClick = onPlaylists,
            )
        }
        item { GroupRow(1, 4, "本地音乐", icon = Icons.Outlined.LibraryMusic, iconColor = Color(0xFF30A46C), chevron = true, onClick = onLocalMusic) }
        item {
            GroupRow(
                2, 4, "本地收藏", icon = Icons.Outlined.FavoriteBorder, iconColor = Color(0xFFF76B15),
                value = favorites?.songs?.size?.takeIf { it > 0 }?.let { "$it 首" }, chevron = true,
            ) { favorites?.let(onOpenLocalPlaylist) }
        }
        item {
            GroupRow(
                3, 4, "下载管理", icon = Icons.Outlined.Download, iconColor = Color(0xFF12A594),
                value = downloadCount.takeIf { it > 0 }?.let { "$it 首" }, chevron = true, onClick = onDownloads,
            )
        }

        // 聆听：怎么听、听了什么
        item { GroupHeader("聆听") }
        item { GroupRow(0, 2, "音效与均衡器", icon = Icons.Outlined.Equalizer, iconColor = Color(0xFF0090FF), chevron = true, onClick = onEffects) }
        item { GroupRow(1, 2, "听歌统计", icon = Icons.Outlined.Insights, iconColor = Color(0xFF8E4EC6), chevron = true, onClick = onStats) }

        item { GroupHeader("其他") }
        item { GroupRow(0, 1, "设置", icon = Icons.Outlined.Settings, iconColor = Color(0xFF3A3F4B), chevron = true, onClick = onSettings) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private val CoverTileShape = RoundedCornerShape(10.dp)

/** 大入口：左边是真实封面（喜欢歌单的封面 / 上次听的歌），右边名字和说明。 */
@Composable
private fun CoverTile(
    title: String,
    subtitle: String,
    modifier: Modifier,
    cover: @Composable (Modifier) -> Unit,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .bouncyClick(pressedScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainer)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover(Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProfileHeader(ne: NeteaseAccount?, qq: QQAccount?, bili: BiliAccount?, onLogin: (SongSource) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainer)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RemoteArtwork(ne?.avatarUrl ?: bili?.avatarUrl, CircleShape, Modifier.size(64.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ne?.nickname ?: qq?.nickname ?: bili?.nickname ?: "未登录",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(ne, qq, bili).size.let { n -> if (n == 0) "点下面的图标登录音乐平台" else "已连接 $n 个音乐平台" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ServiceIcon(SongSource.NETEASE, connected = ne != null) { onLogin(SongSource.NETEASE) }
            ServiceIcon(SongSource.QQ, connected = qq != null) { onLogin(SongSource.QQ) }
            ServiceIcon(SongSource.BILIBILI, connected = bili != null) { onLogin(SongSource.BILIBILI) }
        }
    }
}

/** 平台图标：已登录是平台色实心圆底 + 白色图形，带对勾角标；未登录是灰色带“+”，点一下去登录。 */
@Composable
private fun ServiceIcon(source: SongSource, connected: Boolean, onLogin: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = ServiceIcons.color(source)
    val name = ServiceIcons.name(source)
    Box(
        Modifier
            .size(48.dp)
            .bouncyClick(enabled = !connected, pressedScale = 0.9f, onClick = onLogin),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .align(Alignment.Center)
                .clip(CircleShape)
                .background(if (connected) tint else scheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                ServiceIcons.of(source)!!,
                if (connected) "$name 已登录" else "登录$name",
                tint = if (connected) Color.White else scheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
        // 角标：已登录是白底对勾（压在平台色圆底上更清楚），未登录是灰底加号
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(18.dp)
                .clip(CircleShape)
                .background(if (connected) Color.White else scheme.outline),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (connected) Icons.Default.Check else Icons.Default.Add,
                null,
                tint = if (connected) tint else Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}
