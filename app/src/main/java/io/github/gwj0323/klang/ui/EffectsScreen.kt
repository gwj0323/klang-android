package io.github.gwj0323.klang.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.dsp.AutoEq
import io.github.gwj0323.klang.dsp.DspSettings
import io.github.gwj0323.klang.dsp.SignalInfo
import io.github.gwj0323.klang.dsp.SpatialMode
import kotlin.math.abs
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun EffectsContent(vm: MainViewModel, contentPadding: PaddingValues) {
    val s by vm.dsp.settings.collectAsStateWithLifecycle()
    val signal by vm.dsp.signal.collectAsStateWithLifecycle()
    val update = vm.dsp::update
    var headphoneDialog by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            ListItem(
                headlineContent = { Text("启用音效", fontWeight = FontWeight.SemiBold) },
                supportingContent = { Text(if (s.enabled) "声音经过下面的音效链处理" else "已绕过全部音效，PCM 原样输出") },
                trailingContent = { Switch(checked = s.enabled, onCheckedChange = { on -> update { it.copy(enabled = on) } }) },
            )
        }

        item { SectionTitle("均衡器") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DspSettings.presets.forEach { (name, v) ->
                    val (gains, reverb) = v
                    FilterChip(
                        selected = s.gainsDb == gains && abs(s.reverb - reverb) < 0.001f,
                        onClick = { update { it.copy(gainsDb = gains, reverb = reverb, enabled = true) } },
                        label = { Text(name) },
                    )
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                DspSettings.bandLabels.forEachIndexed { i, label ->
                    LabeledSlider(
                        label = "$label Hz",
                        value = s.gainsDb[i],
                        range = -12f..12f,
                        valueText = "${if (s.gainsDb[i] > 0) "+" else ""}${"%.1f".format(s.gainsDb[i])} dB",
                        enabled = s.enabled,
                    ) { v -> update { it.copy(gainsDb = it.gainsDb.toMutableList().also { g -> g[i] = (v * 2).roundToInt() / 2f }) } }
                }
            }
        }

        item { SectionTitle("耳机补偿（AutoEq）") }
        item {
            val hp = AutoEq.byId(s.headphone)
            ListItem(
                headlineContent = { Text(hp.name) },
                supportingContent = { Text(hp.description) },
                modifier = Modifier.clickable { headphoneDialog = true },
            )
        }

        item { SectionTitle("空间与氛围") }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SpatialMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = s.spatial == m,
                            onClick = { update { it.copy(spatial = m) } },
                            shape = SegmentedButtonDefaults.itemShape(i, SpatialMode.entries.size),
                            enabled = s.enabled,
                        ) { Text(m.label) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (s.spatial != SpatialMode.Off) {
                    LabeledSlider("声场宽度", s.spatialWidth, 0.8f..2f, "%.2f".format(s.spatialWidth), s.enabled) { v -> update { it.copy(spatialWidth = v) } }
                    LabeledSlider("高度感", s.spatialHeight, 0f..1f, "${(s.spatialHeight * 100).roundToInt()}%", s.enabled) { v -> update { it.copy(spatialHeight = v) } }
                }
                LabeledSlider(
                    "人声 / 伴奏",
                    s.vocalBalance, -1f..1f,
                    when {
                        s.vocalBalance < -0.02f -> "伴奏 ${(-s.vocalBalance * 100).roundToInt()}%"
                        s.vocalBalance > 0.02f -> "人声 ${(s.vocalBalance * 100).roundToInt()}%"
                        else -> "原声"
                    },
                    s.enabled,
                ) { v -> update { it.copy(vocalBalance = if (abs(v) < 0.04f) 0f else v) } }
                LabeledSlider("混响", s.reverb, 0f..1f, "${(s.reverb * 100).roundToInt()}%", s.enabled) { v -> update { it.copy(reverb = v) } }
                LabeledSlider("黑胶质感", s.warmth, 0f..1f, "${(s.warmth * 100).roundToInt()}%", s.enabled) { v -> update { it.copy(warmth = v) } }
            }
        }

        item { SectionTitle("信号路径") }
        item { SignalPathCard(signal, s) }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (headphoneDialog) {
        AlertDialog(
            onDismissRequest = { headphoneDialog = false },
            title = { Text("选择耳机") },
            text = {
                LazyColumn {
                    AutoEq.profiles.forEach { p ->
                        item(key = p.id) {
                            Column(
                                Modifier.fillMaxWidth().clickable {
                                    update { it.copy(headphone = p.id, enabled = it.enabled || p.id != "bypass") }
                                    headphoneDialog = false
                                }.padding(vertical = 10.dp),
                            ) {
                                Text(p.name + if (p.id == s.headphone) "  ✓" else "", style = MaterialTheme.typography.bodyLarge)
                                Text(p.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { headphoneDialog = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, enabled = enabled)
    }
}

@Composable
private fun SignalPathCard(sig: SignalInfo, s: DspSettings) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(16.dp)) {
            @Composable
            fun stage(name: String, value: String) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(72.dp))
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
            val khz = { r: Int -> if (r <= 0) "—" else "${"%.1f".format(r / 1000.0)} kHz" }
            stage("源文件", listOfNotNull(sig.sourceMime?.substringAfter('/')?.uppercase(), khz(sig.sourceRate), sig.sourceChannels.takeIf { it > 0 }?.let { "$it 声道" }, sig.sourceBitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" }).joinToString(" · "))
            stage("解码", listOfNotNull(sig.decodedEncoding, khz(sig.decodedRate)).joinToString(" · "))
            stage("变速", if (abs(sig.speed - 1f) < 0.001f) "无" else "${"%.2f".format(sig.speed)}×（不变调）")
            stage(
                "音效",
                if (!s.enabled) "已绕过" else buildList {
                    if (s.headphone != "bypass") add("AutoEq")
                    if (s.gainsDb.any { abs(it) > 0.01f }) add("均衡器")
                    if (abs(s.vocalBalance) > 0.02f) add("人声天平")
                    if (s.spatial != SpatialMode.Off) add(s.spatial.label)
                    if (s.reverb > 0.01f) add("混响")
                    if (s.warmth > 0.02f) add("黑胶")
                    add("软限幅")
                }.joinToString(" → "),
            )
            stage("输出", listOfNotNull(sig.outputEncoding, khz(sig.outputRate)).joinToString(" · ").ifEmpty { "—" })
            stage("设备", sig.outputDevice ?: "—")
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val clean = !s.enabled && abs(sig.speed - 1f) < 0.001f
            Text(
                if (clean) "Klang 内部没有改动音频数据。之后还会经过 Android 系统混音器（可能重采样到设备采样率），安卓普通应用无法做独占输出。"
                else "当前有处理环节在改动音频数据（见上）。关闭音效、恢复 1× 速度即可原样输出。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
