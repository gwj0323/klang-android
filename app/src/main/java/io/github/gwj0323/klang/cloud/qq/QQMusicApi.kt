package io.github.gwj0323.klang.cloud.qq

import android.util.Base64
import io.github.gwj0323.klang.cloud.NetGuard
import io.github.gwj0323.klang.cloud.QrCode
import io.github.gwj0323.klang.cloud.QrPoll
import io.github.gwj0323.klang.cloud.QrState
import io.github.gwj0323.klang.cloud.Quality
import io.github.gwj0323.klang.cloud.arr
import io.github.gwj0323.klang.cloud.int
import io.github.gwj0323.klang.cloud.long
import io.github.gwj0323.klang.cloud.obj
import io.github.gwj0323.klang.cloud.objects
import io.github.gwj0323.klang.cloud.qq.QQMusicClient.Companion.jsonArrayOf
import io.github.gwj0323.klang.cloud.str
import io.github.gwj0323.klang.core.SecureStore
import io.github.gwj0323.klang.core.Settings
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.LyricBundle
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

data class QQAccount(val musicId: Long, val nickname: String)

/** QQ 音乐的一档音质：文件名前缀与扩展名。从高到低排列，取不到时依次降级。 */
private data class QQLevel(val key: String, val label: String, val prefix: String, val ext: String)

/**
 * QQ 音乐来源，对应 Windows 版 QQMusicService：扫码登录（QQ / 微信）、我的歌单、雷达推荐、搜索、音源、歌词。
 */
class QQMusicApi(
    http: OkHttpClient,
    private val secure: SecureStore,
    private val settings: Settings,
) {
    private val client = QQMusicClient(http)

    private val _account = MutableStateFlow<QQAccount?>(null)
    val account: StateFlow<QQAccount?> = _account.asStateFlow()

    val isLoggedIn: Boolean get() = client.hasCredential

    private val levels = listOf(
        QQLevel("lossless", "无损 FLAC", "F000", "flac"),
        QQLevel("higher", "高品质 320k", "M800", "mp3"),
        QQLevel("standard", "标准 128k", "M500", "mp3"),
    )
    val qualities = levels.reversed().map { Quality(it.key, it.label) }

    // 歌曲 mid → 媒体文件 mid（拼音频文件名要用）
    private val mediaMids = ConcurrentHashMap<String, String>()
    private val midRx = Regex("^[0-9A-Za-z]{6,32}$")

    init {
        restoreSession()
    }

    private fun restoreSession() {
        val json = secure.get(KEY_CRED) ?: return
        client.credential = runCatching { JSONObject(json) }.getOrNull()
        if (client.hasCredential) _account.value = QQAccount(client.musicId, settings.qqNickname.value.ifEmpty { "QQ 音乐用户" })
    }

    private fun saveSession() {
        if (client.hasCredential) {
            secure.put(KEY_CRED, client.credential.toString())
            _account.value = QQAccount(client.musicId, settings.qqNickname.value.ifEmpty { "QQ 音乐用户" })
        } else {
            secure.put(KEY_CRED, null)
            settings.qqNickname.value = ""
            _account.value = null
        }
    }

    private suspend fun cgi(module: String, method: String, param: JSONObject, desktop: Boolean = false): JSONObject? =
        withContext(Dispatchers.IO) { client.cgi(module, method, param, desktop) }

    private fun JSONObject?.ok() = this != null && optInt("code", -1) == 0

    /** 启动后校验：快到期就刷新凭证，顺便更新昵称。网络失败保留登录态，只在服务端明确拒绝且已过期时登出。 */
    suspend fun verifyLogin() = withContext(Dispatchers.IO) {
        if (!client.hasCredential) return@withContext
        runCatching {
            val expires = client.keyExpiresAtMs
            if (expires == null || expires - System.currentTimeMillis() < 12 * 3600_000L) {
                if (!client.refresh()) {
                    if (expires != null && expires <= System.currentTimeMillis()) {
                        logout()
                        return@runCatching
                    }
                } else saveSession()
            }
            client.nickname()?.let { settings.qqNickname.value = it }
            saveSession()
        }
    }

    /** mode = "wx" / "qq"。 */
    suspend fun createQr(mode: String): QrCode? = withContext(Dispatchers.IO) {
        runCatching { if (mode == "qq") client.createQqQr() else client.createWxQr() }.getOrNull()
            ?.let { (key, img) -> QrCode(key = key, image = img) }
    }

    suspend fun pollQr(key: String): QrPoll = withContext(Dispatchers.IO) {
        val (status, msg) = runCatching { client.pollQr(key) }.getOrElse { return@withContext QrPoll(QrState.Error, it.message.orEmpty()) }
        when (status) {
            QQMusicClient.QrStatus.Waiting -> QrPoll(QrState.Waiting, msg)
            QQMusicClient.QrStatus.Scanned -> QrPoll(QrState.Scanned, msg)
            QQMusicClient.QrStatus.Expired -> QrPoll(QrState.Expired, msg)
            QQMusicClient.QrStatus.Refused -> QrPoll(QrState.Error, "已在手机上取消登录")
            QQMusicClient.QrStatus.Done -> {
                runCatching { client.nickname() }.getOrNull()?.let { settings.qqNickname.value = it }
                saveSession()
                QrPoll(QrState.Success)
            }
            QQMusicClient.QrStatus.Error -> QrPoll(QrState.Error, msg)
        }
    }

    fun logout() {
        client.credential = null
        saveSession()
    }

    // ---------------- 歌单 / 推荐 / 搜索 ----------------

    suspend fun userPlaylists(): List<CloudPlaylist> {
        if (!isLoggedIn) return emptyList()
        val r = cgi("music.musicasset.PlaylistBaseRead", "GetPlaylistByUin", JSONObject().put("uin", client.musicId.toString()))
        if (!r.ok()) return emptyList()
        return r.obj("data").arr("v_playlist").objects().mapNotNull { p ->
            val tid = p.long("tid").takeIf { it != 0L } ?: return@mapNotNull null
            CloudPlaylist(
                source = SongSource.QQ,
                id = tid.toString(),
                name = p.str("dirName") ?: "未命名歌单",
                trackCount = p.int("songNum"),
                coverUrl = listOf("picUrl", "bigpicUrl", "picurl", "logo").firstNotNullOfOrNull { p.str(it) }?.takeIf(NetGuard::isQQ),
                isLiked = p.int("dirId") == 201,
            )
        }
    }

    /** 歌单里的歌曲（最多 1000 首），服务器给得少于要的数量时接着往后取。 */
    suspend fun playlistTracks(playlistId: String): List<Song> {
        val tid = playlistId.toLongOrNull() ?: return emptyList()
        val songs = ArrayList<JSONObject>()
        val max = 1000
        while (songs.size < max) {
            val r = cgi(
                "music.srfDissInfo.DissInfo", "CgiGetDiss",
                JSONObject().put("disstid", tid).put("dirid", 0).put("tag", 0).put("song_begin", songs.size)
                    .put("song_num", max - songs.size).put("userinfo", 0).put("orderlist", 1).put("onlysonglist", 1),
            )
            if (!r.ok()) break
            val batch = r.obj("data").arr("songlist").objects()
            if (batch.isEmpty()) break
            songs += batch
            if (songs.size >= r.obj("data").int("total_song_num")) break
        }
        return parseSongs(songs)
    }

    /** 雷达推荐。 */
    suspend fun radarRecommend(): List<Song> {
        val r = cgi(
            "music.recommend.TrackRelationServer", "GetRadarSong",
            JSONObject().put("Page", 1).put("ReqType", 0).put("FavSongs", JSONArray()).put("EntranceSongs", JSONArray()),
        )
        if (!r.ok()) return emptyList()
        return parseSongs(r.obj("data").arr("VecSongs").objects().mapNotNull { it.obj("Track") })
    }

    /** 搜索接口偶尔返回 2001（风控 / 频率），稍等重试一两次。 */
    suspend fun search(keyword: String, limit: Int = 50): List<Song> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        repeat(3) { attempt ->
            val r = cgi(
                "music.search.SearchCgiService", "DoSearchForQQMusicDesktop",
                JSONObject().put("num_per_page", limit.coerceIn(1, 60)).put("page_num", 1).put("query", kw)
                    .put("search_type", 0).put("searchid", Random.nextLong(1, Long.MAX_VALUE).toString()).put("grp", 1),
                desktop = true,
            )
            if (r.ok()) return parseSongs(r.obj("data").obj("body").obj("song").arr("list").objects())
            delay(400L * (attempt + 1))
        }
        return emptyList()
    }

    private fun parseSongs(songs: List<JSONObject>): List<Song> = songs.mapNotNull { s ->
        val mid = s.str("mid")?.takeIf(midRx::matches) ?: return@mapNotNull null
        val mediaMid = s.obj("file").str("media_mid")?.takeIf(midRx::matches)
        if (mediaMid != null) mediaMids[mid] = mediaMid
        val singers = s.arr("singer").objects()
        val albumMid = s.obj("album").str("mid").orEmpty()
        val singerMid = singers.firstOrNull().str("mid").orEmpty()
        // 现场版、翻唱等常常没有专辑，这时用歌手照片当封面
        val cover = when {
            midRx.matches(albumMid) -> "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg"
            midRx.matches(singerMid) -> "https://y.gtimg.cn/music/photo_new/T001R500x500M000$singerMid.jpg"
            else -> null
        }
        Song(
            source = SongSource.QQ,
            id = mid,
            title = s.str("name") ?: s.str("title") ?: "未知曲目",
            artist = singers.mapNotNull { it.str("name") }.joinToString(" / "),
            album = s.obj("album").str("name") ?: s.obj("album").str("title").orEmpty(),
            durationMs = s.int("interval") * 1000L,
            coverUrl = cover,
            mediaMid = mediaMid,
        )
    }

    // ---------------- 歌词 ----------------

    suspend fun lyrics(mid: String): LyricBundle {
        if (!midRx.matches(mid)) return LyricBundle.EMPTY
        // crypt = 0：直接返回 base64 的普通 LRC，不需要解密
        val r = cgi(
            "music.musichallSong.PlayLyricInfo", "GetPlayLyricInfo",
            JSONObject().put("songMid", mid).put("crypt", 0).put("lrc_t", 0).put("qrc", 0).put("qrc_t", 0)
                .put("roma", 1).put("roma_t", 0).put("trans", 1).put("trans_t", 0).put("type", 0),
        )
        if (!r.ok()) return LyricBundle.EMPTY
        val d = r.obj("data")
        return LyricBundle(decode(d.str("lyric")), decode(d.str("trans")), decode(d.str("roma")))
    }

    private fun decode(b64: String?): String =
        if (b64.isNullOrEmpty()) "" else runCatching { String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault("")

    // ---------------- 音源 ----------------

    private fun mediaMidBlocking(mid: String): String {
        mediaMids[mid]?.let { return it }
        runCatching {
            val r = client.cgi(
                "music.trackInfo.UniformRuleCtrl", "CgiGetTrackInfo",
                JSONObject().put("ctx", 0).put("client", 1).put("types", jsonArrayOf(0))
                    .put("modify_stamp", jsonArrayOf(0)).put("mids", jsonArrayOf(mid)),
            )
            r.obj("data").arr("tracks").objects().firstOrNull().obj("file").str("media_mid")?.takeIf(midRx::matches)
        }.getOrNull()?.let {
            mediaMids[mid] = it
            return it
        }
        return mid
    }

    /** 按首选音质取地址，取不到依次降级。返回 (地址, 实际音质)。只接受腾讯域名下的地址。 */
    fun streamUrlBlocking(mid: String, quality: String, knownMediaMid: String?): Pair<String, String>? {
        if (!midRx.matches(mid)) return null
        knownMediaMid?.takeIf(midRx::matches)?.let { mediaMids[mid] = it }
        val mediaMid = mediaMidBlocking(mid)
        val start = levels.indexOfFirst { it.key == quality }.coerceAtLeast(0)
        for (q in levels.drop(start)) {
            val r = runCatching {
                client.cgi(
                    "music.vkey.GetVkey", "UrlGetVkey",
                    JSONObject().put("uin", client.musicId.toString())
                        .put("filename", jsonArrayOf("${q.prefix}$mediaMid.${q.ext}"))
                        .put("guid", QQMusicClient.guidN()).put("songmid", jsonArrayOf(mid))
                        .put("songtype", jsonArrayOf(0)).put("ctx", 0),
                )
            }.getOrNull() ?: continue
            if (!r.ok()) continue
            val purl = r.obj("data").arr("midurlinfo").objects().firstOrNull().str("purl") ?: continue
            val sipArr = r.obj("data").arr("sip")
            val sip = (0 until (sipArr?.length() ?: 0)).map { sipArr!!.optString(it) }
                .firstOrNull { it.startsWith("https://") && NetGuard.isQQ(it) }
            val url = (sip ?: "https://isure.stream.qqmusic.qq.com/") + purl
            if (NetGuard.isQQ(url)) return url to q.key
        }
        return null
    }

    private companion object {
        const val KEY_CRED = "qq_credential"
    }
}
