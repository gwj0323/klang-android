package io.github.gwj0323.klang.cloud.qq

import android.util.Base64
import io.github.gwj0323.klang.cloud.long
import io.github.gwj0323.klang.cloud.str
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * QQ 音乐非官方接口的请求层：统一接口（musicu.fcg）、zzc 签名、QQ / 微信扫码登录、凭证刷新。
 * 对应 Windows 版 QQMusicClient（请求格式参考 luren-dc/QQMusicApi，GPL-3.0）。所有方法阻塞，在 IO 线程调用。
 */
internal class QQMusicClient(http: OkHttpClient) {
    // 手动管理 Cookie、不自动跟随跳转：登录流程要从各步的 Set-Cookie / Location 里取值
    private val http = http.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    /** 登录接口返回的 data 原样保存（刷新凭证时要用到其中的 openid / refresh_token 等字段）。 */
    @Volatile
    var credential: JSONObject? = null

    val musicId: Long get() = credential.long("musicid")
    val musicKey: String get() = credential.str("musickey").orEmpty()
    val loginType: Int
        get() = credential?.optInt("loginType", 0)?.takeIf { it != 0 } ?: if (musicKey.startsWith("W_X")) 1 else 2
    val hasCredential: Boolean get() = musicId > 0 && musicKey.isNotEmpty()

    /** 凭证到期时间（毫秒时间戳）；未知时为 null。 */
    val keyExpiresAtMs: Long?
        get() {
            val created = credential.long("musickeyCreateTime")
            val expiresIn = credential.long("keyExpiresIn")
            if (created <= 0 || expiresIn <= 0) return null
            return (created + expiresIn) * 1000
        }

    private fun authCookie() = "uin=$musicId; qqmusic_uin=$musicId; qm_keyst=$musicKey; qqmusic_key=$musicKey"

    private fun get(url: String, referer: String? = null, cookie: String? = null): Request =
        Request.Builder().url(url).header("User-Agent", WEB_UA).apply {
            referer?.let { header("Referer", it) }
            if (!cookie.isNullOrEmpty()) header("Cookie", cookie)
        }.build()

    // ---------------- 统一接口 ----------------

    /** 公共参数。desktop 用于搜索（网页端搜索接口不返回结果），其余用 web。 */
    private fun comm(desktop: Boolean, tmeLoginType: Int?): JSONObject {
        val gtk = if (musicKey.isNotEmpty()) hash33(musicKey, 5381) else 5381
        val c = if (desktop) {
            JSONObject().put("ct", "19").put("cv", "2201").put("chid", "0")
                .put("guid", guidN().uppercase(Locale.ROOT)).put("g_tk", gtk.toString())
        } else {
            JSONObject().put("ct", "24").put("cv", "4747474").put("platform", "yqq.json").put("chid", "0")
                .put("g_tk", gtk.toString()).put("g_tk_new_20200303", gtk.toString())
                .put("format", "json").put("inCharset", "utf-8").put("outCharset", "utf-8")
                .put("notice", "0").put("need_new_code", "1")
        }
        c.put("uin", musicId.toString())
        if (hasCredential) {
            c.put("qq", musicId.toString()).put("authst", musicKey).put("tmeLoginType", loginType.toString())
        }
        if (tmeLoginType != null) c.put("tmeLoginType", tmeLoginType.toString())
        return c
    }

    /** 调用一个 模块.方法，返回 req_0（含 code 与 data）。 */
    fun cgi(module: String, method: String, param: JSONObject, desktop: Boolean = false, sign: Boolean = false, tmeLoginType: Int? = null): JSONObject? {
        val payload = JSONObject()
            .put("comm", comm(desktop, tmeLoginType))
            .put("req_0", JSONObject().put("module", module).put("method", method).put("param", param))
        val json = payload.toString()
        val url = if (sign) "$MUSICS_URL?_=${System.currentTimeMillis()}&sign=${zzcSign(json)}" else MUSICU_URL
        val req = Request.Builder().url(url)
            .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", WEB_UA)
            .header("Referer", "https://y.qq.com/")
            .apply { if (hasCredential) header("Cookie", authCookie()) }
            .build()
        http.newCall(req).execute().use { rsp ->
            return runCatching { JSONObject(rsp.body.string()).optJSONObject("req_0") }.getOrNull()
        }
    }

    // ---------------- 扫码登录 ----------------

    /** QQ 扫码：返回 ("qq:" + qrsig, PNG)。 */
    fun createQqQr(): Pair<String, ByteArray>? {
        val url = "https://ssl.ptlogin2.qq.com/ptqrshow?appid=716027609&e=2&l=M&s=3&d=72&v=4&t=${Random.nextDouble()}&daid=383&pt_3rd_aid=100497308"
        http.newCall(get(url, "https://xui.ptlogin2.qq.com/")).execute().use { rsp ->
            val qrsig = cookieOf(rsp, "qrsig") ?: return null
            val png = rsp.body.bytes()
            return if (png.isEmpty()) null else ("qq:$qrsig" to png)
        }
    }

    /** 微信扫码：返回 ("wx:" + uuid, JPEG)。 */
    fun createWxQr(): Pair<String, ByteArray>? {
        val url = "https://open.weixin.qq.com/connect/qrconnect?appid=$WX_APP_ID" +
            "&redirect_uri=" + enc("https://y.qq.com/portal/wx_redirect.html?login_type=2&surl=https://y.qq.com/") +
            "&response_type=code&scope=snsapi_login&state=STATE&href=" +
            enc("https://y.qq.com/mediastyle/music_v17/src/css/popup_wechat.css#wechat_redirect")
        val html = http.newCall(get(url)).execute().use { it.body.string() }
        val uuid = Regex("uuid=([A-Za-z0-9_\\-]+)\"").find(html)?.groupValues?.get(1) ?: return null
        val img = http.newCall(get("https://open.weixin.qq.com/connect/qrcode/$uuid", "https://open.weixin.qq.com/connect/qrconnect"))
            .execute().use { it.body.bytes() }
        return if (img.isEmpty()) null else ("wx:$uuid" to img)
    }

    enum class QrStatus { Waiting, Scanned, Expired, Refused, Done, Error }

    /** 查询扫码状态；Done 时已完成登录，凭证写入 [credential]。 */
    fun pollQr(key: String): Pair<QrStatus, String> = when {
        key.startsWith("qq:") -> pollQq(key.substring(3))
        key.startsWith("wx:") -> pollWx(key.substring(3))
        else -> QrStatus.Error to "unknown qr key"
    }

    private fun pollQq(qrsig: String): Pair<QrStatus, String> {
        val url = "https://ssl.ptlogin2.qq.com/ptqrlogin?u1=" + enc("https://graph.qq.com/oauth2.0/login_jump") +
            "&ptqrtoken=${hash33(qrsig)}&ptredirect=0&h=1&t=1&g=1&from_ui=1&ptlang=2052&action=0-0-${System.currentTimeMillis()}" +
            "&js_ver=20102616&js_type=1&pt_uistyle=40&aid=716027609&daid=383&pt_3rd_aid=100497308&has_onekey=1"
        val text = http.newCall(get(url, "https://xui.ptlogin2.qq.com/", "qrsig=$qrsig")).execute().use { it.body.string() }
        val inner = Regex("""ptuiCB\((.*?)\)""").find(text)?.groupValues?.get(1) ?: return QrStatus.Error to ""
        val parts = Regex("""'((?:\\.|[^'])*)'""").findAll(inner).map { it.groupValues[1] }.toList()
        val msg = parts.getOrElse(4) { "" }
        when (parts.firstOrNull()) {
            "66" -> return QrStatus.Waiting to msg
            "67" -> return QrStatus.Scanned to msg
            "65" -> return QrStatus.Expired to msg
            "68" -> return QrStatus.Refused to msg
            "0" -> Unit
            else -> return QrStatus.Error to msg
        }

        val done = parts.getOrElse(2) { "" }
        val sigx = Regex("""(?:\?|&)ptsigx=(.+?)&s_url""").find(done)?.groupValues?.get(1)
        val uin = Regex("""(?:\?|&)uin=(.+?)&service""").find(done)?.groupValues?.get(1)
        if (sigx.isNullOrEmpty() || uin.isNullOrEmpty()) return QrStatus.Error to ""

        val checkUrl = "https://ssl.ptlogin2.graph.qq.com/check_sig?uin=$uin&pttype=1&service=ptqrlogin&nodirect=0&ptsigx=$sigx&s_url=" +
            enc("https://graph.qq.com/oauth2.0/login_jump") +
            "&ptlang=2052&ptredirect=100&aid=716027609&daid=383&j_later=0&low_login_hour=0&regmaster=0&pt_login_type=3&pt_aid=0&pt_aaid=16&pt_light=0&pt_3rd_aid=100497308"
        val (pskey, allCookies) = http.newCall(get(checkUrl, "https://xui.ptlogin2.qq.com/")).execute().use { rsp ->
            cookieOf(rsp, "p_skey") to allCookiesOf(rsp)
        }
        if (pskey == null) return QrStatus.Error to "p_skey"

        val form = FormBody.Builder()
            .add("response_type", "code").add("client_id", "100497308")
            .add("redirect_uri", "https://y.qq.com/portal/wx_redirect.html?login_type=1&surl=https://y.qq.com/")
            .add("scope", "get_user_info,get_app_friends").add("state", "state").add("switch", "")
            .add("from_ptlogin", "1").add("src", "1").add("update_auth", "1").add("openapi", "1010_1030")
            .add("g_tk", hash33(pskey, 5381).toString())
            .add("auth_time", (System.currentTimeMillis() / 1000 * 1000).toString())
            .add("ui", UUID.randomUUID().toString())
            .build()
        val authReq = Request.Builder().url("https://graph.qq.com/oauth2.0/authorize").post(form)
            .header("User-Agent", WEB_UA).header("Cookie", allCookies).build()
        val location = http.newCall(authReq).execute().use { it.header("Location").orEmpty() }
        val code = Regex("""(?<=code=)(.+?)(?=&)""").find(location)?.value
        if (code.isNullOrEmpty()) return QrStatus.Error to "code"

        val r = cgi("QQConnectLogin.LoginServer", "QQLogin", JSONObject().put("code", code), tmeLoginType = 2)
        return acceptLogin(r, 2)
    }

    private fun pollWx(uuid: String): Pair<QrStatus, String> {
        // 长轮询：没有变化时服务端最多挂起约 25 秒
        val text = runCatching {
            http.newCall(get("https://lp.open.weixin.qq.com/connect/l/qrconnect?uuid=$uuid&_=${System.currentTimeMillis()}", "https://open.weixin.qq.com/"))
                .execute().use { it.body.string() }
        }.getOrElse { return QrStatus.Waiting to "" }
        val m = Regex("""window\.wx_errcode=(\d+);window\.wx_code='([^']*)'""").find(text) ?: return QrStatus.Error to ""
        when (m.groupValues[1]) {
            "408" -> return QrStatus.Waiting to ""
            "404" -> return QrStatus.Scanned to ""
            "402" -> return QrStatus.Expired to ""
            "403" -> return QrStatus.Refused to ""
            "405" -> Unit
            else -> return QrStatus.Error to m.groupValues[1]
        }
        val wxCode = m.groupValues[2].ifEmpty { return QrStatus.Error to "code" }
        val r = cgi("music.login.LoginServer", "Login", JSONObject().put("code", wxCode).put("strAppid", WX_APP_ID), tmeLoginType = 1)
        return acceptLogin(r, 1)
    }

    private fun acceptLogin(r: JSONObject?, type: Int): Pair<QrStatus, String> {
        val code = r?.optInt("code", -1) ?: -1
        val data = r?.optJSONObject("data")
        if (code != 0 || data == null) return QrStatus.Error to loginErrorText(code)
        if (!data.has("loginType")) data.put("loginType", type)
        if (data.long("musicid") <= 0 || data.str("musickey").isNullOrEmpty()) return QrStatus.Error to loginErrorText(code)
        credential = JSONObject(data.toString())
        return QrStatus.Done to ""
    }

    // ---------------- 凭证刷新 ----------------

    /** 用保存的 refresh_key 等字段换新的 musickey。true = 已刷新；false = 服务端拒绝（需要重新登录）。网络错误会抛出。 */
    fun refresh(): Boolean {
        val c = credential ?: return false
        if (!hasCredential) return false
        fun s(k: String) = if (c.has(k) && !c.isNull(k)) c.opt(k).toString() else ""
        val param = JSONObject()
            .put("openid", s("openid")).put("refresh_token", s("refresh_token")).put("musickey", musicKey)
            .put("unionid", s("unionid")).put("refresh_key", s("refresh_key")).put("loginMode", 2)
        if (loginType == 1) {
            param.put("str_musicid", s("str_musicid").ifEmpty { musicId.toString() })
        } else {
            param.put("access_token", s("access_token")).put("expired_in", c.long("expired_at")).put("musicid", musicId)
        }
        val r = cgi("music.login.LoginServer", "Login", param, tmeLoginType = loginType)
        val data = r?.optJSONObject("data")
        if ((r?.optInt("code", -1) ?: -1) != 0 || data == null) return false
        val fresh = JSONObject(data.toString())
        if (fresh.str("musickey").isNullOrEmpty()) return false
        // 刷新结果可能缺少部分字段（如 openid），保留旧值
        c.keys().forEach { k -> if (!fresh.has(k)) fresh.put(k, c.opt(k)) }
        if (!fresh.has("loginType")) fresh.put("loginType", loginType)
        credential = fresh
        return true
    }

    /** 当前账号的昵称；取不到时返回 null。 */
    fun nickname(): String? {
        if (!hasCredential) return null
        val url = "https://c6.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg?format=json&inCharset=utf-8&outCharset=utf-8&notice=0" +
            "&cid=205360838&needNewCode=0&g_tk=${hash33(musicKey, 5381)}&loginUin=$musicId&hostUin=0&userid=$musicId&reqfrom=1"
        val root = http.newCall(get(url, "https://y.qq.com/", authCookie())).execute().use { runCatching { JSONObject(it.body.string()) }.getOrNull() }
        if (root?.optInt("code", -1) != 0) return null
        return root.optJSONObject("data")?.optJSONObject("creator")?.str("nick")?.takeIf { it.isNotBlank() }
    }

    companion object {
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private const val MUSICS_URL = "https://u.y.qq.com/cgi-bin/musics.fcg"
        private const val WX_APP_ID = "wx48db31d50e334801"
        const val STREAM_UA = WEB_UA

        fun guidN(): String = UUID.randomUUID().toString().replace("-", "")

        fun hash33(s: String, seed: Long = 0): Int {
            var h = seed
            for (c in s) h = ((h shl 5) + h + c.code) and 0xFFFFFFFFFFFFL
            return (h and 2147483647L).toInt()
        }

        /** musics.fcg 需要的 zzc 签名。 */
        fun zzcSign(payload: String): String {
            val p1 = intArrayOf(23, 14, 6, 36, 16, 7, 19)
            val p2 = intArrayOf(16, 1, 32, 12, 19, 27, 8, 5)
            val sc = intArrayOf(89, 39, 179, 150, 218, 82, 58, 252, 177, 52, 186, 123, 120, 64, 242, 133, 143, 161, 121, 179)
            val hex = MessageDigest.getInstance("SHA-1").digest(payload.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02X".format(it) }
            val a = p1.map { hex[it] }.joinToString("")
            val b = p2.map { hex[it] }.joinToString("")
            val part3 = ByteArray(20) { i -> (sc[i] xor hex.substring(i * 2, i * 2 + 2).toInt(16)).toByte() }
            val b64 = Base64.encodeToString(part3, Base64.NO_WRAP).replace(Regex("""[\\/+=]"""), "")
            return ("zzc$a$b64$b").lowercase(Locale.ROOT)
        }

        fun loginErrorText(code: Int): String = when (code) {
            1000, 104400, 104401 -> "登录已过期"
            20277, 20278, 20450 -> "账号受限"
            20279 -> "登录设备数已达上限"
            104604 -> "请求过于频繁，请稍后再试"
            else -> "登录失败（$code）"
        }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        private fun cookieOf(rsp: Response, name: String): String? = rsp.headers("Set-Cookie").firstNotNullOfOrNull { v ->
            val first = v.substringBefore(';')
            val eq = first.indexOf('=')
            if (eq > 0 && first.substring(0, eq).trim() == name && first.length > eq + 1) first.substring(eq + 1) else null
        }

        private fun allCookiesOf(rsp: Response): String = rsp.headers("Set-Cookie")
            .map { it.substringBefore(';') }
            .filter { it.contains('=') && !it.endsWith('=') }
            .joinToString("; ")

        internal fun jsonArrayOf(vararg v: Any): JSONArray = JSONArray().apply { v.forEach { put(it) } }
    }
}
