package io.github.gwj0323.klang.cloud

import org.json.JSONArray
import org.json.JSONObject

/** 扫码登录的状态。 */
enum class QrState { Waiting, Scanned, Expired, Success, Error }

/** 一次轮询的结果。[transient] = 网络抖动这类临时失败：继续轮询，不当成登录失败。 */
data class QrPoll(val state: QrState, val message: String = "", val transient: Boolean = false)

/** 二维码：要么是一段需要我们自己画成二维码的文本（网易云），要么是平台直接给的图片（QQ / 微信）。 */
data class QrCode(val key: String, val content: String? = null, val image: ByteArray? = null)

/** 音质选项。 */
data class Quality(val key: String, val label: String)

// ---- org.json 的空安全小工具（接口字段经常缺失或类型不定） ----

internal fun JSONObject?.obj(name: String): JSONObject? = this?.optJSONObject(name)
internal fun JSONObject?.arr(name: String): JSONArray? = this?.optJSONArray(name)
internal fun JSONObject?.str(name: String): String? =
    this?.takeIf { it.has(name) && !it.isNull(name) }?.optString(name)?.takeIf { it.isNotEmpty() }

internal fun JSONObject?.long(name: String): Long = this?.optLong(name, 0L) ?: 0L
internal fun JSONObject?.int(name: String, def: Int = 0): Int = this?.optInt(name, def) ?: def

internal fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) optJSONObject(i)?.let(out::add)
    return out
}

/** 只认指定平台的域名（音频和封面只从对应平台下载，对应 Windows 版 NetGuard）。 */
internal object NetGuard {
    private val neteaseHosts = listOf("126.net", "127.net", "163.com", "netease.com")
    private val qqHosts = listOf("qq.com", "gtimg.cn", "qpic.cn")

    fun isNetease(url: String?): Boolean = hostOf(url)?.let { h -> neteaseHosts.any { matches(h, it) } } ?: false

    fun isQQ(url: String?): Boolean = hostOf(url)?.let { h -> qqHosts.any { matches(h, it) } } ?: false

    private val biliHosts = listOf("bilibili.com", "hdslb.com", "bilivideo.com", "bilivideo.cn", "akamaized.net", "szbdyd.com", "biliapi.net", "biliimg.com")

    fun isBili(url: String?): Boolean = hostOf(url)?.let { h -> biliHosts.any { matches(h, it) } } ?: false

    private fun matches(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /** 宽松取主机名：B 站 CDN 地址的查询串里常有 java.net.URI 不认的字符，用正则只看开头。 */
    private val hostRx = Regex("^https?://(?:[^@/?#]*@)?([^/:?#]+)", RegexOption.IGNORE_CASE)

    private fun hostOf(url: String?): String? {
        if (url.isNullOrEmpty()) return null
        return hostRx.find(url)?.groupValues?.get(1)?.lowercase()
    }
}
