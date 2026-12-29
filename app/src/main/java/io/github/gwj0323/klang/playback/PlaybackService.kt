package io.github.gwj0323.klang.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.gwj0323.klang.graph
import io.github.gwj0323.klang.lyrics.LrcParser
import io.github.gwj0323.klang.lyrics.LyricLine
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * 后台播放服务。Media3 负责前台服务、通知栏、锁屏、蓝牙按键和音频焦点；
 * 云端歌曲经 缓存层 → 地址解析 → OkHttp 播放，边下边播，播过的留在缓存里（按最近使用淘汰）；已下载的歌直接播本地文件。
 * 同时是 MediaLibraryService：Android Auto / 车机可以浏览队列、最近播放、收藏和歌单。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private var exo: ExoPlayer? = null
    private var lyricPlayer: LyricPlayer? = null
    private var recorder: SessionRecorder? = null
    private var prefetcher: NextPrefetcher? = null
    private var lyricJob: Job? = null
    private var likeJob: Job? = null
    private var continuer: AutoContinuer? = null

    override fun onCreate() {
        super.onCreate()
        val g = graph

        val http = OkHttpDataSource.Factory(g.http)
        val resolving = ResolvingDataSource.Factory(http, g.streamResolver)
        val cached = CacheDataSource.Factory()
            .setCache(g.audioCache)
            .setUpstreamDataSourceFactory(resolving)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // content:// / file:// 由 DefaultDataSource 直接处理，其余（klang://）走缓存层
        val dataSource = DefaultDataSource.Factory(this, cached)

        // 音效链接在音频输出前（关闭时原样拷贝）
        val dspProcessor = DspAudioProcessor(g.dsp)
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(dspProcessor)).build()
        }

        val player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataSource)
                    // 网络抖动时多重试几次（403/404 这类明确失败不重试，交给下面的“重新解析地址”）
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // 拔耳机 / 蓝牙断开时暂停
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // 提前准备下一首（切歌时几乎无缝）
        player.preloadConfiguration = ExoPlayer.PreloadConfiguration(20_000_000L)
        exo = player
        g.sleepTimer.attach(player)

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val sessionActivity = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val wrapped = LyricPlayer(player).also { lyricPlayer = it }
        session = MediaLibrarySession.Builder(this, wrapped, LibraryCallback())
            .setSessionActivity(sessionActivity)
            .build()
        recorder = SessionRecorder(g, player).also { it.start() }
        player.addAnalyticsListener(SignalPathListener(this, g.dsp))
        player.addListener(ErrorSkipper(player))
        prefetcher = NextPrefetcher(player, cached).also { player.addListener(it) }
        continuer = AutoContinuer(player).also { player.addListener(it) }
        startLyricTicker(player)
        startLikeButton(player)
        player.addListener(WidgetUpdater(player))
        applyPlaybackSettings(player)
    }

    // ---------------- 播放设置（实时生效）/ USB 独占 ----------------

    private var usbExclusive: UsbExclusive? = null
    private val settingJobs = mutableListOf<Job>()

    private fun applyPlaybackSettings(player: ExoPlayer) {
        val s = graph.settings
        val attrs = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            usbExclusive = UsbExclusive(this) { s.usbExclusive.value }.also {
                player.addAnalyticsListener(it)
                it.refresh()
            }
        }
        settingJobs += graph.appScope.launch(Dispatchers.Main) {
            s.mixWithOthers.flow.collect { mix -> player.setAudioAttributes(attrs, /* handleAudioFocus = */ !mix) }
        }
        settingJobs += graph.appScope.launch(Dispatchers.Main) {
            s.pauseOnNoisy.flow.collect { player.setHandleAudioBecomingNoisy(it) }
        }
        settingJobs += graph.appScope.launch(Dispatchers.Main) {
            s.skipSilence.flow.collect { player.skipSilenceEnabled = it }
        }
        settingJobs += graph.appScope.launch(Dispatchers.Main) {
            s.usbExclusive.flow.collect { usbExclusive?.refresh() }
        }
    }

    // ---------------- 桌面小部件 ----------------

    private inner class WidgetUpdater(private val player: ExoPlayer) : Player.Listener {
        private var coverKey: String? = null
        private var cover: android.graphics.Bitmap? = null
        private var coverJob: Job? = null

        override fun onEvents(p: Player, events: Player.Events) {
            if (!events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) return
            val song = player.currentMediaItem?.let(Song::fromMediaItem)
            push(song)
            if (song != null && song.key != coverKey) {
                coverKey = song.key
                cover = null
                coverJob?.cancel()
                val art = song.artworkUri ?: return
                coverJob = graph.appScope.launch(Dispatchers.Main) {
                    val bmp = runCatching {
                        val req = coil3.request.ImageRequest.Builder(this@PlaybackService).data(art).size(240).allowHardware(false).build()
                        (coil3.SingletonImageLoader.get(this@PlaybackService).execute(req) as? coil3.request.SuccessResult)?.image?.toBitmap()
                    }.getOrNull()
                    if (coverKey == song.key) {
                        cover = bmp
                        push(player.currentMediaItem?.let(Song::fromMediaItem))
                    }
                }
            }
        }

        private fun push(song: Song?) {
            io.github.gwj0323.klang.widget.PlayerWidget.push(
                this@PlaybackService,
                io.github.gwj0323.klang.widget.PlayerWidget.Content(song?.title, song?.artist, player.isPlaying, cover.takeIf { song?.key == coverKey }),
            )
        }
    }

    // ---------------- 通知栏 / 车载歌词 ----------------

    /**
     * 包一层播放器，只改“当前曲目”的标题：开启“通知栏显示歌词”后，通知栏、锁屏、蓝牙车机看到的标题就是当前这句歌词，
     * 歌手一栏显示“歌名 - 歌手”。歌曲真实信息仍在 extras 里，应用自己的界面不受影响。
     */
    private class LyricPlayer(player: Player) : ForwardingSimpleBasePlayer(player) {
        private var line: String? = null

        fun setLine(text: String?) {
            if (text == line) return
            line = text
            invalidateState()
        }

        override fun getState(): State {
            val s = super.getState()
            val l = line ?: return s
            val idx = s.currentMediaItemIndex
            if (idx !in s.playlist.indices) return s
            val list = s.playlist.toMutableList()
            val item = list[idx]
            val md = item.mediaMetadata ?: item.mediaItem.mediaMetadata
            val ex = md.extras
            val title = ex?.getString(Song.EXTRA_TITLE) ?: md.title?.toString().orEmpty()
            val artist = ex?.getString(Song.EXTRA_ARTIST) ?: md.artist?.toString().orEmpty()
            val newMd = md.buildUpon()
                .setTitle(l)
                .setDisplayTitle(l)
                .setArtist(if (artist.isNotEmpty()) "$title - $artist" else title)
                .build()
            list[idx] = item.buildUpon().setMediaMetadata(newMd).build()
            return s.buildUpon().setPlaylist(list).build()
        }
    }

    private fun startLyricTicker(player: ExoPlayer) {
        lyricJob = graph.appScope.launch(Dispatchers.Main) {
            var loadedKey: String? = null
            var lines: List<LyricLine> = emptyList()
            var offset = 0L
            while (isActive) {
                val enabled = graph.settings.lyricsInNotification.value
                val song = player.currentMediaItem?.let(Song::fromMediaItem)
                if (!enabled || song == null) {
                    lyricPlayer?.setLine(null)
                    delay(1000)
                    continue
                }
                if (song.key != loadedKey) {
                    loadedKey = song.key
                    lines = emptyList()
                    lyricPlayer?.setLine(null)
                    val bundle = runCatching { graph.lyrics.load(song, graph.settings.onlineLyrics.value) }.getOrNull()
                    if (loadedKey != song.key) continue
                    // 通知栏只显示整行文字，用不到逐字时间
                lines = bundle?.let { LrcParser.parseBundle(it, wordByWord = false) }.orEmpty()
                    offset = graph.lyrics.offsetMs(song)
                }
                if (lines.isNotEmpty() && player.isPlaying) {
                    val i = LrcParser.activeIndex(lines, player.currentPosition + offset)
                    lyricPlayer?.setLine(lines.getOrNull(i)?.text?.takeIf { it.isNotBlank() })
                }
                delay(250)
            }
        }
    }

    // ---------------- 通知栏“喜欢”按钮 ----------------

    private fun isFavorite(song: Song?): Boolean {
        song ?: return false
        return if (song.source == SongSource.NETEASE && graph.netease.isLoggedIn) song.id in graph.netease.liked.value.orEmpty()
        else song.key in graph.playlists.favoriteKeys.value
    }

    private fun refreshLikeButton() {
        val s = session ?: return
        val song = exo?.currentMediaItem?.let(Song::fromMediaItem)
        if (song == null) {
            s.setMediaButtonPreferences(ImmutableList.of())
            return
        }
        val fav = isFavorite(song)
        val button = CommandButton.Builder(if (fav) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(if (fav) "取消喜欢" else "喜欢")
            .setSessionCommand(SessionCommand(CMD_LIKE, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        s.setMediaButtonPreferences(ImmutableList.of(button))
    }

    private fun startLikeButton(player: ExoPlayer) {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refreshLikeButton()
        })
        likeJob = graph.appScope.launch(Dispatchers.Main) {
            combine(graph.netease.liked, graph.playlists.favoriteKeys) { _, _ -> }.collect { refreshLikeButton() }
        }
    }

    private fun toggleLike() {
        val song = exo?.currentMediaItem?.let(Song::fromMediaItem) ?: return
        graph.appScope.launch(Dispatchers.Main) {
            if (song.source == SongSource.NETEASE && graph.netease.isLoggedIn) {
                val ok = runCatching { graph.netease.setLiked(song.id, !isFavorite(song)) }.getOrDefault(false)
                if (!ok) graph.playbackErrors.tryEmit("操作失败，请稍后再试")
            } else {
                graph.playlists.toggleFavorite(song)
            }
            refreshLikeButton()
        }
    }

    // ---------------- 预缓冲 / 出错处理 / 自动续播 ----------------

    /**
     * 预缓冲：当前歌开始播放后，把下一首云端歌曲整首下载进缓存（对应 Windows 版 Prefetch），
     * 切过去时直接从本地播放，网络抖动也不影响。下一首已在缓存里时什么都不做。
     */
    private inner class NextPrefetcher(
        private val player: ExoPlayer,
        private val cacheFactory: CacheDataSource.Factory,
    ) : Player.Listener {
        private var job: Job? = null
        private var target: String? = null

        override fun onEvents(p: Player, events: Player.Events) {
            if (!events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED)) return
            if (!player.isPlaying) return
            val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return
            val item = player.getMediaItemAt(next)
            val cfg = item.localConfiguration ?: return
            if (cfg.uri.scheme != StreamResolver.SCHEME) return
            val key = cfg.customCacheKey ?: return
            if (key == target) return
            target = key
            job?.cancel()
            job = graph.appScope.launch(Dispatchers.IO) {
                runCatching {
                    val spec = androidx.media3.datasource.DataSpec.Builder().setUri(cfg.uri).setKey(key).build()
                    androidx.media3.datasource.cache.CacheWriter(cacheFactory.createDataSourceForDownloading(), spec, null, null).cache()
                }.onFailure { if (it !is java.io.InterruptedIOException) target = null }
            }
        }

        fun stop() {
            job?.cancel()
        }
    }

    /**
     * 播放出错时：云端歌曲先当作“地址过期”处理——丢掉这首的解析结果，在原位置重新加载一次；
     * 还不行再把根本原因告诉界面并跳到下一首。连续失败 3 首就停下，
     * 免得一个几百首的歌单因为同一个原因（比如没登录）被一路跳到底。
     */
    private inner class ErrorSkipper(private val player: ExoPlayer) : Player.Listener {
        private var consecutive = 0
        private var retriedKey: String? = null

        override fun onPlayerError(error: PlaybackException) {
            val item = player.currentMediaItem
            val key = item?.mediaId
            val isCloud = item?.localConfiguration?.uri?.scheme == StreamResolver.SCHEME
            val ioError = error.errorCode in 2000..2999
            if (isCloud && ioError && key != null && retriedKey != key) {
                retriedKey = key
                graph.streamResolver.invalidate(key)
                val pos = player.currentPosition
                player.seekTo(player.currentMediaItemIndex, pos)
                player.prepare()
                player.play()
                return
            }
            // 下载的文件读不到了（被删，或刚搬到公共目录）：换成现在的地址，没有文件就在线播放
            val song = item?.let(Song::fromMediaItem)
            if (song != null && !song.isLocal && !isCloud && ioError && retriedKey != key) {
                retriedKey = key
                graph.downloads.forgetIfMissing(song.key)
                val index = player.currentMediaItemIndex
                val pos = player.currentPosition
                player.replaceMediaItem(index, resolveItem(item))
                player.seekTo(index, pos)
                player.prepare()
                player.play()
                return
            }
            retriedKey = null
            graph.playbackErrors.tryEmit("无法播放：" + rootCause(error))
            consecutive++
            if (consecutive < 3 && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            } else if (consecutive >= 3) {
                graph.playbackErrors.tryEmit("连续 3 首无法播放，已停止")
                consecutive = 0
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                consecutive = 0
                retriedKey = null
            }
        }

        private fun rootCause(e: Throwable): String {
            val chain = generateSequence(e) { it.cause }.toList()
            // 优先用我们自己写的中文说明（比如“需要登录或会员”）
            chain.firstNotNullOfOrNull { t -> t.message?.takeIf { m -> m.any { it.code > 127 } } }?.let { return it }
            val root = chain.last()
            return when (root) {
                is java.net.UnknownHostException -> "网络不可用"
                is java.net.SocketTimeoutException -> "连接超时"
                is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> "服务器返回 ${root.responseCode}"
                else -> root.javaClass.simpleName + (root.message?.let { "：$it" } ?: "")
            }
        }
    }

    /**
     * 自动续播：播到队列最后一首时，按当前歌曲找相似歌曲（网易云相似推荐，取不到用同歌手热门）接到队列后面，
     * 音乐不会突然停下。私人 FM 模式由界面自己补歌，这里不插手。
     */
    private inner class AutoContinuer(private val player: ExoPlayer) : Player.Listener {
        private var forKey: String? = null

        override fun onEvents(p: Player, events: Player.Events) {
            if (!events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED)) return
            if (!graph.settings.autoContinue.value || graph.fmActive) return
            if (!player.isPlaying || player.hasNextMediaItem() || player.repeatMode != Player.REPEAT_MODE_OFF) return
            val song = player.currentMediaItem?.let(Song::fromMediaItem) ?: return
            if (song.isLocal || song.key == forKey) return
            forKey = song.key
            graph.appScope.launch(Dispatchers.Main) {
                val more = runCatching { similarTo(song) }.getOrDefault(emptyList())
                val have = (0 until player.mediaItemCount).mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
                val fresh = more.filter { !it.unavailable && it.key !in have }.shuffled().take(15)
                if (fresh.isNotEmpty() && player.currentMediaItem?.mediaId == song.key) {
                    player.addMediaItems(fresh.map { resolveItem(it.toMediaItem()) })
                }
            }
        }
    }

    private suspend fun similarTo(song: Song): List<Song> = when (song.source) {
        SongSource.NETEASE -> graph.netease.similarSongs(song.id).ifEmpty {
            song.artistId?.let { graph.netease.artistTopSongs(it) }.orEmpty()
        }
        SongSource.QQ -> song.artistId?.let { graph.qq.artistTopSongs(it) }.orEmpty()
        SongSource.BILIBILI -> graph.bili.related(song.id)
        SongSource.LOCAL -> emptyList()
    }

    // ---------------- 生命周期 ----------------

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** 从最近任务里划掉时：没在播就顺便退出，正在播则继续在后台播。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        recorder?.stop()
        recorder = null
        prefetcher?.stop()
        lyricJob?.cancel()
        likeJob?.cancel()
        settingJobs.forEach { it.cancel() }
        settingJobs.clear()
        usbExclusive?.release()
        usbExclusive = null
        exo?.let { graph.sleepTimer.detach(it) }
        session?.run {
            player.release()
            release()
        }
        session = null
        exo = null
        super.onDestroy()
    }

    // ---------------- 会话回调 / 车载浏览 ----------------

    /** 车载浏览过的歌曲（mediaId → 歌曲），车机点歌时只传回 mediaId。 */
    private val browsed = ConcurrentHashMap<String, Song>()
    /** 每首浏览过的歌所在的列表，点一首就把整张列表放进队列。 */
    private val browsedParent = ConcurrentHashMap<String, String>()
    private val browsedLists = ConcurrentHashMap<String, List<Song>>()

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                        .add(SessionCommand(CMD_LIKE, Bundle.EMPTY))
                        .build()
                )
                .build()

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) = refreshLikeButton()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CMD_LIKE) {
                toggleLike()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }

        /** 控制端传来的 MediaItem 不保证带着播放地址和缓存键，这里按歌曲信息补回来。 */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map(::resolveItem).toMutableList())

        /** 车机里点了列表中的一首：把整张列表放进队列，从这首开始。 */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val single = mediaItems.singleOrNull()
            val parent = single?.let { browsedParent[it.mediaId] }
            val list = parent?.let { browsedLists[it] }
            if (single != null && list != null && single.requestMetadata.extras == null && single.mediaMetadata.extras == null) {
                val idx = list.indexOfFirst { it.key == single.mediaId }.coerceAtLeast(0)
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(list.map { resolveItem(it.toMediaItem()) }, idx, C.TIME_UNSET)
                )
            }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(mediaItems.map(::resolveItem), startIndex, startPositionMs)
            )
        }

        /** 系统（蓝牙耳机、通知栏的“继续播放”）要求恢复播放时，用上次保存的队列和进度。 */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val snap = graph.queueStore.loadBlocking()
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException("没有可恢复的播放队列"))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    snap.songs.map { resolveItem(it.toMediaItem()) }, snap.index, snap.positionMs,
                )
            )
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Klang"), params))

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val song = browsed[mediaId] ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(song.toMediaItem(), null))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = graph.appScope.future(Dispatchers.Main) {
            val items: List<MediaItem> = when {
                parentId == ROOT -> listOf(
                    folder(NODE_QUEUE, "播放队列"),
                    folder(NODE_RECENT, "最近播放"),
                    folder(NODE_FAV, "我的收藏"),
                    folder(NODE_DOWNLOADS, "已下载"),
                    folder(NODE_PLAYLISTS, "我的歌单"),
                )
                parentId == NODE_PLAYLISTS -> graph.playlists.playlists.value.filterNot { it.isFavorites }
                    .map { folder("$NODE_PL_PREFIX${it.id}", it.name) }
                else -> songsFor(parentId)?.let { songs -> remember(parentId, songs) } ?: emptyList()
            }
            val from = (page * pageSize).coerceAtMost(items.size)
            val to = (from + pageSize).coerceAtMost(items.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(from, to)), params)
        }
    }

    private suspend fun songsFor(parentId: String): List<Song>? = when {
        parentId == NODE_QUEUE -> exo?.let { p -> (0 until p.mediaItemCount).mapNotNull { Song.fromMediaItem(p.getMediaItemAt(it)) } }
        parentId == NODE_RECENT -> graph.history.all().asReversed().map { it.song }.distinctBy { it.key }.take(100)
        parentId == NODE_FAV -> graph.playlists.playlists.value.firstOrNull { it.isFavorites }?.songs
        parentId == NODE_DOWNLOADS -> graph.downloads.items.value.asReversed().map { it.song }
        parentId.startsWith(NODE_PL_PREFIX) -> graph.playlists.playlists.value.firstOrNull { it.id == parentId.removePrefix(NODE_PL_PREFIX) }?.songs
        else -> null
    }

    private fun remember(parentId: String, songs: List<Song>): List<MediaItem> {
        browsedLists[parentId] = songs
        return songs.map { s ->
            browsed[s.key] = s
            browsedParent[s.key] = parentId
            s.toMediaItem()
        }
    }

    private fun folder(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun resolveItem(item: MediaItem): MediaItem {
        val song = Song.fromMediaItem(item) ?: browsed[item.mediaId]
        if (song == null) {
            return item.buildUpon().setUri(item.requestMetadata.mediaUri ?: item.localConfiguration?.uri).build()
        }
        // 车机只传回 mediaId 时，用完整的歌曲信息重建
        val base = if (item.mediaMetadata.extras == null && item.requestMetadata.extras == null) song.toMediaItem() else item
        // 已下载：直接播本地文件
        graph.downloads.uriFor(song.key)?.let { u ->
            return base.buildUpon().setUri(u).setCustomCacheKey(null).build()
        }
        val b = base.buildUpon().setUri(song.playUri)
        // 缓存键带上音质：换了首选音质会重新下载
        when (song.source) {
            SongSource.NETEASE -> b.setCustomCacheKey("${song.key}@${graph.settings.neteaseQuality.value}")
            SongSource.QQ -> b.setCustomCacheKey("${song.key}@${graph.settings.qqQuality.value}")
            SongSource.BILIBILI -> b.setCustomCacheKey("${song.key}@${graph.settings.biliQuality.value}")
            SongSource.LOCAL -> Unit
        }
        return b.build()
    }

    companion object {
        const val CMD_LIKE = "klang.like"
        private const val ROOT = "root"
        private const val NODE_QUEUE = "queue"
        private const val NODE_RECENT = "recent"
        private const val NODE_FAV = "fav"
        private const val NODE_DOWNLOADS = "downloads"
        private const val NODE_PLAYLISTS = "playlists"
        private const val NODE_PL_PREFIX = "pl:"
    }
}
