package io.github.gwj0323.klang.ui

import android.icu.text.Collator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.LibraryState
import io.github.gwj0323.klang.R
import io.github.gwj0323.klang.data.LocalPlaylist
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import androidx.compose.ui.graphics.Color
import java.util.Locale

enum class LibraryView(val label: String) { Songs("歌曲"), Playlists("歌单"), Artists("歌手"), Albums("专辑"), Folders("文件夹") }

enum class SortMode(val label: String) { Title("标题"), Artist("歌手"), Album("专辑"), DateAdded("添加时间"), Duration("时长") }

/** 一组歌（某位歌手 / 某张专辑 / 某个文件夹）。 */
data class SongGroup(val title: String, val subtitle: String, val songs: List<Song>)

@Composable
fun LibraryContent(
    state: LibraryState,
    tracks: List<Song>,
    searching: Boolean,
    currentMediaId: String?,
    playlists: List<LocalPlaylist>,
    cloudPlaylists: List<CloudPlaylist>,
    view: LibraryView,
    onViewChange: (LibraryView) -> Unit,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    onOpenGroup: (SongGroup) -> Unit,
    onOpenPlaylist: (LocalPlaylist) -> Unit,
    onOpenCloudPlaylist: (CloudPlaylist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
) {
    var sort by rememberSaveable { mutableStateOf(SortMode.Title) }
    var sortMenu by remember { mutableStateOf(false) }
    var createDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        if (!searching) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LibraryView.entries.forEach { v ->
                        FilterChip(selected = view == v, onClick = { onViewChange(v) }, label = { Text(v.label) })
                    }
                }
                if (view == LibraryView.Songs) Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "排序") }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        SortMode.entries.forEach { m ->
                            DropdownMenuItem(text = { Text(m.label + if (m == sort) "  ✓" else "") }, onClick = {
                                sort = m
                                sortMenu = false
                            })
                        }
                    }
                }
                if (view == LibraryView.Playlists) IconButton(onClick = { createDialog = true }) { Icon(Icons.Default.Add, "新建歌单") }
            }
        }

        val bottom = PaddingValues(bottom = contentPadding.calculateBottomPadding())
        if (view == LibraryView.Playlists && !searching) {
            PlaylistList(playlists, cloudPlaylists, bottom, onOpenPlaylist, onOpenCloudPlaylist)
        } else when (state) {
            is LibraryState.NeedsPermission -> CenterMessage(
                modifier = Modifier.fillMaxSize(),
                title = stringResource(R.string.permission_title),
                body = stringResource(R.string.permission_body),
                action = stringResource(if (state.permanentlyDenied) R.string.permission_open_settings else R.string.permission_grant),
                onAction = if (state.permanentlyDenied) onOpenSettings else onRequestPermission,
            )
            LibraryState.Loading -> LoadingBox()
            is LibraryState.Error -> CenterMessage(Modifier.fillMaxSize(), stringResource(R.string.library_error), state.message, stringResource(R.string.retry), onRetry)
            is LibraryState.Ready -> when {
                state.tracks.isEmpty() -> CenterMessage(Modifier.fillMaxSize(), stringResource(R.string.library_empty))
                tracks.isEmpty() -> CenterMessage(Modifier.fillMaxSize(), stringResource(R.string.no_results))
                searching || view == LibraryView.Songs -> {
                    val sorted = remember(tracks, sort) { sortSongs(tracks, sort) }
                    SongsList(sorted, !searching, currentMediaId, bottom, actions, onPlay, onShuffleAll)
                }
                else -> {
                    val groups = remember(tracks, view) { group(tracks, view) }
                    GroupList(groups, view, bottom, onOpenGroup)
                }
            }
        }
    }

    if (createDialog) {
        NameDialog("新建歌单", "", onDismiss = { createDialog = false }) {
            onCreatePlaylist(it)
            createDialog = false
        }
    }
}

@Composable
private fun SongsList(
    tracks: List<Song>,
    header: Boolean,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (header) item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.track_count, tracks.size, tracks.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { onShuffleAll(tracks) }) {
                    Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.shuffle_all))
                }
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.key }) { i, t ->
            SongRow(t, t.key == currentMediaId, { onPlay(tracks, i) }, actions)
        }
    }
}

@Composable
private fun GroupList(groups: List<SongGroup>, view: LibraryView, contentPadding: PaddingValues, onOpen: (SongGroup) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        items(groups, key = { it.title + "|" + it.subtitle }) { g ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(g) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (view == LibraryView.Folders) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Folder, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    SongArtwork(g.songs.first(), RoundedCornerShape(if (view == LibraryView.Artists) 26.dp else 10.dp), Modifier.size(52.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(g.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** 歌单：网易云 / QQ 音乐（创建的和收藏的）+ 本地歌单，分平台成组。 */
@Composable
private fun PlaylistList(
    playlists: List<LocalPlaylist>,
    cloud: List<CloudPlaylist>,
    contentPadding: PaddingValues,
    onOpen: (LocalPlaylist) -> Unit,
    onOpenCloud: (CloudPlaylist) -> Unit,
) {
    val netease = cloud.filter { it.source == SongSource.NETEASE }
    val qq = cloud.filter { it.source == SongSource.QQ }
    val bili = cloud.filter { it.source == SongSource.BILIBILI }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        fun section(title: String, count: Int) {
            item(key = "h:$title") {
                Text(
                    "$title · $count",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
        }
        if (netease.isNotEmpty()) {
            section("网易云音乐", netease.size)
            itemsIndexed(netease, key = { i, p -> "ne:$i:${p.id}" }) { _, p -> CloudPlaylistRow(p) { onOpenCloud(p) } }
        }
        if (qq.isNotEmpty()) {
            section("QQ 音乐", qq.size)
            itemsIndexed(qq, key = { i, p -> "qq:$i:${p.id}" }) { _, p -> CloudPlaylistRow(p) { onOpenCloud(p) } }
        }
        if (bili.isNotEmpty()) {
            section("哔哩哔哩", bili.size)
            itemsIndexed(bili, key = { i, p -> "bili:$i:${p.id}" }) { _, p -> CloudPlaylistRow(p) { onOpenCloud(p) } }
        }
        section("本地", playlists.size)
        items(playlists, key = { it.id }) { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SongArtwork(p.songs.firstOrNull(), RoundedCornerShape(10.dp), Modifier.size(52.dp))
                    if (p.isFavorites) Icon(Icons.Default.Favorite, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${p.songs.size} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CloudPlaylistRow(p: CloudPlaylist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            RemoteArtwork(p.coverUrl, RoundedCornerShape(10.dp), Modifier.size(52.dp))
            if (p.isLiked) Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${p.trackCount} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, placeholder = { Text("歌单名称") }) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 选择要加入的歌单（也可以新建）。 */
@Composable
fun PlaylistPickerDialog(playlists: List<LocalPlaylist>, onDismiss: () -> Unit, onPick: (String) -> Unit, onCreate: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("新建歌单", "", onDismiss = { creating = false }) {
            onCreate(it)
            onDismiss()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加到歌单") },
        text = {
            LazyColumn {
                item {
                    Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(12.dp))
                        Text("新建歌单")
                    }
                }
                items(playlists, key = { it.id }) { p ->
                    Text(
                        "${p.name}（${p.songs.size}）",
                        modifier = Modifier.fillMaxWidth().clickable { onPick(p.id); onDismiss() }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private val collator: Collator by lazy { Collator.getInstance(Locale.getDefault()) }

private fun sortSongs(list: List<Song>, mode: SortMode): List<Song> = when (mode) {
    SortMode.Title -> list // 曲库读出来已按标题（拼音）排好
    SortMode.Artist -> list.sortedWith { a, b -> collator.compare(a.artist, b.artist).takeIf { it != 0 } ?: collator.compare(a.title, b.title) }
    SortMode.Album -> list.sortedWith { a, b -> collator.compare(a.album, b.album).takeIf { it != 0 } ?: collator.compare(a.title, b.title) }
    SortMode.DateAdded -> list.sortedByDescending { it.dateAdded }
    SortMode.Duration -> list.sortedByDescending { it.durationMs }
}

private fun group(list: List<Song>, view: LibraryView): List<SongGroup> {
    val raw: Map<String, List<Song>> = when (view) {
        // 多位歌手（A / B、A&B）的歌在每位歌手下都出现
        LibraryView.Artists -> buildMap<String, MutableList<Song>> {
            list.forEach { s ->
                val names = s.artist.split(Regex("""\s*(?:/|&|、|,|，|;|feat\.?|ft\.)\s*""", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
                (names.ifEmpty { listOf("未知歌手") }).forEach { getOrPut(it) { mutableListOf() } += s }
            }
        }
        LibraryView.Albums -> list.groupBy { it.album.ifEmpty { "未知专辑" } }
        LibraryView.Folders -> list.groupBy { it.folder?.ifEmpty { null } ?: "/" }
        else -> emptyMap()
    }
    return raw.entries
        .sortedWith { a, b -> collator.compare(a.key, b.key) }
        .map { (k, songs) ->
            val subtitle = when (view) {
                LibraryView.Albums -> "${songs.first().artist.ifEmpty { "未知歌手" }} · ${songs.size} 首"
                else -> "${songs.size} 首"
            }
            SongGroup(if (view == LibraryView.Folders) k.substringAfterLast('/') .ifEmpty { k } else k, if (view == LibraryView.Folders) "$k · ${songs.size} 首" else subtitle, songs)
        }
}
