package io.github.gwj0323.klang.ui

import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.LargeTopAppBar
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

/** 底部玻璃栏上的三个标签；搜索是旁边单独的圆形按钮。 */
private enum class Tab { Home, Library, Me, Search }

private val tabItems = listOf(
    TabItem("首页", Icons.Default.Home),
    TabItem("曲库", Icons.Default.LibraryMusic),
    TabItem("我的", Icons.Default.Person),
)

/** 当前显示的页面（用于切换动画判断前进 / 后退）。 */
private data class Dest(val depth: Int, val screen: Screen?, val tab: Tab)

private sealed interface Screen {
    data class Playlist(val playlist: CloudPlaylist) : Screen
    data class Login(val source: SongSource) : Screen
    data class Group(val group: SongGroup) : Screen
    data class Local(val playlistId: String) : Screen
    data object Recent : Screen
    data object Settings : Screen
    data object Stats : Screen
    data object Effects : Screen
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
    val playlistLoad by cloud.playlist.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val stack = remember { mutableStateListOf<Screen>() }
    var librarySearch by rememberSaveable { mutableStateOf(false) }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var pickFor by remember { mutableStateOf<List<Song>?>(null) }
    var renaming by remember { mutableStateOf<LocalPlaylist?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val actions = SongActions(
        onPlayNext = vm::playNext,
        onAddToQueue = vm::addToQueue,
        onAddToPlaylist = { pickFor = listOf(it) },
        isFavorite = { it.key in favoriteKeys },
        onToggleFavorite = vm::toggleFavorite,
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

    BackHandler(enabled = nowPlayingOpen) { nowPlayingOpen = false }
    BackHandler(enabled = !nowPlayingOpen && stack.isNotEmpty()) { pop() }
    BackHandler(enabled = !nowPlayingOpen && stack.isEmpty() && librarySearch) {
        librarySearch = false
        vm.setQuery("")
    }
    // 在其他标签页按返回先回首页，再按才退出
    BackHandler(enabled = !nowPlayingOpen && stack.isEmpty() && !librarySearch && tab != Tab.Home) { tab = Tab.Home }

    val backdrop = rememberLayerBackdrop()
    val background = MaterialTheme.colorScheme.background
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockSpace = dockHeight(player.song != null) + navInset + 8.dp

    ProvideBackdrop(backdrop) {
        Box(Modifier.fillMaxSize().background(background)) {
            // 内容层：悬浮的玻璃控件从这一层取像
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(background)) {
                // 页面切换动画：进入二级页从右侧滑入，返回反向滑出；切换标签淡入淡出
                val dest = Dest(stack.size, stack.lastOrNull(), tab)
                androidx.compose.animation.AnimatedContent(
                    targetState = dest,
                    transitionSpec = {
                        val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                        when {
                            targetState.depth > initialState.depth ->
                                (androidx.compose.animation.slideInHorizontally(spec) { it } + fadeIn()) togetherWith
                                    (androidx.compose.animation.slideOutHorizontally(spec) { -it / 4 } + fadeOut())
                            targetState.depth < initialState.depth ->
                                (androidx.compose.animation.slideInHorizontally(spec) { -it / 4 } + fadeIn()) togetherWith
                                    (androidx.compose.animation.slideOutHorizontally(spec) { it } + fadeOut())
                            else -> fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 60)) togetherWith fadeOut(androidx.compose.animation.core.tween(160))
                        }
                    },
                    contentKey = { "${it.depth}:${it.screen ?: it.tab}" },
                    label = "nav",
                ) { d ->
                val top = d.screen
                val shownTab = d.tab
                if (top != null) {
                    SubScreen(
                        title = when (top) {
                            is Screen.Playlist -> top.playlist.name
                            is Screen.Login -> if (top.source == SongSource.NETEASE) "登录网易云音乐" else "登录 QQ 音乐"
                            is Screen.Group -> top.group.title
                            is Screen.Local -> playlists.firstOrNull { it.id == top.playlistId }?.name.orEmpty()
                            Screen.Recent -> "最近播放"
                            Screen.Settings -> "设置"
                            Screen.Stats -> "听歌统计"
                            Screen.Effects -> "音效与信号路径"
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
                    ) { padding ->
                        when (top) {
                            is Screen.Playlist -> PlaylistContent(top.playlist, playlistLoad, player.mediaId, padding, actions, play, vm::shuffleAll) { cloud.openPlaylist(top.playlist) }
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
                            Screen.Settings -> SettingsContent(cloud, vm.settings, padding, openLogin, vm::refreshLibrary, vm::clearCloudCache)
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
                            Tab.Home -> HomeContent(
                                home = home,
                                neteaseLoggedIn = neAcc != null,
                                qqLoggedIn = qqAcc != null,
                                contentPadding = padding,
                                onPlay = play,
                                onPersonalFm = vm::startPersonalFm,
                                onOpenPlaylist = openPlaylist,
                                onLogin = openLogin,
                            )
                            Tab.Library -> LibraryContent(
                                state = libraryState,
                                tracks = tracks,
                                searching = librarySearch,
                                currentMediaId = player.mediaId,
                                playlists = playlists,
                                contentPadding = padding,
                                actions = actions,
                                onPlay = play,
                                onShuffleAll = vm::shuffleAll,
                                onOpenGroup = { stack.add(Screen.Group(it)) },
                                onOpenPlaylist = { stack.add(Screen.Local(it.id)) },
                                onCreatePlaylist = { vm.createPlaylist(it) },
                                onRequestPermission = onRequestPermission,
                                onOpenSettings = onOpenSettings,
                                onRetry = vm::refreshLibrary,
                            )
                            Tab.Search -> SearchContent(cloud, player.mediaId, padding, actions, play)
                            Tab.Me -> MeContent(
                                neteaseAccount = neAcc,
                                qqAccount = qqAcc,
                                neteasePlaylists = home.neteasePlaylists,
                                qqPlaylists = home.qqPlaylists,
                                localPlaylists = playlists,
                                contentPadding = padding,
                                onLogin = openLogin,
                                onOpenCloudPlaylist = openPlaylist,
                                onOpenLocalPlaylist = { stack.add(Screen.Local(it.id)) },
                                onRecent = { stack.add(Screen.Recent) },
                                onLocalMusic = { tab = Tab.Library },
                                onStats = { stack.add(Screen.Stats) },
                                onEffects = { stack.add(Screen.Effects) },
                            )
                        }
                    }
                }
                }
            }

            // 悬浮的玻璃底栏：迷你播放器 + 标签栏 + 搜索按钮。
            // 从播放页返回时等播放页滑走后再淡入，避免底部闪一下
            AnimatedVisibility(
                visible = !nowPlayingOpen,
                enter = fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 220)),
                exit = fadeOut(androidx.compose.animation.core.tween(120)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassMiniPlayer(
                        state = player,
                        onOpen = { nowPlayingOpen = true },
                        onTogglePlay = vm::togglePlay,
                        onNext = vm::next,
                        onPrevious = vm::previous,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassTabBar(
                            items = tabItems,
                            selected = if (stack.isNotEmpty()) -1 else when (tab) {
                                Tab.Home -> 0
                                Tab.Library -> 1
                                Tab.Me -> 2
                                Tab.Search -> -1
                            },
                            onSelect = { i ->
                                stack.clear()
                                cloud.cancelQr()
                                tab = listOf(Tab.Home, Tab.Library, Tab.Me)[i]
                            },
                            modifier = Modifier.weight(1f),
                        )
                        GlassCircleButton(
                            icon = Icons.Default.Search,
                            description = "搜索",
                            selected = tab == Tab.Search && stack.isEmpty(),
                            onClick = {
                                stack.clear()
                                cloud.cancelQr()
                                tab = Tab.Search
                            },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = nowPlayingOpen && player.song != null,
                enter = slideInVertically(androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it },
                exit = slideOutVertically(androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it },
            ) {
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
                )
            }
        }
    }

    pickFor?.let { songs ->
        PlaylistPickerDialog(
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

/** 一级页面：iOS 风格的大标题，向上滚动时收起成普通标题栏。 */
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
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val bg = MaterialTheme.colorScheme.background
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = bg,
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomSpace)) },
        topBar = {
            LargeTopAppBar(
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
            }, modifier = Modifier.fillMaxSize()) { content(p) }
        } else {
            content(p)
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
    content: @Composable (PaddingValues) -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    Scaffold(
        containerColor = bg,
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomSpace)) },
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bg),
            )
        },
    ) { padding ->
        content(PaddingValues(top = padding.calculateTopPadding(), bottom = bottomSpace))
    }
}
