package io.github.gwj0323.klang.playback

import kotlinx.coroutines.launch
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.gwj0323.klang.graph
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource

/**
 * 后台播放服务。Media3 负责前台服务、通知栏、锁屏、蓝牙按键和音频焦点；
 * 云端歌曲经 缓存层 → 地址解析 → OkHttp 播放，边下边播，播过的留在缓存里（按最近使用淘汰）。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val g = graph

        val http = OkHttpDataSource.Factory(g.http)
        val resolving = ResolvingDataSource.Factory(http, g.streamResolver)
        val cached = CacheDataSource.Factory()
            .setCache(g.audioCache)
            .setUpstreamDataSourceFactory(resolving)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // content:// 等本地地址由 DefaultDataSource 直接处理，其余（klang://）走缓存层
        val dataSource = DefaultDataSource.Factory(this, cached)

        // 音效链接在音频输出前（关闭时原样拷贝）
        val dspProcessor = DspAudioProcessor(g.dsp)
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(dspProcessor)).build()
        }

        val player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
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

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val sessionActivity = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setCallback(SessionCallback())
            .build()
        recorder = SessionRecorder(g, player).also { it.start() }
        player.addAnalyticsListener(SignalPathListener(this, g.dsp))
        player.addListener(ErrorSkipper(player))
        prefetcher = NextPrefetcher(player, cached).also { player.addListener(it) }
    }

    private var prefetcher: NextPrefetcher? = null

    /**
     * 预缓冲：当前歌开始播放后，把下一首云端歌曲整首下载进缓存（对应 Windows 版 Prefetch），
     * 切过去时直接从本地播放，网络抖动也不影响。下一首已在缓存里时什么都不做。
     */
    private inner class NextPrefetcher(
        private val player: ExoPlayer,
        private val cacheFactory: CacheDataSource.Factory,
    ) : androidx.media3.common.Player.Listener {
        private var job: kotlinx.coroutines.Job? = null
        private var target: String? = null

        override fun onEvents(p: androidx.media3.common.Player, events: androidx.media3.common.Player.Events) {
            if (!events.containsAny(
                    androidx.media3.common.Player.EVENT_MEDIA_ITEM_TRANSITION,
                    androidx.media3.common.Player.EVENT_TIMELINE_CHANGED,
                    androidx.media3.common.Player.EVENT_IS_PLAYING_CHANGED,
                )
            ) return
            if (!player.isPlaying) return
            val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return
            val item = player.getMediaItemAt(next)
            val cfg = item.localConfiguration ?: return
            if (cfg.uri.scheme != StreamResolver.SCHEME) return
            val key = cfg.customCacheKey ?: return
            if (key == target) return
            target = key
            job?.cancel()
            job = graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val spec = androidx.media3.datasource.DataSpec.Builder().setUri(cfg.uri).setKey(key).build()
                    androidx.media3.datasource.cache.CacheWriter(cacheFactory.createDataSourceForDownloading(), spec, null, null).cache()
                }
            }
        }

        fun stop() {
            job?.cancel()
        }
    }

    /**
     * 播放出错时：把根本原因告诉界面，并跳到下一首。连续失败 3 首就停下，
     * 免得一个几百首的歌单因为同一个原因（比如没登录）被一路跳到底。
     */
    private inner class ErrorSkipper(private val player: ExoPlayer) : androidx.media3.common.Player.Listener {
        private var consecutive = 0

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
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
            if (isPlaying) consecutive = 0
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

    private var recorder: SessionRecorder? = null

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** 从最近任务里划掉时：没在播就顺便退出，正在播则继续在后台播。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        recorder?.stop()
        recorder = null
        prefetcher?.stop()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private inner class SessionCallback : MediaSession.Callback {
        /** 控制端传来的 MediaItem 不保证带着播放地址和缓存键，这里按歌曲信息补回来。 */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map(::resolveItem).toMutableList())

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
    }

    private fun resolveItem(item: MediaItem): MediaItem {
        val song = Song.fromMediaItem(item) ?: return item.buildUpon()
            .setUri(item.requestMetadata.mediaUri ?: item.localConfiguration?.uri)
            .build()
        val b = item.buildUpon().setUri(song.playUri)
        // 缓存键带上音质：换了首选音质会重新下载
        when (song.source) {
            SongSource.NETEASE -> b.setCustomCacheKey("${song.key}@${graph.settings.neteaseQuality.value}")
            SongSource.QQ -> b.setCustomCacheKey("${song.key}@${graph.settings.qqQuality.value}")
            SongSource.LOCAL -> Unit
        }
        return b.build()
    }
}
