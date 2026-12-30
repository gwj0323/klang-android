package io.github.gwj0323.klang.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.gwj0323.klang.CloudViewModel
import io.github.gwj0323.klang.core.Settings
import io.github.gwj0323.klang.data.StorageKind
import io.github.gwj0323.klang.data.StorageScanner
import io.github.gwj0323.klang.data.StorageUsage
import io.github.gwj0323.klang.graph
import io.github.gwj0323.klang.model.SongSource
import io.github.gwj0323.klang.playback.UsbExclusiveStatus
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 设置的分类（首页是分类列表，点进去是各自的二级页）。 */
enum class SettingsPage(val title: String, val subtitle: String, val icon: ImageVector, val color: Color) {
    ACCOUNT("多平台账号", "网易云音乐、QQ 音乐、哔哩哔哩", Icons.Outlined.Person, Color(0xFFE5484D)),
    PLAYBACK("播放", "续播、淡入淡出、耳机与音频焦点", Icons.Outlined.PlayCircle, Color(0xFF3E63DD)),
    AUDIO("音质与音频输出", "默认音质、USB 独占、音效", Icons.Outlined.GraphicEq, Color(0xFF30A46C)),
    STORAGE("下载与存储", "下载管理、占用分布与清理", Icons.Outlined.Storage, Color(0xFFF76B15)),
    LYRICS("歌词", "在线歌词、翻译、通知栏歌词", Icons.Outlined.Lyrics, Color(0xFF8E4EC6)),
    APPEARANCE("外观与交互", "深色模式、液态玻璃、触感反馈", Icons.Outlined.Palette, Color(0xFF0090FF)),
    LIBRARY("曲库", "默认页面、重新扫描", Icons.Outlined.LibraryMusic, Color(0xFF12A594)),
    ABOUT("关于", "版本、检查更新、崩溃日志", Icons.Outlined.Info, Color(0xFF8B8D98)),
}

@Composable
fun SettingsContent(
    page: SettingsPage?,
    cloud: CloudViewModel,
    settings: Settings,
    contentPadding: PaddingValues,
    onOpenPage: (SettingsPage) -> Unit,
    onLogin: (SongSource) -> Unit,
    onRescan: () -> Unit,
    onDownloads: () -> Unit,
    onEffects: () -> Unit,
    onMessage: (String) -> Unit,
    downloadCount: Int = 0,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        when (page) {
            null -> settingsHome(cloud, onOpenPage)
            SettingsPage.ACCOUNT -> item { AccountPage(cloud, onLogin) }
            SettingsPage.PLAYBACK -> item { PlaybackPage(settings) }
            SettingsPage.AUDIO -> item { AudioPage(cloud, settings, onEffects) }
            SettingsPage.STORAGE -> item { StoragePage(settings, downloadCount, onDownloads, onMessage) }
            SettingsPage.LYRICS -> item { LyricsPage(settings) }
            SettingsPage.APPEARANCE -> item { AppearancePage(settings) }
            SettingsPage.LIBRARY -> item { LibraryPage(settings, onRescan) }
            SettingsPage.ABOUT -> item { AboutPage(settings, onMessage) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---------------- 首页：分类列表 ----------------

private fun LazyListScope.settingsHome(cloud: CloudViewModel, onOpenPage: (SettingsPage) -> Unit) {
    item {
        val ne by cloud.neteaseAccount.collectAsStateWithLifecycle()
        val qq by cloud.qqAccount.collectAsStateWithLifecycle()
        val bili by cloud.biliAccount.collectAsStateWithLifecycle()
        // 顶部账号卡片：已登录显示头像和昵称，点进账号页
        val name = ne?.nickname ?: qq?.nickname ?: bili?.nickname
        Spacer(Modifier.height(8.dp))
        GroupRow(
            0, 1, name ?: "未登录",
            leading = { RemoteArtwork(ne?.avatarUrl ?: bili?.avatarUrl, CircleShape, Modifier.size(52.dp)) },
            subtitle = listOfNotNull(ne?.let { "网易云音乐" }, qq?.let { "QQ 音乐" }, bili?.let { "哔哩哔哩" }).joinToString(" · ").ifEmpty { "登录后可同步歌单、喜欢和每日推荐" },
            dividerStart = 82.dp,
            chevron = true,
        ) { onOpenPage(SettingsPage.ACCOUNT) }
        Spacer(Modifier.height(20.dp))
    }
    val pages = SettingsPage.entries.filter { it != SettingsPage.ACCOUNT }
    pages.forEachIndexed { i, p ->
        item(key = p.name) {
            GroupRow(i, pages.size, p.title, icon = p.icon, iconColor = p.color, subtitle = p.subtitle, chevron = true) { onOpenPage(p) }
        }
    }
}

// ---------------- 各分类 ----------------

@Composable
private fun AccountPage(cloud: CloudViewModel, onLogin: (SongSource) -> Unit) {
    val ne by cloud.neteaseAccount.collectAsStateWithLifecycle()
    val qq by cloud.qqAccount.collectAsStateWithLifecycle()
    val bili by cloud.biliAccount.collectAsStateWithLifecycle()
    Column {
        GroupHeader("音乐平台")
        AccountRow(0, 3, ne?.nickname, ne?.avatarUrl, "网易云音乐", { onLogin(SongSource.NETEASE) }) { cloud.logout(SongSource.NETEASE) }
        AccountRow(1, 3, qq?.nickname, null, "QQ 音乐", { onLogin(SongSource.QQ) }) { cloud.logout(SongSource.QQ) }
        AccountRow(2, 3, bili?.nickname, bili?.avatarUrl, "哔哩哔哩", { onLogin(SongSource.BILIBILI) }) { cloud.logout(SongSource.BILIBILI) }
        GroupFooter("登录信息只保存在本机（加密存储），不会上传到任何第三方")
    }
}

@Composable
private fun PlaybackPage(settings: Settings) {
    val autoContinue by settings.autoContinue.flow.collectAsStateWithLifecycle()
    val fade by settings.fadePlayPause.flow.collectAsStateWithLifecycle()
    val skipSilence by settings.skipSilence.flow.collectAsStateWithLifecycle()
    val noisy by settings.pauseOnNoisy.flow.collectAsStateWithLifecycle()
    val mix by settings.mixWithOthers.flow.collectAsStateWithLifecycle()
    Column {
        GroupHeader("播放")
        SwitchRow(0, 3, "自动续播", Icons.Outlined.AllInclusive, Color(0xFF3E63DD), autoContinue, "队列播完后接着播放相似歌曲") { settings.autoContinue.value = it }
        SwitchRow(1, 3, "播放 / 暂停淡入淡出", Icons.Outlined.VolumeDown, Color(0xFF8E4EC6), fade, "暂停时音量渐弱，继续时渐强") { settings.fadePlayPause.value = it }
        SwitchRow(2, 3, "跳过静音片段", Icons.Outlined.FastForward, Color(0xFFF76B15), skipSilence, "自动跳过歌曲开头、结尾和中间的长静音") { settings.skipSilence.value = it }

        GroupHeader("耳机与其他应用")
        SwitchRow(0, 2, "拔出耳机时暂停", Icons.Outlined.Headphones, Color(0xFF12A594), noisy, "有线耳机拔出或蓝牙断开时暂停，避免外放") { settings.pauseOnNoisy.value = it }
        SwitchRow(1, 2, "与其他应用同时播放", Icons.Outlined.VolumeUp, Color(0xFF0090FF), mix, "导航播报、视频等声音不会让这里暂停") { settings.mixWithOthers.value = it }
        GroupFooter("睡眠定时在播放页右上角的菜单里")
    }
}

@Composable
private fun AudioPage(cloud: CloudViewModel, settings: Settings, onEffects: () -> Unit) {
    val neQuality by settings.neteaseQuality.flow.collectAsStateWithLifecycle()
    val qqQuality by settings.qqQuality.flow.collectAsStateWithLifecycle()
    val biliQuality by settings.biliQuality.flow.collectAsStateWithLifecycle()
    val usbOn by settings.usbExclusive.flow.collectAsStateWithLifecycle()
    val usb by UsbExclusiveStatus.state.collectAsStateWithLifecycle()
    var qualityDialog by remember { mutableStateOf<SongSource?>(null) }
    Column {
        GroupHeader("默认音质")
        GroupRow(
            0, 3, "网易云音乐", icon = Icons.Outlined.HighQuality, iconColor = Color(0xFFE5484D),
            value = cloud.netease.qualities.firstOrNull { it.key == neQuality }?.label ?: neQuality, chevron = true,
        ) { qualityDialog = SongSource.NETEASE }
        GroupRow(
            1, 3, "QQ 音乐", icon = Icons.Outlined.HighQuality, iconColor = Color(0xFF30A46C),
            value = cloud.qq.qualities.firstOrNull { it.key == qqQuality }?.label ?: qqQuality, chevron = true,
        ) { qualityDialog = SongSource.QQ }
        GroupRow(
            2, 3, "哔哩哔哩", icon = Icons.Outlined.HighQuality, iconColor = Color(0xFFFB7299),
            value = cloud.bili.qualities.firstOrNull { it.key == biliQuality }?.label ?: biliQuality, chevron = true,
        ) { qualityDialog = SongSource.BILIBILI }
        GroupFooter("没有对应音质时自动降一档；会员音质需要登录会员账号。B 站 Hi-Res 无损和杜比全景声需要大会员")

        GroupHeader("音频输出")
        val usbSubtitle = when {
            !usb.supported -> "需要 Android 14 及以上"
            usb.device == null -> usb.detail.ifEmpty { "未连接 USB 音频设备" }
            else -> "${usb.device} · ${usb.detail}"
        }
        GroupRow(
            0, 2, "USB 独占输出", icon = Icons.Outlined.Usb, iconColor = if (usb.active) Color(0xFF30A46C) else Color(0xFF3A3F4B),
            subtitle = usbSubtitle,
            trailing = { Switch(checked = usbOn && usb.supported, enabled = usb.supported, onCheckedChange = { settings.usbExclusive.value = it }) },
        ) { if (usb.supported) settings.usbExclusive.value = !usbOn }
        GroupRow(1, 2, "音效与信号路径", icon = Icons.Outlined.Equalizer, iconColor = Color(0xFF8E4EC6), subtitle = "均衡器、空间音效、查看实际输出格式", chevron = true, onClick = onEffects)
        GroupFooter(
            "接 USB 解码器（DAC）时绕过系统混音和重采样，按歌曲原始采样率直接送到解码器。" +
                "独占期间其他应用的声音不会播放。想要比特完美输出，请同时关闭音效。" +
                (usb.formats.takeIf { it.isNotEmpty() }?.let { "\n设备支持：" + it.take(8).joinToString("、") + if (it.size > 8) " 等" else "" } ?: ""),
        )
    }
    qualityDialog?.let { src ->
        val (options, current) = when (src) {
            SongSource.NETEASE -> cloud.netease.qualities to neQuality
            SongSource.BILIBILI -> cloud.bili.qualities to biliQuality
            else -> cloud.qq.qualities to qqQuality
        }
        ChoiceSheet(
            title = when (src) {
                SongSource.NETEASE -> "网易云音质"
                SongSource.BILIBILI -> "哔哩哔哩音质"
                else -> "QQ 音乐音质"
            },
            options = options.map { it.key to it.label },
            current = current,
            onPick = {
                when (src) {
                    SongSource.NETEASE -> settings.neteaseQuality.value = it
                    SongSource.BILIBILI -> settings.biliQuality.value = it
                    else -> settings.qqQuality.value = it
                }
            },
            onDismiss = { qualityDialog = null },
        )
    }
}

private val storageColors = mapOf(
    StorageKind.AUDIO to Color(0xFF3E63DD),
    StorageKind.DOWNLOADS to Color(0xFF12A594),
    StorageKind.IMAGES to Color(0xFFF76B15),
    StorageKind.LYRICS to Color(0xFF8E4EC6),
    StorageKind.LISTS to Color(0xFF0090FF),
    StorageKind.OTHER to Color(0xFF8B8D98),
)

@Composable
private fun StoragePage(settings: Settings, downloadCount: Int, onDownloads: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheMb by settings.cacheLimitMb.flow.collectAsStateWithLifecycle()
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf<StorageKind?>(null) }
    var cacheDialog by remember { mutableStateOf(false) }
    LaunchedEffect(reload) { usage = StorageScanner.scan(context) }

    Column {
        GroupHeader("存储占用")
        StorageCard(usage)
        Spacer(Modifier.height(12.dp))
        val kinds = StorageKind.entries
        kinds.forEachIndexed { i, k ->
            val size = usage?.parts?.get(k)
            GroupRow(
                i, kinds.size, k.label,
                leading = { Box(Modifier.size(12.dp).clip(CircleShape).background(storageColors.getValue(k))) },
                subtitle = k.hint,
                value = size?.let { StorageScanner.format(it) } ?: "…",
                dividerStart = 42.dp,
                trailing = {
                    when {
                        k == StorageKind.DOWNLOADS -> TextButton(onClick = onDownloads) { Text("管理") }
                        k.clearable -> TextButton(enabled = (size ?: 0) > 0, onClick = { confirm = k }) { Text("清除") }
                    }
                },
            )
        }
        GroupFooter("清除缓存不会影响已下载的歌曲、歌单和登录状态")

        GroupHeader("下载与缓存")
        GroupRow(
            0, 2, "下载管理", icon = Icons.Outlined.Download, iconColor = Color(0xFF12A594),
            value = downloadCount.takeIf { it > 0 }?.let { "$it 首" }, chevron = true, onClick = onDownloads,
        )
        GroupRow(
            1, 2, "歌曲缓存上限", icon = Icons.Outlined.Storage, iconColor = Color(0xFF3E63DD),
            value = if (cacheMb >= 1024) "${cacheMb / 1024} GB" else "$cacheMb MB", chevron = true,
        ) { cacheDialog = true }
        GroupFooter("超过上限时自动删除最久没听的歌曲缓存；修改后重启应用生效")
    }

    confirm?.let { k ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("清除${k.label}？") },
            text = { Text("将释放 ${usage?.parts?.get(k)?.let { StorageScanner.format(it) } ?: "—"}。之后用到时会重新下载。") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch {
                        val freed = StorageScanner.clear(context, k)
                        onMessage("已清除${k.label}，释放 ${StorageScanner.format(freed)}")
                        reload++
                    }
                }) { Text("清除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
    if (cacheDialog) {
        ChoiceSheet(
            title = "歌曲缓存上限",
            options = listOf(512, 1024, 2048, 4096, 8192).map { it.toString() to if (it >= 1024) "${it / 1024} GB" else "$it MB" },
            current = cacheMb.toString(),
            onPick = { settings.cacheLimitMb.value = it.toInt() },
            onDismiss = { cacheDialog = false },
        )
    }
}

/** 总占用 + 分段条形图（各类按比例）+ 手机剩余空间。 */
@Composable
private fun StorageCard(usage: StorageUsage?) {
    val scheme = MaterialTheme.colorScheme
    val total = usage?.appTotal ?: 0
    // 数据到了以后条形从左向右展开
    val grow by animateFloatAsState(if (usage == null) 0f else 1f, Motion.emphasized(600), label = "storage-bar")
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainer)
            .padding(18.dp),
    ) {
        Text("Klang 已占用", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Text(
            if (usage == null) "正在计算…" else StorageScanner.format(total),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(scheme.surfaceContainerHighest),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (usage != null && total > 0) {
                val shown = usage.parts.filter { it.value > 0 }
                Row(Modifier.fillMaxWidth(grow).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    shown.forEach { (k, v) ->
                        // 很小的一类也至少留一条细线，看得出它存在
                        Box(Modifier.weight((v.toFloat() / total).coerceAtLeast(0.01f)).fillMaxHeight().background(storageColors.getValue(k)))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (usage != null && usage.totalBytes > 0) {
            Text(
                "手机剩余 ${StorageScanner.format(usage.freeBytes)}，共 ${StorageScanner.format(usage.totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LyricsPage(settings: Settings) {
    val context = LocalContext.current
    val lrcFolder = remember { context.graph.lrcFolder }
    val lrcTree by lrcFolder.treeUri.collectAsStateWithLifecycle()
    val pickTree = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            lrcFolder.setTree(uri)
        }
    }
    val online by settings.onlineLyrics.flow.collectAsStateWithLifecycle()
    val notif by settings.lyricsInNotification.flow.collectAsStateWithLifecycle()
    val translation by settings.showTranslation.flow.collectAsStateWithLifecycle()
    val roma by settings.showRoma.flow.collectAsStateWithLifecycle()
    val wordLyrics by settings.wordLyrics.flow.collectAsStateWithLifecycle()
    val folderName = lrcTree?.let { android.net.Uri.decode(it.lastPathSegment.orEmpty()).substringAfter(':').ifEmpty { "已选择" } }
    Column {
        GroupHeader("显示")
        SwitchRow(0, 3, "逐字歌词", Icons.Outlined.Lyrics, Color(0xFFE5484D), wordLyrics, "按字点亮演唱进度；关闭后按行显示") { settings.wordLyrics.value = it }
        SwitchRow(1, 3, "显示翻译", Icons.Outlined.Translate, Color(0xFF0090FF), translation, null) { settings.showTranslation.value = it }
        SwitchRow(2, 3, "显示罗马音", Icons.Outlined.Translate, Color(0xFF8E4EC6), roma, "日语、韩语歌曲的读音") { settings.showRoma.value = it }

        GroupHeader("来源")
        SwitchRow(0, 2, "本地歌曲在线匹配歌词", Icons.Outlined.Subtitles, Color(0xFF30A46C), online, "按歌名和歌手搜索网易云和 LRCLIB 的歌词") { settings.onlineLyrics.value = it }
        GroupRow(
            1, 2, "本地歌词文件夹", icon = Icons.Outlined.Folder, iconColor = Color(0xFFF76B15),
            value = folderName ?: "未设置",
            chevron = lrcTree == null,
            trailing = if (lrcTree != null) ({ TextButton(onClick = { lrcFolder.setTree(null) }) { Text("移除", color = MaterialTheme.colorScheme.error) } }) else null,
        ) { pickTree.launch(null) }
        GroupFooter(".lrc 文件按文件名匹配，优先于在线歌词")

        GroupHeader("系统")
        SwitchRow(0, 1, "锁屏和通知栏歌词", Icons.Outlined.Notifications, Color(0xFFE5484D), notif, "通知栏、锁屏和车载蓝牙的标题显示当前歌词") { settings.lyricsInNotification.value = it }
    }
}

@Composable
private fun AppearancePage(settings: Settings) {
    val themeMode by settings.themeMode.flow.collectAsStateWithLifecycle()
    val coverTheme by settings.coverTheme.flow.collectAsStateWithLifecycle()
    val glass by settings.liquidGlass.flow.collectAsStateWithLifecycle()
    val haptics by settings.haptics.flow.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // 从系统设置回来时重新看一次
    var hapticsOff by remember { mutableStateOf(systemHapticsOff(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        hapticsOff = systemHapticsOff(context)
        onPauseOrDispose {}
    }
    val predictiveBack by settings.predictiveBack.flow.collectAsStateWithLifecycle()
    var themeDialog by remember { mutableStateOf(false) }
    val themeModes = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")
    Column {
        GroupHeader("显示")
        GroupRow(
            0, 3, "深色模式", icon = Icons.Outlined.DarkMode, iconColor = Color(0xFF3A3F4B),
            value = themeModes.firstOrNull { it.first == themeMode }?.second, chevron = true,
        ) { themeDialog = true }
        SwitchRow(1, 3, "主题色跟随封面", Icons.Outlined.Palette, Color(0xFF8E4EC6), coverTheme, "按钮和高亮颜色取自当前歌曲封面") { settings.coverTheme.value = it }
        SwitchRow(2, 3, "液态玻璃导航栏", Icons.Outlined.BlurOn, Color(0xFF0090FF), glass, "关闭后底栏改用普通底色，更省电") { settings.liquidGlass.value = it }

        if (glass) {
            GroupHeader("玻璃通透度")
            GlassClarityCard(settings)
            GroupFooter("越通透，压在封面上的文字越不容易看清")
        }

        GroupHeader("交互")
        SwitchRow(0, 2, "触感反馈", Icons.Outlined.Vibration, Color(0xFFF76B15), haptics, if (haptics && hapticsOff) "系统的触摸振动关着，要先在系统设置里打开" else "切歌、拖动进度、点按按钮时轻微振动") {
            settings.haptics.value = it
            // 打开时马上振一下，能直接感觉到
            if (it) vibrate(context, HapticKind.Toggle)
        }
        SwitchRow(1, 2, "预见式返回", Icons.AutoMirrored.Outlined.ArrowBack, Color(0xFF12A594), predictiveBack, "返回手势时页面跟手滑开，可预览上一页") { settings.predictiveBack.value = it }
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
}

/** 通透度滑块。设置页背景是纯色，底栏上看不出变化，所以上面放一小块花的背景当预览。 */
@Composable
private fun GlassClarityCard(settings: Settings) {
    val saved by settings.glassClarity.flow.collectAsStateWithLifecycle()
    val backdrop = rememberLayerBackdrop()
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(groupShape(0, 1))
            .background(scheme.surfaceContainer),
    ) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .layerBackdrop(backdrop)
                    .drawBehind {
                        drawRect(Brush.linearGradient(listOf(Color(0xFFFFB86B), Color(0xFFE5484D), Color(0xFF3E63DD))))
                        val r = size.height
                        drawCircle(Color(0xFFFFF1C9), r * 0.34f, Offset(size.width * 0.2f, r * 0.42f))
                        drawCircle(Color(0xFF12A594), r * 0.42f, Offset(size.width * 0.52f, r * 0.82f))
                        drawCircle(Color(0xFF1B1F3B), r * 0.3f, Offset(size.width * 0.78f, r * 0.36f))
                    },
            )
            ProvideBackdrop(backdrop) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp)
                        .height(DockHeight)
                        .liquidGlass(RoundedCornerShape(50))
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("歌名", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = scheme.onSurface)
                        Text("歌手", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = saved.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt()
                    if (n != saved) settings.glassClarity.value = n
                },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f).semantics { contentDescription = "玻璃通透度" },
            )
            Text(
                "$saved%",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp),
            )
        }
    }
}

@Composable
private fun LibraryPage(settings: Settings, onRescan: () -> Unit) {
    val defaultView by settings.libraryDefaultView.flow.collectAsStateWithLifecycle()
    var viewDialog by remember { mutableStateOf(false) }
    Column {
        GroupHeader("曲库")
        GroupRow(
            0, 2, "打开曲库时显示", icon = Icons.Outlined.LibraryMusic, iconColor = Color(0xFF12A594),
            value = LibraryView.entries.firstOrNull { it.name == defaultView }?.label ?: "歌单", chevron = true,
        ) { viewDialog = true }
        GroupRow(1, 2, "重新扫描本地音乐", icon = Icons.Outlined.Refresh, iconColor = Color(0xFF3E63DD), onClick = onRescan)
        GroupFooter("新复制到手机里的歌曲一般会自动出现；没出现时手动扫描一次")
    }
    if (viewDialog) {
        ChoiceSheet(
            title = "打开曲库时显示",
            options = LibraryView.entries.map { it.name to it.label },
            current = defaultView,
            onPick = { settings.libraryDefaultView.value = it },
            onDismiss = { viewDialog = false },
        )
    }
}

@Composable
private fun AboutPage(settings: Settings, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember { context.graph.updater }
    val autoUpdate by settings.autoUpdateCheck.flow.collectAsStateWithLifecycle()
    var checking by remember { mutableStateOf(false) }
    val versionName = updater.currentVersion
    val crashCount = remember { io.github.gwj0323.klang.core.CrashLog.count(context) }
    fun open(url: String) = context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
    Column {
        Spacer(Modifier.height(12.dp))
        AboutCard(versionName)
        Spacer(Modifier.height(20.dp))
        GroupRow(0, 4, "项目主页", icon = Icons.Outlined.Info, iconColor = Color(0xFF3E63DD), value = "GitHub", chevron = true) {
            open("https://github.com/gwj0323/klang-android")
        }
        GroupRow(
            1, 4, "检查更新", icon = Icons.Outlined.SystemUpdate, iconColor = Color(0xFF30A46C),
            value = if (checking) "正在检查…" else null, chevron = !checking,
        ) {
            if (!checking) scope.launch {
                checking = true
                // 有新版本时由更新弹窗显示
                runCatching { updater.checkNow() }
                    .onSuccess { if (!it) onMessage("已经是最新版本") }
                    .onFailure { onMessage("连不上 GitHub，请稍后再试") }
                checking = false
            }
        }
        SwitchRow(2, 4, "自动检查更新", Icons.Outlined.Refresh, Color(0xFF12A594), autoUpdate, "每天最多查一次，有新的正式版时提示") { settings.autoUpdateCheck.value = it }
        GroupRow(
            3, 4, "导出崩溃日志", icon = Icons.Outlined.BugReport, iconColor = Color(0xFF8B8D98),
            value = if (crashCount > 0) "$crashCount 份" else "无", chevron = crashCount > 0,
        ) {
            val intent = io.github.gwj0323.klang.core.CrashLog.shareIntent(context)
            if (intent != null) context.startActivity(android.content.Intent.createChooser(intent, "分享崩溃日志"))
        }
    }
}

/** 带开关的设置行：点整行也能切换。 */
@Composable
private fun SwitchRow(
    index: Int,
    count: Int,
    title: String,
    icon: ImageVector,
    color: Color,
    checked: Boolean,
    subtitle: String?,
    onChange: (Boolean) -> Unit,
) {
    val haptic = rememberHaptics()
    val change = { on: Boolean -> haptic(HapticKind.Toggle); onChange(on) }
    GroupRow(
        index, count, title, icon = icon, iconColor = color, subtitle = subtitle,
        trailing = { Switch(checked = checked, onCheckedChange = change) },
    ) { change(!checked) }
}
