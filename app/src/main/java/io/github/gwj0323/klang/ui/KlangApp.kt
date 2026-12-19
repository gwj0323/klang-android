package io.github.gwj0323.klang.ui

import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.gwj0323.klang.CloudViewModel
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.data.LocalPlaylist
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.launch

/** 底部玻璃栏上的三个标签；搜索是旁边单独的圆形按钮。 */
private enum class Tab { Home, Library, Me, Search }

/** 标签在底栏上的左右顺序（搜索按钮在最右）。 */
private fun tabOrder(t: Tab) = t.ordinal

private val tabItems = listOf(
    TabItem("首页", Icons.Default.Home),
    TabItem("曲库", Icons.Default.LibraryMusic),
    TabItem("我的", Icons.Default.Person),
)

/** 当前显示的页面（用于切换动画判断前进 / 后退）。 */
private data class Dest(val depth: Int, val screen: Screen?, val tab: Tab)

/** 页面的唯一键：同一层级同一页面（或同一标签）共用一份保存的状态。 */
private fun navKey(d: Dest): String = when (val s = d.screen) {
    null -> "tab:${d.tab}"
    is Screen.Playlist -> "${d.depth}:pl:${s.playlist.source.key}:${s.playlist.id}"
    is Screen.Songs -> "${d.depth}:songs:${s.title}"
    is Screen.Group -> "${d.depth}:group:${s.group.title}:${s.group.subtitle}"
    else -> "${d.depth}:${s}"
}

private sealed interface Screen {
    data class Playlist(val playlist: CloudPlaylist) : Screen
    data class Login(val source: SongSource) : Screen
    data class Group(val group: SongGroup) : Screen
    data class Local(val playlistId: String) : Screen
    data object Recent : Screen
    data class Songs(val title: String, val songs: List<Song>) : Screen
    data object Settings : Screen
    data class SettingsSub(val page: SettingsPage) : Screen
    data object Stats : Screen
    data object Effects : Screen
    data class Artist(val source: SongSource, val id: String, val name: String) : Screen
    data class Album(val source: SongSource, val id: String, val name: String) : Screen
    data object Downloads : Screen
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KlangApp(
    vm: MainViewModel,
    cloud: CloudViewModel,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val libraryState by vm.libraryState.collectAsStateWithLifecycle()
    val tracks by vm.visibleTracks.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val home by cloud.home.collectAsStateWithLifecycle()
    val neAcc by cloud.neteaseAccount.collectAsStateWithLifecycle()
    val qqAcc by cloud.qqAccount.collectAsStateWithLifecycle()
    val biliAcc by cloud.biliAccount.collectAsStateWithLifecycle()
    val playlistLoad by cloud.playlist.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val artistPages by cloud.artists.collectAsStateWithLifecycle()
    val albumPages by cloud.albums.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val downloadTasks by vm.downloadTasks.collectAsStateWithLifecycle()
    val downloadedKeys by vm.downloadedKeys.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val stack = remember { mutableStateListOf<Screen>() }
    var librarySearch by rememberSaveable { mutableStateOf(false) }
    // 曲库默认页（设置里可改，默认“歌单”）
    var libraryView by rememberSaveable {
        mutableStateOf(LibraryView.entries.firstOrNull { it.name == vm.settings.libraryDefaultView.value } ?: LibraryView.Playlists)
    }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var pickFor by remember { mutableStateOf<List<Song>?>(null) }
    var renaming by remember { mutableStateOf<LocalPlaylist?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    fun openArtist(source: SongSource, id: String, name: String) {
        nowPlayingOpen = false
        cloud.openArtist(source, id)
        stack.add(Screen.Artist(source, id, name))
    }
    fun openAlbum(source: SongSource, id: String, name: String) {
        nowPlayingOpen = false
        cloud.openAlbum(source, id)
        stack.add(Screen.Album(source, id, name))
    }
    /** 从一首歌跳歌手页：歌曲上没有歌手 ID（老数据）时按名字搜一下。 */
    val openArtistOf: (Song) -> Unit = { s ->
        val id = s.artistId
        if (id != null) openArtist(s.source, id, s.artist)
        else scope.launch {
            val found = cloud.findArtistId(s.source, s.artist)
            if (found != null) openArtist(s.source, found, s.artist.split(" / ").first())
            else snackbar.showSnackbar("没有找到歌手“${s.artist}”")
        }
    }
    val openAlbumOf: (Song) -> Unit = { s -> s.cloudAlbumId?.let { openAlbum(s.source, it, s.album) } }

    val actions = SongActions(
        onPlayNext = vm::playNext,
        onAddToQueue = vm::addToQueue,
        onAddToPlaylist = { pickFor = listOf(it) },
        isFavorite = { it.key in favoriteKeys },
        onToggleFavorite = vm::toggleFavorite,
        onArtist = openArtistOf,
        onAlbum = openAlbumOf,
        onRadio = vm::startRadio,
        onDownload = { vm.download(listOf(it)) },
        isDownloaded = { it.key in downloadedKeys },
    )
    val play: (List<Song>, Int) -> Unit = { list, i -> vm.play(list, i) }
    val openPlaylist: (CloudPlaylist) -> Unit = {
        cloud.openPlaylist(it)
        stack.add(Screen.Playlist(it))
    }
    val openLogin: (SongSource) -> Unit = { stack.add(Screen.Login(it)) }
    fun pop() {
        val t = stack.removeAt(stack.lastIndex)
        if (t is Screen.Login) cloud.cancelQr()
    }

    // 页面切换用可“拖动进度”的过渡：普通跳转时自动播放；返回手势时跟着手指的进度走（预见式返回）
    val dest = Dest(stack.size, stack.lastOrNull(), tab)
    val navState = remember { androidx.compose.animation.core.SeekableTransitionState(dest) }
    LaunchedEffect(dest) { navState.animateTo(dest) }

    // 播放页自己处理返回手势（跟手缩小）；这里只兜底“播放页标记为打开但没有歌”的情况
    BackHandler(enabled = nowPlayingOpen && player.song == null) { nowPlayingOpen = false }
    // 预见式返回：手势过程中，当前页跟着手指向右滑开，下面露出上一页；松手完成返回，取消则弹回。
    // 设置里关掉后改用普通返回：松手才返回，页面走正常的切换动画
    val predictiveBack by vm.settings.predictiveBack.flow.collectAsStateWithLifecycle()
    BackHandler(enabled = !predictiveBack && !nowPlayingOpen && stack.isNotEmpty()) { pop() }
    androidx.activity.compose.PredictiveBackHandler(enabled = predictiveBack && !nowPlayingOpen && stack.isNotEmpty()) { progress ->
        val prev = Dest(stack.size - 1, stack.getOrNull(stack.size - 2), tab)
        try {
            progress.collect { e -> navState.seekTo(e.progress, targetState = prev) }
            pop()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            scope.launch { navState.animateTo(navState.currentState) }
            throw e
        }
    }
    BackHandler(enabled = !nowPlayingOpen && stack.isEmpty() && librarySearch) {
        librarySearch = false
        vm.setQuery("")
    }
    // 在其他标签页按返回先回首页，再按才退出
    BackHandler(enabled = !nowPlayingOpen && stack.isEmpty() && !librarySearch && tab != Tab.Home) { tab = Tab.Home }

    val backdrop = rememberLayerBackdrop()
    val background = MaterialTheme.colorScheme.background
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockSpace = dockHeight(player.song != null) + navInset + DockBottom
    val dockScroll = remember { DockScroll() }
    // 换页 / 换标签后新页面在顶部，底栏恢复展开
    LaunchedEffect(stack.size, stack.lastOrNull(), tab) { dockScroll.compact = false }

    ProvideDockScroll(dockScroll) {
    ProvideBackdrop(backdrop) {
        // 共享元素作用域：迷你播放器封面 ↔ 播放页大封面
        androidx.compose.animation.SharedTransitionLayout(Modifier.fillMaxSize().background(background)) {
        val sharedScope = this
        Box(Modifier.fillMaxSize()) {
            // 内容层：悬浮的玻璃控件从这一层取像
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(background)) {
                // 页面切换动画：进入二级页从右侧滑入，返回反向滑出；切换标签淡入淡出
                val saveable = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                val navTransition = androidx.compose.animation.core.rememberTransition(navState, label = "nav")
                navTransition.AnimatedContent(
                    transitionSpec = {
                        // iOS 式：新页面不透明地从右侧盖上来，旧页面向左略移；返回时当前页向右滑走，露出下面的上一页。
                        // 不做淡入淡出，避免两页半透明叠在一起（看起来像内容重复、画面抽动）。
                        val spec = Motion.emphasized<androidx.compose.ui.unit.IntOffset>(380)
                        when {
                            targetState.depth > initialState.depth ->
                                androidx.compose.animation.slideInHorizontally(spec) { it } togetherWith
                                    androidx.compose.animation.slideOutHorizontally(spec) { -it / 4 }
                            targetState.depth < initialState.depth ->
                                (androidx.compose.animation.slideInHorizontally(spec) { -it / 4 } togetherWith
                                    androidx.compose.animation.slideOutHorizontally(spec) { it })
                                    .apply { targetContentZIndex = -1f }
                            // 切换标签：旧页很快淡出；新页按标签方向从一侧滑入并淡入。
                            // 新页的运动整体推迟约 80ms 才开始：新页面第一次组合、测量最重，那一两帧常常掉帧，
                            // 如果此时就在移动，掉帧会表现成“跳一下”。推迟后这段卡顿发生在新页还完全透明的时候，看不出来；
                            // 等真正开始滑动时页面已经准备好，后面每一帧都很轻。不做缩放（整页缩放每帧都要重新取样玻璃背景）
                            else -> {
                                val dir = if (tabOrder(targetState.tab) >= tabOrder(initialState.tab)) 1 else -1
                                val ease = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
                                (androidx.compose.animation.slideInHorizontally(
                                    androidx.compose.animation.core.tween(380, delayMillis = 80, easing = ease),
                                ) { dir * it / 9 } +
                                    fadeIn(androidx.compose.animation.core.tween(260, delayMillis = 80, easing = androidx.compose.animation.core.LinearOutSlowInEasing))) togetherWith
                                    fadeOut(androidx.compose.animation.core.tween(90, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                            }
                        }
                    },
                    contentKey = { navKey(it) },
                ) { d ->
                // 每个页面的滚动位置等状态单独保存：返回上一页时还在原来的位置，不会重建后跳回顶部
                saveable.SaveableStateProvider(navKey(d)) {
                val top = d.screen
                val shownTab = d.tab
                if (top != null) {
                    SubScreen(
                        title = when (top) {
                            // 歌单 / 专辑等详情页：名字在页头大字显示，标题栏不再重复
                            is Screen.Playlist, is Screen.Group, is Screen.Local, Screen.Recent, is Screen.Songs,
                            is Screen.Artist, is Screen.Album -> ""
                            is Screen.Login -> when (top.source) {
                                SongSource.NETEASE -> "登录网易云音乐"
                                SongSource.BILIBILI -> "登录哔哩哔哩"
                                else -> "登录 QQ 音乐"
                            }
                            Screen.Settings -> "设置"
                            is Screen.SettingsSub -> top.page.title
                            Screen.Stats -> "听歌统计"
                            Screen.Effects -> "音效与信号路径"
                            Screen.Downloads -> "下载管理"
                        },
                        onBack = ::pop,
                        actions = {
                            val local = (top as? Screen.Local)?.let { t -> playlists.firstOrNull { it.id == t.playlistId } }
                            if (local != null && !local.isFavorites) {
                                IconButton(onClick = { renaming = local }) { Icon(Icons.Default.Edit, "重命名") }
                                IconButton(onClick = {
                                    vm.deletePlaylist(local.id)
                                    stack.remove(top)
                                }) { Icon(Icons.Default.Delete, "删除歌单") }
                            }
                        },
                        snackbar = snackbar,
                        bottomSpace = dockSpace,
                        scrollTitle = when (top) {
                            is Screen.Playlist -> top.playlist.name
                            is Screen.Group -> top.group.title
                            is Screen.Local -> playlists.firstOrNull { it.id == top.playlistId }?.name.orEmpty()
                            Screen.Recent -> "最近播放"
                            is Screen.Songs -> top.title
                            is Screen.Artist -> top.name
                            is Screen.Album -> top.name
                            else -> ""
                        },
                        // 歌单类页面：封面铺满顶部，标题栏透明叠在封面上
                        immersive = top is Screen.Playlist || top is Screen.Group || top is Screen.Local ||
                            top == Screen.Recent || top is Screen.Songs,
                    ) { padding ->
                        when (top) {
                            is Screen.Playlist -> PlaylistContent(top.playlist, playlistLoad, player.mediaId, padding, actions, play, vm::shuffleAll, { cloud.openPlaylist(top.playlist) }, vm::download)
                            is Screen.Artist -> ArtistContent(
                                name = top.name,
                                load = artistPages["${top.source.key}:${top.id}"],
                                currentMediaId = player.mediaId,
                                contentPadding = padding,
                                actions = actions,
                                onPlay = play,
                                onShuffle = vm::shuffleAll,
                                onDownloadAll = vm::download,
                                onOpenAlbum = { openAlbum(it.source, it.id, it.name) },
                                onOpenSongs = { title, songs -> stack.add(Screen.Songs(title, songs)) },
                                onRetry = { cloud.openArtist(top.source, top.id, force = true) },
                            )
                            is Screen.Album -> AlbumContent(
                                name = top.name,
                                load = albumPages["${top.source.key}:${top.id}"],
                                currentMediaId = player.mediaId,
                                contentPadding = padding,
                                actions = actions,
                                onPlay = play,
                                onShuffle = vm::shuffleAll,
                                onDownloadAll = vm::download,
                                onOpenArtist = { src, id, name -> openArtist(src, id, name) },
                                onRetry = { cloud.openAlbum(top.source, top.id, force = true) },
                            )
                            Screen.Downloads -> DownloadsContent(
                                items = downloads,
                                tasks = downloadTasks,
                                currentMediaId = player.mediaId,
                                contentPadding = padding,
                                actions = actions,
                                onPlay = play,
                                onShuffle = vm::shuffleAll,
                                onDelete = vm::deleteDownload,
                                onDeleteAll = vm::deleteAllDownloads,
                                onCancel = vm::cancelDownload,
                                onCancelAll = vm::cancelAllDownloads,
                                onRetry = vm::retryDownloads,
                                titleOf = vm::downloadTitle,
                            )
                            is Screen.Login -> LoginContent(cloud, top.source, padding, onDone = { stack.remove(top) })
                            is Screen.Group -> SongCollectionContent(top.group.title, top.group.subtitle, top.group.songs, player.mediaId, padding, actions, play, vm::shuffleAll)
                            is Screen.Local -> {
                                val p = playlists.firstOrNull { it.id == top.playlistId }
                                SongCollectionContent(
                                    p?.name.orEmpty(), "本地歌单 · ${p?.songs?.size ?: 0} 首", p?.songs.orEmpty(), player.mediaId, padding,
                                    actions.copy(onRemove = { s -> vm.removeFromPlaylist(top.playlistId, s) }), play, vm::shuffleAll,
                                )
                            }
                            Screen.Recent -> {
                                LaunchedEffect(Unit) { vm.loadRecent() }
                                SongCollectionContent("最近播放", "${recent.size} 首", recent, player.mediaId, padding, actions, play, vm::shuffleAll)
                            }
                            is Screen.Songs -> SongCollectionContent(top.title, "${top.songs.size} 首", top.songs, player.mediaId, padding, actions, play, vm::shuffleAll)
                            Screen.Settings, is Screen.SettingsSub -> SettingsContent(
                                page = (top as? Screen.SettingsSub)?.page,
                                cloud = cloud,
                                settings = vm.settings,
                                contentPadding = padding,
                                onOpenPage = { stack.add(Screen.SettingsSub(it)) },
                                onLogin = openLogin,
                                onRescan = vm::refreshLibrary,
                                onDownloads = { stack.add(Screen.Downloads) },
                                onEffects = { stack.add(Screen.Effects) },
                                onMessage = { m -> scope.launch { snackbar.showSnackbar(m) } },
                                downloadCount = downloads.size,
                            )
                            Screen.Stats -> StatsContent(vm, padding, onPlay = play)
                            Screen.Effects -> EffectsContent(vm, padding)
                        }
                    }
                } else {
                    TabScreen(
                        tab = shownTab,
                        librarySearch = librarySearch,
                        query = query,
                        onQuery = vm::setQuery,
                        onToggleLibrarySearch = {
                            librarySearch = !librarySearch
                            if (!librarySearch) vm.setQuery("")
                        },
                        onOpenSettings = { stack.add(Screen.Settings) },
                        onRefreshHome = cloud::refreshHome,
                        snackbar = snackbar,
                        bottomSpace = dockSpace,
                    ) { padding ->
                        when (shownTab) {
                            Tab.Home -> {
                                LaunchedEffect(player.song?.key) { vm.loadRecent() }
                                HomeContent(
                                    home = home,
                                    recent = recent,
                                    neteaseLoggedIn = neAcc != null,
                                    qqLoggedIn = qqAcc != null,
                                    biliLoggedIn = biliAcc != null,
                                    contentPadding = padding,
                                    onPlay = play,
                                    onOpenSongs = { title, songs -> stack.add(Screen.Songs(title, songs)) },
                                    onPersonalFm = vm::startPersonalFm,
                                    onOpenPlaylist = openPlaylist,
                                    onLogin = openLogin,
                                )
                            }
                            Tab.Library -> LibraryContent(
                                state = libraryState,
                                tracks = tracks,
                                searching = librarySearch,
                                currentMediaId = player.mediaId,
                                playlists = playlists,
                                cloudPlaylists = (home.neteasePlaylists as? io.github.gwj0323.klang.Load.Done)?.value.orEmpty() +
                                    (home.qqPlaylists as? io.github.gwj0323.klang.Load.Done)?.value.orEmpty() +
                                    (home.biliPlaylists as? io.github.gwj0323.klang.Load.Done)?.value.orEmpty(),
                                view = libraryView,
                                onViewChange = { libraryView = it },
                                contentPadding = padding,
                                actions = actions,
                                onPlay = play,
                                onShuffleAll = vm::shuffleAll,
                                onOpenGroup = { stack.add(Screen.Group(it)) },
                                onOpenPlaylist = { stack.add(Screen.Local(it.id)) },
                                onOpenCloudPlaylist = openPlaylist,
                                onCreatePlaylist = { vm.createPlaylist(it) },
                                onRequestPermission = onRequestPermission,
                                onOpenSettings = onOpenSettings,
                                onRetry = vm::refreshLibrary,
                            )
                            Tab.Search -> SearchContent(
                                cloud, player.mediaId, padding, actions, play,
                                onOpenArtist = { openArtist(it.source, it.id, it.name) },
                                onOpenAlbum = { openAlbum(it.source, it.id, it.name) },
                                onOpenPlaylist = openPlaylist,
                            )
                            Tab.Me -> MeContent(
                                neteaseAccount = neAcc,
                                qqAccount = qqAcc,
                                biliAccount = biliAcc,
                                neteasePlaylists = home.neteasePlaylists,
                                qqPlaylists = home.qqPlaylists,
                                biliPlaylists = home.biliPlaylists,
                                localPlaylists = playlists,
                                recent = recent,
                                contentPadding = padding,
                                onLogin = openLogin,
                                onOpenCloudPlaylist = openPlaylist,
                                onOpenLocalPlaylist = { stack.add(Screen.Local(it.id)) },
                                onRecent = { stack.add(Screen.Recent) },
                                onLocalMusic = {
                                    libraryView = LibraryView.Songs
                                    tab = Tab.Library
                                },
                                onPlaylists = {
                                    libraryView = LibraryView.Playlists
                                    tab = Tab.Library
                                },
                                onStats = { stack.add(Screen.Stats) },
                                onEffects = { stack.add(Screen.Effects) },
                                downloadCount = downloads.size,
                                onDownloads = { stack.add(Screen.Downloads) },
                                onSettings = { stack.add(Screen.Settings) },
                            )
                        }
                    }
                }
                }
                }
            }

            // 底栏后面的渐隐：列表滚到底栏附近逐渐淡入背景色，文字不会从几个控件的缝隙里露出来
            val scrimHeight by androidx.compose.animation.core.animateDpAsState(
                navInset + DockBottom + DockHeight + 28.dp + if (player.song != null && !dockScroll.compact) DockHeight + DockGap else 0.dp,
                Motion.emphasized(420), label = "dock-scrim",
            )
            // 玻璃调得越通透，渐隐越淡，到头完全没有；否则底栏四周一片实色，玻璃再透也看不出来
            val glassClarity = LocalGlassClarity.current
            val glassOn = LocalGlassEnabled.current
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(scrimHeight)
                    .graphicsLayer { alpha = if (glassOn) ((100 - glassClarity.value) / 70f).coerceIn(0f, 1f) else 1f }
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to background.copy(alpha = 0f),
                            0.4f to background.copy(alpha = 0.8f),
                            1f to background.copy(alpha = 0.96f),
                        ),
                    ),
            )

            // 悬浮的玻璃底栏：迷你播放器 + 标签栏 + 搜索按钮。
            // 从播放页返回时等播放页滑走后再淡入，避免底部闪一下
            AnimatedVisibility(
                visible = !nowPlayingOpen,
                enter = fadeIn(Motion.decelerate(240, delayMillis = 200)),
                exit = fadeOut(Motion.accelerate(120)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSharedScope provides sharedScope, LocalCoverVisibility provides this@AnimatedVisibility) {
                    GlassDock(
                        compact = dockScroll.compact,
                        player = player,
                        tabItems = tabItems,
                        // 二级页面仍高亮所属的标签；再点一次当前标签回到该标签的首页（同 iOS）
                        selected = when (tab) {
                            Tab.Home -> 0
                            Tab.Library -> 1
                            Tab.Me -> 2
                            Tab.Search -> -1
                        },
                        searchSelected = tab == Tab.Search && stack.isEmpty(),
                        onSelect = { i ->
                            stack.clear()
                            cloud.cancelQr()
                            tab = listOf(Tab.Home, Tab.Library, Tab.Me)[i]
                        },
                        onSearch = {
                            stack.clear()
                            cloud.cancelQr()
                            tab = Tab.Search
                        },
                        onExpand = { dockScroll.compact = false },
                        onOpenPlayer = { nowPlayingOpen = true },
                        onTogglePlay = vm::togglePlay,
                        onNext = vm::next,
                        onPrevious = vm::previous,
                        modifier = Modifier.navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = DockBottom),
                    )
                }
            }

            AnimatedVisibility(
                visible = nowPlayingOpen && player.song != null,
                enter = slideInVertically(Motion.emphasized(Motion.COVER_MS)) { it },
                // 退场用加速曲线一口气滑出屏幕，并叠一层淡出：减速曲线的尾巴会让页面上沿在屏幕底部停留一下再突然消失（看起来像闪一下）
                exit = slideOutVertically(Motion.accelerate(320)) { it } + fadeOut(Motion.accelerate(320)),
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalSharedScope provides sharedScope, LocalCoverVisibility provides this@AnimatedVisibility) {
                    NowPlayingScreen(
                        vm = vm,
                        onCollapse = { nowPlayingOpen = false },
                        onAddToPlaylist = { pickFor = listOf(it) },
                        onSearch = { q ->
                            cloud.setSearchQuery(q)
                            cloud.search()
                            stack.clear()
                            tab = Tab.Search
                        },
                        onOpenEffects = { stack.add(Screen.Effects) },
                        onArtist = openArtistOf,
                        onAlbum = openAlbumOf,
                    )
                }
            }
        }
        }
    }
    }

    pickFor?.let { songs ->
        PlaylistPickerSheet(
            playlists = playlists,
            onDismiss = { pickFor = null },
            onPick = { id -> vm.addToPlaylist(id, songs) },
            onCreate = { name -> vm.createPlaylist(name, songs) },
        )
    }
    renaming?.let { p ->
        NameDialog("重命名歌单", p.name, onDismiss = { renaming = null }) {
            vm.renamePlaylist(p.id, it)
            renaming = null
        }
    }
}

/** 一级页面：大标题和右侧按钮同一行，紧贴状态栏下方，不再单独空出一行。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabScreen(
    tab: Tab,
    librarySearch: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onToggleLibrarySearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshHome: () -> Unit,
    snackbar: SnackbarHostState,
    bottomSpace: androidx.compose.ui.unit.Dp,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val bg = MaterialTheme.colorScheme.background
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = bg,
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomSpace)) },
        topBar = {
            TopAppBar(
                title = {
                    if (tab == Tab.Library && librarySearch) {
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        TextField(
                            value = query,
                            onValueChange = onQuery,
                            placeholder = { Text("搜索本地歌曲、歌手、专辑") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    } else {
                        Text(
                            when (tab) {
                                Tab.Home -> greeting()
                                Tab.Library -> "曲库"
                                Tab.Me -> "我的"
                                Tab.Search -> "搜索"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                actions = {
                    when (tab) {
                        Tab.Library -> IconButton(onClick = onToggleLibrarySearch) {
                            Icon(if (librarySearch) Icons.Default.Close else Icons.Default.Search, if (librarySearch) "关闭搜索" else "搜索本地")
                        }
                        Tab.Me -> IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "设置") }
                        else -> Unit
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg, scrolledContainerColor = bg),
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        val p = PaddingValues(top = padding.calculateTopPadding(), bottom = bottomSpace)
        if (tab == Tab.Home) {
            var refreshing by remember { mutableStateOf(false) }
            LaunchedEffect(refreshing) {
                if (refreshing) {
                    kotlinx.coroutines.delay(800)
                    refreshing = false
                }
            }
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = {
                refreshing = true
                onRefreshHome()
            }, modifier = Modifier.fillMaxSize()) { DockScrollArea { content(p) } }
        } else {
            DockScrollArea { content(p) }
        }
    }
}

/** 二级页面：返回按钮 + 标题。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubScreen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
    snackbar: SnackbarHostState,
    bottomSpace: androidx.compose.ui.unit.Dp,
    /** 详情页：页头里已经有大标题，标题栏只在内容滚上去之后才淡入显示这个名字（iOS 式）。 */
    scrollTitle: String = "",
    /** 沉浸式：内容从屏幕最顶上开始（封面铺满），标题栏透明，随页头滚走逐渐变成实色。 */
    immersive: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    // 和列表滚动位置一起保存：回到一个之前滚下去的歌单时，页头不在屏幕上，标题栏要直接是实色
    val heroProgress = rememberSaveable(saver = androidx.compose.runtime.saveable.Saver(
        save = { it.floatValue },
        restore = { androidx.compose.runtime.mutableFloatStateOf(it) },
    )) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    // 标题栏实色程度：沉浸式页由页头位置决定，普通页按是否有内容滚到标题栏下面
    val solid: () -> Float = { if (immersive) heroProgress.floatValue else scroll.state.overlappedFraction }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = bg,
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomSpace)) },
        topBar = {
            TopAppBar(
                title = {
                    if (title.isNotEmpty()) Text(title, maxLines = 1)
                    else if (scrollTitle.isNotEmpty()) Text(
                        scrollTitle,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.graphicsLayer { alpha = solid() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        // 沉浸式页在封面上时给返回键垫一个半透明圆底，保证看得清
                        Box(
                            Modifier.size(40.dp).drawBehind {
                                if (immersive) drawCircle(bg.copy(alpha = 0.45f * (1f - solid())))
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                    }
                },
                actions = actions,
                colors = if (immersive) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
                else TopAppBarDefaults.topAppBarColors(containerColor = bg, scrolledContainerColor = bg),
                scrollBehavior = scroll,
                modifier = if (immersive) Modifier.drawBehind { drawRect(bg.copy(alpha = solid())) } else Modifier,
            )
        },
    ) { padding ->
        val top = if (immersive) 0.dp else padding.calculateTopPadding()
        androidx.compose.runtime.CompositionLocalProvider(LocalHeroProgress provides heroProgress.takeIf { immersive }) {
            DockScrollArea { content(PaddingValues(top = top, bottom = bottomSpace)) }
        }
    }
}
