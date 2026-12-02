package io.github.gwj0323.klang.playback

import android.app.PendingIntent
import android.content.Intent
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
        val resolving = ResolvingDataSource.Factory(http, StreamResolver(g))
        val cached = CacheDataSource.Factory()
            .setCache(g.audioCache)
            .setUpstreamDataSourceFactory(resolving)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // content:// 等本地地址由 DefaultDataSource 直接处理，其余（klang://）走缓存层
        val dataSource = DefaultDataSource.Factory(this, cached)

        val player = ExoPlayer.Builder(this)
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
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** 从最近任务里划掉时：没在播就顺便退出，正在播则继续在后台播。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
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
