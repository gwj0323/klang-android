package io.github.gwj0323.klang.cloud.bili

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test
import java.net.URLEncoder
import java.security.MessageDigest

/** 手动联网探测（默认跳过，-Pprobe=true 开启）：B 站 view / playurl 的返回格式。 */
class BiliProbe {
    private val http = OkHttpClient()
    private var cookie = ""
    private val mixin = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
    )

    private fun get(url: String): JSONObject {
        val req = Request.Builder().url(url).header("User-Agent", BiliApi.USER_AGENT).header("Referer", "https://www.bilibili.com/")
            .apply { if (cookie.isNotEmpty()) header("Cookie", cookie) }.build()
        http.newCall(req).execute().use {
            val body = it.body.string()
            return runCatching { JSONObject(body) }.getOrElse { _ -> println("RAW http=${it.code} ${body.take(200)}"); JSONObject() }
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%7E", "~")

    @Test
    fun playurl() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val spi = get("https://api.bilibili.com/x/frontend/finger/spi").optJSONObject("data")
        cookie = "buvid3=${spi?.optString("b_3")}; buvid4=${spi?.optString("b_4")}"
        val img = get("https://api.bilibili.com/x/web-interface/nav").optJSONObject("data")!!.optJSONObject("wbi_img")!!
        fun name(u: String) = u.substringAfterLast('/').substringBefore('.')
        val raw = name(img.optString("img_url")) + name(img.optString("sub_url"))
        val key = mixin.map { raw[it] }.joinToString("").take(32)
        fun signed(p: Map<String, String>): String {
            val m = sortedMapOf<String, String>()
            p.forEach { (k, v) -> m[k] = v }
            m["wts"] = (System.currentTimeMillis() / 1000).toString()
            val qq = m.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
            return qq + "&w_rid=" + MessageDigest.getInstance("MD5").digest((qq + key).toByteArray()).joinToString("") { "%02x".format(it) }
        }
        val sr = get("https://api.bilibili.com/x/web-interface/wbi/search/type?" + signed(mapOf("search_type" to "video", "keyword" to "yoasobi 夜に駆ける", "page" to "1", "tids" to "3")))
        println("SEARCH code=${sr.optInt("code")}")
        val first = sr.optJSONObject("data")!!.optJSONArray("result")!!.optJSONObject(0)
        val mid = first.optLong("mid")
        println("MID=$mid author=${first.optString("author")}")
        val arc = get("https://api.bilibili.com/x/space/wbi/arc/search?" + signed(mapOf("mid" to mid.toString(), "ps" to "50", "pn" to "1", "order" to "pubdate",
            "dm_img_list" to "[]", "dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ", "dm_cover_img_str" to "QU5HTEUgKEdvb2dsZSwgVnVsa2FuIDEuMy4wIChTd2lmdFNoYWRlcikp")))
        println("ARC code=${arc.optInt("code")} msg=${arc.optString("message")} n=${arc.optJSONObject("data")?.optJSONObject("list")?.optJSONArray("vlist")?.length()}")
        val arc2 = get("https://api.bilibili.com/x/space/wbi/arc/search?" + signed(mapOf("mid" to mid.toString(), "ps" to "30", "pn" to "1", "order" to "pubdate",
            "platform" to "web", "web_location" to "1550101", "order_avoided" to "true",
            "dm_img_list" to "[]", "dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ",
            "dm_cover_img_str" to "QU5HTEUgKEdvb2dsZSwgVnVsa2FuIDEuMy4wIChTd2lmdFNoYWRlcikp",
            "dm_img_inter" to "{\"ds\":[],\"wh\":[0,0,0],\"of\":[0,0,0]}")))
        println("ARC2 code=${arc2.optInt("code")} msg=${arc2.optString("message")} n=${arc2.optJSONObject("data")?.optJSONObject("list")?.optJSONArray("vlist")?.length()}")
        val rec = get("https://api.bilibili.com/x/series/recArchivesByKeywords?mid=$mid&keywords=&ps=50")
        println("REC code=${rec.optInt("code")} msg=${rec.optString("message")} keys=${rec.optJSONObject("data")?.keys()?.asSequence()?.toList()} n=${rec.optJSONObject("data")?.optJSONArray("archives")?.length()}")
        fun recCode(label: String, b: Request.Builder.() -> Unit) {
            val req = Request.Builder().url("https://api.bilibili.com/x/series/recArchivesByKeywords?mid=$mid&keywords=&ps=50")
                .header("User-Agent", BiliApi.USER_AGENT).header("Referer", "https://www.bilibili.com/").header("Cookie", cookie).apply(b).build()
            http.newCall(req).execute().use { println("RECV $label http=${it.code}") }
        }
        recCode("base") {}
        recCode("origin") { header("Origin", "https://www.bilibili.com") }
        recCode("bnut") { header("Cookie", "$cookie; b_nut=${System.currentTimeMillis() / 1000}") }
        recCode("noCookie") { removeHeader("Cookie") }
        val appArc = get("https://app.bilibili.com/x/v2/space/archive/cursor?vmid=$mid&ps=30")
        val items = appArc.optJSONObject("data")?.optJSONArray("item")
        println("APPARC code=${appArc.optInt("code")} msg=${appArc.optString("message")} n=${items?.length()} keys0=${items?.optJSONObject(0)?.keys()?.asSequence()?.toList()}")
        println("APPARC item0=${items?.optJSONObject(0)?.toString()?.take(400)}")
        val bvid = first.optString("bvid")
        println("BVID=$bvid")
        val view = get("https://api.bilibili.com/x/web-interface/view?bvid=$bvid")
        println("VIEW code=${view.optInt("code")} msg=${view.optString("message")}")
        val cid = view.optJSONObject("data")?.optJSONArray("pages")?.optJSONObject(0)?.optLong("cid")
        println("CID=$cid")
        val params = sortedMapOf("bvid" to bvid, "cid" to cid.toString(), "fnval" to "4048", "fnver" to "0", "fourk" to "1", "qn" to "0",
            "wts" to (System.currentTimeMillis() / 1000).toString())
        val q = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val md5 = MessageDigest.getInstance("MD5").digest((q + key).toByteArray()).joinToString("") { "%02x".format(it) }
        val pu = get("https://api.bilibili.com/x/player/wbi/playurl?$q&w_rid=$md5")
        println("PLAY code=${pu.optInt("code")} msg=${pu.optString("message")}")
        val dash = pu.optJSONObject("data")?.optJSONObject("dash")
        println("DASH keys=${dash?.keys()?.asSequence()?.toList()}")
        val a = dash?.optJSONArray("audio")
        println("AUDIO n=${a?.length()}")
        for (i in 0 until (a?.length() ?: 0)) {
            val o = a!!.getJSONObject(i)
            println("  id=${o.optInt("id")} keys=${o.keys().asSequence().toList()}")
            val base = o.optString("baseUrl").ifEmpty { o.optString("base_url") }
            println("  base=${base.take(120)} uriHost=${runCatching { java.net.URI(base).host }.getOrElse { "ERR " + it.message?.take(80) }}")
            fun tryGet(label: String, u: String, b: Request.Builder.() -> Unit) {
                val req = Request.Builder().url(u).header("Range", "bytes=0-1023").apply(b).build()
                val code = runCatching { http.newCall(req).execute().use { it.code } }.getOrElse { -1 }
                println("  FETCH $label host=${u.substringAfter("://").substringBefore('/')} -> $code")
            }
            if (i == 2) {
                val urls = listOf(base) + ((o.optJSONArray("backupUrl"))?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList())
                for (u in urls.take(1)) {
                    val ru = { b: Request.Builder -> b.header("Referer", "https://www.bilibili.com/").header("User-Agent", BiliApi.USER_AGENT) }
                    tryGet("icy", u) { ru(this); header("Icy-MetaData", "1") }
                    tryGet("openRange", u) { ru(this); header("Range", "bytes=0-") }
                    tryGet("identity", u) { ru(this); header("Accept-Encoding", "identity") }
                    tryGet("noRange", u) { ru(this); removeHeader("Range") }
                }
                for (u in urls) {
                    tryGet("ref+ua", u) { header("Referer", "https://www.bilibili.com/"); header("User-Agent", BiliApi.USER_AGENT) }
                    tryGet("noRef", u) { header("User-Agent", BiliApi.USER_AGENT) }
                    tryGet("dupUA", u) { header("Referer", "https://www.bilibili.com/"); header("User-Agent", BiliApi.USER_AGENT); addHeader("User-Agent", "Klang/1.0") }
                    tryGet("exoUA", u) { header("Referer", "https://www.bilibili.com/"); header("User-Agent", "Klang/1.0 (Linux;Android 16) AndroidXMedia3/1.8.0") }
                }
            }
            println("  backup=${(o.optJSONArray("backupUrl") ?: o.optJSONArray("backup_url"))?.toString()?.take(300)}")
        }
    }
}
