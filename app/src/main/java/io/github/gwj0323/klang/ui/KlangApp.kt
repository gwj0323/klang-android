package io.github.gwj0323.klang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gwj0323.klang.MainViewModel
import io.github.gwj0323.klang.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KlangApp(
    vm: MainViewModel,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val libraryState by vm.libraryState.collectAsStateWithLifecycle()
    val tracks by vm.visibleTracks.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val onlineLyrics by vm.onlineLyrics.collectAsStateWithLifecycle()

    var searching by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = nowPlayingOpen) { nowPlayingOpen = false }
    BackHandler(enabled = searching && !nowPlayingOpen) {
        searching = false
        vm.setQuery("")
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        if (searching) {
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focus),
                            )
                        } else {
                            Text(stringResource(R.string.app_name))
                        }
                    },
                    actions = {
                        if (searching) {
                            IconButton(onClick = {
                                searching = false
                                vm.setQuery("")
                            }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close_search))
                            }
                        } else {
                            IconButton(onClick = { searching = true }) {
                                Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search))
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_online_lyrics)) },
                                    trailingIcon = { Checkbox(checked = onlineLyrics, onCheckedChange = null) },
                                    onClick = { vm.setOnlineLyrics(!onlineLyrics) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_rescan)) },
                                    onClick = {
                                        menuOpen = false
                                        vm.refreshLibrary()
                                    },
                                )
                            }
                        }
                    },
                )
            },
            bottomBar = {
                if (player.mediaId != null) {
                    MiniPlayer(
                        state = player,
                        onOpen = { nowPlayingOpen = true },
                        onTogglePlay = vm::togglePlay,
                        onNext = vm::next,
                    )
                }
            },
        ) { padding ->
            LibraryContent(
                state = libraryState,
                tracks = tracks,
                searching = searching,
                currentMediaId = player.mediaId,
                contentPadding = padding,
                onPlay = vm::play,
                onShuffleAll = vm::shuffleAll,
                onRequestPermission = onRequestPermission,
                onOpenSettings = onOpenSettings,
                onRetry = vm::refreshLibrary,
            )
        }

        AnimatedVisibility(
            visible = nowPlayingOpen && player.mediaId != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(
                state = player,
                lyrics = lyrics,
                onlineLyrics = onlineLyrics,
                onCollapse = { nowPlayingOpen = false },
                onTogglePlay = vm::togglePlay,
                onNext = vm::next,
                onPrevious = vm::previous,
                onSeek = vm::seekTo,
                onToggleShuffle = vm::toggleShuffle,
                onCycleRepeat = vm::cycleRepeat,
            )
        }
    }
}
