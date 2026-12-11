package io.github.gwj0323.klang.cloud.netease

import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/** 手动联网探测（默认跳过）：gradlew test -Pprobe=true 时才会真的请求网易云。 */
class NeteaseLiveProbe {
    /** 逐字歌词：看几首歌的 lyric/v1 返回里有没有 yrc，以及换成 eapi / 新接口是否不同。 */
    @Test
    fun wordLyrics() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        for (id in listOf(186016L, 536622304L, 1409311773L, 2061978961L)) {
            val e = eapiProbe("/api/song/lyric/v1", JSONObject().put("id", id).put("cp", false).put("tv", 0).put("lv", 0).put("rv", 0)
                .put("kv", 0).put("yv", 0).put("ytv", 0).put("yrv", 0))
            println("EAPI $id keys=${e?.keys()?.asSequence()?.toList()} yrc=${e?.optJSONObject("yrc")?.optString("lyric")?.length} code=${e?.optInt("code")}")
            val q = id.toString()
            val song = JSONObject().put("name", q)
            val v1 = c.weapi("/weapi/song/lyric/v1", JSONObject().put("id", id).put("cp", false).put("tv", 0).put("lv", 0).put("rv", 0)
                .put("kv", 0).put("yv", 0).put("ytv", 0).put("yrv", 0))
            val v1b = c.weapi("/weapi/song/lyric/v1", JSONObject().put("id", id).put("cp", false).put("tv", -1).put("lv", -1).put("rv", -1)
                .put("kv", -1).put("yv", -1).put("ytv", -1).put("yrv", -1))
            println("WL $q id=$id name=${song.optString("name")} keys=${v1?.keys()?.asSequence()?.toList()}")
            println("   yrc(0)=${v1?.optJSONObject("yrc")?.optString("lyric")?.length} yrc(-1)=${v1b?.optJSONObject("yrc")?.optString("lyric")?.length} keys(-1)=${v1b?.keys()?.asSequence()?.toList()}")
            println("   sample=${v1b?.optJSONObject("yrc")?.optString("lyric")?.lines()?.firstOrNull { it.startsWith("[") }?.take(160)}")
        }
    }

    @Test
    fun wordLyricsCoverage() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        val pl = c.weapi("/weapi/v6/playlist/detail", JSONObject().put("id", 3778678).put("n", 30).put("s", 0))
        val tracks = pl?.optJSONObject("playlist")?.optJSONArray("tracks") ?: return
        var has = 0
        for (i in 0 until minOf(30, tracks.length())) {
            val t = tracks.getJSONObject(i)
            val r = c.weapi("/weapi/song/lyric/v1", JSONObject().put("id", t.optLong("id")).put("cp", false).put("tv", 0).put("lv", 0).put("rv", 0)
                .put("kv", 0).put("yv", 0).put("ytv", 0).put("yrv", 0))
            val y = r?.optJSONObject("yrc")?.optString("lyric").orEmpty().isNotEmpty()
            if (y) has++
            println("COV ${if (y) "Y" else "-"} ${t.optString("name")} / ${t.optJSONArray("ar")?.optJSONObject(0)?.optString("name")}")
            if (!y && i < 4) for (ck in listOf("os=android; appver=9.1.65; channel=netease", "os=osx; appver=3.1.5; channel=netease", "os=iPhone OS; appver=9.0.90")) {
                val e = eapiProbe("/api/song/lyric/v1", JSONObject().put("id", t.optLong("id")).put("cp", false).put("tv", 0).put("lv", 0).put("rv", 0)
                    .put("kv", 0).put("yv", 0).put("ytv", 0).put("yrv", 0), ck)
                println("   [$ck] yrc=${e?.optJSONObject("yrc")?.optString("lyric")?.length} keys=${e?.keys()?.asSequence()?.toList()}")
            }
        }
        println("COVERAGE $has / ${minOf(30, tracks.length())}")
    }

    private fun eapiProbe(path: String, data: JSONObject, cookie: String = "os=pc; appver=3.0.18.203152; channel=netease"): JSONObject? {
        val text = data.toString()
        val digest = java.security.MessageDigest.getInstance("MD5").digest("nobody${path}use${text}md5forencrypt".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val plain = "$path-36cd479b6b5-$text-36cd479b6b5-$digest"
        val cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec("e82ckenh8dichen8".toByteArray(), "AES"))
        val params = cipher.doFinal(plain.toByteArray()).joinToString("") { "%02X".format(it) }
        val req = okhttp3.Request.Builder()
            .url("https://interface3.music.163.com/e" + path.removePrefix("/"))
            .post(okhttp3.FormBody.Builder().add("params", params).build())
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
            .header("Cookie", cookie)
            .build()
        return OkHttpClient().newCall(req).execute().use { r -> runCatching { JSONObject(r.body.string()) }.getOrNull() }
    }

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
