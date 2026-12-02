package io.github.gwj0323.klang.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource

/**
 * 播放页右上角的“更多”：从底部弹出的面板，顶部是歌曲信息，下面是操作。
 * 音质是二级菜单（面板内滑到下一页，左上角返回）。
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerMoreSheet(
    vm: MainViewModel,
    song: Song,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSearch: (String) -> Unit,
    onSleep: () -> Unit,
    onSpeed: () -> Unit,
    onOffset: () -> Unit,
    onAnalyze: () -> Unit,
    onEffects: () -> Unit,
    onArtist: (Song) -> Unit,
    onAlbum: (Song) -> Unit,
    onShareLyric: () -> Unit,
) {
    val state by vm.player.collectAsStateWithLifecycle()
    val downloaded by vm.downloadedKeys.collectAsStateWithLifecycle()
    val sleepAt by vm.sleepAt.collectAsStateWithLifecycle()
    val showTrans by vm.settings.showTranslation.flow.collectAsStateWithLifecycle()
    val showRoma by vm.settings.showRoma.flow.collectAsStateWithLifecycle()
    val neQuality by vm.settings.neteaseQuality.flow.collectAsStateWithLifecycle()
    val qqQuality by vm.settings.qqQuality.flow.collectAsStateWithLifecycle()
    var page by remember { mutableStateOf(0) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val qualities = vm.qualitiesFor(song.source)
    val currentQuality = if (song.source == SongSource.QQ) qqQuality else neQuality
    val qualityLabel = qualities.firstOrNull { it.key == currentQuality }?.label ?: currentQuality

    fun run(action: () -> Unit) {
        onDismiss()
        action()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut())
                }
            },
            label = "more-page",
        ) { p ->
            if (p == 0) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SongArtwork(song, RoundedCornerShape(10.dp), Modifier.size(60.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(song.artist.ifEmpty { "未知歌手" }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 10.dp))

                    // 云端歌曲直接进歌手 / 专辑页；本地歌曲退回搜索
                    if (song.album.isNotBlank()) Item(Icons.Default.Album, "专辑：${song.album}") {
                        run { if (!song.isLocal && song.cloudAlbumId != null) onAlbum(song) else onSearch(song.album) }
                    }
                    if (song.artist.isNotBlank()) Item(Icons.Default.Person, "歌手：${song.artist}") {
                        run { if (!song.isLocal) onArtist(song) else onSearch(song.artist.substringBefore(" / ")) }
                    }
                    Item(Icons.AutoMirrored.Filled.PlaylistAdd, "收藏到歌单") { run(onAddToPlaylist) }
                    if (!song.isLocal) {
                        Item(Icons.Default.Radio, "相似歌曲电台") { run { vm.startRadio(song) } }
                        if (song.key in downloaded) Item(Icons.Default.DownloadDone, "已下载") {}
                        else Item(Icons.Default.Download, "下载这首歌") { run { vm.download(listOf(song)) } }
                        Item(Icons.Default.Tune, "音质：$qualityLabel", trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }) { page = 1 }
                    }
                    Item(Icons.Default.Share, "分享歌词卡片") { run(onShareLyric) }
                    Item(
                        Icons.Default.Timer,
                        if (sleepAt > 0) "定时关闭（还剩约 ${((sleepAt - android.os.SystemClock.elapsedRealtime()) / 60_000) + 1} 分钟）" else "定时关闭",
                    ) { run(onSleep) }
                    Item(Icons.Default.Speed, "播放速度：${"%.2f".format(state.speed).trimEnd('0').trimEnd('.')}×") { run(onSpeed) }
                    Item(Icons.Default.Equalizer, "音效与均衡器") { run(onEffects) }
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                    Item(Icons.Default.Translate, "显示翻译", trailing = { Switch(checked = showTrans, onCheckedChange = null) }) {
                        vm.settings.showTranslation.value = !showTrans
                    }
                    Item(Icons.Default.Subtitles, "显示罗马音", trailing = { Switch(checked = showRoma, onCheckedChange = null) }) {
                        vm.settings.showRoma.value = !showRoma
                    }
                    Item(Icons.Default.Schedule, "歌词时间校准") { run(onOffset) }
                    Item(Icons.Default.Refresh, "重新查找歌词") { run { vm.reloadLyrics(clearCache = true) } }
                    if (song.isLocal) Item(Icons.Default.GraphicEq, "音质分析") { run(onAnalyze) }
                    Spacer(Modifier.height(24.dp))
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { page = 0 }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                        Text("音质", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "取不到所选音质时会自动降一档。更改后当前歌曲会按新音质重新加载。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    qualities.asReversed().forEach { q ->
                        Item(
                            icon = null,
                            label = q.label,
                            trailing = { if (q.key == currentQuality) Icon(Icons.Default.Check, "当前", tint = MaterialTheme.colorScheme.primary) },
                        ) {
                            vm.setQuality(song.source, q.key)
                            page = 0
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun Item(icon: ImageVector?, label: String, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = icon?.let { { Icon(it, null) } },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
