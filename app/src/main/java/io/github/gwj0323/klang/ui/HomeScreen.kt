package io.github.gwj0323.klang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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

@Composable
fun HomeContent(
    home: HomeState,
    neteaseLoggedIn: Boolean,
    qqLoggedIn: Boolean,
    contentPadding: PaddingValues,
    onPlay: (List<Song>, Int) -> Unit,
    onPersonalFm: () -> Unit,
    onOpenPlaylist: (CloudPlaylist) -> Unit,
    onLogin: (SongSource) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Text(
                text = greeting(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            )
        }

        if (!neteaseLoggedIn && !qqLoggedIn) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("登录云端账号", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "登录网易云音乐或 QQ 音乐后，这里会显示每日推荐、私人 FM 和你的歌单。本地音乐在“曲库”里。",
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

        if (neteaseLoggedIn) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val daily = (home.neteaseDaily as? Load.Done)?.value.orEmpty()
                    FeatureCard(
                        title = "每日推荐",
                        subtitle = Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString() + " 日",
                        icon = Icons.Default.Today,
                        colors = listOf(Color(0xFFE5484D), Color(0xFFB4235B)),
                        modifier = Modifier.weight(1f),
                        onClick = { if (daily.isNotEmpty()) onPlay(daily, 0) },
                    )
                    FeatureCard(
                        title = "私人 FM",
                        subtitle = "猜你喜欢",
                        icon = Icons.Default.Radio,
                        colors = listOf(Color(0xFF3E63DD), Color(0xFF5B3FD6)),
                        modifier = Modifier.weight(1f),
                        onClick = onPersonalFm,
                    )
                }
            }
            songShelf("网易云 · 每日推荐", home.neteaseDaily, onPlay)
            playlistShelf("网易云 · 我的歌单", home.neteasePlaylists, onOpenPlaylist)
        }

        if (qqLoggedIn) {
            songShelf("QQ 音乐 · 雷达推荐", home.qqRadar, onPlay)
            playlistShelf("QQ 音乐 · 我的歌单", home.qqPlaylists, onOpenPlaylist)
        } else if (neteaseLoggedIn) {
            item {
                TextButton(onClick = { onLogin(SongSource.QQ) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text("登录 QQ 音乐")
                }
            }
        }
        if (qqLoggedIn && !neteaseLoggedIn) {
            item {
                TextButton(onClick = { onLogin(SongSource.NETEASE) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text("登录网易云音乐")
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.songShelf(
    title: String,
    load: Load<List<Song>>,
    onPlay: (List<Song>, Int) -> Unit,
) {
    item { SectionTitle(title, action = (load as? Load.Done)?.value?.takeIf { it.isNotEmpty() }?.let { list -> "播放全部" to { onPlay(list, 0) } }) }
    item {
        when (load) {
            is Load.Done -> if (load.value.isEmpty()) EmptyHint("暂无内容") else LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(load.value.take(30).size) { i ->
                    val s = load.value[i]
                    Column(Modifier.width(120.dp).clickable { onPlay(load.value, i) }) {
                        SongArtwork(s, RoundedCornerShape(12.dp), Modifier.size(120.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            is Load.Failed -> EmptyHint("加载失败：${load.message}")
            else -> LoadingBox(Modifier.fillMaxWidth().height(160.dp))
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.playlistShelf(
    title: String,
    load: Load<List<CloudPlaylist>>,
    onOpen: (CloudPlaylist) -> Unit,
) {
    item { SectionTitle(title) }
    when (load) {
        is Load.Done -> if (load.value.isEmpty()) item { EmptyHint("还没有歌单") } else items(load.value, key = { "${it.source.key}:${it.id}" }) { p ->
            PlaylistRow(p) { onOpen(p) }
        }
        is Load.Failed -> item { EmptyHint("加载失败：${load.message}") }
        else -> item { LoadingBox(Modifier.fillMaxWidth().height(120.dp)) }
    }
}

@Composable
fun PlaylistRow(p: CloudPlaylist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            RemoteArtwork(p.coverUrl, RoundedCornerShape(10.dp), Modifier.size(56.dp))
            if (p.isLiked) {
                Icon(
                    Icons.Default.Favorite, null, tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${p.trackCount} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    colors: List<Color>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.aspectRatio(1.6f).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(colors)).padding(14.dp),
        ) {
            Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(28.dp))
            Column(Modifier.align(Alignment.BottomStart)) {
                Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).size(28.dp))
        }
    }
}

@Composable
fun SectionTitle(title: String, action: Pair<String, () -> Unit>? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..10 -> "早上好"
    in 11..13 -> "中午好"
    in 14..17 -> "下午好"
    else -> "晚上好"
}
