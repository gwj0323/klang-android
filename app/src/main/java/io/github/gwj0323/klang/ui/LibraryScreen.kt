package io.github.gwj0323.klang.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.LibraryState
import io.github.gwj0323.klang.R
import io.github.gwj0323.klang.model.Song

@Composable
fun LibraryContent(
    state: LibraryState,
    tracks: List<Song>,
    searching: Boolean,
    currentMediaId: String?,
    contentPadding: PaddingValues,
    actions: SongActions,
    onPlay: (List<Song>, Int) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
) {
    val modifier = Modifier
        .fillMaxSize()
        .padding(contentPadding)

    when (state) {
        is LibraryState.NeedsPermission -> CenterMessage(
            modifier = modifier,
            title = stringResource(R.string.permission_title),
            body = stringResource(R.string.permission_body),
            action = stringResource(if (state.permanentlyDenied) R.string.permission_open_settings else R.string.permission_grant),
            onAction = if (state.permanentlyDenied) onOpenSettings else onRequestPermission,
        )

        LibraryState.Loading -> LoadingBox(modifier)

        is LibraryState.Error -> CenterMessage(
            modifier = modifier,
            title = stringResource(R.string.library_error),
            body = state.message,
            action = stringResource(R.string.retry),
            onAction = onRetry,
        )

        is LibraryState.Ready -> when {
            state.tracks.isEmpty() -> CenterMessage(modifier, stringResource(R.string.library_empty))
            tracks.isEmpty() -> CenterMessage(modifier, stringResource(R.string.no_results))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                if (!searching) {
                    item(key = "header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = pluralStringResource(R.plurals.track_count, tracks.size, tracks.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(onClick = { onShuffleAll(tracks) }) {
                                Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.shuffle_all))
                            }
                        }
                    }
                }
                itemsIndexed(tracks, key = { _, t -> t.key }) { index, track ->
                    SongRow(track, track.key == currentMediaId, { onPlay(tracks, index) }, actions)
                }
                item { Box(Modifier.size(8.dp)) }
            }
        }
    }
}
