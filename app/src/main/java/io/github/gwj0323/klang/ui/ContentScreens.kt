package io.github.gwj0323.klang.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gwj0323.klang.CloudViewModel
import io.github.gwj0323.klang.Load
import io.github.gwj0323.klang.SearchTab
import io.github.gwj0323.klang.data.DownloadState
import io.github.gwj0323.klang.data.DownloadedSong
import io.github.gwj0323.klang.model.Album
import io.github.gwj0323.klang.model.AlbumPage
import io.github.gwj0323.klang.model.Artist
import io.github.gwj0323.klang.model.ArtistPage
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource

private fun sourceName(s: SongSource) = when (s) {
    SongSource.NETEASE -> "网易云音乐"
    SongSource.QQ -> "QQ 音乐"
    SongSource.BILIBILI -> "哔哩哔哩"
    SongSource.LOCAL -> "本地"
}

/** 播放 / 随机 / 下载全部 三个按钮。 */
@Composable
private fun PlayButtons(songs: List<Song>, onPlay: (List<Song>, Int) -> Unit, onShuffle: (List<Song>) -> Unit, onDownloadAll: ((List<Song>) -> Unit)?) {
    val haptic = rememberHaptics()
    val playable = songs.filterNot { it.unavailable }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = {
            haptic(HapticKind.Tap)
            onPlay(playable, 0)
        }, enabled = playable.isNotEmpty()) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("播放")
        }
        FilledTonalButton(onClick = {
            haptic(HapticKind.Tap)
            onShuffle(playable)
        }, enabled = playable.isNotEmpty()) { Icon(Icons.Default.Shuffle, "随机播放", Modifier.size(18.dp)) }
        if (onDownloadAll != null) {
            FilledTonalButton(onClick = { onDownloadAll(playable) }, enabled = playable.isNotEmpty()) { Icon(Icons.Default.Download, "全部下载", Modifier.size(18.dp)) }
        }
    }
}

// ---------------- 歌手页 ----------------

@Composable
fun ArtistContent(
    name: String,
    load: Load<ArtistPage>?,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onDownloadAll: (List<Song>) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenSongs: (String, List<Song>) -> Unit,
    onRetry: () -> Unit,
) {
    when (load) {
        is Load.Done -> {
            val page = load.value
            val a = page.artist
            var expanded by rememberSaveable { mutableStateOf(false) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        RemoteArtwork(a.picUrl, CircleShape, Modifier.size(150.dp))
                        Spacer(Modifier.height(14.dp))
                        Text(a.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            listOfNotNull(
                                sourceName(a.source),
                                a.songCount.takeIf { it > 0 }?.let { "$it 首歌曲" },
                                a.albumCount.takeIf { it > 0 }?.let { "$it 张专辑" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (a.brief.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                a.brief,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.animateContentSize().clickable { expanded = !expanded },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        PlayButtons(page.hotSongs, onPlay, onShuffle, onDownloadAll)
                    }
                }
                if (page.hotSongs.isNotEmpty()) {
                    item {
                        SectionTitle("热门歌曲", if (page.hotSongs.size > 10) "全部 ${page.hotSongs.size} 首" to { onOpenSongs("${a.name} · 热门歌曲", page.hotSongs) } else null)
                    }
                    itemsIndexed(page.hotSongs.take(10), key = { i, s -> "hot$i:${s.key}" }) { i, s ->
                        SongRow(s, s.key == currentMediaId, { onPlay(page.hotSongs, i) }, actions, index = i + 1)
                    }
                }
                if (page.albums.isNotEmpty()) {
                    item { SectionTitle("专辑 · ${page.albums.size}") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(page.albums, key = { i, al -> "$i:${al.id}" }) { _, al -> AlbumCard(al) { onOpenAlbum(al) } }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
        is Load.Failed -> CenterMessage(Modifier.fillMaxSize().padding(contentPadding), "“$name”加载失败", load.message, "重试", onRetry)
        else -> LoadingBox(Modifier.fillMaxSize().padding(contentPadding))
    }
}

@Composable
private fun AlbumCard(al: Album, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).clickable(onClick = onClick)) {
        RemoteArtwork(al.coverUrl, RoundedCornerShape(12.dp), Modifier.size(140.dp))
        Spacer(Modifier.height(6.dp))
        Text(al.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (al.publishDate.isNotEmpty()) {
            Text(al.publishDate.take(4), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------- 专辑页 ----------------

@Composable
fun AlbumContent(
    name: String,
    load: Load<AlbumPage>?,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onDownloadAll: (List<Song>) -> Unit,
    onOpenArtist: (SongSource, String, String) -> Unit,
    onRetry: () -> Unit,
) {
    when (load) {
        is Load.Done -> {
            val al = load.value.album
            val songs = load.value.songs
            var expanded by rememberSaveable { mutableStateOf(false) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        RemoteArtwork(al.coverUrl, RoundedCornerShape(18.dp), Modifier.size(heroArtSize()))
                        Spacer(Modifier.height(16.dp))
                        Text(al.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            al.artist.ifEmpty { "未知歌手" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(enabled = al.artistId != null) { al.artistId?.let { onOpenArtist(al.source, it, al.artist) } },
                        )
                        Text(
                            listOfNotNull(sourceName(al.source), al.publishDate.ifEmpty { null }, "${songs.size} 首").joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (al.description.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                al.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.animateContentSize().clickable { expanded = !expanded },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        CollectionButtons(songs, onPlay, onShuffle, onDownloadAll)
                    }
                }
                itemsIndexed(songs, key = { i, s -> "$i:${s.key}" }) { i, s ->
                    SongRow(s, s.key == currentMediaId, { onPlay(songs, i) }, actions, index = i + 1)
                }
            }
        }
        is Load.Failed -> CenterMessage(Modifier.fillMaxSize().padding(contentPadding), "“$name”加载失败", load.message, "重试", onRetry)
        else -> LoadingBox(Modifier.fillMaxSize().padding(contentPadding))
    }
}

// ---------------- 搜索 ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchContent(
    cloud: CloudViewModel,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenPlaylist: (CloudPlaylist) -> Unit,
) {
    val query by cloud.searchQuery.collectAsStateWithLifecycle()
    val submitted by cloud.submitted.collectAsStateWithLifecycle()
    val source by cloud.searchSource.collectAsStateWithLifecycle()
    val tab by cloud.searchTab.collectAsStateWithLifecycle()
    val suggestions by cloud.suggestions.collectAsStateWithLifecycle()
    val hot by cloud.hotSearches.collectAsStateWithLifecycle()
    val history by cloud.searchHistory.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val submit: (String?) -> Unit = { kw ->
        focus.clearFocus()
        cloud.search(kw)
    }

    LaunchedEffect(Unit) { cloud.loadHot() }

    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        OutlinedTextField(
            value = query,
            onValueChange = cloud::setSearchQuery,
            placeholder = { Text("搜索歌曲、歌手、专辑、歌单") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = cloud::clearSearch) { Icon(Icons.Default.Close, "清空") }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(null) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SongSource.NETEASE to "网易云", SongSource.QQ to "QQ 音乐", SongSource.BILIBILI to "B站", SongSource.LOCAL to "本地").forEach { (s, label) ->
                FilterChip(selected = source == s, onClick = { cloud.setSearchSource(s) }, label = { Text(label) })
            }
        }
        val bottom = PaddingValues(bottom = contentPadding.calculateBottomPadding())
        when {
            // 正在输入：联想词
            suggestions.isNotEmpty() && query.trim() != submitted -> LazyColumn(Modifier.fillMaxSize(), contentPadding = bottom) {
                items(suggestions) { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { submit(s) }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(s, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            // 还没搜：历史 + 热搜
            submitted.isEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = bottom) {
                if (history.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("搜索历史", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = cloud::clearHistory) { Text("清空") }
                        }
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            history.forEach { h ->
                                AssistChip(onClick = { submit(h) }, label = { Text(h, maxLines = 1) }, leadingIcon = { Icon(Icons.Default.History, null, Modifier.size(16.dp)) })
                            }
                        }
                    }
                }
                if (source != SongSource.LOCAL) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("热门搜索", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            IconButton(onClick = { cloud.loadHot(force = true) }) { Icon(Icons.Default.Refresh, "刷新") }
                        }
                    }
                    when (val h = hot) {
                        is Load.Done -> itemsIndexed(h.value) { i, w ->
                            Row(
                                Modifier.fillMaxWidth().clickable { submit(w) }.padding(horizontal = 20.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${i + 1}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (i < 3) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(32.dp),
                                )
                                Text(w, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (i < 3) Icon(Icons.AutoMirrored.Filled.TrendingUp, null, tint = Color(0xFFFF3B30), modifier = Modifier.size(18.dp))
                            }
                        }
                        is Load.Failed -> item { CenterMessage(Modifier.fillMaxWidth(), "热搜加载失败", h.message, "重试") { cloud.loadHot(force = true) } }
                        else -> item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
                    }
                }
            }
            else -> Column(Modifier.fillMaxSize()) {
                if (source != SongSource.LOCAL) {
                    // B 站只有“视频”和“UP 主”两类
                    val bili = source == SongSource.BILIBILI
                    val tabs = if (bili) listOf(SearchTab.Songs, SearchTab.Artists) else SearchTab.entries
                    SecondaryTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0), containerColor = Color.Transparent) {
                        tabs.forEach { t ->
                            val label = when {
                                bili && t == SearchTab.Songs -> "视频"
                                bili && t == SearchTab.Artists -> "UP 主"
                                else -> t.label
                            }
                            Tab(selected = tab == t, onClick = { cloud.setSearchTab(t) }, text = { Text(label) })
                        }
                    }
                }
                when (tab) {
                    SearchTab.Songs -> {
                        val r by cloud.searchResults.collectAsStateWithLifecycle()
                        ResultList(r, "没有找到相关歌曲", cloud::retrySearch, bottom) { list ->
                            // 键带上序号：接口分页偶尔返回重复的歌，重复键会直接让列表崩溃
                            itemsIndexed(list, key = { i, s -> "$i:${s.key}" }) { i, s -> SongRow(s, s.key == currentMediaId, { onPlay(list, i) }, actions) }
                        }
                    }
                    SearchTab.Artists -> {
                        val r by cloud.artistResults.collectAsStateWithLifecycle()
                        ResultList(r, "没有找到相关歌手", cloud::retrySearch, bottom) { list ->
                            itemsIndexed(list, key = { i, a -> "$i:${a.id}" }) { _, a ->
                                Row(Modifier.fillMaxWidth().clickable { onOpenArtist(a) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RemoteArtwork(a.picUrl, CircleShape, Modifier.size(56.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(a.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        val sub = listOfNotNull(a.songCount.takeIf { it > 0 }?.let { "$it 首" }, a.albumCount.takeIf { it > 0 }?.let { "$it 张专辑" }).joinToString(" · ")
                                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    SearchTab.Albums -> {
                        val r by cloud.albumResults.collectAsStateWithLifecycle()
                        ResultList(r, "没有找到相关专辑", cloud::retrySearch, bottom) { list ->
                            itemsIndexed(list, key = { i, al -> "$i:${al.id}" }) { _, al ->
                                Row(Modifier.fillMaxWidth().clickable { onOpenAlbum(al) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RemoteArtwork(al.coverUrl, RoundedCornerShape(10.dp), Modifier.size(56.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(al.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOfNotNull(al.artist.ifEmpty { null }, al.publishDate.take(4).ifEmpty { null }, al.trackCount.takeIf { it > 0 }?.let { "$it 首" }).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SearchTab.Playlists -> {
                        val r by cloud.playlistResults.collectAsStateWithLifecycle()
                        ResultList(r, "没有找到相关歌单", cloud::retrySearch, bottom) { list ->
                            itemsIndexed(list, key = { i, p -> "$i:${p.id}" }) { _, p -> PlaylistRow(p) { onOpenPlaylist(p) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ResultList(
    load: Load<List<T>>,
    empty: String,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    content: androidx.compose.foundation.lazy.LazyListScope.(List<T>) -> Unit,
) {
    when (load) {
        is Load.Done -> if (load.value.isEmpty()) CenterMessage(Modifier.fillMaxSize(), empty)
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) { content(load.value) }
        is Load.Failed -> CenterMessage(Modifier.fillMaxSize(), "搜索失败", load.message, "重试", onRetry)
        Load.Loading -> LoadingBox()
        Load.Idle -> Box(Modifier.fillMaxSize())
    }
}

// ---------------- 下载管理 ----------------

@Composable
fun DownloadsContent(
    items: List<DownloadedSong>,
    tasks: Map<String, DownloadState>,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onDelete: (Song) -> Unit,
    onDeleteAll: () -> Unit,
    onCancel: (String) -> Unit,
    onCancelAll: () -> Unit,
    onRetry: () -> Unit,
    titleOf: (String) -> String? = { null },
) {
    val songs = remember(items) { items.asReversed().map { it.song } }
    val total = remember(items) { items.sumOf { it.sizeBytes } }
    var confirmAll by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Box(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Color(0xFF34C759), Color(0xFF0A84FF))), RoundedCornerShape(20.dp))
                        .padding(20.dp),
                ) {
                    Column {
                        Text("已下载", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("${items.size} 首 · ${formatBytes(total)}", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayButtons(songs, onPlay, onShuffle, null)
                    Spacer(Modifier.weight(1f))
                    if (items.isNotEmpty()) TextButton(onClick = { confirmAll = true }) { Text("全部删除", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (tasks.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("下载队列 · ${tasks.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (tasks.values.any { it is DownloadState.Failed }) TextButton(onClick = onRetry) { Text("重试失败") }
                    TextButton(onClick = onCancelAll) { Text("全部取消") }
                }
            }
            items(tasks.entries.toList(), key = { "task:" + it.key }) { (key, st) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(titleOf(key) ?: key.substringAfter(':'), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        when (st) {
                            DownloadState.Queued -> Text("等待中", style = MaterialTheme.typography.bodyMedium)
                            is DownloadState.Running -> {
                                Text("下载中 ${(st.progress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                            }
                            is DownloadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("失败：${st.reason}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, maxLines = 2)
                            }
                        }
                    }
                    IconButton(onClick = { onCancel(key) }) { Icon(Icons.Default.Close, "取消") }
                }
            }
        }
        if (items.isEmpty() && tasks.isEmpty()) {
            item { CenterMessage(Modifier.fillMaxWidth().padding(top = 40.dp), "还没有下载的歌曲") }
        }
        itemsIndexed(songs, key = { _, s -> "dl:" + s.key }) { i, s ->
            SongRow(s, s.key == currentMediaId, { onPlay(songs, i) }, actions.copy(onRemove = onDelete))
        }
    }
    if (confirmAll) AlertDialog(
        onDismissRequest = { confirmAll = false },
        title = { Text("删除全部下载？") },
        text = { Text("共 ${items.size} 首，${formatBytes(total)}") },
        confirmButton = {
            TextButton(onClick = {
                confirmAll = false
                onDeleteAll()
            }) { Text("删除", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("取消") } },
    )
}

fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.2f GB".format(b / (1024.0 * 1024 * 1024))
    b >= 1L shl 20 -> "%.1f MB".format(b / (1024.0 * 1024))
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
}
