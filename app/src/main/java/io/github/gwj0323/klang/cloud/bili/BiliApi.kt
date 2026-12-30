package io.github.gwj0323.klang.cloud.bili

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
import io.github.gwj0323.klang.model.Album
import io.github.gwj0323.klang.model.AlbumPage
import io.github.gwj0323.klang.model.Artist
import io.github.gwj0323.klang.model.ArtistPage
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class BiliAccount(val mid: Long, val nickname: String, val avatarUrl: String?, val vip: Boolean)

/** B 站一档音频：音频流 ID。从高到低排列，取不到依次降级。 */
private data class BiliLevel(val key: String, val label: String)

/**
 * 哔哩哔哩来源：扫码登录、搜索（音乐区视频 / UP 主）、视频音频轨播放（AAC / Hi-Res 无损 / 杜比全景声）、
 * 收藏夹与稍后再看（当歌单）、UP 主页（当歌手页）、多 P 视频（当专辑，每 P 一首）、音乐区热门、相关推荐。
 *
 * 请求统一带桌面浏览器 UA、Referer 和设备标识 buvid3（没有会被风控返回 -412）；
 * 搜索、播放地址、UP 投稿等接口需要 WBI 签名（密钥每天从 nav 接口取一次）。
 */
class BiliApi(
    private val http: OkHttpClient,
    private val secure: SecureStore,
    private val settings: Settings,
) {
    private val cookies = ConcurrentHashMap<String, String>()

    private val _account = MutableStateFlow<BiliAccount?>(null)
    val account: StateFlow<BiliAccount?> = _account.asStateFlow()

    val isLoggedIn: Boolean get() = !cookies["SESSDATA"].isNullOrEmpty()

    private val levels = listOf(
        BiliLevel("dolby", "杜比全景声"),
        BiliLevel("lossless", "Hi-Res 无损"),
        BiliLevel("higher", "高品质 192k"),
        BiliLevel("standard", "标准 132k"),
    )
    val qualities = levels.reversed().map { Quality(it.key, it.label) }

    /** bvid → 第一 P 的 cid（只有 bvid 的歌曲播放时要用）。 */
    private val firstCid = ConcurrentHashMap<String, Long>()

    init {
        restoreSession()
    }

    // ---------------- 会话 ----------------

    private fun restoreSession() {
        secure.get(KEY_COOKIES)?.let { json ->
            runCatching {
                val o = JSONObject(json)
                o.keys().forEach { k -> cookies[k] = o.optString(k) }
            }
        }
        if (isLoggedIn) {
            _account.value = BiliAccount(
                cookies["DedeUserID"]?.toLongOrNull() ?: 0L,
                settings.biliNickname.value.ifEmpty { "B 站用户" },
                settings.biliAvatar.value.ifEmpty { null },
                false,
            )
        }
    }

    private fun saveCookies() {
        val o = JSONObject()
        cookies.forEach { (k, v) -> o.put(k, v) }
        secure.put(KEY_COOKIES, o.toString())
    }

    private fun cookieHeader(): String = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    /** 发请求并记下服务端下发的 Cookie（登录成功时 SESSDATA 等就在这里）。 */
    private fun requestBlocking(url: String): JSONObject {
        // B 站按 IP 限制突发请求频率（HTTP 412）：等一下再试一次，通常就过了
        return try {
            requestOnceBlocking(url)
        } catch (e: RateLimited) {
            Thread.sleep(1500)
            requestOnceBlocking(url)
        }
    }

    private class RateLimited : IOException("B 站请求太频繁，请稍后再试")

    private fun requestOnceBlocking(url: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://www.bilibili.com/")
            // 不带 Origin：部分接口（UP 主投稿列表）带了 Origin 会被 412 风控
            .apply { if (cookies.isNotEmpty()) header("Cookie", cookieHeader()) }
            .build()
        http.newCall(req).execute().use { resp ->
            var changed = false
            resp.headers("Set-Cookie").forEach { line ->
                val kv = line.substringBefore(';')
                val k = kv.substringBefore('=').trim()
                val v = kv.substringAfter('=', "").trim()
                if (k.isNotEmpty() && v.isNotEmpty() && cookies[k] != v) {
                    cookies[k] = v
                    changed = true
                }
            }
            if (changed) saveCookies()
            if (resp.code == 412) throw RateLimited()
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful && body.isEmpty()) throw IOException("B 站服务器返回 ${resp.code}")
            return runCatching { JSONObject(body) }.getOrElse { throw IOException("B 站返回了无法识别的数据") }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%7E", "~")

    private fun query(params: Map<String, String>): String = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }

    @Volatile private var buvidChecked = false

    /** 设备标识：第一次请求前取一次，存起来。 */
    private fun ensureBuvidBlocking() {
        if (buvidChecked || !cookies["buvid3"].isNullOrEmpty()) {
            buvidChecked = true
            return
        }
        runCatching {
            val d = requestBlocking("https://api.bilibili.com/x/frontend/finger/spi").obj("data")
            d.str("b_3")?.let { cookies["buvid3"] = it }
            d.str("b_4")?.let { cookies["buvid4"] = it }
            cookies.putIfAbsent("b_nut", (System.currentTimeMillis() / 1000).toString())
            saveCookies()
        }
        buvidChecked = true
    }

    // ---- WBI 签名 ----

    @Volatile private var mixinKey: String? = null
    @Volatile private var mixinAt = 0L

    private fun mixinKeyBlocking(): String {
        mixinKey?.takeIf { System.currentTimeMillis() - mixinAt < 6 * 3600_000L }?.let { return it }
        val img = requestBlocking("https://api.bilibili.com/x/web-interface/nav").obj("data").obj("wbi_img")
        fun name(u: String?) = u.orEmpty().substringAfterLast('/').substringBefore('.')
        val raw = name(img.str("img_url")) + name(img.str("sub_url"))
        if (raw.length < 64) throw IOException("获取 B 站签名密钥失败")
        val key = MIXIN.map { raw[it] }.joinToString("").take(32)
        mixinKey = key
        mixinAt = System.currentTimeMillis()
        return key
    }

    private fun md5(s: String): String = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun signedQuery(params: Map<String, String>): String {
        val sorted = sortedMapOf<String, String>()
        params.forEach { (k, v) -> sorted[k] = v.filterNot { it in "!'()*" } }
        sorted["wts"] = (System.currentTimeMillis() / 1000).toString()
        val q = query(sorted)
        return "$q&w_rid=${md5(q + mixinKeyBlocking())}"
    }

    /** 统一 GET：code != 0 时抛出带中文说明的异常。 */
    private fun getBlocking(base: String, params: Map<String, String> = emptyMap(), wbi: Boolean = false): JSONObject {
        ensureBuvidBlocking()
        val q = if (wbi) signedQuery(params) else query(params)
        val r = requestBlocking(if (q.isEmpty()) base else "$base?$q")
        val code = r.optInt("code", 0)
        if (code != 0) {
            throw IOException(
                when (code) {
                    -101 -> "需要登录 B 站账号"
                    -352, -412 -> "B 站风控拦截，请稍后再试"
                    -404, 62002, 62004 -> "视频不存在或已删除"
                    -403 -> "没有权限访问（可能需要大会员）"
                    else -> r.str("message")?.let { "B 站：$it" } ?: "B 站返回错误 $code"
                }
            )
        }
        return r
    }

    private suspend fun get(base: String, params: Map<String, String> = emptyMap(), wbi: Boolean = false): JSONObject =
        withContext(Dispatchers.IO) { getBlocking(base, params, wbi) }

    /** 启动后校验登录、刷新昵称头像。网络失败保留登录态；服务端明确说未登录才清掉。 */
    suspend fun verifyLogin() = withContext(Dispatchers.IO) {
        if (!isLoggedIn) return@withContext
        val nav = runCatching { requestBlocking("https://api.bilibili.com/x/web-interface/nav") }.getOrNull() ?: return@withContext
        val d = nav.obj("data")
        if (nav.optInt("code") == -101 || d?.optBoolean("isLogin") == false) {
            logout()
            return@withContext
        }
        applyNav(d)
    }

    private fun applyNav(d: JSONObject?) {
        d ?: return
        val name = d.str("uname") ?: return
        settings.biliNickname.value = name
        settings.biliAvatar.value = d.str("face").orEmpty().https()
        _account.value = BiliAccount(d.long("mid"), name, settings.biliAvatar.value.ifEmpty { null }, d.int("vipStatus") == 1)
    }

    suspend fun createQr(): QrCode? = withContext(Dispatchers.IO) {
        runCatching {
            val d = getBlocking("https://passport.bilibili.com/x/passport-login/web/qrcode/generate").obj("data")
            QrCode(key = d.str("qrcode_key")!!, content = d.str("url")!!)
        }.getOrNull()
    }

    suspend fun pollQr(key: String): QrPoll = withContext(Dispatchers.IO) {
        val d = runCatching {
            getBlocking("https://passport.bilibili.com/x/passport-login/web/qrcode/poll", mapOf("qrcode_key" to key)).obj("data")
        }.getOrElse { return@withContext QrPoll(QrState.Error, it.message.orEmpty(), transient = true) }
        when (d.int("code", -1)) {
            0 -> {
                // Cookie 一般已经通过 Set-Cookie 拿到；保险起见再从跳转地址的参数里补一次
                d.str("url")?.let { u ->
                    runCatching {
                        val url = u.toHttpUrl()
                        listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5").forEach { k ->
                            url.queryParameter(k)?.let { cookies[k] = it }
                        }
                    }
                }
                saveCookies()
                if (!isLoggedIn) return@withContext QrPoll(QrState.Error, "登录失败，请重试")
                runCatching { applyNav(requestBlocking("https://api.bilibili.com/x/web-interface/nav").obj("data")) }
                if (_account.value == null) _account.value = BiliAccount(cookies["DedeUserID"]?.toLongOrNull() ?: 0, "B 站用户", null, false)
                QrPoll(QrState.Success)
            }
            86101 -> QrPoll(QrState.Waiting)
            86090 -> QrPoll(QrState.Scanned)
            86038 -> QrPoll(QrState.Expired)
            else -> QrPoll(QrState.Error, d.str("message").orEmpty())
        }
    }

    fun logout() {
        listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid").forEach { cookies.remove(it) }
        saveCookies()
        settings.biliNickname.value = ""
        settings.biliAvatar.value = ""
        _account.value = null
    }

    // ---------------- 歌曲转换 ----------------

    private fun String.https(): String = when {
        startsWith("//") -> "https:$this"
        startsWith("http://") -> "https://" + removePrefix("http://")
        else -> this
    }

    /** 「4:12」「1:02:03」→ 毫秒。 */
    private fun parseLength(s: String?): Long {
        if (s.isNullOrBlank()) return 0
        return s.split(':').fold(0L) { acc, p -> acc * 60 + (p.trim().toLongOrNull() ?: 0) } * 1000
    }

    /**
     * 视频（或其中一 P）→ 歌曲。id 为 BV 号，具体某一 P 时为「BV号_cid」。
     * 歌名 / 歌手从标题里解析，认不出歌手时用 UP 主；artistId 是 UP 主 mid（点歌手进 UP 主页），
     * cloudAlbumId 是 BV 号（点专辑看这个视频的全部分 P）。
     */
    private fun song(
        bvid: String,
        videoTitle: String,
        owner: String,
        ownerMid: Long,
        cover: String?,
        durationMs: Long,
        cid: Long? = null,
        part: String? = null,
        pageCount: Int = 1,
    ): Song {
        val parsed = BiliTitle.parse(videoTitle, owner)
        val title = if (part != null && pageCount > 1) BiliTitle.partTitle(part, parsed.title) else parsed.title
        return Song(
            source = SongSource.BILIBILI,
            id = if (cid != null && cid > 0) "${bvid}_$cid" else bvid,
            title = title,
            artist = parsed.artist?.takeIf { it.isNotBlank() } ?: owner,
            album = if (pageCount > 1) parsed.title else owner,
            durationMs = durationMs,
            coverUrl = cover?.https()?.takeIf(NetGuard::isBili),
            artistId = ownerMid.takeIf { it > 0 }?.toString(),
            cloudAlbumId = bvid,
        )
    }

    private val bvRx = Regex("^BV[0-9A-Za-z]{10}$")

    // ---------------- 搜索 / 热门 ----------------

    /** 搜索音乐区视频（tids=3 含全部音乐子分区）。 */
    suspend fun search(keyword: String, page: Int = 1): List<Song> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val r = get(
            "https://api.bilibili.com/x/web-interface/wbi/search/type",
            mapOf("search_type" to "video", "keyword" to kw, "page" to page.toString(), "tids" to "3", "order" to "totalrank"),
            wbi = true,
        )
        return r.obj("data").arr("result").objects().mapNotNull { o ->
            val bvid = o.str("bvid")?.takeIf(bvRx::matches) ?: return@mapNotNull null
            song(bvid, o.str("title").orEmpty(), BiliTitle.plain(o.str("author").orEmpty()), o.long("mid"), o.str("pic"), parseLength(o.str("duration")))
        }
    }

    /** 搜索 UP 主（当“歌手”）。 */
    suspend fun searchUsers(keyword: String, limit: Int = 30): List<Artist> {
        val kw = keyword.trim()
        if (kw.isEmpty()) return emptyList()
        val r = get(
            "https://api.bilibili.com/x/web-interface/wbi/search/type",
            mapOf("search_type" to "bili_user", "keyword" to kw, "page" to "1"),
            wbi = true,
        )
        return r.obj("data").arr("result").objects().take(limit).mapNotNull { o ->
            val mid = o.long("mid").takeIf { it > 0 } ?: return@mapNotNull null
            Artist(SongSource.BILIBILI, mid.toString(), BiliTitle.plain(o.str("uname") ?: return@mapNotNull null), o.str("upic")?.https(), songCount = o.int("videos"), brief = o.str("usign").orEmpty())
        }
    }

    suspend fun hotSearches(): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("https://s.search.bilibili.com/main/hotword").header("User-Agent", USER_AGENT).build()
            http.newCall(req).execute().use { resp ->
                JSONObject(resp.body?.string().orEmpty()).arr("list").objects().mapNotNull { it.str("keyword") ?: it.str("show_name") }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * 音乐区热门（排行榜，不用登录）。
     * 1003 是改版后的音乐分区；旧的 3 还能请求，但内容停在 2025 年 4 月，不能用。新分区要带签名，否则会被风控。
     */
    suspend fun musicHot(): List<Song> {
        val r = get("https://api.bilibili.com/x/web-interface/ranking/v2", mapOf("rid" to "1003", "type" to "all"), wbi = true)
        return r.obj("data").arr("list").objects().mapNotNull { o ->
            val bvid = o.str("bvid")?.takeIf(bvRx::matches) ?: return@mapNotNull null
            val owner = o.obj("owner")
            song(bvid, o.str("title").orEmpty(), owner.str("name").orEmpty(), owner.long("mid"), o.str("pic"), o.long("duration") * 1000, cid = o.long("cid"))
        }
    }

    /** 相关推荐（自动续播 / 电台用），只留 1–15 分钟的视频。 */
    suspend fun related(bvid: String): List<Song> {
        val b = bvid.substringBefore('_')
        if (!bvRx.matches(b)) return emptyList()
        val r = get("https://api.bilibili.com/x/web-interface/archive/related", mapOf("bvid" to b))
        return r.arr("data").objects().mapNotNull { o ->
            val id = o.str("bvid")?.takeIf(bvRx::matches) ?: return@mapNotNull null
            val sec = o.long("duration")
            if (sec !in 60..900) return@mapNotNull null
            val owner = o.obj("owner")
            song(id, o.str("title").orEmpty(), owner.str("name").orEmpty(), owner.long("mid"), o.str("pic"), sec * 1000, cid = o.long("cid"))
        }
    }

    // ---------------- 视频（多 P）----------------

    private data class View(val bvid: String, val title: String, val owner: String, val ownerMid: Long, val cover: String?, val desc: String, val pubdate: Long, val pages: List<JSONObject>)

    private fun viewBlocking(bvid: String): View {
        val d = getBlocking("https://api.bilibili.com/x/web-interface/view", mapOf("bvid" to bvid)).obj("data")
        val pages = d.arr("pages").objects()
        pages.firstOrNull()?.long("cid")?.takeIf { it > 0 }?.let { firstCid[bvid] = it }
        val owner = d.obj("owner")
        return View(bvid, d.str("title").orEmpty(), owner.str("name").orEmpty(), owner.long("mid"), d.str("pic"), d.str("desc").orEmpty(), d.long("pubdate"), pages)
    }

    private fun View.songs(): List<Song> = pages.map { p ->
        song(bvid, title, owner, ownerMid, cover, p.long("duration") * 1000, cid = p.long("cid"), part = p.str("part"), pageCount = pages.size)
    }

    /** 视频详情当“专辑”：每 P 一首。 */
    suspend fun albumPage(bvid: String): AlbumPage = withContext(Dispatchers.IO) {
        if (!bvRx.matches(bvid)) throw IOException("视频 ID 无效")
        val v = viewBlocking(bvid)
        val songs = v.songs()
        val date = if (v.pubdate > 0) java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date(v.pubdate * 1000)) else ""
        AlbumPage(
            Album(SongSource.BILIBILI, bvid, BiliTitle.parse(v.title, v.owner).title, v.owner, v.ownerMid.toString(), v.cover?.https(), date, songs.size, v.desc.trim()),
            songs,
        )
    }

    /** 列表里的多 P 视频展开成每 P 一首（并发 4 个，最多展开 40 个视频，免得触发风控）。 */
    private suspend fun expandMultiPart(items: List<Pair<Song, Int>>): List<Song> = coroutineScope {
        val gate = Semaphore(4)
        var budget = 40
        items.map { (s, pages) ->
            if (pages > 1 && budget-- > 0) async {
                gate.withPermit { runCatching { withContext(Dispatchers.IO) { viewBlocking(s.id.substringBefore('_')).songs() } }.getOrNull() } ?: listOf(s)
            } else async { listOf(s) }
        }.awaitAll().flatten()
    }

    // ---------------- 收藏夹 / 稍后再看（当歌单）----------------

    suspend fun userPlaylists(): List<CloudPlaylist> {
        if (!isLoggedIn) return emptyList()
        val mid = cookies["DedeUserID"] ?: _account.value?.mid?.toString() ?: return emptyList()
        val out = ArrayList<CloudPlaylist>()
        runCatching {
            val toview = get("https://api.bilibili.com/x/v2/history/toview").obj("data")
            out += CloudPlaylist(SongSource.BILIBILI, TOVIEW, "稍后再看", toview.int("count"), toview.arr("list").objects().firstOrNull()?.str("pic")?.https())
        }
        var pn = 1
        while (pn <= 5) {
            val d = get("https://api.bilibili.com/x/v3/fav/folder/created/list", mapOf("up_mid" to mid, "pn" to pn.toString(), "ps" to "50")).obj("data")
            d.arr("list").objects().forEach { f ->
                out += CloudPlaylist(
                    source = SongSource.BILIBILI,
                    id = "$FAV${f.long("id")}",
                    name = f.str("title") ?: "收藏夹",
                    trackCount = f.int("media_count"),
                    coverUrl = f.str("cover")?.https()?.takeIf(NetGuard::isBili),
                    subtitle = "B 站收藏夹",
                )
            }
            if (d?.optBoolean("has_more") != true) break
            pn++
        }
        return out
    }

    suspend fun playlistTracks(id: String): List<Song> = when {
        id == TOVIEW -> {
            val list = get("https://api.bilibili.com/x/v2/history/toview").obj("data").arr("list").objects()
            expandMultiPart(
                list.mapNotNull { o ->
                    val bvid = o.str("bvid")?.takeIf(bvRx::matches) ?: return@mapNotNull null
                    val owner = o.obj("owner")
                    song(bvid, o.str("title").orEmpty(), owner.str("name").orEmpty(), owner.long("mid"), o.str("pic"), o.long("duration") * 1000) to o.int("videos", 1)
                }
            )
        }
        id.startsWith(FAV) -> {
            val mediaId = id.removePrefix(FAV)
            val items = ArrayList<Pair<Song, Int>>()
            var pn = 1
            while (pn <= 50) {
                val d = get(
                    "https://api.bilibili.com/x/v3/fav/resource/list",
                    mapOf("media_id" to mediaId, "pn" to pn.toString(), "ps" to "20", "platform" to "web", "order" to "mtime"),
                ).obj("data")
                d.arr("medias").objects().forEach { m ->
                    // type 2 = 视频；attr != 0 一般是已失效
                    if (m.int("type") != 2 || m.int("attr") != 0) return@forEach
                    val bvid = m.str("bvid")?.takeIf(bvRx::matches) ?: return@forEach
                    val up = m.obj("upper")
                    items += song(bvid, m.str("title").orEmpty(), up.str("name").orEmpty(), up.long("mid"), m.str("cover"), m.long("duration") * 1000) to m.int("page", 1)
                }
                if (d?.optBoolean("has_more") != true) break
                pn++
                delay(150)
            }
            expandMultiPart(items)
        }
        else -> emptyList()
    }

    // ---------------- UP 主（当歌手）----------------

    suspend fun artistPage(mid: String): ArtistPage = coroutineScope {
        val m = mid.toLongOrNull()?.takeIf { it > 0 } ?: throw IOException("UP 主 ID 无效")
        val card = async { runCatching { get("https://api.bilibili.com/x/web-interface/card", mapOf("mid" to m.toString())).obj("data") }.getOrNull() }
        val videos = async { upVideos(m) }
        val c = card.await()
        val info = c.obj("card")
        val upName = info.str("name").orEmpty()
        // 合集接口不返回 UP 主名：歌手 / 专辑为空的补上
        val list = videos.await().map { s ->
            if (upName.isEmpty() || (s.artist.isNotBlank() && s.album.isNotBlank())) s
            else s.copy(artist = s.artist.ifBlank { upName }, album = s.album.ifBlank { upName })
        }
        if (info == null && list.isEmpty()) throw IOException("UP 主信息加载失败")
        val fans = info.long("fans")
        ArtistPage(
            Artist(
                source = SongSource.BILIBILI,
                id = m.toString(),
                name = info.str("name") ?: list.firstOrNull()?.album ?: "UP 主",
                picUrl = info.str("face")?.https(),
                songCount = c.int("archive_count"),
                brief = listOfNotNull(if (fans > 0) "${if (fans >= 10_000) "${fans / 10_000}万" else fans.toString()} 粉丝" else null, info.str("sign")).joinToString(" · "),
            ),
            list,
            emptyList(),
        )
    }

    suspend fun artistTopSongs(mid: String): List<Song> = mid.toLongOrNull()?.let { upVideos(it) }.orEmpty()

    /** UP 主投稿：先用投稿接口（要 WBI，偶尔风控），失败退到不需要签名的合集接口。 */
    private suspend fun upVideos(mid: Long): List<Song> {
        runCatching {
            val r = get(
                "https://api.bilibili.com/x/space/wbi/arc/search",
                mapOf(
                    "mid" to mid.toString(), "ps" to "50", "pn" to "1", "order" to "pubdate",
                    "platform" to "web", "web_location" to "1550101", "order_avoided" to "true",
                    "dm_img_inter" to "{\"ds\":[],\"wh\":[0,0,0],\"of\":[0,0,0]}",
                    "dm_img_list" to "[]", "dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ",
                    "dm_cover_img_str" to "QU5HTEUgKEdvb2dsZSwgVnVsa2FuIDEuMy4wIChTd2lmdFNoYWRlcikp",
                ),
                wbi = true,
            )
            val list = r.obj("data").obj("list").arr("vlist").objects().mapNotNull { o ->
                val bvid = o.str("bvid")?.takeIf(bvRx::matches) ?: return@mapNotNull null
                song(bvid, o.str("title").orEmpty(), o.str("author").orEmpty(), mid, o.str("pic"), parseLength(o.str("length")))
            }
            if (list.isNotEmpty()) return list
        }.onFailure { android.util.Log.i("BiliApi", "arc/search failed, fallback: ${it.message}") }
        return runCatching {
            get("https://api.bilibili.com/x/series/recArchivesByKeywords", mapOf("mid" to mid.toString(), "keywords" to "", "ps" to "50"))
                .obj("data").arr("archives").objects().mapNotNull { o ->
                    val bvid = o.str("bvid")?.takeIf(bvRx::matches) ?: return@mapNotNull null
                    song(bvid, o.str("title").orEmpty(), "", mid, o.str("pic"), o.long("duration") * 1000)
                }
        }.onFailure { android.util.Log.w("BiliApi", "recArchives failed: ${it.message}") }.getOrDefault(emptyList())
    }

    // ---------------- 音源 ----------------

    private fun goodUrl(u: String?): Boolean = !u.isNullOrEmpty() && u.startsWith("https://") && NetGuard.isBili(u)

    /** 同一条音频流的主地址 + 备用地址里挑一个：优先正式 CDN，其次 PCDN（mcdn / 带端口）。 */
    private fun pickUrl(stream: JSONObject?): String? {
        stream ?: return null
        val all = buildList {
            stream.str("baseUrl")?.let(::add) ?: stream.str("base_url")?.let(::add)
            (stream.arr("backupUrl") ?: stream.arr("backup_url"))?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotEmpty() }?.let(::add) }
        }.filter(::goodUrl)
        return all.firstOrNull { !it.contains("mcdn") && !Regex("://[^/]+:\\d+").containsMatchIn(it) } ?: all.firstOrNull()
    }

    /** 按首选音质取音频地址，取不到依次降级。返回 (地址, 实际音质)。 */
    fun streamUrlBlocking(id: String, quality: String): Pair<String, String>? {
        val bvid = id.substringBefore('_')
        if (!bvRx.matches(bvid)) throw IOException("B 站视频号不对：$id")
        // 视频信息取不到时把真实原因抛出去（风控、视频删除等），别笼统地报“需要登录”
        val cid = id.substringAfter('_', "").toLongOrNull() ?: firstCid[bvid]
            ?: run { viewBlocking(bvid); firstCid[bvid] }
            ?: throw IOException("这个视频没有分 P 信息")
        val d = getBlocking(
            "https://api.bilibili.com/x/player/wbi/playurl",
            mapOf("bvid" to bvid, "cid" to cid.toString(), "fnval" to "4048", "fnver" to "0", "fourk" to "1", "qn" to "0"),
            wbi = true,
        ).obj("data").obj("dash") ?: throw IOException("这个视频没有可播放的音频")
        val aac = d.arr("audio").objects().sortedByDescending { it.int("id") }
        val flac = d.obj("flac")?.obj("audio")
        val dolby = d.obj("dolby")?.arr("audio")?.objects()?.firstOrNull()
        val start = levels.indexOfFirst { it.key == quality }.coerceAtLeast(0)
        for (lv in levels.drop(start)) {
            val url = when (lv.key) {
                "dolby" -> pickUrl(dolby)
                "lossless" -> pickUrl(flac)
                "higher" -> aac.firstOrNull { it.int("id") == 30280 }?.let(::pickUrl) ?: aac.firstOrNull()?.let(::pickUrl)
                else -> aac.firstOrNull { it.int("id") == 30232 }?.let(::pickUrl) ?: aac.lastOrNull()?.let(::pickUrl)
            }
            if (url != null) {
                android.util.Log.i("BiliApi", "stream $id ${lv.key} host=${url.substringAfter("://").substringBefore('/')}")
                return url to lv.key
            }
        }
        android.util.Log.w("BiliApi", "no audio url: aac=${aac.map { it.int("id") }} base=${aac.firstOrNull()?.str("baseUrl")?.take(80)}")
        throw IOException("这个视频没有可用的音频流")
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
        const val TOVIEW = "toview"
        const val FAV = "fav:"
        private const val KEY_COOKIES = "bili_cookies"
        private val MIXIN = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
        )
    }
}
