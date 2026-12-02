package io.github.gwj0323.klang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.CloudViewModel
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.R
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.SongSource

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Default.Home),
    Library("曲库", Icons.Default.LibraryMusic),
    Search("搜索", Icons.Default.Search),
    Me("我的", Icons.Default.Person),
}

private sealed interface Screen {
    data class Playlist(val playlist: CloudPlaylist) : Screen
    data class Login(val source: SongSource) : Screen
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

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val stack = remember { mutableStateListOf<Screen>() }
    var librarySearch by rememberSaveable { mutableStateOf(false) }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val actions = remember(vm) { SongActions(onPlayNext = vm::playNext, onAddToQueue = vm::addToQueue) }
    val openPlaylist: (CloudPlaylist) -> Unit = {
        cloud.openPlaylist(it)
        stack.add(Screen.Playlist(it))
    }
    val openLogin: (SongSource) -> Unit = { stack.add(Screen.Login(it)) }

    BackHandler(enabled = nowPlayingOpen) { nowPlayingOpen = false }
    BackHandler(enabled = !nowPlayingOpen && stack.isNotEmpty()) {
        val top = stack.removeAt(stack.lastIndex)
        if (top is Screen.Login) cloud.cancelQr()
    }
    BackHandler(enabled = !nowPlayingOpen && stack.isEmpty() && librarySearch) {
        librarySearch = false
        vm.setQuery("")
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                val top = stack.lastOrNull()
                if (top != null) {
                    TopAppBar(
                        title = {
                            Text(
                                when (top) {
                                    is Screen.Playlist -> top.playlist.name
                                    is Screen.Login -> if (top.source == SongSource.NETEASE) "登录网易云音乐" else "登录 QQ 音乐"
                                },
                                maxLines = 1,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = {
                                val t = stack.removeAt(stack.lastIndex)
                                if (t is Screen.Login) cloud.cancelQr()
                            }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                        },
                    )
                } else when (tab) {
                    Tab.Home -> TopAppBar(
                        title = { Text(stringResource(R.string.app_name)) },
                        actions = { IconButton(onClick = cloud::refreshHome) { Icon(Icons.Default.Refresh, "刷新") } },
                    )
                    Tab.Library -> TopAppBar(
                        title = {
                            if (librarySearch) {
                                val focus = remember { FocusRequester() }
                                LaunchedEffect(Unit) { focus.requestFocus() }
                                TextField(
                                    value = query,
                                    onValueChange = vm::setQuery,
                                    placeholder = { Text(stringResource(R.string.search_hint)) },
                                    singleLine = true,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                    ),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                                )
                            } else Text("本地音乐")
                        },
                        actions = {
                            if (librarySearch) {
                                IconButton(onClick = {
                                    librarySearch = false
                                    vm.setQuery("")
                                }) { Icon(Icons.Default.Close, stringResource(R.string.action_close_search)) }
                            } else {
                                IconButton(onClick = { librarySearch = true }) { Icon(Icons.Default.Search, stringResource(R.string.action_search)) }
                            }
                        },
                    )
                    Tab.Search -> TopAppBar(title = { Text("搜索") })
                    Tab.Me -> TopAppBar(title = { Text("我的") })
                }
            },
            bottomBar = {
                Column {
                    MiniPlayer(player, onOpen = { nowPlayingOpen = true }, onTogglePlay = vm::togglePlay, onNext = vm::next)
                    NavigationBar {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t && stack.isEmpty(),
                                onClick = {
                                    stack.clear()
                                    cloud.cancelQr()
                                    tab = t
                                },
                                icon = { Icon(t.icon, null) },
                                label = { Text(t.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            when (val top = stack.lastOrNull()) {
                is Screen.Playlist -> PlaylistContent(
                    playlist = top.playlist,
                    load = playlistLoad,
                    currentMediaId = player.mediaId,
                    contentPadding = padding,
                    actions = actions,
                    onPlay = { list, i -> vm.play(list, i) },
                    onShuffle = vm::shuffleAll,
                    onRetry = { cloud.openPlaylist(top.playlist) },
                )
                is Screen.Login -> LoginContent(cloud, top.source, padding, onDone = { stack.remove(top) })
                null -> when (tab) {
                    Tab.Home -> HomeContent(
                        home = home,
                        neteaseLoggedIn = neAcc != null,
                        qqLoggedIn = qqAcc != null,
                        contentPadding = padding,
                        onPlay = { list, i -> vm.play(list, i) },
                        onPersonalFm = vm::startPersonalFm,
                        onOpenPlaylist = openPlaylist,
                        onLogin = openLogin,
                    )
                    Tab.Library -> LibraryContent(
                        state = libraryState,
                        tracks = tracks,
                        searching = librarySearch,
                        currentMediaId = player.mediaId,
                        contentPadding = padding,
                        actions = actions,
                        onPlay = { list, i -> vm.play(list, i) },
                        onShuffleAll = vm::shuffleAll,
                        onRequestPermission = onRequestPermission,
                        onOpenSettings = onOpenSettings,
                        onRetry = vm::refreshLibrary,
                    )
                    Tab.Search -> SearchContent(cloud, player.mediaId, padding, actions) { list, i -> vm.play(list, i) }
                    Tab.Me -> MeContent(
                        cloud = cloud,
                        settings = vm.settings,
                        contentPadding = padding,
                        onLogin = openLogin,
                        onOpenPlaylist = openPlaylist,
                        onRescan = vm::refreshLibrary,
                        onClearCache = vm::clearCloudCache,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = nowPlayingOpen && player.song != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(vm, onCollapse = { nowPlayingOpen = false })
        }
    }
}
