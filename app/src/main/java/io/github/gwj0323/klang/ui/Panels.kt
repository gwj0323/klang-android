package io.github.gwj0323.klang.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.gwj0323.klang.data.LocalPlaylist
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 统一的底部面板：标题栏（左标题，右侧可放一个操作）+ 内容。
 * 所有二级设置（定时、倍速、歌词校准、音质、加入歌单……）都用它，外观和手势一致，按一次返回就关。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KlangSheet(
    title: String,
    onDismiss: () -> Unit,
    action: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                action?.invoke(this)
            }
            content(close)
        }
    }
}

/** 单选项：圆角卡片，选中时整行用主题色淡底 + 右侧对勾。 */
@Composable
fun OptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        Motion.emphasized(240), label = "option-bg",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) Icon(Icons.Default.Check, "当前", tint = MaterialTheme.colorScheme.primary)
    }
}

/** 通用单选面板（音质、缓存上限、耳机型号等）。 */
@Composable
fun ChoiceSheet(
    title: String,
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    subtitles: Map<String, String> = emptyMap(),
) {
    KlangSheet(title, onDismiss) { close ->
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            options.forEach { (key, label) ->
                OptionRow(label, key == current, onClick = {
                    onPick(key)
                    close()
                }, subtitle = subtitles[key])
            }
        }
    }
}

// ---------------- 睡眠定时 ----------------

/** 定时关闭：进行中显示实时倒计时；常用时长一键开始，也可以拖动自定义。 */
@Composable
fun SleepTimerSheet(sleepAt: Long, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(sleepAt) {
        while (sleepAt > 0) {
            now = android.os.SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    var custom by remember { mutableFloatStateOf(40f) }
    KlangSheet("定时关闭", onDismiss) { close ->
        if (sleepAt > 0) {
            val left = ((sleepAt - now) / 1000).coerceAtLeast(0)
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "%d:%02d".format(left / 60, left % 60),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Light,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text("后暂停播放", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { onPick(0); close() }) { Text("关闭定时") }
            }
            Spacer(Modifier.height(16.dp))
        }
        SectionLabel(if (sleepAt > 0) "重新设定" else "多久后暂停")
        val presets = listOf(15, 30, 45, 60, 90, 120)
        presets.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { m ->
                    PresetTile(if (m < 60 || m % 60 != 0) "$m" else "${m / 60}", if (m < 60 || m % 60 != 0) "分钟" else "小时", Modifier.weight(1f)) {
                        onPick(m); close()
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("自定义")
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(value = custom, onValueChange = { custom = (it / 5).roundToInt() * 5f }, valueRange = 5f..180f, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Button(onClick = { onPick(custom.toInt()); close() }) { Text("${custom.toInt()} 分钟") }
        }
    }
}

@Composable
private fun PresetTile(value: String, unit: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
    )
}

// ---------------- 播放速度 ----------------

/** 倍速：大号当前值，拖动实时生效；下方常用档位。 */
@Composable
fun SpeedSheet(speed: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableFloatStateOf(speed) }
    fun set(v: Float) {
        value = ((v * 20).roundToInt() / 20f).coerceIn(0.5f, 2f)
        onPick(value)
    }
    KlangSheet("播放速度", onDismiss, action = {
        if (abs(value - 1f) > 0.001f) TextButton(onClick = { set(1f) }) { Text("恢复 1×") }
    }) {
        Text(
            speedLabel(value),
            fontSize = 56.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("音调保持不变", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { set(value - 0.05f) }) { Icon(Icons.Default.Remove, "减慢") }
            Slider(value = value, onValueChange = { set(it) }, valueRange = 0.5f..2f, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            FilledTonalIconButton(onClick = { set(value + 0.05f) }) { Icon(Icons.Default.Add, "加快") }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                val on = abs(value - s) < 0.001f
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { set(s) }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(speedLabel(s), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

private fun speedLabel(v: Float) = "%.2f".format(v).trimEnd('0').trimEnd('.') + "×"

// ---------------- 歌词时间校准 ----------------

@Composable
fun LyricOffsetSheet(offset: Long, onNudge: (Long) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit) {
    KlangSheet("歌词校准", onDismiss, action = {
        if (offset != 0L) TextButton(onClick = onReset) { Text("重置") }
    }) {
        Text(
            when {
                offset == 0L -> "0.0 秒"
                offset > 0 -> "+%.1f 秒".format(offset / 1000.0)
                else -> "−%.1f 秒".format(-offset / 1000.0)
            },
            fontSize = 48.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            when {
                offset > 0 -> "歌词提前显示"
                offset < 0 -> "歌词延后显示"
                else -> "未调整"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StepButton("−0.5", "延后", Modifier.weight(1f)) { onNudge(-500) }
            StepButton("−0.1", "延后", Modifier.weight(1f)) { onNudge(-100) }
            StepButton("+0.1", "提前", Modifier.weight(1f)) { onNudge(100) }
            StepButton("+0.5", "提前", Modifier.weight(1f)) { onNudge(500) }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "在歌词页长按某一行，可直接对齐到当前位置",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StepButton(value: String, hint: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------- 加入歌单 ----------------

@Composable
fun PlaylistPickerSheet(playlists: List<LocalPlaylist>, onDismiss: () -> Unit, onPick: (String) -> Unit, onCreate: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("新建歌单", "", onDismiss = { creating = false }) {
            onCreate(it)
            onDismiss()
        }
        return
    }
    KlangSheet("加入歌单", onDismiss) { close ->
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    Spacer(Modifier.width(14.dp))
                    Text("新建歌单", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }
            }
            items(playlists, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(p.id); close() }.padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SongArtwork(p.songs.firstOrNull(), RoundedCornerShape(10.dp), Modifier.size(48.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.songs.size} 首", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
