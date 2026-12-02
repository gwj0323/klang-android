package io.github.gwj0323.klang.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.model.Song
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StatsContent(vm: MainViewModel, contentPadding: PaddingValues, onPlay: (List<Song>, Int) -> Unit) {
    var days by rememberSaveable { mutableIntStateOf(7) }
    var confirmClear by remember { mutableStateOf(false) }
    val report by vm.report.collectAsStateWithLifecycle()
    LaunchedEffect(days) { vm.loadReport(days) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7 to "近 7 天", 30 to "近 30 天", 365 to "近一年", 0 to "全部").forEach { (d, label) ->
                    FilterChip(selected = days == d, onClick = { days = d }, label = { Text(label) })
                }
            }
        }
        val r = report
        when {
            r == null -> item { LoadingBox(Modifier.fillMaxWidth().height(200.dp)) }
            r.isEmpty -> item { CenterMessage(Modifier.fillMaxWidth(), "这段时间还没有收听记录", "每首歌听满 10 秒会记一次，记录只保存在本机。") }
            else -> {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCard("收听时长", hm(r.seconds), Modifier.weight(1f))
                        StatCard("播放", "${r.plays} 次", Modifier.weight(1f))
                        StatCard("歌曲", "${r.songs} 首", Modifier.weight(1f))
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCard("歌手", "${r.artists} 位", Modifier.weight(1f))
                        StatCard("活跃天数", "${r.activeDays} 天", Modifier.weight(1f))
                        StatCard("新歌", "${r.newSongs} 首", Modifier.weight(1f))
                    }
                }
                item { SectionTitle("一天中的收听分布") }
                item { HoursChart(r.hours) }
                item {
                    val peak = r.peakHour()
                    val lines = buildList {
                        if (peak >= 0) add("最常在 $peak:00 – ${(peak + 3) % 24}:00 听歌")
                        r.busiestDay?.let { add("听得最多的一天：${SimpleDateFormat("M 月 d 日", Locale.CHINA).format(Date(it.first))}，${hm(it.second)}") }
                        r.lateNight?.let { add("最晚的一次：${SimpleDateFormat("H:mm", Locale.CHINA).format(Date(it.first))} 还在听《${it.second.title}》") }
                    }
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
                    }
                }
                item { SectionTitle("最常听的歌曲") }
                r.topSongs.forEachIndexed { i, (song, plays, secs) ->
                    item(key = "song$i") {
                        Row(
                            Modifier.fillMaxWidth().clickable { onPlay(r.topSongs.map { it.first }, i) }.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(28.dp))
                            SongArtwork(song, RoundedCornerShape(8.dp), Modifier.size(44.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("$plays 次 · ${hm(secs)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item { SectionTitle("最常听的歌手") }
                r.topArtists.forEachIndexed { i, (name, plays, secs) ->
                    item(key = "artist$i") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(28.dp))
                            Text(name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$plays 次 · ${hm(secs)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(8.dp)) { Text("清除全部收听记录") }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清除收听记录？") },
            text = { Text("全部收听记录会被永久删除，无法恢复。") },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text("清除") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun HoursChart(hours: DoubleArray) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val max = hours.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(Modifier.padding(horizontal = 16.dp)) {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val w = size.width / 24
            for (h in 0 until 24) {
                val frac = (hours[h] / max).toFloat()
                drawRoundRect(track, Offset(h * w + w * 0.15f, 0f), Size(w * 0.7f, size.height), CornerRadius(4f))
                val bh = size.height * frac
                drawRoundRect(color, Offset(h * w + w * 0.15f, size.height - bh), Size(w * 0.7f, bh), CornerRadius(4f))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("0", "6", "12", "18", "24").forEachIndexed { i, t ->
                Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(if (i == 4) 0.3f else 1f))
            }
        }
    }
}

private fun hm(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) "$h 小时 $m 分" else "$m 分钟"
}
