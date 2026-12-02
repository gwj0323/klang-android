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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.gwj0323.klang.HomeState
import io.github.gwj0323.klang.Load
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import java.util.Calendar

/**
 * 首页：推荐入口（每日推荐 / 私人 FM / 雷达推荐，点进去是独立的列表页，不在首页重复列一遍）、
 * 推荐歌单、最近播放。自己的歌单在“我的”里，这里不重复。
 */
@Composable
fun HomeContent(
    home: HomeState,
    recent: List<Song>,
    neteaseLoggedIn: Boolean,
    qqLoggedIn: Boolean,
    contentPadding: PaddingValues,
    onPlay: (List<Song>, Int) -> Unit,
    onOpenSongs: (title: String, songs: List<Song>) -> Unit,
    onPersonalFm: () -> Unit,
    onOpenPlaylist: (CloudPlaylist) -> Unit,
    onLogin: (SongSource) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (!neteaseLoggedIn && !qqLoggedIn) {
            item(key = "login") {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("登录云端账号", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "登录后可以使用每日推荐、私人 FM，并同步你的歌单。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { onLogin(SongSource.NETEASE) }) { Text("网易云音乐") }
                            FilledTonalButton(onClick = { onLogin(SongSource.QQ) }) { Text("QQ 音乐") }
                        }
                    }
                }
            }
        }

        // 推荐入口
        val cards = buildList {
            if (neteaseLoggedIn) {
                val daily = (home.neteaseDaily as? Load.Done)?.value.orEmpty()
                add(Feature("每日推荐", "${Calendar.getInstance().get(Calendar.DAY_OF_MONTH)} 日 · ${daily.size} 首", Icons.Default.Today, listOf(Color(0xFFE5484D), Color(0xFFB4235B))) {
                    if (daily.isNotEmpty()) onOpenSongs("每日推荐", daily)
                })
                add(Feature("私人 FM", "猜你喜欢", Icons.Default.Radio, listOf(Color(0xFF3E63DD), Color(0xFF5B3FD6)), onPersonalFm))
            }
            if (qqLoggedIn) {
                val radar = (home.qqRadar as? Load.Done)?.value.orEmpty()
                add(Feature("雷达推荐", "QQ 音乐 · ${radar.size} 首", Icons.Default.Radar, listOf(Color(0xFF12A594), Color(0xFF0D74CE))) {
                    if (radar.isNotEmpty()) onOpenSongs("雷达推荐", radar)
                })
            }
        }
        if (cards.isNotEmpty()) {
            item(key = "features") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(cards, key = { it.title }) { FeatureCard(it) }
                }
            }
        }

        // 推荐歌单
        when (val r = home.recommendPlaylists) {
            is Load.Done -> if (r.value.isNotEmpty()) {
                item(key = "rec-title") { SectionTitle("推荐歌单") }
                item(key = "rec") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(r.value, key = { it.id }) { p -> PlaylistCard(p) { onOpenPlaylist(p) } }
                    }
                }
            }
            Load.Loading -> {
                item(key = "rec-title") { SectionTitle("推荐歌单") }
                item(key = "rec-loading") { LoadingBox(Modifier.fillMaxWidth().height(180.dp)) }
            }
            else -> Unit
        }

        // 最近播放
        if (recent.isNotEmpty()) {
            item(key = "recent-title") { SectionTitle("最近播放", action = "全部播放" to { onPlay(recent, 0) }) }
            item(key = "recent") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(recent.take(20), key = { _, s -> s.key }) { i, s ->
                        Column(Modifier.width(120.dp).bouncyClick(pressedScale = 0.95f) { onPlay(recent, i) }) {
                            SongArtwork(s, RoundedCornerShape(14.dp), Modifier.size(120.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        item(key = "end") { Spacer(Modifier.height(8.dp)) }
    }
}

private data class Feature(val title: String, val subtitle: String, val icon: ImageVector, val colors: List<Color>, val onClick: () -> Unit)

@Composable
private fun FeatureCard(f: Feature) {
    Box(
        Modifier
            .size(width = 168.dp, height = 104.dp)
            .bouncyClick(pressedScale = 0.95f, onClick = f.onClick)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(f.colors))
            .padding(14.dp),
    ) {
        Icon(f.icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(26.dp))
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(f.title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(f.subtitle, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).size(26.dp))
    }
}

@Composable
private fun PlaylistCard(p: CloudPlaylist, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).bouncyClick(pressedScale = 0.95f, onClick = onClick)) {
        RemoteArtwork(p.coverUrl, RoundedCornerShape(16.dp), Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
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
                (if (p.source == SongSource.QQ) "QQ 音乐" else "网易云") + " · ${p.trackCount} 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SectionTitle(title: String, action: Pair<String, () -> Unit>? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 18.dp, bottom = 6.dp),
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
