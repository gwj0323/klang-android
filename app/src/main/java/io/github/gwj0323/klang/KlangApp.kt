package io.github.gwj0323.klang

import android.app.Application
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.gwj0323.klang.cloud.netease.NeteaseApi
import io.github.gwj0323.klang.cloud.qq.QQMusicApi
import io.github.gwj0323.klang.core.SecureStore
import io.github.gwj0323.klang.core.Settings
import io.github.gwj0323.klang.data.HistoryStore
import io.github.gwj0323.klang.data.LocalLibrary
import io.github.gwj0323.klang.data.LrcFolderIndex
import io.github.gwj0323.klang.data.PlaylistStore
import io.github.gwj0323.klang.data.QueueStore
import io.github.gwj0323.klang.lyrics.LyricsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import java.io.File
import java.util.concurrent.TimeUnit

/** 全局依赖（界面和播放服务在同一进程，共用一份）。 */
@androidx.annotation.OptIn(UnstableApi::class)
class AppGraph(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val settings = Settings(context)
    val secure = SecureStore(context)
    val netease = NeteaseApi(http, secure, settings)
    val qq = QQMusicApi(http, secure, settings)
    val bili = io.github.gwj0323.klang.cloud.bili.BiliApi(http, secure, settings)

    /** 某个来源当前的首选音质。 */
    fun qualityFor(source: io.github.gwj0323.klang.model.SongSource): String = when (source) {
        io.github.gwj0323.klang.model.SongSource.QQ -> settings.qqQuality.value
        io.github.gwj0323.klang.model.SongSource.BILIBILI -> settings.biliQuality.value
        else -> settings.neteaseQuality.value
    }
    val localLibrary = LocalLibrary(context)
    val playlists = PlaylistStore(context, appScope)
    val sleepTimer = io.github.gwj0323.klang.playback.SleepTimer(appScope)
    val listCache = io.github.gwj0323.klang.data.ListCache(context)
    val queueStore = QueueStore(context)
    val history = HistoryStore(context)
    val lrcFolder = LrcFolderIndex(context)
    val lyrics = LyricsRepository(context, this)
    val dsp = io.github.gwj0323.klang.dsp.DspController(context)

    /** 云端歌曲的播放地址解析（结果短时缓存；换音质时清空）。 */
    val streamResolver by lazy { io.github.gwj0323.klang.playback.StreamResolver(this) }

    /** 私人 FM 模式中（由界面补歌，播放服务的自动续播让路）。 */
    @Volatile
    var fmActive = false

    /** 离线下载。 */
    val downloads by lazy { io.github.gwj0323.klang.data.DownloadStore(context, this) }

    /** 检查新版本。 */
    val updater = io.github.gwj0323.klang.core.UpdateChecker(context, http, settings)

    /** 播放服务报告的错误（带根本原因），界面订阅后弹提示。 */
    val playbackErrors = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 云端音频缓存（边下边播 + 按最近使用淘汰），对应 Windows 版的 netease_cache / qqmusic_cache。 */
    val audioCache: SimpleCache by lazy {
        SimpleCache(
            File(context.cacheDir, "audio"),
            LeastRecentlyUsedCacheEvictor(settings.cacheLimitMb.value.coerceAtLeast(256) * 1024L * 1024L),
            StandaloneDatabaseProvider(context),
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class KlangApp : Application(), SingletonImageLoader.Factory {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        io.github.gwj0323.klang.core.CrashLog.install(this)
        graph = AppGraph(this)
        graph.downloads // 尽早读取下载索引，播放服务恢复队列时就能用上本地文件
        // 启动后静默校验两个账号（网络失败保留登录态）
        graph.appScope.launch { runCatching { graph.netease.verifyLogin() } }
        graph.appScope.launch { runCatching { graph.qq.verifyLogin() } }
        graph.appScope.launch { runCatching { graph.bili.verifyLogin() } }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.http })) }
            // 封面：内存 + 磁盘缓存（256 MB），看过的封面再出现时不用重新下载
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache").absolutePath.toPath())
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .build()
}

val Context.graph: AppGraph
    @androidx.annotation.OptIn(UnstableApi::class) get() = (applicationContext as KlangApp).graph
