package io.github.gwj0323.klang.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.ui.draw.clip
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
                // 半屏面板：歌曲信息一行 + 两排图标按钮 + 一排歌词开关。歌手 / 专辑在播放页上直接点名字进入，这里不再重复
                Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        SongArtwork(song, RoundedCornerShape(8.dp), Modifier.size(44.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(song.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist.ifEmpty { "未知歌手" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(16.dp))

                    val speedText = "%.2f".format(state.speed).trimEnd('0').trimEnd('.') + "×"
                    val sleepText = if (sleepAt > 0) "${((sleepAt - android.os.SystemClock.elapsedRealtime()) / 60_000) + 1} 分钟" else "定时"
                    val tiles = buildList<Tile> {
                        add(Tile(Icons.AutoMirrored.Filled.PlaylistAdd, "收藏") { run(onAddToPlaylist) })
                        if (!song.isLocal) {
                            if (song.key in downloaded) add(Tile(Icons.Default.DownloadDone, "已下载", active = true) {})
                            else add(Tile(Icons.Default.Download, "下载") { run { vm.download(listOf(song)) } })
                            add(Tile(Icons.Default.Radio, "相似歌曲") { run { vm.startRadio(song) } })
                        } else {
                            add(Tile(Icons.Default.GraphicEq, "音质分析") { run(onAnalyze) })
                        }
                        add(Tile(Icons.Default.Share, "歌词卡片") { run(onShareLyric) })
                        if (!song.isLocal) add(Tile(Icons.Default.Tune, qualityLabel) { page = 1 })
                        add(Tile(Icons.Default.Timer, sleepText, active = sleepAt > 0) { run(onSleep) })
                        add(Tile(Icons.Default.Speed, speedText, active = state.speed != 1f) { run(onSpeed) })
                        add(Tile(Icons.Default.Equalizer, "音效") { run(onEffects) })
                    }
                    tiles.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            row.forEach { TileButton(it, Modifier.weight(1f)) }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    // 歌词相关：一排小开关
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(selected = showTrans, onClick = { vm.settings.showTranslation.value = !showTrans }, label = { Text("翻译") }, leadingIcon = { Icon(Icons.Default.Translate, null, Modifier.size(16.dp)) })
                        FilterChip(selected = showRoma, onClick = { vm.settings.showRoma.value = !showRoma }, label = { Text("罗马音") }, leadingIcon = { Icon(Icons.Default.Subtitles, null, Modifier.size(16.dp)) })
                        AssistChip(onClick = { run(onOffset) }, label = { Text("校准") }, leadingIcon = { Icon(Icons.Default.Schedule, null, Modifier.size(16.dp)) })
                        AssistChip(onClick = { run { vm.reloadLyrics(clearCache = true) } }, label = { Text("重找歌词") }, leadingIcon = { Icon(Icons.Default.Refresh, null, Modifier.size(16.dp)) })
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { page = 0 }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                        Text("音质", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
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

private class Tile(val icon: ImageVector, val label: String, val active: Boolean = false, val onClick: () -> Unit)

/** 图标在上、文字在下的方形按钮；active 时图标底色用主题色。 */
@Composable
private fun TileButton(t: Tile, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = t.onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).background(
                if (t.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(t.icon, null, tint = if (t.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(6.dp))
        Text(t.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
