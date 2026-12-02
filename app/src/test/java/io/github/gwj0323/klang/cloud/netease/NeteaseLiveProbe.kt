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
        for (lvl in listOf("lossless", "standard")) {
            val r = c.weapi("/weapi/song/enhance/player/url/v1", JSONObject().put("ids", JSONArray().put(id)).put("level", lvl).put("encodeType", "aac"))
            println("URL[$lvl]: " + r.toString().take(600))
        }
    }
}
