package io.github.gwj0323.klang.cloud.netease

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
import io.github.gwj0323.klang.cloud.str
import io.github.gwj0323.klang.core.SecureStore
import io.github.gwj0323.klang.core.Settings
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Comment
import io.github.gwj0323.klang.model.LyricBundle
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** 网易云账号状态。 */
data class NeteaseAccount(val userId: Long, val nickname: String, val avatarUrl: String)

/** 一个可播放的音频流。 */
data class StreamInfo(val url: String, val level: String, val type: String, val bitrate: Int)

/**
 * 网易云业务层，对应 Windows 版 NeteaseService：登录、喜欢、歌单、推荐、搜索、音源、歌词、评论、私人 FM。
 * 网络失败抛 IOException，由调用方决定提示方式。
 */
class NeteaseApi(
    http: OkHttpClient,
    private val secure: SecureStore,
    private val settings: Settings,
) {
    private val client = NeteaseClient(http)

    private val _account = MutableStateFlow<NeteaseAccount?>(null)
    val account: StateFlow<NeteaseAccount?> = _account.asStateFlow()

    /** “我喜欢的音乐”里的歌曲 ID；null = 还没取到。 */
    private val _liked = MutableStateFlow<Set<String>?>(null)
    val liked: StateFlow<Set<String>?> = _liked.asStateFlow()

    val isLoggedIn: Boolean get() = _account.value != null

    val qualities = listOf(
        Quality("standard", "标准 128k"),
        Quality("higher", "极高 320k"),
        Quality("lossless", "无损 FLAC"),
        Quality("hires", "Hi-Res 无损"),
        Quality("jymaster", "超清母带"),
    )
    private val levelOrder = listOf("jymaster", "hires", "lossless", "higher", "standard")

    init {
        restoreSession()
    }

    // ---------------- 会话 ----------------

    private fun restoreSession() {
        val json = secure.get(KEY_COOKIES) ?: return
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
        val map = obj.keys().asSequence().associateWith { obj.optString(it) }
        if (!map.containsKey("MUSIC_U")) return
        client.setCookies(map)
        val uid = settings.neteaseUserId.value
        if (uid != 0L) {
            _account.value = NeteaseAccount(uid, settings.neteaseNickname.value, settings.neteaseAvatar.value)
        }
    }

    private fun saveSession() {
        val acc = _account.value
        if (acc != null) {
            secure.put(KEY_COOKIES, JSONObject(client.getCookies()).toString())
            settings.neteaseUserId.value = acc.userId
            settings.neteaseNickname.value = acc.nickname
            settings.neteaseAvatar.value = acc.avatarUrl
        } else {
            secure.put(KEY_COOKIES, null)
            settings.neteaseUserId.value = 0
            settings.neteaseNickname.value = ""
            settings.neteaseAvatar.value = ""
        }
    }

    private suspend fun call(path: String, payload: JSONObject = JSONObject()): JSONObject? =
        withContext(Dispatchers.IO) { client.weapi(path, payload) }

    private fun JSONObject?.ok() = this != null && optInt("code") == 200

    /** 启动后静默校验登录状态：网络失败保留本地登录态，只在服务端明确拒绝时登出。 */
    suspend fun verifyLogin() {
        if (!client.hasMusicU) return
        val res = runCatching { call("/weapi/w/nuser/account/get") }.getOrNull() ?: return
        val code = res.optInt("code")
        val profile = res.obj("profile")
        if (code == 200 && profile != null) {
            applyProfile(profile, res.obj("account"))
        } else if (isLoggedIn && code in setOf(301, 400, 401, 403)) {
            logout()
        }
    }

    private suspend fun applyProfile(profile: JSONObject, account: JSONObject?) {
        val uid = profile.long("userId").takeIf { it != 0L } ?: account.long("id")
        _account.value = if (uid != 0L) {
            NeteaseAccount(uid, profile.str("nickname") ?: "网易云用户", profile.str("avatarUrl").orEmpty())
        } else null
        saveSession()
        if (uid != 0L) runCatching { refreshLiked() }
    }

    suspend fun createQr(): QrCode? {
        if (!isLoggedIn) client.resetCookies()
        val res = call("/weapi/login/qrcode/unikey", JSONObject().put("type", 1))
        val key = res.str("unikey") ?: return null
        return QrCode(key = key, content = "https://music.163.com/login?codekey=$key")
    }

    /** 网易云的返回码：800 过期，801 等待扫码，802 待确认，803 成功。 */
    suspend fun pollQr(key: String): QrPoll {
        val res = runCatching { call("/weapi/login/qrcode/client/login", JSONObject().put("key", key).put("type", 1)) }
            .getOrElse { return QrPoll(QrState.Error, it.message.orEmpty()) }
        val msg = res.str("message").orEmpty()
        return when (res?.optInt("code") ?: -1) {
            801 -> QrPoll(QrState.Waiting, msg)
            802 -> QrPoll(QrState.Scanned, msg)
            800 -> QrPoll(QrState.Expired, msg)
            803 -> {
                res.str("cookie")?.let { client.setCookies(NeteaseClient.parseCookieString(it)) }
                if (finishLogin()) QrPoll(QrState.Success) else QrPoll(QrState.Error, "登录校验失败")
            }
            else -> QrPoll(QrState.Error, msg)
        }
    }

    /** 粘贴 MUSIC_U 或整段 Cookie 登录。 */
    suspend fun loginWithCookie(input: String): Result<Unit> {
        var raw = input.trim()
        if (raw.isEmpty()) return Result.failure(IllegalArgumentException("请输入 Cookie 或 MUSIC_U"))
        if (!raw.contains('=')) raw = "MUSIC_U=$raw"
        val map = NeteaseClient.parseCookieString(raw)
        if (!map.containsKey("MUSIC_U")) return Result.failure(IllegalArgumentException("未找到 MUSIC_U"))
        client.resetCookies()
        client.setCookies(map)
        return runCatching { finishLogin() }.fold(
            onSuccess = { if (it) Result.success(Unit) else Result.failure(IllegalStateException("Cookie 无效或已过期")) },
            onFailure = { Result.failure(it) },
        )
    }

    private suspend fun finishLogin(): Boolean {
        val res = call("/weapi/w/nuser/account/get")
        val profile = res.obj("profile")
        if (res.ok() && profile != null) {
            applyProfile(profile, res.obj("account"))
            return isLoggedIn
        }
        return false
    }

    fun logout() {
        client.resetCookies()
        _account.value = null
        _liked.value = null
        saveSession()
    }

    // ---------------- 喜欢 ----------------

    suspend fun refreshLiked() {
        val uid = _account.value?.userId ?: return
        val res = call("/weapi/song/like/get", JSONObject().put("uid", uid.toString()))
        if (!res.ok()) return
        val ids = res.arr("ids") ?: JSONArray()
        _liked.value = (0 until ids.length()).map { ids.optLong(it) }.filter { it != 0L }.map { it.toString() }.toSet()
    }

    /** 加入 / 移出“我喜欢的音乐”。 */
    suspend fun setLiked(songId: String, like: Boolean): Boolean {
        if (!isLoggedIn || songId.toLongOrNull() == null) return false
        val res = call(
            "/weapi/radio/like",
            JSONObject().put("alg", "itembased").put("trackId", songId).put("like", like.toString()).put("time", "3"),
        )
        if (!res.ok()) return false
        _liked.value = (_liked.value ?: emptySet()).let { if (like) it + songId else it - songId }
        return true
    }

    // ---------------- 歌单 / 推荐 / 搜索 ----------------

    suspend fun userPlaylists(): List<CloudPlaylist> {
        val uid = _account.value?.userId ?: return emptyList()
        val res = call(
            "/weapi/user/playlist",
            JSONObject().put("offset", "0").put("limit", "200").put("uid", uid.toString()),
        )
        if (!res.ok()) return emptyList()
        return res.arr("playlist").objects().mapNotNull { pl ->
            val id = pl.long("id").takeIf { it != 0L } ?: return@mapNotNull null
            CloudPlaylist(
                source = SongSource.NETEASE,
                id = id.toString(),
                name = pl.str("name") ?: "未命名歌单",
                trackCount = pl.int("trackCount"),
                coverUrl = pl.str("coverImgUrl")?.takeIf(NetGuard::isNetease)?.let { thumb(it, 300) },
                isLiked = pl.int("specialType") == 5,
            )
        }
    }

    /** 推荐歌单（登录后按口味推荐，未登录也有通用推荐）。 */
    suspend fun recommendPlaylists(limit: Int = 30): List<CloudPlaylist> {
        val res = call("/weapi/personalized/playlist", JSONObject().put("limit", limit).put("total", true).put("n", 1000))
        if (!res.ok()) return emptyList()
        return res.arr("result").objects().mapNotNull { pl ->
            val id = pl.long("id").takeIf { it != 0L } ?: return@mapNotNull null
            CloudPlaylist(
                source = SongSource.NETEASE,
                id = id.toString(),
                name = pl.str("name") ?: return@mapNotNull null,
                trackCount = pl.int("trackCount"),
                coverUrl = pl.str("picUrl")?.takeIf(NetGuard::isNetease)?.let { thumb(it, 300) },
                subtitle = playCountText(pl.optLong("playCount")),
            )
        }
    }

    /** 热门歌单（按分类，未登录可用）。 */
    suspend fun hotPlaylists(cat: String = "全部", limit: Int = 12): List<CloudPlaylist> {
        val res = call("/weapi/playlist/list", JSONObject().put("cat", cat).put("order", "hot").put("limit", limit).put("offset", 0).put("total", true))
        if (!res.ok()) return emptyList()
        return res.arr("playlists").objects().mapNotNull { pl ->
            val id = pl.long("id").takeIf { it != 0L } ?: return@mapNotNull null
            CloudPlaylist(
                source = SongSource.NETEASE,
                id = id.toString(),
                name = pl.str("name") ?: return@mapNotNull null,
                trackCount = pl.int("trackCount"),
                coverUrl = pl.str("coverImgUrl")?.takeIf(NetGuard::isNetease)?.let { thumb(it, 300) },
                subtitle = playCountText(pl.optLong("playCount")),
            )
        }
    }

    /** 新歌速递（全部地区）。 */
    suspend fun newSongs(limit: Int = 30): List<Song> {
        val res = call("/weapi/v1/discovery/new/songs", JSONObject().put("areaId", 0).put("total", true))
        if (!res.ok()) return emptyList()
        return parseSongs(res.arr("data").objects().take(limit))
    }

    /** 官方排行榜：固定的几个榜单，各取封面和前三首。 */
    suspend fun toplists(): List<CloudPlaylist> = coroutineScope {
        TOPLISTS.map { (id, fallbackName) ->
            async {
                val res = call(
                    "/weapi/v6/playlist/detail",
                    JSONObject().put("id", id.toString()).put("offset", "0").put("total", "true").put("limit", "3").put("n", "3"),
                )
                if (!res.ok()) return@async null
                val pl = res.obj("playlist")
                val top3 = pl.arr("tracks").objects().take(3).mapIndexed { i, t ->
                    val ar = (t.arr("ar") ?: t.arr("artists")).objects().firstOrNull()?.str("name").orEmpty()
                    "${i + 1}. ${t.str("name").orEmpty()}" + if (ar.isNotEmpty()) " - $ar" else ""
                }
                CloudPlaylist(
                    source = SongSource.NETEASE,
                    id = id.toString(),
                    name = pl.str("name") ?: fallbackName,
                    trackCount = pl.int("trackCount"),
                    coverUrl = pl.str("coverImgUrl")?.takeIf(NetGuard::isNetease)?.let { thumb(it, 300) },
                    subtitle = top3.joinToString("\n"),
                )
            }
        }.awaitAll().filterNotNull()
    }

    private fun playCountText(n: Long): String = when {
        n >= 100_000_000 -> "%.1f亿次播放".format(n / 100_000_000.0)
        n >= 10_000 -> "${n / 10_000}万次播放"
        n > 0 -> "${n}次播放"
        else -> ""
    }

    suspend fun dailyRecommend(): List<Song> {
        val res = call("/weapi/v3/discovery/recommend/songs")
        if (!res.ok()) return emptyList()
        return parseSongs(res.obj("data").arr("dailySongs").objects())
    }

    /**
     * 歌单里的歌曲。歌单详情带上 n 后 tracks 里通常已是全部歌曲；只有缺的（超长歌单）才补查详情，每批 500 首并发。
     */
    suspend fun playlistTracks(playlistId: String): List<Song> = coroutineScope {
        if (playlistId.toLongOrNull() == null) return@coroutineScope emptyList()
        val res = call(
            "/weapi/v6/playlist/detail",
            JSONObject().put("id", playlistId).put("offset", "0").put("total", "true").put("limit", "1000").put("n", "1000"),
        )
        if (!res.ok()) return@coroutineScope emptyList()
        val pl = res.obj("playlist")
        val tracks = pl.arr("tracks").objects()
        val ids = pl.arr("trackIds").objects().map { it.long("id") }.filter { it != 0L }.take(1000)
        if (ids.isEmpty()) return@coroutineScope parseSongs(tracks)

        val byId = HashMap<Long, JSONObject>()
        tracks.forEach { t -> t.long("id").takeIf { it != 0L }?.let { byId[it] = t } }
        val missing = ids.filter { it !in byId }
        if (missing.isNotEmpty()) {
            missing.chunked(500).map { batch -> async { trackDetail(batch) } }.awaitAll().forEach { d ->
                d.arr("songs").objects().forEach { s -> s.long("id").takeIf { it != 0L }?.let { byId[it] = s } }
            }
        }
        parseSongs(ids.mapNotNull { byId[it] })
    }

    private suspend fun trackDetail(ids: List<Long>): JSONObject? {
        val c = JSONArray()
        ids.forEach { c.put(JSONObject().put("id", it.toString())) }
        return call("/weapi/v3/song/detail", JSONObject().put("c", c.toString()))
    }

    /** 搜索；失败抛异常，和“搜到 0 首”区分开。 */
    suspend fun search(keyword: String, limit: Int = 50): List<Song> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val res = call(
            "/weapi/search/get",
            JSONObject().put("s", kw).put("type", "1").put("limit", limit.toString()).put("offset", "0"),
        )
        if (!res.ok()) throw IOException("搜索失败（${res?.optInt("code")}）")
        val songs = res.obj("result").arr("songs").objects()
        if (songs.isEmpty()) return emptyList()
        // 搜索结果缺少专辑封面，补一次详情
        runCatching {
            val detail = trackDetail(songs.map { it.long("id") }.filter { it != 0L })
            val map = detail.arr("songs").objects().associateBy { it.long("id") }
            songs.forEach { s ->
                map[s.long("id")]?.let { d ->
                    d.obj("al")?.let { s.put("al", it) }
                    d.optJSONArray("ar")?.let { s.put("ar", it) }
                    if (d.has("dt")) s.put("dt", d.optLong("dt"))
                }
            }
        }
        return parseSongs(songs)
    }

    /** 歌曲详情（补全单曲信息用）。 */
    suspend fun songDetail(id: String): Song? {
        val n = id.toLongOrNull() ?: return null
        return parseSongs(trackDetail(listOf(n)).arr("songs").objects()).firstOrNull()
    }

    private fun parseSongs(songs: List<JSONObject>): List<Song> = songs.mapNotNull { s ->
        val id = s.long("id").takeIf { it != 0L } ?: return@mapNotNull null
        val artists = (s.arr("ar") ?: s.arr("artists")).objects().mapNotNull { it.str("name") }
        val album = s.obj("al") ?: s.obj("album")
        val ms = if (s.has("dt")) s.optLong("dt") else s.optLong("duration")
        val cover = (album.str("picUrl") ?: s.str("picUrl"))?.takeIf(NetGuard::isNetease)
        Song(
            source = SongSource.NETEASE,
            id = id.toString(),
            title = s.str("name") ?: "未知曲目",
            artist = artists.joinToString(" / "),
            album = album.str("name").orEmpty(),
            durationMs = ms,
            coverUrl = cover?.let { thumb(it, 500) },
        )
    }

    // ---------------- 音源 ----------------

    /** 按首选音质取地址，取不到依次降级。只接受网易云域名下的地址。 */
    fun streamInfoBlocking(id: String, quality: String): StreamInfo? {
        val start = levelOrder.indexOf(quality)
        val levels = if (start >= 0) levelOrder.drop(start) else listOf("lossless", "higher", "standard")
        for (lvl in levels) {
            val res = runCatching {
                client.weapi(
                    "/weapi/song/enhance/player/url/v1",
                    JSONObject().put("ids", JSONArray().put(id)).put("level", lvl).put("encodeType", "aac"),
                )
            }.getOrNull() ?: continue
            val item = res.arr("data").objects().firstOrNull()
            val url = item.str("url")
            if (res.optInt("code") == 200 && NetGuard.isNetease(url)) {
                val level = item.str("level")?.takeIf { l -> l.length <= 16 && l.all { it.isLetterOrDigit() } } ?: lvl
                return StreamInfo(url!!, level, item.str("type")?.lowercase() ?: "mp3", item.int("br"))
            }
        }
        return null
    }

    // ---------------- 歌词 ----------------

    /** 歌词：优先逐字歌词（yrc，转成增强 LRC），同时返回翻译与罗马音。 */
    suspend fun lyrics(id: String): LyricBundle {
        val res = call(
            "/weapi/song/lyric/v1",
            JSONObject().put("id", id).put("cp", false).put("tv", 0).put("lv", 0).put("rv", 0)
                .put("kv", 0).put("yv", 0).put("ytv", 0).put("yrv", 0),
        )
        if (!res.ok()) return LyricBundle.EMPTY
        var lrc = res.obj("lrc").str("lyric").orEmpty()
        val yrc = res.obj("yrc").str("lyric").orEmpty()
        if (yrc.isNotEmpty()) yrcToEnhancedLrc(yrc).takeIf { it.isNotEmpty() }?.let { lrc = it }
        return LyricBundle(lrc, res.obj("tlyric").str("lyric").orEmpty(), res.obj("romalrc").str("lyric").orEmpty())
    }

    // ---------------- 评论 / 私人 FM ----------------

    /** 热门评论和评论总数。 */
    suspend fun hotComments(songId: String, limit: Int = 30): Pair<List<Comment>, Long>? {
        if (songId.toLongOrNull() == null) return null
        val rid = "R_SO_4_$songId"
        val res = call(
            "/weapi/v1/resource/hotcomments/$rid",
            JSONObject().put("rid", rid).put("limit", limit.toString()).put("offset", "0").put("beforeTime", "0"),
        )
        if (!res.ok()) return null
        val list = res.arr("hotComments").objects().map { c ->
            val user = c.obj("user")
            val replied = c.arr("beReplied").objects().firstOrNull()
            Comment(
                nickname = user.str("nickname").orEmpty(),
                avatarUrl = user.str("avatarUrl")?.takeIf(NetGuard::isNetease)?.let { thumb(it, 96) },
                content = c.str("content").orEmpty(),
                likes = c.long("likedCount"),
                timeMs = c.long("time"),
                replyTo = replied?.let { "@${it.obj("user").str("nickname").orEmpty()}：${it.str("content").orEmpty()}" },
            )
        }
        return list to (res!!.optLong("total").takeIf { it > 0 } ?: list.size.toLong())
    }

    suspend fun personalFm(): List<Song> {
        if (!isLoggedIn) return emptyList()
        val res = call("/weapi/v1/radio/get")
        if (!res.ok()) return emptyList()
        return parseSongs(res.arr("data").objects())
    }

    suspend fun fmTrash(songId: String): Boolean {
        if (!isLoggedIn || songId.toLongOrNull() == null) return false
        return call("/weapi/radio/trash/add", JSONObject().put("alg", "RT").put("songId", songId).put("time", "25")).ok()
    }

    companion object {
        private const val KEY_COOKIES = "netease_cookies"

        /** 官方榜单：飙升榜、新歌榜、热歌榜、原创榜。 */
        private val TOPLISTS = listOf(
            19723756L to "飙升榜",
            3779629L to "新歌榜",
            3778678L to "热歌榜",
            2884035L to "原创榜",
        )

        /** 网易云图片地址后加 ?param=宽y高 可直接取缩略图。 */
        fun thumb(url: String, size: Int) = url.substringBefore('?') + "?param=${size}y$size"

        private val yrcLine = Regex("""^\[(\d+),(\d+)](.*)$""")
        private val yrcWord = Regex("""\((\d+),(\d+),-?\d+\)([^(]*)""")

        private fun ts(ms: Long): String {
            val m = ms / 60_000
            val s = (ms / 1000) % 60
            val milli = ms % 1000
            return String.format(java.util.Locale.ROOT, "%02d:%02d.%03d", m, s, milli)
        }

        /** 网易云 yrc（[起,长](起,长,0)字…）转增强 LRC。 */
        fun yrcToEnhancedLrc(yrc: String): String = buildString {
            for (raw in yrc.lineSequence()) {
                val m = yrcLine.find(raw.trim()) ?: continue // 跳过 {"t":..} 元信息行
                val start = m.groupValues[1].toLong()
                val words = yrcWord.findAll(m.groupValues[3]).toList()
                if (words.isEmpty()) continue
                append('[').append(ts(start)).append(']')
                var lastEnd = start
                for (w in words) {
                    val ws = w.groupValues[1].toLong()
                    val wd = w.groupValues[2].toLong()
                    append('<').append(ts(ws)).append('>').append(w.groupValues[3])
                    lastEnd = ws + wd
                }
                append('<').append(ts(lastEnd)).append(">\n")
            }
        }
    }
}
