package io.github.gwj0323.klang.ui

import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.DarkMode

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gwj0323.klang.CloudViewModel
import io.github.gwj0323.klang.Load
import io.github.gwj0323.klang.cloud.QrState
import io.github.gwj0323.klang.cloud.Quality
import io.github.gwj0323.klang.core.Settings
import io.github.gwj0323.klang.graph
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.launch

// ---------------- 搜索 ----------------

// ---------------- 歌单详情 ----------------

@Composable
fun PlaylistContent(
    playlist: CloudPlaylist,
    load: Load<List<Song>>,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onRetry: () -> Unit,
    onDownloadAll: ((List<Song>) -> Unit)? = null,
) {
    when (load) {
        is Load.Done -> LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item {
                CollectionHero(
                    artwork = { RemoteArtwork(hiResCover(playlist.coverUrl), androidx.compose.ui.graphics.RectangleShape, it) },
                    title = playlist.name,
                    subtitle = when (playlist.source) {
                        SongSource.NETEASE -> "网易云音乐"
                        SongSource.BILIBILI -> "哔哩哔哩"
                        else -> "QQ 音乐"
                    } + " · ${load.value.size} 首",
                    songs = load.value,
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    onDownloadAll = onDownloadAll,
                )
            }
            itemsIndexed(load.value, key = { i, s -> "$i:${s.key}" }) { i, s ->
                SongRow(s, s.key == currentMediaId, { onPlay(load.value, i) }, actions, index = i + 1, showSource = false)
            }
        }
        is Load.Failed -> CenterMessage(Modifier.fillMaxSize().padding(contentPadding), "加载失败", load.message, "重试", onRetry)
        else -> LoadingBox(Modifier.fillMaxSize().padding(contentPadding))
    }
}

// ---------------- 登录 ----------------

@Composable
fun LoginContent(cloud: CloudViewModel, source: SongSource, contentPadding: PaddingValues, onDone: () -> Unit) {
    val qr by cloud.qr.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(if (source == SongSource.QQ) "wx" else "app") }
    var cookieDialog by remember { mutableStateOf(false) }

    LaunchedEffect(source, mode) { cloud.startQr(source, mode) }
    // 离开登录页就停止轮询（以前返回后还在后台一直查）
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { cloud.cancelQr() } }
    LaunchedEffect(qr?.state) {
        if (qr?.state == QrState.Success) {
            cloud.cancelQr()
            onDone()
        }
    }
    // 倒计时：每秒刷新一次剩余时间
    var now by remember { androidx.compose.runtime.mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(qr?.expiresAt) {
        while (true) {
            now = android.os.SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(1000)
        }
    }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (source == SongSource.QQ) {
            SingleChoiceSegmentedButtonRow {
                listOf("wx" to "微信", "qq" to "QQ").forEachIndexed { i, (k, label) ->
                    SegmentedButton(
                        selected = mode == k,
                        onClick = { mode = k },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        val q = qr
        val busy = q == null || q.loading
        val canRefresh = !busy && q?.state != QrState.Success
        Box(
            Modifier
                .size(260.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                // 点二维码也能刷新（过期 / 出错时最常用）
                .clickable(enabled = canRefresh) { cloud.refreshQr() },
            contentAlignment = Alignment.Center,
        ) {
            if (q?.image != null) {
                Image(q.image.asImageBitmap(), contentDescription = "二维码", modifier = Modifier.fillMaxSize().padding(12.dp))
            } else if (!busy) {
                Text("二维码获取失败", color = Color.Black)
            }
            // 状态蒙层：换码中 / 已扫码 / 已过期 / 出错
            val overlay: Pair<androidx.compose.ui.graphics.vector.ImageVector?, String>? = when {
                busy -> null to ""
                q?.state == QrState.Scanned -> Icons.Default.CheckCircle to "已扫码\n请在手机上确认"
                q?.state == QrState.Expired -> Icons.Default.Refresh to "二维码已过期\n点击刷新"
                q?.state == QrState.Error -> Icons.Default.Refresh to "点击重试"
                else -> null
            }
            if (overlay != null) {
                Box(
                    Modifier.fillMaxSize().background(Color.White.copy(alpha = if (busy) 0.75f else 0.9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) {
                        androidx.compose.material3.CircularProgressIndicator(color = Color(0xFF3A3F4B))
                    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        overlay.first?.let { Icon(it, null, tint = Color(0xFF3A3F4B), modifier = Modifier.size(44.dp)) }
                        Spacer(Modifier.height(8.dp))
                        Text(overlay.second, color = Color(0xFF3A3F4B), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        val hint = when (source) {
            SongSource.NETEASE -> "打开网易云音乐 App 扫码登录"
            SongSource.BILIBILI -> "打开哔哩哔哩 App 扫码登录"
            else -> if (mode == "qq") "用手机 QQ 扫码登录" else "用微信扫码登录"
        }
        val status = when {
            busy -> q?.message?.ifEmpty { null } ?: "正在获取二维码…"
            q?.state == QrState.Scanned -> "已扫码，请在手机上确认"
            q?.state == QrState.Expired -> "二维码已过期"
            q?.state == QrState.Error -> q.message.ifEmpty { "登录失败" }
            q?.state == QrState.Success -> "登录成功"
            else -> hint
        }
        Text(status, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        // 有效期 / 网络状态
        val sub = when {
            busy || q == null -> null
            q.unstable -> "网络不稳定，正在重试…"
            q.state == QrState.Waiting && q.expiresAt > 0 -> {
                val left = ((q.expiresAt - now) / 1000).coerceAtLeast(0)
                // 微信是长轮询，到点后要等这一轮返回才换码，期间显示“即将刷新”而不是停在 0:00
                if (left == 0L) "二维码即将刷新…"
                else "二维码 %d:%02d 后自动刷新".format(left / 60, left % 60) + if (q.autoRefreshes > 0) " · 已自动换新" else ""
            }
            q.state == QrState.Expired -> "已连续换过 ${q.autoRefreshes} 次，为省流量暂停自动刷新"
            else -> null
        }
        if (sub != null) {
            Spacer(Modifier.height(6.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(12.dp))
        // 手动刷新：一直可用（换码中、登录成功时除外）
        if (q?.state == QrState.Expired || q?.state == QrState.Error) {
            Button(onClick = { cloud.refreshQr() }, enabled = canRefresh) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("刷新二维码")
            }
        } else {
            TextButton(onClick = { cloud.refreshQr() }, enabled = canRefresh) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("换一张二维码")
            }
        }
        if (source == SongSource.NETEASE) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { cookieDialog = true }) { Text("用 Cookie 登录") }
        }
        Spacer(Modifier.weight(1f))
    }

    if (cookieDialog) CookieDialog(cloud, onDismiss = { cookieDialog = false }, onDone = onDone)
}

@Composable
private fun CookieDialog(cloud: CloudViewModel, onDismiss: () -> Unit, onDone: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cookie 登录") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("粘贴 MUSIC_U 或整段 Cookie") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val r = cloud.loginNeteaseWithCookie(text)
                    busy = false
                    r.fold({ onDismiss(); onDone() }, { error = it.message })
                }
            }) { Text("登录") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ---------------- 设置（分类页面在 SettingsScreens.kt） ----------------

/** 关于卡片：应用图标（与 WinUI 版同一套图形）+ 名称、版本、作者。 */
@Composable
internal fun AboutCard(versionName: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(scheme.surfaceContainer)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(68.dp).clip(RoundedCornerShape(17.dp))) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(io.github.gwj0323.klang.R.drawable.ic_launcher_background), null,
                Modifier.fillMaxSize(),
            )
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(io.github.gwj0323.klang.R.drawable.ic_launcher_foreground), null,
                // 前景按自适应图标的安全区留了边，卡片里不会被裁成圆，放大一些
                Modifier.fillMaxSize().scale(1.35f),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("Klang", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("版本 $versionName · Android", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Text("作者 gwj0323", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun AccountRow(index: Int, count: Int, name: String?, avatar: String?, platform: String, onLogin: () -> Unit, onLogout: () -> Unit) {
    GroupRow(
        index, count, name ?: platform,
        leading = { RemoteArtwork(avatar, CircleShape, Modifier.size(40.dp)) },
        subtitle = if (name == null) "未登录" else platform,
        dividerStart = 70.dp,
        trailing = {
            if (name == null) FilledTonalButton(onClick = onLogin) { Text("登录") }
            else TextButton(onClick = onLogout) { Text("退出登录", color = MaterialTheme.colorScheme.error) }
        },
        onClick = if (name == null) onLogin else null,
    )
}

