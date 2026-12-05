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
                    subtitle = (if (playlist.source == SongSource.NETEASE) "网易云音乐" else "QQ 音乐") + " · ${load.value.size} 首",
                    songs = load.value,
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    onDownloadAll = onDownloadAll,
                )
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
    var themeDialog by remember { mutableStateOf(false) }
    val themeMode by settings.themeMode.flow.collectAsStateWithLifecycle()
    val liquidGlass by settings.liquidGlass.flow.collectAsStateWithLifecycle()
    val themeModes = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")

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
                value = if (cacheMb >= 1024) "${cacheMb / 1024} GB" else "$cacheMb MB", chevron = true,
            ) { cacheDialog = true }
        }
        item {
            GroupRow(3, 4, "清除云端缓存", icon = Icons.Default.DeleteSweep, iconColor = Color(0xFFF76B15), titleColor = error, onClick = onClearCache)
        }
        item { GroupFooter("修改上限后需重启应用") }

        item { GroupHeader("外观") }
        item {
            GroupRow(
                0, 3, "深色模式", icon = Icons.Default.DarkMode, iconColor = Color(0xFF3A3F4B),
                value = themeModes.firstOrNull { it.first == themeMode }?.second, chevron = true,
            ) { themeDialog = true }
        }
        item {
            GroupRow(
                1, 3, "主题色跟随封面", icon = Icons.Default.Palette, iconColor = Color(0xFF8E4EC6),
                trailing = { Switch(checked = coverTheme, onCheckedChange = { settings.coverTheme.value = it }) },
            ) { settings.coverTheme.value = !coverTheme }
        }
        item {
            GroupRow(
                2, 3, "液态玻璃导航栏", icon = Icons.Default.BlurOn, iconColor = Color(0xFF0090FF),
                trailing = { Switch(checked = liquidGlass, onCheckedChange = { settings.liquidGlass.value = it }) },
            ) { settings.liquidGlass.value = !liquidGlass }
        }
        item { GroupFooter("关闭液态玻璃后底栏改用普通底色，更省电") }

        item { GroupHeader("播放体验") }
        item {
            GroupRow(
                0, 3, "自动续播", icon = Icons.Default.AllInclusive, iconColor = Color(0xFF3E63DD),
                trailing = { Switch(checked = autoContinue, onCheckedChange = { settings.autoContinue.value = it }) },
            ) { settings.autoContinue.value = !autoContinue }
        }
        item {
            GroupRow(
                1, 3, "下载管理", icon = Icons.Default.Download, iconColor = Color(0xFF12A594),
                value = downloadCount.takeIf { it > 0 }?.let { "$it 首" }, chevron = true, onClick = onDownloads,
            )
        }
        item {
            GroupRow(
                2, 3, "触感反馈", icon = Icons.Default.Vibration, iconColor = Color(0xFFF76B15),
                trailing = { Switch(checked = haptics, onCheckedChange = { settings.haptics.value = it }) },
            ) { settings.haptics.value = !haptics }
        }
        item { GroupFooter("播完后自动播放相似歌曲") }

        item { GroupHeader("歌词") }
        item {
            GroupRow(
                0, 3, "本地歌曲在线匹配歌词", icon = Icons.Default.Subtitles, iconColor = Color(0xFF8E4EC6),
                trailing = { Switch(checked = onlineLyrics, onCheckedChange = { settings.onlineLyrics.value = it }) },
            ) { settings.onlineLyrics.value = !onlineLyrics }
        }
        item {
            GroupRow(
                1, 3, "锁屏和通知栏歌词", icon = Icons.Default.Notifications, iconColor = Color(0xFFE5484D),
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
        item { GroupFooter(".lrc 文件按文件名匹配") }

        item { GroupHeader("曲库") }
        item { GroupRow(0, 1, "重新扫描本地音乐", icon = Icons.Default.Refresh, iconColor = Color(0xFF12A594), onClick = onRescan) }

        item { GroupHeader("关于") }
        item { AboutCard(versionName) }
        item { Spacer(Modifier.height(12.dp)) }
        item {
            GroupRow(0, 3, "项目主页", icon = Icons.Default.Info, iconColor = Color(0xFF3E63DD), value = "GitHub", chevron = true) {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/gwj0323/klang-android")))
            }
        }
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
        item { GroupFooter("第三方客户端，与网易云音乐、QQ 音乐无关") }
        item { Spacer(Modifier.height(24.dp)) }
    }

    qualityDialog?.let { src ->
        val (options, current) = if (src == SongSource.NETEASE) cloud.netease.qualities to neQuality else cloud.qq.qualities to qqQuality
        ChoiceSheet(
            title = if (src == SongSource.NETEASE) "网易云音质" else "QQ 音乐音质",
            options = options.map { it.key to it.label },
            current = current,
            onPick = { if (src == SongSource.NETEASE) settings.neteaseQuality.value = it else settings.qqQuality.value = it },
            onDismiss = { qualityDialog = null },
        )
    }
    if (themeDialog) {
        ChoiceSheet(
            title = "深色模式",
            options = themeModes,
            current = themeMode,
            onPick = { settings.themeMode.value = it },
            onDismiss = { themeDialog = false },
        )
    }
    if (cacheDialog) {
        ChoiceSheet(
            title = "缓存上限",
            options = listOf(512, 1024, 2048, 4096, 8192).map { it.toString() to if (it >= 1024) "${it / 1024} GB" else "$it MB" },
            current = cacheMb.toString(),
            onPick = { settings.cacheLimitMb.value = it.toInt() },
            onDismiss = { cacheDialog = false },
        )
    }
}

/** 关于卡片：应用图标（与 WinUI 版同一套图形）+ 名称、版本、作者。 */
@Composable
private fun AboutCard(versionName: String) {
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

