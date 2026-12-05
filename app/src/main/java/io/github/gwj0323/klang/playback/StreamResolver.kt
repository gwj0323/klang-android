package io.github.gwj0323.klang.playback

import android.net.Uri
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import io.github.gwj0323.klang.AppGraph
import io.github.gwj0323.klang.cloud.netease.NeteaseClient
import io.github.gwj0323.klang.cloud.qq.QQMusicClient
import io.github.gwj0323.klang.model.SongSource
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * 把 klang://来源/ID 解析成真实的音频地址（在播放器的加载线程上同步执行）。
 * 地址会过期，解析结果只缓存 10 分钟；已经完整缓存的歌曲根本不会走到这里（缓存层先命中）。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class StreamResolver(private val graph: AppGraph) : ResolvingDataSource.Resolver {

    private data class Resolved(val url: String, val headers: Map<String, String>, val atMs: Long)

    private val recent = ConcurrentHashMap<String, Resolved>()

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != SCHEME) return dataSpec
        val r = resolve(uri)
        return dataSpec.buildUpon()
            .setUri(r.url.toUri())
            .setHttpRequestHeaders(dataSpec.httpRequestHeaders + r.headers)
            .build()
    }

    /** 下载用：返回 (真实地址, 请求头)。 */
    fun resolveForDownload(uri: Uri): Pair<String, Map<String, String>> = resolve(uri).let { it.url to it.headers }

    private fun resolve(uri: Uri): Resolved {
        val source = SongSource.of(uri.host) ?: throw IOException("未知来源：$uri")
        val id = uri.lastPathSegment ?: throw IOException("缺少歌曲 ID：$uri")
        val quality = graph.qualityFor(source)
        val key = "${source.key}:$id@$quality"
        recent[key]?.takeIf { SystemClock.elapsedRealtime() - it.atMs < TTL_MS }?.let { return it }

        val resolved = when (source) {
            SongSource.NETEASE -> {
                val info = graph.netease.streamInfoBlocking(id, graph.settings.neteaseQuality.value)
                    ?: throw IOException("无法播放，可能需要登录或会员")
                Resolved(info.url, mapOf("Referer" to "https://music.163.com/", "User-Agent" to NeteaseClient.USER_AGENT), SystemClock.elapsedRealtime())
            }
            SongSource.QQ -> {
                val mediaMid = uri.getQueryParameter("mm")
                val (url, _) = graph.qq.streamUrlBlocking(id, graph.settings.qqQuality.value, mediaMid)
                    ?: throw IOException("无法播放，可能需要登录或会员")
                Resolved(url, mapOf("Referer" to "https://y.qq.com/", "User-Agent" to QQMusicClient.STREAM_UA), SystemClock.elapsedRealtime())
            }
            SongSource.BILIBILI -> {
                val (url, _) = graph.bili.streamUrlBlocking(id, quality)
                    ?: throw IOException("无法获取 B 站音频，可能需要登录或大会员")
                // B 站 CDN 必须带 Referer（否则 403），而且请求不带 Range 会直接返回 567。
                // 播放器从头读时不发 Range，这里补一个 bytes=0-；拖动进度时播放器会用自己的 Range 覆盖它。
                Resolved(
                    url,
                    mapOf(
                        "Referer" to "https://www.bilibili.com/",
                        "User-Agent" to io.github.gwj0323.klang.cloud.bili.BiliApi.USER_AGENT,
                        "Range" to "bytes=0-",
                    ),
                    SystemClock.elapsedRealtime(),
                )
            }
            SongSource.LOCAL -> throw IOException("本地歌曲不需要解析")
        }
        recent[key] = resolved
        return resolved
    }

    /** 换了音质：丢掉解析过的地址，下次按新音质重新取。 */
    fun invalidate() = recent.clear()

    /** 某首歌的地址过期 / 失效：只丢掉这一首（key = 来源:ID）。 */
    fun invalidate(songKey: String) {
        recent.keys.removeAll { it.startsWith("$songKey@") }
    }

    companion object {
        const val SCHEME = "klang"
        private const val TTL_MS = 10 * 60_000L
    }
}
