package io.github.gwj0323.klang.cloud.netease

import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/** 手动联网探测（默认跳过）：gradlew test -Pprobe=true 时才会真的请求网易云。 */
class NeteaseLiveProbe {
    @Test
    fun streamUrl() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        val search = c.weapi("/weapi/search/get", JSONObject().put("s", "Mojito").put("type", "1").put("limit", "3").put("offset", "0"))
        println("SEARCH: " + search.toString().take(300))
        val id = search!!.getJSONObject("result").getJSONArray("songs").getJSONObject(0).getLong("id").toString()
        val pl = c.weapi("/weapi/personalized/playlist", JSONObject().put("limit", 6).put("total", true).put("n", 1000))
        println("PLAYLISTS: " + pl.toString().take(400))
        val ns = c.weapi("/weapi/personalized/newsong", JSONObject().put("type", "recommend").put("limit", 3).put("areaId", 0))
        println("NEWSONG: " + ns.toString().take(500))
        val plId = pl!!.getJSONArray("result").getJSONObject(0).getLong("id")
        val detail = c.weapi("/weapi/v6/playlist/detail", JSONObject().put("id", plId.toString()).put("offset", "0").put("total", "true").put("limit", "1000").put("n", "1000"))
        println("DETAIL: code=" + detail?.optInt("code") + " tracks=" + detail?.optJSONObject("playlist")?.optJSONArray("tracks")?.length())
        for (lvl in listOf("lossless", "standard")) {
            val r = c.weapi("/weapi/song/enhance/player/url/v1", JSONObject().put("ids", JSONArray().put(id)).put("level", lvl).put("encodeType", "aac"))
            println("URL[$lvl]: " + r.toString().take(600))
        }
    }
}
