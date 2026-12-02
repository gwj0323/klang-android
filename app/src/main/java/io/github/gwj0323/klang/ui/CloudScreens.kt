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
import androidx.compose.material.icons.filled.Search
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

@Composable
fun SearchContent(
    cloud: CloudViewModel,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
) {
    val query by cloud.searchQuery.collectAsStateWithLifecycle()
    val source by cloud.searchSource.collectAsStateWithLifecycle()
    val results by cloud.searchResults.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        OutlinedTextField(
            value = query,
            onValueChange = cloud::setSearchQuery,
            placeholder = { Text("搜索歌曲、歌手、专辑") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { cloud.search() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SongSource.NETEASE to "网易云", SongSource.QQ to "QQ 音乐", SongSource.LOCAL to "本地").forEach { (s, label) ->
                FilterChip(selected = source == s, onClick = { cloud.setSearchSource(s) }, label = { Text(label) })
            }
        }
        when (val r = results) {
            Load.Idle -> CenterMessage(Modifier.fillMaxSize(), "输入关键词后按搜索")
            Load.Loading -> LoadingBox()
            is Load.Failed -> CenterMessage(Modifier.fillMaxSize(), "搜索失败", r.message, "重试", cloud::search)
            is Load.Done -> if (r.value.isEmpty()) CenterMessage(Modifier.fillMaxSize(), "没有找到相关歌曲") else LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(r.value, key = { _, s -> s.key }) { i, s ->
                    SongRow(s, s.key == currentMediaId, { onPlay(r.value, i) }, actions)
                }
            }
        }
    }
}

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

// ---------------- 我的 ----------------

@Composable
fun MeContent(
    cloud: CloudViewModel,
    settings: Settings,
    contentPadding: PaddingValues,
    onLogin: (SongSource) -> Unit,
    onOpenPlaylist: (CloudPlaylist) -> Unit,
    onRescan: () -> Unit,
    onClearCache: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenEffects: () -> Unit,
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
    val home by cloud.home.collectAsStateWithLifecycle()
    val onlineLyrics by settings.onlineLyrics.flow.collectAsStateWithLifecycle()
    val neQuality by settings.neteaseQuality.flow.collectAsStateWithLifecycle()
    val qqQuality by settings.qqQuality.flow.collectAsStateWithLifecycle()
    val cacheMb by settings.cacheLimitMb.flow.collectAsStateWithLifecycle()
    var qualityDialog by remember { mutableStateOf<SongSource?>(null) }
    var cacheDialog by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item { SectionTitle("账号") }
        item {
            AccountRow(
                name = ne?.nickname, avatar = ne?.avatarUrl, platform = "网易云音乐",
                onLogin = { onLogin(SongSource.NETEASE) }, onLogout = { cloud.logout(SongSource.NETEASE) },
            )
        }
        item {
            AccountRow(
                name = qqAcc?.nickname, avatar = null, platform = "QQ 音乐",
                onLogin = { onLogin(SongSource.QQ) }, onLogout = { cloud.logout(SongSource.QQ) },
            )
        }
        val liked = listOfNotNull(
            (home.neteasePlaylists as? Load.Done)?.value?.firstOrNull { it.isLiked },
            (home.qqPlaylists as? Load.Done)?.value?.firstOrNull { it.isLiked },
        )
        if (liked.isNotEmpty()) {
            item { SectionTitle("我喜欢") }
            liked.forEach { p -> item(key = "liked:${p.source.key}") { PlaylistRow(p) { onOpenPlaylist(p) } } }
        }

        item { SectionTitle("播放") }
        item {
            ListItem(
                headlineContent = { Text("网易云音质") },
                supportingContent = { Text(cloud.netease.qualities.firstOrNull { it.key == neQuality }?.label ?: neQuality) },
                modifier = Modifier.clickable { qualityDialog = SongSource.NETEASE },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("QQ 音乐音质") },
                supportingContent = { Text(cloud.qq.qualities.firstOrNull { it.key == qqQuality }?.label ?: qqQuality) },
                modifier = Modifier.clickable { qualityDialog = SongSource.QQ },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("云端缓存上限") },
                supportingContent = { Text("$cacheMb MB（重启后生效），超出后清除最久未播放的歌曲") },
                modifier = Modifier.clickable { cacheDialog = true },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("清除云端缓存") },
                modifier = Modifier.clickable(onClick = onClearCache),
            )
        }

        item { SectionTitle("歌词与曲库") }
        item {
            ListItem(
                headlineContent = { Text("联网获取本地歌曲的歌词") },
                supportingContent = { Text("从网易云（逐字歌词）和 LRCLIB 匹配，缓存在本机") },
                trailingContent = { Switch(checked = onlineLyrics, onCheckedChange = { settings.onlineLyrics.value = it }) },
            )
        }
        item {
            ListItem(headlineContent = { Text("重新扫描本地音乐") }, modifier = Modifier.clickable(onClick = onRescan))
        }
        item {
            ListItem(
                headlineContent = { Text("本地歌词文件夹") },
                supportingContent = {
                    Text(
                        lrcTree?.let { android.net.Uri.decode(it.lastPathSegment.orEmpty()).substringAfter(':') }
                            ?.let { "已选择：$it（按文件名匹配 .lrc，优先于联网歌词）" }
                            ?: "选择存放 .lrc 的文件夹（系统限制，需要授权一次）",
                    )
                },
                trailingContent = if (lrcTree != null) ({ TextButton(onClick = { lrcFolder.setTree(null) }) { Text("移除") } }) else null,
                modifier = Modifier.clickable { pickTree.launch(null) },
            )
        }

        item { SectionTitle("音效与统计") }
        item {
            ListItem(
                headlineContent = { Text("均衡器与音效") },
                supportingContent = { Text("5 段均衡器、AutoEq 耳机补偿、信号路径") },
                modifier = Modifier.clickable(onClick = onOpenEffects),
            )
        }
        item {
            ListItem(
                headlineContent = { Text("听歌统计") },
                supportingContent = { Text("收听时长、最常听的歌曲和歌手（只保存在本机）") },
                modifier = Modifier.clickable(onClick = onOpenStats),
            )
        }
        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        item {
            Text(
                "Klang for Android · 第三方客户端，与网易云音乐、QQ 音乐官方无关",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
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
private fun AccountRow(name: String?, avatar: String?, platform: String, onLogin: () -> Unit, onLogout: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RemoteArtwork(avatar, CircleShape, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name ?: "未登录", style = MaterialTheme.typography.bodyLarge)
            Text(platform, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (name == null) Button(onClick = onLogin) { Text("登录") } else OutlinedButton(onClick = onLogout) { Text("退出") }
    }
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
