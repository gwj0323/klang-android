package io.github.gwj0323.klang

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.gwj0323.klang.data.LocalLibrary
import io.github.gwj0323.klang.data.Track
import io.github.gwj0323.klang.lyrics.LrcParser
import io.github.gwj0323.klang.lyrics.LyricLine
import io.github.gwj0323.klang.lyrics.LyricsRepository
import io.github.gwj0323.klang.lyrics.LyricsRequest
import io.github.gwj0323.klang.playback.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface LibraryState {
    data class NeedsPermission(val permanentlyDenied: Boolean = false) : LibraryState
    data object Loading : LibraryState
    data class Ready(val tracks: List<Track>) : LibraryState
    data class Error(val message: String) : LibraryState
}

sealed interface LyricsState {
    data object None : LyricsState
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data class Ready(val lines: List<LyricLine>) : LyricsState
}

data class PlayerUiState(
    val connected: Boolean = false,
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val hasNext: Boolean = false,
) {
    /** 当前曲目的 URI，用来取内嵌封面。 */
    val trackUri: Uri? get() = mediaId?.let(Uri::parse)
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val library = LocalLibrary(app)
    private val lyricsRepo = LyricsRepository(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _library = MutableStateFlow<LibraryState>(LibraryState.NeedsPermission())
    val libraryState: StateFlow<LibraryState> = _library.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** 曲库按搜索词过滤后的结果。 */
    val visibleTracks: StateFlow<List<Track>> = combine(_library, _query) { state, q ->
        val all = (state as? LibraryState.Ready)?.tracks.orEmpty()
        val needle = q.trim()
        if (needle.isEmpty()) all
        else all.filter {
            it.title.contains(needle, ignoreCase = true) ||
                it.artist.contains(needle, ignoreCase = true) ||
                it.album.contains(needle, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsState>(LyricsState.None)
    val lyrics: StateFlow<LyricsState> = _lyrics.asStateFlow()

    private val _onlineLyrics = MutableStateFlow(prefs.getBoolean(KEY_ONLINE_LYRICS, true))
    val onlineLyrics: StateFlow<Boolean> = _onlineLyrics.asStateFlow()

    private var controller: MediaController? = null
    private var tracksById: Map<String, Track> = emptyMap()
    private var lyricsJob: Job? = null
    private var lyricsForId: String? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
    }

    init {
        connect()
        // 播放中每 200ms 刷新一次进度（驱动进度条和歌词滚动）
        viewModelScope.launch {
            while (isActive) {
                controller?.let { c ->
                    if (c.isPlaying) _player.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0)) }
                }
                delay(200)
            }
        }
    }

    private fun connect() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        viewModelScope.launch {
            val c = runCatching { MediaController.Builder(app, token).buildAsync().await() }.getOrNull()
                ?: return@launch
            controller = c
            c.addListener(listener)
            sync()
        }
    }

    // ---- 曲库 ----

    fun refreshLibrary() {
        viewModelScope.launch {
            if (_library.value !is LibraryState.Ready) _library.value = LibraryState.Loading
            _library.value = runCatching { library.queryTracks() }.fold(
                onSuccess = { tracks ->
                    tracksById = tracks.associateBy { it.mediaId }
                    LibraryState.Ready(tracks)
                },
                onFailure = { LibraryState.Error(it.message.orEmpty()) },
            )
            sync()
        }
    }

    fun onPermissionDenied(permanently: Boolean) {
        _library.value = LibraryState.NeedsPermission(permanently)
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    // ---- 播放控制 ----

    fun play(tracks: List<Track>, index: Int) {
        val c = controller ?: return
        c.shuffleModeEnabled = false
        c.setMediaItems(tracks.map { it.toMediaItem() }, index, 0L)
        c.prepare()
        c.play()
    }

    fun shuffleAll(tracks: List<Track>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        c.setMediaItems(tracks.map { it.toMediaItem() }, tracks.indices.random(), 0L)
        c.shuffleModeEnabled = true
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
            return
        }
        when (c.playbackState) {
            Player.STATE_IDLE -> c.prepare()
            Player.STATE_ENDED -> c.seekToDefaultPosition()
            else -> Unit
        }
        c.play()
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
        _player.update { it.copy(positionMs = positionMs) }
    }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    // ---- 设置 ----

    fun setOnlineLyrics(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ONLINE_LYRICS, enabled) }
        _onlineLyrics.value = enabled
        if (enabled && _lyrics.value == LyricsState.NotFound) {
            lyricsForId = null
            sync()
        }
    }

    // ---- 内部 ----

    private fun sync() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val id = c.currentMediaItem?.mediaId
        val track = id?.let { tracksById[it] }
        val duration = c.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0)
            ?: track?.durationMs ?: 0L

        _player.value = PlayerUiState(
            connected = true,
            mediaId = id,
            title = md.title?.toString() ?: track?.title.orEmpty(),
            artist = md.artist?.toString() ?: track?.artist.orEmpty(),
            album = md.albumTitle?.toString() ?: track?.album.orEmpty(),
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = duration,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            hasNext = c.hasNextMediaItem(),
        )

        if (id != lyricsForId) loadLyrics(id, track)
    }

    private fun loadLyrics(id: String?, track: Track?) {
        lyricsJob?.cancel()
        lyricsForId = id
        if (id == null) {
            _lyrics.value = LyricsState.None
            return
        }
        val p = _player.value
        val req = LyricsRequest(
            key = Uri.parse(id).lastPathSegment ?: id.hashCode().toString(),
            title = track?.title ?: p.title,
            artist = track?.artist ?: p.artist,
            album = track?.album ?: p.album,
            durationMs = track?.durationMs ?: p.durationMs,
        )
        _lyrics.value = LyricsState.Loading
        lyricsJob = viewModelScope.launch {
            val lrc = lyricsRepo.load(req, _onlineLyrics.value)
            val lines = lrc?.let(LrcParser::parse).orEmpty()
            _lyrics.value = if (lines.isEmpty()) LyricsState.NotFound else LyricsState.Ready(lines)
        }
    }

    override fun onCleared() {
        controller?.run {
            removeListener(listener)
            release()
        }
        controller = null
        super.onCleared()
    }

    private companion object {
        const val KEY_ONLINE_LYRICS = "online_lyrics"
    }
}
