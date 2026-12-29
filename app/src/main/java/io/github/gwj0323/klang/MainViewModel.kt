package io.github.gwj0323.klang

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.gwj0323.klang.lyrics.LrcParser
import io.github.gwj0323.klang.lyrics.LyricLine
import io.github.gwj0323.klang.model.Comment
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import io.github.gwj0323.klang.playback.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface LibraryState {
    data class NeedsPermission(val permanentlyDenied: Boolean = false) : LibraryState
    data object Loading : LibraryState
    data class Ready(val tracks: List<Song>) : LibraryState
    data class Error(val message: String) : LibraryState
}

sealed interface LyricsState {
    data object None : LyricsState
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data class Ready(val lines: List<LyricLine>, val hasWords: Boolean) : LyricsState
}

data class PlayerUiState(
    val connected: Boolean = false,
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val hasNext: Boolean = false,
    val queueIndex: Int = -1,
    val speed: Float = 1f,
) {
    val mediaId: String? get() = song?.key
}

/** 播放、队列、歌词、喜欢、私人 FM 与本地曲库。 */
@androidx.annotation.OptIn(UnstableApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val g = app.graph
    val settings = g.settings

    // ---------------- 本地曲库 ----------------

    private val _library = MutableStateFlow<LibraryState>(LibraryState.NeedsPermission())
    val libraryState: StateFlow<LibraryState> = _library.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val visibleTracks: StateFlow<List<Song>> = combine(_library, _query) { state, q ->
        val all = (state as? LibraryState.Ready)?.tracks.orEmpty()
        val needle = q.trim()
        if (needle.isEmpty()) all
        else all.filter {
            it.title.contains(needle, ignoreCase = true) ||
                it.artist.contains(needle, ignoreCase = true) ||
                it.album.contains(needle, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------------- 播放 ----------------

    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player.asStateFlow()

    /** 播放进度（毫秒），单独更新。 */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsState>(LyricsState.None)
    val lyrics: StateFlow<LyricsState> = _lyrics.asStateFlow()

    private val _lyricOffset = MutableStateFlow(0L)
    val lyricOffset: StateFlow<Long> = _lyricOffset.asStateFlow()

    private val _comments = MutableStateFlow<Pair<List<Comment>, Long>?>(null)
    val comments: StateFlow<Pair<List<Comment>, Long>?> = _comments.asStateFlow()

    /** 一次性提示（播放失败、操作结果等）。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** 私人 FM 模式：快播完时自动续上。 */
    private val _fmMode = MutableStateFlow(false)
    val fmMode: StateFlow<Boolean> = _fmMode.asStateFlow()

    /** 睡眠定时：到点的时间戳（elapsed），0 = 未设置。 */
    val sleepAt: StateFlow<Long> = g.sleepTimer.at

    val neteaseLiked = g.netease.liked

    private var controller: MediaController? = null
    private var lyricsJob: Job? = null
    private var lyricsForKey: String? = null
    private var fmLoading = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) syncQueue()
            sync()
        }

        // 播放错误由播放服务处理（它拿得到完整的异常链），这里只转发它的提示
    }

    init {
        viewModelScope.launch { g.playbackErrors.collect { _messages.emit(it) } }
        viewModelScope.launch { g.sleepTimer.finished.collect { _messages.emit("定时结束，已暂停") } }
        connect()
        viewModelScope.launch {
            // 进度单独一个流：只有播放页订阅，其他页面不会因为进度频繁重组。
            // 只在有界面订阅时才轮询（collectAsStateWithLifecycle 在后台会取消订阅），切到后台不再每 0.1 秒跨进程查一次
            _position.subscriptionCount.collectLatest { n ->
                if (n == 0) return@collectLatest
                while (isActive) {
                    controller?.let { c -> if (c.isPlaying) _position.value = c.currentPosition.coerceAtLeast(0) }
                    delay(100)
                }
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
            // 服务是新启动的（队列为空）：恢复上次的队列和进度，但不自动播放
            if (c.mediaItemCount == 0) {
                g.queueStore.load()?.let { snap ->
                    // 只恢复队列和进度，不 prepare：等用户按播放再加载（启动时不联网取地址，也不会冒出错误提示）
                    c.setMediaItems(snap.songs.map { it.toMediaItem() }, snap.index, snap.positionMs)
                }
            }
            syncQueue()
            sync()
        }
    }

    // ---- 歌单 / 收藏 ----

    val playlists = g.playlists.playlists
    val favoriteKeys = g.playlists.favoriteKeys

    fun toggleFavorite(song: Song) {
        val fav = g.playlists.toggleFavorite(song)
        _messages.tryEmit(if (fav) "已收藏" else "已取消收藏")
    }

    fun addToPlaylist(playlistId: String, songs: List<Song>) {
        val n = g.playlists.add(playlistId, songs)
        val name = g.playlists.playlists.value.firstOrNull { it.id == playlistId }?.name.orEmpty()
        _messages.tryEmit(if (n > 0) "已添加 $n 首到“$name”" else "歌曲已在“$name”里")
    }

    fun createPlaylist(name: String, songs: List<Song> = emptyList()) {
        val id = g.playlists.create(name)
        if (songs.isNotEmpty()) addToPlaylist(id, songs)
    }

    fun renamePlaylist(id: String, name: String) = g.playlists.rename(id, name)
    fun deletePlaylist(id: String) = g.playlists.delete(id)
    fun removeFromPlaylist(id: String, song: Song) = g.playlists.remove(id, song.key)

    // ---- 曲库 ----

    private var libraryJob: Job? = null

    fun refreshLibrary() {
        libraryJob?.cancel()
        if (_library.value !is LibraryState.Ready) _library.value = LibraryState.Loading
        libraryJob = viewModelScope.launch {
            val result = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { g.downloads.reconcile() }
                g.localLibrary.load(g.downloads.items.value)
            }
            if (!isActive) return@launch
            _library.value = result.fold(
                onSuccess = { LibraryState.Ready(it) },
                onFailure = { LibraryState.Error(it.message.orEmpty()) },
            )
        }
    }

    init {
        // 下载完成 / 删除后曲库跟着变；连着下载很多首时合并成一次
        viewModelScope.launch {
            g.downloads.items.drop(1).collectLatest {
                delay(400)
                if (_library.value !is LibraryState.NeedsPermission) refreshLibrary()
            }
        }
    }

    // ---- 检查更新 ----

    val update = g.updater.available

    fun autoCheckUpdate() {
        viewModelScope.launch { g.updater.autoCheck() }
    }

    fun updateLater() = g.updater.later()
    fun skipUpdate() = g.updater.skip()

    fun onPermissionDenied(permanently: Boolean) {
        _library.value = LibraryState.NeedsPermission(permanently)
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    // ---- 播放控制 ----

    fun play(songs: List<Song>, index: Int, shuffle: Boolean = false) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        // 没版权的歌直接跳过（点的就是它时给个提示）
        val tapped = songs.getOrNull(index)
        if (tapped != null && tapped.unavailable) {
            _messages.tryEmit("暂无版权")
            return
        }
        val playable = songs.filterNot { it.unavailable }
        if (playable.isEmpty()) return
        val start = tapped?.let { t -> playable.indexOfFirst { it.key == t.key } }?.takeIf { it >= 0 } ?: 0
        setFm(false)
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(playable.map { it.toMediaItem() }, start, 0L)
        c.prepare()
        c.play()
    }

    fun shuffleAll(songs: List<Song>) {
        val playable = songs.filterNot { it.unavailable }
        if (playable.isEmpty()) return
        play(playable, playable.indices.random(), shuffle = true)
    }

    private fun setFm(on: Boolean) {
        _fmMode.value = on
        g.fmActive = on
    }

    // ---- 相似歌曲电台 ----

    /** 以这首歌开一个电台：它本身 + 相似歌曲（网易云相似推荐 / 同歌手热门），播完自动续。 */
    fun startRadio(song: Song) {
        if (song.isLocal) {
            _messages.tryEmit("本地歌曲没有相似推荐")
            return
        }
        viewModelScope.launch {
            _messages.tryEmit("正在加载相似歌曲…")
            val more = runCatching {
                when (song.source) {
                    SongSource.NETEASE -> g.netease.similarSongs(song.id).ifEmpty { song.artistId?.let { g.netease.artistTopSongs(it) }.orEmpty() }
                    SongSource.QQ -> song.artistId?.let { g.qq.artistTopSongs(it) }.orEmpty()
                    SongSource.BILIBILI -> g.bili.related(song.id)
                    SongSource.LOCAL -> emptyList()
                }
            }.getOrDefault(emptyList())
            val list = listOf(song) + more.filter { it.key != song.key && !it.unavailable }.shuffled().take(30)
            if (list.size == 1) _messages.tryEmit("没找到相似歌曲")
            play(list, 0)
        }
    }

    // ---- 离线下载 ----

    val downloads = g.downloads.items
    val downloadTasks = g.downloads.tasks
    val downloadedKeys = g.downloads.keys

    fun download(songs: List<Song>) {
        val cloud = songs.filter { !it.isLocal }
        if (cloud.isEmpty()) {
            _messages.tryEmit("本地歌曲不需要下载")
            return
        }
        val n = g.downloads.enqueue(cloud)
        _messages.tryEmit(if (n > 0) "开始下载 $n 首" else "已在下载列表里")
    }

    fun deleteDownload(song: Song) = deleteDownloads(g.downloads.items.value.filter { it.song.key == song.key })
    fun deleteAllDownloads() = deleteDownloads(g.downloads.items.value)

    private fun deleteDownloads(items: List<io.github.gwj0323.klang.data.DownloadedSong>) {
        g.appScope.launch {
            val left = g.downloads.delete(items)
            if (left > 0) _messages.tryEmit("有 $left 首删不掉，请在文件管理器的 Music/Klang 里删除")
        }
    }
    fun cancelDownload(key: String) = g.downloads.cancel(key)
    fun cancelAllDownloads() = g.downloads.cancelAll()
    fun retryDownloads() = g.downloads.retryFailed()
    fun downloadTitle(key: String): String? = g.downloads.songOf(key)?.let { s -> if (s.artist.isEmpty()) s.title else "${s.title} - ${s.artist}" }

    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(song), 0)
        c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
        _messages.tryEmit("已添加到下一首播放")
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(song), 0)
        c.addMediaItem(song.toMediaItem())
        _messages.tryEmit("已添加到播放队列")
    }

    fun playQueueIndex(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekToDefaultPosition(index)
        c.prepare()
        c.play()
    }

    fun removeFromQueue(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun moveInQueue(from: Int, to: Int) {
        val c = controller ?: return
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun clearQueue() {
        controller?.run {
            stop()
            clearMediaItems()
        }
        setFm(false)
    }

    private var fadeJob: kotlinx.coroutines.Job? = null
    private var fadingOut = false

    fun togglePlay() {
        val c = controller ?: return
        val fade = g.settings.fadePlayPause.value
        // 正在淡出时又点了一下：取消暂停，音量恢复
        if (fadingOut) { fadeJob?.cancel(); return }
        fadeJob?.cancel()
        if (c.isPlaying) {
            if (!fade) { c.volume = 1f; c.pause(); return }
            // 暂停：音量在约 180ms 内降到 0 再停，不会“咔”一下断掉
            fadingOut = true
            fadeJob = viewModelScope.launch {
                try {
                    val from = c.volume
                    for (i in 1..9) { c.volume = from * (1f - i / 9f); kotlinx.coroutines.delay(20) }
                    c.pause()
                } finally { c.volume = 1f; fadingOut = false }
            }
            return
        }
        when (c.playbackState) {
            Player.STATE_IDLE -> c.prepare()
            Player.STATE_ENDED -> c.seekToDefaultPosition()
            else -> Unit
        }
        if (!fade) { c.volume = 1f; c.play(); return }
        // 继续播放：从静音渐入
        c.volume = 0f
        c.play()
        fadeJob = viewModelScope.launch {
            try {
                for (i in 1..12) { c.volume = i / 12f; kotlinx.coroutines.delay(25) }
            } finally { c.volume = 1f }
        }
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
        _position.value = positionMs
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

    /** 变速（不变调）：0.5×–2.0×。 */
    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed.coerceIn(0.5f, 2f))
    }

    // ---- 私人 FM ----

    fun startPersonalFm() {
        viewModelScope.launch {
            val songs = runCatching { g.netease.personalFm() }.getOrDefault(emptyList())
            if (songs.isEmpty()) {
                _messages.tryEmit("请先登录网易云")
                return@launch
            }
            play(songs, 0)
            setFm(true)
        }
    }

    /** FM 里“不喜欢”：告诉网易云并跳过。 */
    fun fmTrashCurrent() {
        val song = _player.value.song ?: return
        viewModelScope.launch { runCatching { g.netease.fmTrash(song.id) } }
        next()
    }

    private fun topUpFm() {
        val c = controller ?: return
        if (!_fmMode.value || fmLoading) return
        if (c.mediaItemCount - c.currentMediaItemIndex > 2) return
        fmLoading = true
        viewModelScope.launch {
            val more = runCatching { g.netease.personalFm() }.getOrDefault(emptyList())
            controller?.addMediaItems(more.map { it.toMediaItem() })
            fmLoading = false
        }
    }

    // ---- 喜欢 ----

    fun toggleLike() {
        val song = _player.value.song ?: return
        if (song.source != SongSource.NETEASE || !g.netease.isLoggedIn) return toggleFavorite(song)
        val liked = g.netease.liked.value?.contains(song.id) == true
        viewModelScope.launch {
            val ok = runCatching { g.netease.setLiked(song.id, !liked) }.getOrDefault(false)
            _messages.tryEmit(
                when {
                    !ok -> "请先登录网易云"
                    liked -> "已取消喜欢"
                    else -> "已喜欢"
                }
            )
        }
    }

    // ---- 歌词 ----

    fun nudgeLyricOffset(deltaMs: Long) {
        val song = _player.value.song ?: return
        val v = _lyricOffset.value + deltaMs
        _lyricOffset.value = v
        g.lyrics.setOffsetMs(song, v)
    }

    fun resetLyricOffset() {
        val song = _player.value.song ?: return
        _lyricOffset.value = 0
        g.lyrics.setOffsetMs(song, 0)
    }

    /** 把正在显示的这一句对齐到当前播放位置（点“正在演唱的那一句”自动对齐）。 */
    fun alignLyricLine(line: LyricLine) {
        val song = _player.value.song ?: return
        // 直接取播放器当前位置（轮询值最多落后 0.1 秒）
        val now = controller?.currentPosition?.coerceAtLeast(0) ?: _position.value
        val v = line.timeMs - now
        _lyricOffset.value = v
        g.lyrics.setOffsetMs(song, v)
        _messages.tryEmit("歌词已对齐（${if (v >= 0) "提前" else "延后"} ${kotlin.math.abs(v) / 1000.0} 秒）")
    }

    fun reloadLyrics(clearCache: Boolean) {
        val song = _player.value.song ?: return
        viewModelScope.launch {
            if (clearCache) g.lyrics.clear(song)
            lyricsForKey = null
            loadLyrics(song)
        }
    }

    // ---- 评论 ----

    fun loadComments() {
        val song = _player.value.song ?: return
        _comments.value = null
        if (song.source != SongSource.NETEASE) {
            _comments.value = emptyList<Comment>() to 0L
            return
        }
        viewModelScope.launch {
            _comments.value = runCatching { g.netease.hotComments(song.id) }.getOrNull() ?: (emptyList<Comment>() to 0L)
        }
    }

    // ---- 音效 / 统计 / 音质分析 ----

    val dsp = g.dsp

    private val _report = MutableStateFlow<io.github.gwj0323.klang.analysis.ListeningReport?>(null)
    val report: StateFlow<io.github.gwj0323.klang.analysis.ListeningReport?> = _report.asStateFlow()

    /** days = 7 / 30 / 365；0 = 全部。 */
    fun loadReport(days: Int) {
        viewModelScope.launch {
            val all = g.history.all()
            val to = System.currentTimeMillis() + 1
            val from = if (days <= 0) 0L else to - days * 86_400_000L
            _report.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                io.github.gwj0323.klang.analysis.ListeningReport.build(all, from, to)
            }
        }
    }

    private val _recent = MutableStateFlow<List<Song>>(emptyList())
    val recent: StateFlow<List<Song>> = _recent.asStateFlow()

    /** 最近播放：按收听记录倒序去重，最多 200 首。 */
    fun loadRecent() {
        viewModelScope.launch {
            _recent.value = g.history.all().asReversed().map { it.song }.distinctBy { it.key }.take(200)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            g.history.clear()
            _report.value = io.github.gwj0323.klang.analysis.ListeningReport.build(emptyList(), 0, 1)
        }
    }

    private val _quality = MutableStateFlow<Load<io.github.gwj0323.klang.analysis.AuthResult?>>(Load.Idle)
    val quality: StateFlow<Load<io.github.gwj0323.klang.analysis.AuthResult?>> = _quality.asStateFlow()
    private var qualityJob: Job? = null

    fun analyzeCurrent() {
        val song = _player.value.song ?: return
        val uri = song.localUri ?: run {
            _quality.value = Load.Failed("只能分析本地文件")
            return
        }
        qualityJob?.cancel()
        _quality.value = Load.Loading
        qualityJob = viewModelScope.launch {
            val r = io.github.gwj0323.klang.analysis.QualityAnalyzer.analyze(getApplication(), uri, song.durationMs)
            _quality.value = if (r == null) Load.Failed("解码失败或歌曲太短") else Load.Done(r)
        }
    }

    // ---- 音质 ----

    fun qualitiesFor(source: SongSource): List<io.github.gwj0323.klang.cloud.Quality> = when (source) {
        SongSource.NETEASE -> g.netease.qualities
        SongSource.QQ -> g.qq.qualities
        SongSource.BILIBILI -> g.bili.qualities
        SongSource.LOCAL -> emptyList()
    }

    /** 换音质：存设置、丢掉已解析的地址；当前正在播这个来源的歌，就从原位置按新音质重新加载。 */
    fun setQuality(source: SongSource, key: String) {
        when (source) {
            SongSource.NETEASE -> settings.neteaseQuality.value = key
            SongSource.QQ -> settings.qqQuality.value = key
            SongSource.BILIBILI -> settings.biliQuality.value = key
            SongSource.LOCAL -> return
        }
        g.streamResolver.invalidate()
        val c = controller ?: return
        val cur = c.currentMediaItem?.let(Song::fromMediaItem) ?: return
        if (cur.source != source) return
        val items = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
        val index = c.currentMediaItemIndex
        val pos = c.currentPosition
        val wasPlaying = c.playWhenReady
        // 重新设置队列：播放服务会按新音质生成缓存键并重新取地址
        c.setMediaItems(items, index, pos)
        c.prepare()
        c.playWhenReady = wasPlaying
        _messages.tryEmit("已切换音质：" + (qualitiesFor(source).firstOrNull { it.key == key }?.label ?: key))
    }

    // ---- 缓存 ----

    fun clearCloudCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val cache = g.audioCache
            val before = cache.cacheSpace
            cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
            _messages.tryEmit("已清除 ${(before - cache.cacheSpace) / 1024 / 1024} MB 缓存")
        }
    }

    // ---- 睡眠定时 ----

    /** 计时在进程级的 [io.github.gwj0323.klang.playback.SleepTimer] 里跑，界面被回收也不会丢。 */
    fun setSleepTimer(minutes: Int) = g.sleepTimer.set(minutes)

    // ---- 内部 ----

    private fun syncQueue() {
        val c = controller ?: return
        _queue.value = (0 until c.mediaItemCount).mapNotNull { Song.fromMediaItem(c.getMediaItemAt(it)) }
    }

    private fun sync() {
        val c = controller ?: return
        val song = c.currentMediaItem?.let(Song::fromMediaItem)
        val duration = c.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: song?.durationMs ?: 0L

        _position.value = c.currentPosition.coerceAtLeast(0)
        _player.value = PlayerUiState(
            connected = true,
            song = song,
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            durationMs = duration,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            hasNext = c.hasNextMediaItem(),
            queueIndex = c.currentMediaItemIndex,
            speed = c.playbackParameters.speed,
        )

        if (song?.key != lyricsForKey) {
            _comments.value = null
            if (song != null) {
                _lyricOffset.value = g.lyrics.offsetMs(song)
                loadLyrics(song)
            } else {
                lyricsJob?.cancel()
                lyricsForKey = null
                _lyrics.value = LyricsState.None
            }
            topUpFm()
        }
    }

    private fun loadLyrics(song: Song) {
        lyricsJob?.cancel()
        lyricsForKey = song.key
        _lyrics.value = LyricsState.Loading
        lyricsJob = viewModelScope.launch {
            val bundle = g.lyrics.load(song, settings.onlineLyrics.value)
            lyricsBundle = bundle
            publishLyrics(bundle)
        }
    }

    /** 当前歌的原始歌词：切换“逐字歌词”开关时直接重新解析，不用重新下载。 */
    private var lyricsBundle: io.github.gwj0323.klang.model.LyricBundle? = null

    private fun publishLyrics(bundle: io.github.gwj0323.klang.model.LyricBundle?) {
        val lines = bundle?.let { LrcParser.parseBundle(it, settings.wordLyrics.value) }.orEmpty()
        _lyrics.value = if (lines.isEmpty()) LyricsState.NotFound
        else LyricsState.Ready(lines, lines.any { !it.words.isNullOrEmpty() })
    }

    init {
        viewModelScope.launch {
            settings.wordLyrics.flow.drop(1).collect {
                if (_lyrics.value is LyricsState.Ready) publishLyrics(lyricsBundle)
            }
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
}
