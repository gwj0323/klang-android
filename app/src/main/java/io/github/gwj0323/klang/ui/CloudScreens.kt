package io.github.gwj0323.klang.ui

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
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    RemoteArtwork(playlist.coverUrl, RoundedCornerShape(16.dp), Modifier.size(120.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 3)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            (if (playlist.source == SongSource.NETEASE) "网易云音乐" else "QQ 音乐") + " · ${load.value.size} 首",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onPlay(load.value, 0) }, enabled = load.value.isNotEmpty()) { Text("播放") }
                            FilledTonalButton(onClick = { onShuffle(load.value) }, enabled = load.value.isNotEmpty()) {
                                Icon(Icons.Default.Shuffle, null, Modifier.size(18.dp))
                            }
                            if (onDownloadAll != null) FilledTonalButton(onClick = { onDownloadAll(load.value) }, enabled = load.value.isNotEmpty()) {
                                Icon(Icons.Default.Download, "全部下载", Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            itemsIndexed(load.value, key = { i, s -> "$i:${s.key}" }) { i, s ->
                SongRow(s, s.key == currentMediaId, { onPlay(load.value, i) }, actions, index = i + 1)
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
    LaunchedEffect(qr?.state) {
        if (qr?.state == QrState.Success) {
            cloud.cancelQr()
            onDone()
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

        Box(
            Modifier.size(260.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val q = qr
            when {
                q == null || q.loading -> LoadingBox(Modifier.fillMaxSize())
                q.image != null -> Image(q.image.asImageBitmap(), contentDescription = "二维码", modifier = Modifier.fillMaxSize())
                else -> Text("二维码获取失败", color = Color.Black)
            }
        }
        Spacer(Modifier.height(20.dp))
        val hint = when (source) {
            SongSource.NETEASE -> "打开网易云音乐 App 扫码登录"
            else -> if (mode == "qq") "用手机 QQ 扫码登录" else "用微信扫码登录"
        }
        val status = when (qr?.state) {
            QrState.Scanned -> "已扫码，请在手机上确认"
            QrState.Expired -> "二维码已过期"
            QrState.Error -> qr?.message?.ifEmpty { "登录失败" } ?: "登录失败"
            QrState.Success -> "登录成功"
            else -> hint
        }
        Text(status, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        if (qr?.state == QrState.Expired || qr?.state == QrState.Error) {
            Button(onClick = { cloud.startQr(source, mode) }) { Text("刷新二维码") }
        }
        if (source == SongSource.NETEASE) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { cookieDialog = true }) { Text("用 Cookie 登录") }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "登录凭据加密保存在本机（Android Keystore），只用于访问对应平台。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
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

// ---------------- 设置 ----------------

@Composable
fun SettingsContent(
    cloud: CloudViewModel,
    settings: Settings,
    contentPadding: PaddingValues,
    onLogin: (SongSource) -> Unit,
    onRescan: () -> Unit,
    onClearCache: () -> Unit,
    downloadCount: Int = 0,
    onDownloads: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lrcFolder = remember { context.graph.lrcFolder }
    val lrcTree by lrcFolder.treeUri.collectAsStateWithLifecycle()
    val pickTree = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            lrcFolder.setTree(uri)
        }
    }
    val ne by cloud.neteaseAccount.collectAsStateWithLifecycle()
    val qqAcc by cloud.qqAccount.collectAsStateWithLifecycle()
    val onlineLyrics by settings.onlineLyrics.flow.collectAsStateWithLifecycle()
    val neQuality by settings.neteaseQuality.flow.collectAsStateWithLifecycle()
    val qqQuality by settings.qqQuality.flow.collectAsStateWithLifecycle()
    val cacheMb by settings.cacheLimitMb.flow.collectAsStateWithLifecycle()
    val autoContinue by settings.autoContinue.flow.collectAsStateWithLifecycle()
    val haptics by settings.haptics.flow.collectAsStateWithLifecycle()
    val coverTheme by settings.coverTheme.flow.collectAsStateWithLifecycle()
    val lyricsInNotif by settings.lyricsInNotification.flow.collectAsStateWithLifecycle()
    val crashCount = remember { io.github.gwj0323.klang.core.CrashLog.count(context) }
    var qualityDialog by remember { mutableStateOf<SongSource?>(null) }
    var cacheDialog by remember { mutableStateOf(false) }

    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    val lrcFolderName = lrcTree?.let { android.net.Uri.decode(it.lastPathSegment.orEmpty()).substringAfter(':').ifEmpty { "已选择" } }
    val error = MaterialTheme.colorScheme.error

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item { GroupHeader("账号") }
        item {
            AccountRow(0, 2, ne?.nickname, ne?.avatarUrl, "网易云音乐", { onLogin(SongSource.NETEASE) }) { cloud.logout(SongSource.NETEASE) }
        }
        item {
            AccountRow(1, 2, qqAcc?.nickname, null, "QQ 音乐", { onLogin(SongSource.QQ) }) { cloud.logout(SongSource.QQ) }
        }

        item { GroupHeader("播放与缓存") }
        item {
            GroupRow(
                0, 4, "网易云音质", icon = Icons.Default.HighQuality, iconColor = Color(0xFFE5484D),
                value = cloud.netease.qualities.firstOrNull { it.key == neQuality }?.label ?: neQuality, chevron = true,
            ) { qualityDialog = SongSource.NETEASE }
        }
        item {
            GroupRow(
                1, 4, "QQ 音乐音质", icon = Icons.Default.HighQuality, iconColor = Color(0xFF30A46C),
                value = cloud.qq.qualities.firstOrNull { it.key == qqQuality }?.label ?: qqQuality, chevron = true,
            ) { qualityDialog = SongSource.QQ }
        }
        item {
            GroupRow(
                2, 4, "缓存上限", icon = Icons.Default.Storage, iconColor = Color(0xFF8B8D98),
                value = "$cacheMb MB", chevron = true,
            ) { cacheDialog = true }
        }
        item {
            GroupRow(3, 4, "清除云端缓存", icon = Icons.Default.DeleteSweep, iconColor = Color(0xFFF76B15), titleColor = error, onClick = onClearCache)
        }
        item { GroupFooter("修改缓存上限后重启应用生效；超出上限时自动清除最久未播放的歌曲。") }

        item { GroupHeader("播放体验") }
        item {
            GroupRow(
                0, 4, "播完自动续播相似歌曲", icon = Icons.Default.AllInclusive, iconColor = Color(0xFF3E63DD),
                trailing = { Switch(checked = autoContinue, onCheckedChange = { settings.autoContinue.value = it }) },
            ) { settings.autoContinue.value = !autoContinue }
        }
        item {
            GroupRow(
                1, 4, "下载管理", icon = Icons.Default.Download, iconColor = Color(0xFF12A594),
                value = downloadCount.takeIf { it > 0 }?.let { "$it 首" }, chevron = true, onClick = onDownloads,
            )
        }
        item {
            GroupRow(
                2, 4, "触感反馈", icon = Icons.Default.Vibration, iconColor = Color(0xFFF76B15),
                trailing = { Switch(checked = haptics, onCheckedChange = { settings.haptics.value = it }) },
            ) { settings.haptics.value = !haptics }
        }
        item {
            GroupRow(
                3, 4, "主题色跟随封面", icon = Icons.Default.Palette, iconColor = Color(0xFF8E4EC6),
                trailing = { Switch(checked = coverTheme, onCheckedChange = { settings.coverTheme.value = it }) },
            ) { settings.coverTheme.value = !coverTheme }
        }
        item { GroupFooter("队列最后一首播放时，按当前歌曲自动接上相似歌曲（本地歌曲和私人 FM 不受影响）。") }

        item { GroupHeader("歌词") }
        item {
            GroupRow(
                0, 3, "联网获取本地歌曲的歌词", icon = Icons.Default.Subtitles, iconColor = Color(0xFF8E4EC6),
                trailing = { Switch(checked = onlineLyrics, onCheckedChange = { settings.onlineLyrics.value = it }) },
            ) { settings.onlineLyrics.value = !onlineLyrics }
        }
        item {
            GroupRow(
                1, 3, "通知栏 / 锁屏 / 车载显示歌词", icon = Icons.Default.Notifications, iconColor = Color(0xFFE5484D),
                trailing = { Switch(checked = lyricsInNotif, onCheckedChange = { settings.lyricsInNotification.value = it }) },
            ) { settings.lyricsInNotification.value = !lyricsInNotif }
        }
        item {
            GroupRow(
                2, 3, "本地歌词文件夹", icon = Icons.Default.Folder, iconColor = Color(0xFF0090FF),
                value = lrcFolderName ?: "未设置",
                chevron = lrcTree == null,
                trailing = if (lrcTree != null) ({ TextButton(onClick = { lrcFolder.setTree(null) }) { Text("移除", color = error) } }) else null,
            ) { pickTree.launch(null) }
        }
        item { GroupFooter("开启后通知栏、锁屏和车载蓝牙的歌名位置会显示当前这句歌词（歌手一栏显示歌名）。联网歌词来自网易云（逐字）和 LRCLIB，缓存在本机。文件夹里的 .lrc 按文件名匹配，优先于联网歌词。") }

        item { GroupHeader("曲库") }
        item { GroupRow(0, 1, "重新扫描本地音乐", icon = Icons.Default.Refresh, iconColor = Color(0xFF12A594), onClick = onRescan) }

        item { GroupHeader("关于") }
        item { GroupRow(0, 3, "版本", icon = Icons.Default.Info, iconColor = Color(0xFF3E63DD), value = versionName) }
        item {
            GroupRow(
                1, 3, "导出崩溃日志", icon = Icons.Default.BugReport, iconColor = Color(0xFF8B8D98),
                value = if (crashCount > 0) "$crashCount 份" else "无", chevron = crashCount > 0,
            ) {
                val intent = io.github.gwj0323.klang.core.CrashLog.shareIntent(context)
                if (intent != null) context.startActivity(android.content.Intent.createChooser(intent, "分享崩溃日志"))
            }
        }
        item {
            GroupRow(2, 3, "检查更新", icon = Icons.Default.SystemUpdate, iconColor = Color(0xFF30A46C), chevron = true) {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/gwj0323/klang-android/releases")))
            }
        }
        item { GroupFooter("崩溃日志只保存在本机，导出后由你决定发给谁。测试版在 GitHub 私有仓库发布，检查更新会打开发布页（需登录有权限的账号）。") }
        item { GroupFooter("Klang for Android · 第三方客户端，与网易云音乐、QQ 音乐官方无关。") }
        item { Spacer(Modifier.height(24.dp)) }
    }

    qualityDialog?.let { src ->
        val (options, current) = if (src == SongSource.NETEASE) cloud.netease.qualities to neQuality else cloud.qq.qualities to qqQuality
        QualityDialog(options, current, onDismiss = { qualityDialog = null }) {
            if (src == SongSource.NETEASE) settings.neteaseQuality.value = it else settings.qqQuality.value = it
            qualityDialog = null
        }
    }
    if (cacheDialog) {
        QualityDialog(
            listOf(512, 1024, 2048, 4096, 8192).map { Quality(it.toString(), "$it MB") },
            cacheMb.toString(),
            onDismiss = { cacheDialog = false },
        ) {
            settings.cacheLimitMb.value = it.toInt()
            cacheDialog = false
        }
    }
}

@Composable
private fun AccountRow(index: Int, count: Int, name: String?, avatar: String?, platform: String, onLogin: () -> Unit, onLogout: () -> Unit) {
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

@Composable
fun QualityDialog(options: List<Quality>, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        text = {
            Column {
                options.forEach { q ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(q.key) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = q.key == current, onClick = { onPick(q.key) })
                        Text(q.label)
                    }
                }
            }
        },
    )
}
