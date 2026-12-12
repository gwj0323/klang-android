package io.github.gwj0323.klang.cloud.netease

import java.util.Base64
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 网易云 WeAPI 加密（与 Windows 版 NeteaseCrypto 相同，源自 pyncm，Apache-2.0）。
 * 参数两次 AES-CBC 加密，第二次的密钥用固定的 RSA 密文 encSecKey 传递，省去每次现场做 RSA。
 */
internal object NeteaseCrypto {
    private const val AES_KEY = "0CoJUm6Qyw8W8jud"
    private const val AES_IV = "0102030405060708"
    private const val SECOND_KEY = "mos9527ItoooItop"
    private const val ENC_SEC_KEY =
        "01a1c399271006da676da55763419f10f0e589515c49530b33418eec82202fc42dae0cd3aa4a2b7bdc3dafa7c6a918e405f3cdbc5d0349ef86913fc2dbe8764ed782e202e7828b547e85f6ae28b8b120bcf5fd3777a55731521612dcaff9813246a42876303b0f2307c9f264671ddc87159ff162e689fdfae5acb3af10250754"

    private fun aesCbcBase64(plain: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(AES_IV.toByteArray(Charsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    fun weapi(json: String): Map<String, String> = mapOf(
        "params" to aesCbcBase64(aesCbcBase64(json, AES_KEY), SECOND_KEY),
        "encSecKey" to ENC_SEC_KEY,
    )
}

/** 带 Cookie 的网易云 HTTP 客户端（手动管理 Cookie，便于加密持久化）。所有方法都是阻塞的，在 IO 线程调用。 */
class NeteaseClient(http: OkHttpClient) {
    // 复用连接（省掉每次的 TLS 握手）。服务器会悄悄关掉闲置连接，所以闲置 3 秒就不再复用，
    // 万一拿到已断开的连接，OkHttp 会自动重试一次。（Windows 版强制每次新连接是 .NET 连接池的问题，这里不需要）
    private val http = http.newBuilder()
        .retryOnConnectionFailure(true)
        .connectionPool(okhttp3.ConnectionPool(5, 3, java.util.concurrent.TimeUnit.SECONDS))
        .build()
    private val cookies = LinkedHashMap<String, String>()

    init {
        resetCookies()
    }

    val csrfToken: String get() = synchronized(cookies) { cookies["__csrf"].orEmpty() }
    val hasMusicU: Boolean get() = synchronized(cookies) { cookies.containsKey("MUSIC_U") }

    /** 清空并恢复为未登录的 PC 客户端标识（避免风控）。 */
    fun resetCookies() = synchronized(cookies) {
        cookies.clear()
        cookies["os"] = "pc"
        cookies["appver"] = "3.0.18.203152"
        cookies["channel"] = "netease"
    }

    fun setCookies(map: Map<String, String>) = synchronized(cookies) { cookies.putAll(map) }

    fun getCookies(): Map<String, String> = synchronized(cookies) { LinkedHashMap(cookies) }

    private fun cookieHeader(): String = synchronized(cookies) {
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /** 服务端轮换了登录相关 Cookie 时回调（由业务层加密保存，否则重启后用的还是旧 Cookie，过一阵就掉登录）。 */
    @Volatile
    var onCookiesChanged: (() -> Unit)? = null

    private fun absorbSetCookie(rsp: Response) {
        val values = rsp.headers("Set-Cookie")
        if (values.isEmpty()) return
        var changed = false
        synchronized(cookies) {
            for (line in values) {
                val first = line.substringBefore(';')
                val eq = first.indexOf('=')
                if (eq <= 0) continue
                val name = first.substring(0, eq).trim()
                val v = first.substring(eq + 1).trim()
                if (v.isEmpty() || v == "deleted") {
                    // 某些接口会顺手下发删除 MUSIC_U 的头，不能因此丢掉登录态；真正登出走 resetCookies
                    if (name == "MUSIC_U") continue
                    if (cookies.remove(name) != null) changed = true
                } else if (cookies[name] != v) {
                    cookies[name] = v
                    if (name == "MUSIC_U" || name == "__csrf" || name == "MUSIC_R_T" || name == "MUSIC_A_T") changed = true
                }
            }
        }
        if (changed && hasMusicU) onCookiesChanged?.invoke()
    }

    /** 调用 weapi 接口；网络错误抛 IOException，返回体不是 JSON 时返回 null。 */
    @Throws(IOException::class)
    fun weapi(path: String, payload: JSONObject = JSONObject()): JSONObject? {
        val csrf = csrfToken
        payload.put("csrf_token", csrf)
        val form = FormBody.Builder().apply {
            NeteaseCrypto.weapi(payload.toString()).forEach { (k, v) -> add(k, v) }
        }.build()
        val req = Request.Builder()
            .url("$HOST$path?csrf_token=${URLEncoder.encode(csrf, "UTF-8")}")
            .post(form)
            .header("User-Agent", USER_AGENT)
            .header("Referer", HOST)
            .header("Cookie", cookieHeader())
            .build()
        http.newCall(req).execute().use { rsp ->
            absorbSetCookie(rsp)
            val text = rsp.body.string()
            return runCatching { JSONObject(text) }.getOrNull()
        }
    }

    companion object {
        const val HOST = "https://music.163.com"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        private val ignored = setOf("path", "domain", "expires", "max-age", "secure", "httponly", "samesite")
        private val cookieRx = Regex("""([A-Za-z0-9_\-.]+)=([^;,\s][^;\r\n]*?)(?:;|,|$)""")

        /** 解析 Cookie 字符串（支持粘贴整段 Cookie 或 Set-Cookie，忽略 Path / Expires 等属性）。 */
        fun parseCookieString(raw: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for (m in cookieRx.findAll(raw)) {
                val k = m.groupValues[1].trim()
                val v = m.groupValues[2].trim()
                if (k.isNotEmpty() && k.lowercase() !in ignored) out[k] = v
            }
            return out
        }
    }
}
