package io.github.gwj0323.klang.cloud.netease

import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/** 手动联网探测（默认跳过）：gradlew test -Pprobe=true 时才会真的请求网易云。 */
class NeteaseLiveProbe {
    @Test
    fun homeEndpoints() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        for (p in listOf("/weapi/toplist", "/weapi/toplist/detail/v2", "/weapi/v1/toplist/detail")) {
            val top = c.weapi(p, JSONObject())
            println("TOPLIST $p: code=" + top?.optInt("code") + " keys=" + top?.keys()?.asSequence()?.toList() + " " + top?.optJSONArray("list")?.optJSONObject(0)?.toString()?.take(500))
        }
        val ns0 = c.weapi("/weapi/v1/discovery/new/songs", JSONObject().put("areaId", 0).put("total", true))
        println("NSKEYS: " + ns0?.optJSONArray("data")?.optJSONObject(0)?.keys()?.asSequence()?.toList())
        println("NSALBUM: " + ns0?.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("album")?.toString()?.take(300))
        val hot = c.weapi("/weapi/playlist/list", JSONObject().put("cat", "全部").put("order", "hot").put("limit", 6).put("offset", 0).put("total", true))
        println("HOTPL: code=" + hot?.optInt("code") + " n=" + hot?.optJSONArray("playlists")?.length() + " " + hot?.optJSONArray("playlists")?.optJSONObject(0)?.optString("name"))
        val hq = c.weapi("/weapi/playlist/highquality/list", JSONObject().put("cat", "全部").put("limit", 6).put("lasttime", 0).put("total", true))
        println("HQ: code=" + hq?.optInt("code") + " n=" + hq?.optJSONArray("playlists")?.length())
        val ns = c.weapi("/weapi/v1/discovery/new/songs", JSONObject().put("areaId", 0).put("total", true))
        println("NEWSONGS: code=" + ns?.optInt("code") + " n=" + ns?.optJSONArray("data")?.length() + " " + ns?.optJSONArray("data")?.optJSONObject(0)?.toString()?.take(400))
        val na = c.weapi("/weapi/album/new", JSONObject().put("limit", 6).put("offset", 0).put("total", true).put("area", "ALL"))
        println("NEWALBUM: code=" + na?.optInt("code") + " n=" + na?.optJSONArray("albums")?.length())
        val blk = c.weapi("/weapi/homepage/block/page", JSONObject().put("refresh", false).put("cursor", ""))
        println("BLOCK: code=" + blk?.optInt("code") + " blocks=" + blk?.optJSONObject("data")?.optJSONArray("blocks")?.length())
        blk?.optJSONObject("data")?.optJSONArray("blocks")?.let { a ->
            for (i in 0 until a.length()) {
                val b = a.getJSONObject(i)
                println("  " + b.optString("blockCode") + " | " + b.optString("showType") + " | " + b.optJSONObject("uiElement")?.optJSONObject("subTitle")?.optString("title"))
            }
        }
    }
}
