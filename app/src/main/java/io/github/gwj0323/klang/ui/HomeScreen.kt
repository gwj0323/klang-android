package io.github.gwj0323.klang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.HomeState
import io.github.gwj0323.klang.Load
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import java.util.Calendar

/**
 * 首页信息流（参考 Melodia）：
 * 每日推荐聚焦卡 → 为你定制（私人 FM / 雷达）→ 最近播放 → 推荐歌单 → 排行榜 → 新歌速递 → 热门歌单。
 * 公共内容（排行榜、新歌、热门歌单）不登录也有，首页不会空。各块先显示缓存，加载中显示骨架占位。
 */
@Composable
fun HomeContent(
    home: HomeState,
    recent: List<Song>,
    neteaseLoggedIn: Boolean,
    qqLoggedIn: Boolean,
    biliLoggedIn: Boolean = false,
    contentPadding: PaddingValues,
    onPlay: (List<Song>, Int) -> Unit,
    onOpenSongs: (title: String, songs: List<Song>) -> Unit,
    onPersonalFm: () -> Unit,
    onOpenPlaylist: (CloudPlaylist) -> Unit,
    onLogin: (SongSource) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        // 顶部锚点：列表会按“第一个可见条目”保持位置，后加载出来的每日推荐会被插到它上方、屏幕外面。
        // 放一个始终存在的细条当第一个条目，新内容就总是出现在它下面
        item(key = "anchor", contentType = "anchor") { Spacer(Modifier.height(1.dp)) }

        if (!neteaseLoggedIn && !qqLoggedIn) {
            item(key = "login", contentType = "login") { LoginBanner(onLogin) }
        }

        // 每日推荐聚焦卡
        val daily = (home.neteaseDaily as? Load.Done)?.value.orEmpty()
        if (daily.isNotEmpty()) {
            item(key = "daily", contentType = "daily") {
                DailySpotlight(daily, onOpen = { onOpenSongs("每日推荐", daily) }, onPlay = { onPlay(daily, 0) })
            }
        } else if (neteaseLoggedIn && home.neteaseDaily == Load.Loading) {
            // 和卡片同样大小的占位，加载完原地替换，下面的内容不会往下跳
            item(key = "daily", contentType = "skel") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .height(168.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
        }

        // 为你定制
        val radar = (home.qqRadar as? Load.Done)?.value.orEmpty()
        if (neteaseLoggedIn || radar.isNotEmpty()) {
            item(key = "foryou", contentType = "foryou") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (neteaseLoggedIn) {
                        QuickTile("私人 FM", "根据口味推荐", Icons.Default.Radio, Modifier.weight(1f), onPersonalFm)
                    }
                    if (radar.isNotEmpty()) {
                        QuickTile("雷达推荐", "QQ 音乐 · ${radar.size} 首", Icons.Default.Radar, Modifier.weight(1f)) {
                            onOpenSongs("雷达推荐", radar)
                        }
                    }
                }
            }
        }

        // 最近播放
        if (recent.isNotEmpty()) {
            item(key = "recent-title", contentType = "title") { SectionTitle("最近播放", action = "全部播放" to { onPlay(recent, 0) }) }
            item(key = "recent", contentType = "row") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // 键都带上序号：接口偶尔返回重复条目，重复键会让整个首页崩溃
                    itemsIndexed(recent.take(20), key = { i, s -> "$i:${s.key}" }) { i, s ->
                        Column(Modifier.width(112.dp).bouncyClick(pressedScale = 0.95f) { onPlay(recent, i) }) {
                            SongArtwork(s, RoundedCornerShape(12.dp), Modifier.size(112.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        playlistShelf("rec", "推荐歌单", home.recommendPlaylists, onOpenPlaylist)

        // 排行榜
        when (val r = home.toplists) {
            is Load.Done -> if (r.value.isNotEmpty()) {
                item(key = "top-title", contentType = "title") { SectionTitle("排行榜") }
                item(key = "top", contentType = "row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(r.value, key = { i, p -> "$i:${p.id}" }) { _, p -> ChartCard(p) { onOpenPlaylist(p) } }
                    }
                }
            }
            Load.Loading -> {
                item(key = "top-title", contentType = "title") { SectionTitle("排行榜") }
                item(key = "top-skel", contentType = "skel") { SkeletonRow(width = 300, height = 112) }
            }
            else -> Unit
        }

        // 新歌速递：三行横向翻页的网格（Apple Music 式）
        when (val r = home.newSongs) {
            is Load.Done -> if (r.value.isNotEmpty()) {
                val songs = r.value
                item(key = "new-title", contentType = "title") { SectionTitle("新歌速递", action = "全部播放" to { onPlay(songs, 0) }) }
                item(key = "new", contentType = "grid") {
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().height(192.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        gridItemsIndexed(songs, key = { i, s -> "$i:${s.key}" }) { i, s -> CompactSongCell(s) { onPlay(songs, i) } }
                    }
                }
            }
            Load.Loading -> {
                item(key = "new-title", contentType = "title") { SectionTitle("新歌速递") }
                item(key = "new-skel", contentType = "skel") { SkeletonRow(width = 300, height = 180) }
            }
            else -> Unit
        }

        // B 站音乐区热门（翻唱、现场、原创），同样三行横向网格
        when (val r = home.biliHot) {
            is Load.Done -> if (r.value.isNotEmpty()) {
                val songs = r.value
                item(key = "bili-title", contentType = "title") { SectionTitle("B站音乐热门", action = "全部播放" to { onPlay(songs, 0) }) }
                item(key = "bili", contentType = "grid") {
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().height(192.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        gridItemsIndexed(songs, key = { i, s -> "$i:${s.key}" }) { i, s -> CompactSongCell(s) { onPlay(songs, i) } }
                    }
                }
            }
            Load.Loading -> {
                item(key = "bili-title", contentType = "title") { SectionTitle("B站音乐热门") }
                item(key = "bili-skel", contentType = "skel") { SkeletonRow(width = 300, height = 180) }
            }
            else -> Unit
        }

        // 登录 B 站后：收藏夹和稍后再看
        if (biliLoggedIn) playlistShelf("bili-fav", "B站收藏夹", home.biliPlaylists, onOpenPlaylist)

        playlistShelf("hot", "热门歌单", home.hotPlaylists, onOpenPlaylist)

        item(key = "end") { Spacer(Modifier.height(12.dp)) }
    }
}

/** 一排歌单卡片；加载中显示骨架。 */
private fun androidx.compose.foundation.lazy.LazyListScope.playlistShelf(
    key: String,
    title: String,
    load: Load<List<CloudPlaylist>>,
    onOpen: (CloudPlaylist) -> Unit,
) {
    when (load) {
        is Load.Done -> if (load.value.isNotEmpty()) {
            item(key = "$key-title", contentType = "title") { SectionTitle(title) }
            item(key = key, contentType = "row") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(load.value, key = { i, p -> "$i:${p.id}" }) { _, p -> PlaylistCard(p) { onOpen(p) } }
                }
            }
        }
        Load.Loading -> {
            item(key = "$key-title", contentType = "title") { SectionTitle(title) }
            item(key = "$key-skel", contentType = "skel") { SkeletonRow(width = 140, height = 186) }
        }
        else -> Unit
    }
}

@Composable
private fun LoginBanner(onLogin: (SongSource) -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text("登录后查看每日推荐", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onLogin(SongSource.NETEASE) }) { Text("网易云音乐") }
                FilledTonalButton(onClick = { onLogin(SongSource.QQ) }) { Text("QQ 音乐") }
            }
        }
    }
}

/** 每日推荐聚焦卡：首曲封面铺底压暗，日期、曲目串、播放按钮。 */
@Composable
private fun DailySpotlight(songs: List<Song>, onOpen: () -> Unit, onPlay: () -> Unit) {
    val day = remember { Calendar.getInstance() }
    val line = remember(songs) {
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) { append("${songs.size} 首") }
            songs.take(8).forEach { append(" · "); append(it.title) }
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(168.dp)
            .bouncyClick(pressedScale = 0.97f, onClick = onOpen)
            .clip(RoundedCornerShape(22.dp)),
    ) {
        SongArtwork(songs.first(), RoundedCornerShape(0.dp), Modifier.fillMaxSize(), large = true)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.78f)))))
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text(
                "${day.get(Calendar.MONTH) + 1}月${day.get(Calendar.DAY_OF_MONTH)}日",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelLarge,
            )
            Text("每日推荐", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    line,
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.size(48.dp).bouncyClick(onClick = onPlay).clip(CircleShape).background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.PlayArrow, "播放每日推荐", tint = Color.Black, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

/** 私人 FM / 雷达入口：和排行榜卡同一种底色，只有图标用强调色。 */
@Composable
private fun QuickTile(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .height(64.dp)
            .bouncyClick(pressedScale = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = scheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaylistCard(p: CloudPlaylist, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).bouncyClick(pressedScale = 0.95f, onClick = onClick)) {
        Box {
            RemoteArtwork(p.coverUrl, RoundedCornerShape(14.dp), Modifier.fillMaxWidth().aspectRatio(1f))
            if (p.subtitle.isNotEmpty()) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Text(p.subtitle.removeSuffix("次播放"), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
    }
}

/** 排行榜卡：封面 + 榜名 + 前三首。 */
@Composable
private fun ChartCard(p: CloudPlaylist, onClick: () -> Unit) {
    Row(
        Modifier
            .width(300.dp)
            .height(112.dp)
            .bouncyClick(pressedScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteArtwork(p.coverUrl, RoundedCornerShape(12.dp), Modifier.size(96.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(4.dp))
            p.subtitle.lines().take(3).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 网格里的紧凑歌曲行（新歌速递）。 */
@Composable
private fun CompactSongCell(s: Song, onClick: () -> Unit) {
    Row(
        Modifier.width(300.dp).height(64.dp).bouncyClick(pressedScale = 0.97f, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArtwork(s, RoundedCornerShape(10.dp), Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 骨架占位：加载中用灰色块代替转圈，页面不会跳。 */
@Composable
private fun SkeletonRow(width: Int, height: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) {
            Box(Modifier.size(width.dp, height.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
        }
    }
}

/** 列表中的一行歌单（我的歌单等）。 */
@Composable
fun PlaylistRow(p: CloudPlaylist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().bouncyClick(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            RemoteArtwork(p.coverUrl, RoundedCornerShape(12.dp), Modifier.size(56.dp))
            if (p.isLiked) Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (p.source) {
                    SongSource.QQ -> "QQ 音乐"
                    SongSource.BILIBILI -> "B站"
                    else -> "网易云"
                } + " · ${p.trackCount} 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SectionTitle(title: String, action: Pair<String, () -> Unit>? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 8.dp).height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        action?.let { (label, onClick) -> TextButton(onClick = onClick) { Text(label) } }
    }
}

@Composable
fun EmptyHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..10 -> "早上好"
    in 11..13 -> "中午好"
    in 14..17 -> "下午好"
    else -> "晚上好"
}
