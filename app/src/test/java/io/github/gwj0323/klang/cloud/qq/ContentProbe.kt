package io.github.gwj0323.klang.cloud.qq

import io.github.gwj0323.klang.cloud.netease.NeteaseClient
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume
import org.junit.Test

/** 手动联网探测（默认跳过）：歌手页 / 专辑页 / 分类搜索 / 热搜 / 相似歌曲接口的返回格式。 */
class ContentProbe {
    private fun keys(o: JSONObject?) = o?.keys()?.asSequence()?.toList()

    @Test
    fun netease() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        // 周杰伦 6452，专辑《范特西》 18877
        val ar = c.weapi("/weapi/v1/artist/6452", JSONObject())
        println("NE_ARTIST code=${ar?.optInt("code")} keys=${keys(ar)} artistKeys=${keys(ar?.optJSONObject("artist"))}")
        println("NE_ARTIST hot0=" + ar?.optJSONArray("hotSongs")?.optJSONObject(0)?.let { keys(it) })
        println("NE_ARTIST hot0 privilege=" + ar?.optJSONArray("hotSongs")?.optJSONObject(0)?.optJSONObject("privilege")?.toString()?.take(200))
        val albums = c.weapi("/weapi/artist/albums/6452", JSONObject().put("limit", 5).put("offset", 0).put("total", true))
        println("NE_ALBUMS code=${albums?.optInt("code")} keys=${keys(albums)} a0=" + albums?.optJSONArray("hotAlbums")?.optJSONObject(0)?.let { "${it.optString("name")} ${it.optLong("id")} size=${it.optInt("size")} pt=${it.optLong("publishTime")} pic=${it.optString("picUrl").take(60)}" })
        val al = c.weapi("/weapi/v1/album/18877", JSONObject())
        println("NE_ALBUM code=${al?.optInt("code")} keys=${keys(al)} albumKeys=${keys(al?.optJSONObject("album"))}")
        println("NE_ALBUM s0keys=" + al?.optJSONArray("songs")?.optJSONObject(0)?.let { keys(it) })
        val simi = c.weapi("/weapi/v1/discovery/simiSong", JSONObject().put("songid", "185811").put("limit", 10).put("offset", 0))
        println("NE_SIMI code=${simi?.optInt("code")} keys=${keys(simi)} n=${simi?.optJSONArray("songs")?.length()} s0=" + simi?.optJSONArray("songs")?.optJSONObject(0)?.let { keys(it) })
        val simiAr = c.weapi("/weapi/discovery/simiArtist", JSONObject().put("artistid", "6452"))
        println("NE_SIMIAR code=${simiAr?.optInt("code")} n=${simiAr?.optJSONArray("artists")?.length()}")
        val hot = c.weapi("/weapi/hotsearchlist/get", JSONObject())
        println("NE_HOT code=${hot?.optInt("code")} n=${hot?.optJSONArray("data")?.length()} d0=" + hot?.optJSONArray("data")?.optJSONObject(0)?.toString()?.take(200))
        val hot2 = c.weapi("/weapi/search/hot", JSONObject().put("type", 1111))
        println("NE_HOT2 code=${hot2?.optInt("code")} r=" + hot2?.optJSONObject("result")?.optJSONArray("hots")?.optJSONObject(0)?.toString()?.take(200))
        val sug = c.weapi("/weapi/search/suggest/web", JSONObject().put("s", "周杰"))
        println("NE_SUG code=${sug?.optInt("code")} keys=${keys(sug?.optJSONObject("result"))} " + sug?.optJSONObject("result")?.toString()?.take(400))
        for ((type, field) in listOf("100" to "artists", "10" to "albums", "1000" to "playlists", "1" to "songs")) {
            val r = c.weapi("/weapi/search/get", JSONObject().put("s", "周杰伦").put("type", type).put("limit", "3").put("offset", "0"))
            val first = r?.optJSONObject("result")?.optJSONArray(field)?.optJSONObject(0)
            println("NE_SEARCH type=$type code=${r?.optInt("code")} keys=${keys(first)}")
            if (type == "1") println("NE_SEARCH song fee=${first?.optInt("fee")} privilege=${first?.optJSONObject("privilege")?.toString()?.take(150)}")
            if (type == "10") println("NE_SEARCH album artist=${first?.optJSONObject("artist")?.optString("name")} pic=${first?.optString("picUrl")?.take(60)}")
            if (type == "100") println("NE_SEARCH artist pic=${first?.optString("picUrl")?.take(60)} img=${first?.optString("img1v1Url")?.take(60)}")
        }
        val pl = c.weapi("/weapi/v6/playlist/detail", JSONObject().put("id", "3778678").put("n", "3").put("limit", "3"))
        println("NE_PL privileges=${pl?.optJSONArray("privileges")?.length()} p0=" + pl?.optJSONArray("privileges")?.optJSONObject(0)?.toString()?.take(200))
        println("NE_PL t0 fee=" + pl?.optJSONObject("playlist")?.optJSONArray("tracks")?.optJSONObject(0)?.let { "${it.optInt("fee")} ar=${it.optJSONArray("ar")?.optJSONObject(0)} al=${it.optJSONObject("al")?.toString()?.take(120)}" })
    }

    @Test
    fun netease2() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        val top = c.weapi("/weapi/artist/top/song", JSONObject().put("id", "6452"))
        println("NE2_TOPSONG code=${top?.optInt("code")} keys=${keys(top)} n=${top?.optJSONArray("songs")?.length()} s0=" + top?.optJSONArray("songs")?.optJSONObject(0)?.let { keys(it) })
        val head = c.weapi("/weapi/artist/head/info/get", JSONObject().put("id", "6452"))
        println("NE2_HEAD code=${head?.optInt("code")} " + head?.optJSONObject("data")?.toString()?.take(300))
        val albums = c.weapi("/weapi/artist/albums/6452", JSONObject().put("limit", 1).put("offset", 0).put("total", true))
        println("NE2_ALBUMS artist=" + albums?.optJSONObject("artist")?.let { "keys=${keys(it)} brief=${it.optString("briefDesc").take(60)}" })
        val sug = c.weapi("/weapi/search/suggest/keyword", JSONObject().put("s", "周杰"))
        println("NE2_SUGKW code=${sug?.optInt("code")} " + sug?.optJSONObject("result")?.toString()?.take(300))
        val sug2 = c.weapi("/weapi/search/suggest/web", JSONObject().put("s", "周杰").put("limit", 8))
        println("NE2_SUGWEB raw=" + sug2?.toString()?.take(300))
        val cs = c.weapi("/weapi/cloudsearch/get/web", JSONObject().put("s", "周杰伦").put("type", "10").put("limit", "3").put("offset", "0").put("total", "true"))
        println("NE2_CLOUDALBUM code=${cs?.optInt("code")} a0=" + cs?.optJSONObject("result")?.optJSONArray("albums")?.optJSONObject(0)?.let { "keys=${keys(it)} artist=${it.optJSONObject("artist")?.optString("name")}" })
        val cs1 = c.weapi("/weapi/cloudsearch/get/web", JSONObject().put("s", "周杰伦").put("type", "1").put("limit", "3").put("offset", "0").put("total", "true"))
        println("NE2_CLOUDSONG code=${cs1?.optInt("code")} s0=" + cs1?.optJSONObject("result")?.optJSONArray("songs")?.optJSONObject(0)?.let { "keys=${keys(it)} priv=${it.optJSONObject("privilege")?.optInt("st")}" })
        val s10 = c.weapi("/weapi/search/get", JSONObject().put("s", "周杰伦").put("type", "10").put("limit", "3").put("offset", "0"))
        println("NE2_S10 raw=" + s10?.toString()?.take(200))
    }

    @Test
    fun priv() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = NeteaseClient(OkHttpClient())
        val r = c.weapi("/weapi/search/get", JSONObject().put("s", "华晨宇").put("type", "1").put("limit", "6").put("offset", "0"))
        val songs = r?.optJSONObject("result")?.optJSONArray("songs")
        val ids = JSONArray()
        for (i in 0 until (songs?.length() ?: 0)) {
            val s = songs!!.optJSONObject(i)
            println("PRIV_SEARCH ${s.optString("name")} fee=${s.optInt("fee")} ncr=${s.opt("noCopyrightRcmd")} st=${s.optInt("st")} status=${s.optInt("status")}")
            ids.put(JSONObject().put("id", s.optLong("id")))
        }
        val d = c.weapi("/weapi/v3/song/detail", JSONObject().put("c", ids.toString()))
        val ps = d?.optJSONArray("privileges")
        for (i in 0 until (ps?.length() ?: 0)) println("PRIV_P " + ps!!.optJSONObject(i).let { "id=${it.optLong("id")} st=${it.optInt("st")} fee=${it.optInt("fee")} pl=${it.optInt("pl")} cs=${it.optBoolean("cs")} toast=${it.optBoolean("toast")}" })
        val ss = d?.optJSONArray("songs")
        for (i in 0 until (ss?.length() ?: 0)) println("PRIV_S " + ss!!.optJSONObject(i).let { "${it.optString("name")} fee=${it.optInt("fee")} ncr=${it.opt("noCopyrightRcmd")} st=${it.optInt("st")}" })
    }

    @Test
    fun qq2() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = QQMusicClient(OkHttpClient())
        val alInfo = c.cgi("music.musichallAlbum.AlbumInfoServer", "GetAlbumDetail", JSONObject().put("albumMid", "000MkMni19ClKG"))
        val d = alInfo?.optJSONObject("data")
        println("QQ2_ALBUMINFO keys=${keys(d)} basic=" + d?.optJSONObject("basicInfo")?.toString()?.take(300))
        Thread.sleep(1500)
        val r = c.cgi(
            "music.search.SearchCgiService", "DoSearchForQQMusicDesktop",
            JSONObject().put("num_per_page", 3).put("page_num", 1).put("query", "周杰伦").put("search_type", 2).put("searchid", "987654321").put("grp", 1),
            desktop = true,
        )
        println("QQ2_SEARCH_ALBUM code=${r?.optInt("code")} a0=" + r?.optJSONObject("data")?.optJSONObject("body")?.optJSONObject("album")?.optJSONArray("list")?.optJSONObject(0)?.toString()?.take(300))
    }

    @Test
    fun qq() {
        Assume.assumeTrue(System.getProperty("probe") == "true")
        val c = QQMusicClient(OkHttpClient())
        // 周杰伦 0025NhlN2yWrP4，专辑《范特西》 000MkMni19ClKG
        val singerMid = "0025NhlN2yWrP4"
        val songs = c.cgi("musichall.song_list_server", "GetSingerSongList", JSONObject().put("singerMid", singerMid).put("order", 1).put("begin", 0).put("num", 5))
        println("QQ_SINGERSONGS code=${songs?.optInt("code")} dataKeys=${keys(songs?.optJSONObject("data"))}")
        println("QQ_SINGERSONGS s0=" + songs?.optJSONObject("data")?.optJSONArray("songList")?.optJSONObject(0)?.let { keys(it) })
        println("QQ_SINGERSONGS s0info pay=" + songs?.optJSONObject("data")?.optJSONArray("songList")?.optJSONObject(0)?.optJSONObject("songInfo")?.optJSONObject("pay")?.toString())
        val albums = c.cgi("music.musichallAlbum.AlbumListServer", "GetAlbumList", JSONObject().put("singerMid", singerMid).put("order", 0).put("begin", 0).put("num", 5).put("songNumTag", 0).put("singerID", 0))
        println("QQ_ALBUMS code=${albums?.optInt("code")} dataKeys=${keys(albums?.optJSONObject("data"))} a0=" + albums?.optJSONObject("data")?.optJSONArray("albumList")?.optJSONObject(0)?.toString()?.take(300))
        val info = c.cgi("music.musichallSinger.SingerInfoInter", "GetSingerDetail", JSONObject().put("singer_mids", JSONArray().put(singerMid)).put("ex_singer", 1).put("wiki_singer", 1).put("group_singer", 0).put("pic", 1).put("photos", 0))
        println("QQ_SINGERINFO code=${info?.optInt("code")} " + info?.optJSONObject("data")?.toString()?.take(400))
        val alInfo = c.cgi("music.musichallAlbum.AlbumInfoServer", "GetAlbumDetail", JSONObject().put("albumMid", "000MkMni19ClKG"))
        println("QQ_ALBUMINFO code=${alInfo?.optInt("code")} " + alInfo?.optJSONObject("data")?.toString()?.take(400))
        val alSongs = c.cgi("music.musichallAlbum.AlbumSongList", "GetAlbumSongList", JSONObject().put("albumMid", "000MkMni19ClKG").put("begin", 0).put("num", 50).put("order", 2))
        println("QQ_ALBUMSONGS code=${alSongs?.optInt("code")} dataKeys=${keys(alSongs?.optJSONObject("data"))} s0=" + alSongs?.optJSONObject("data")?.optJSONArray("songList")?.optJSONObject(0)?.let { keys(it) })
        for (t in listOf(0, 1, 2, 3)) {
            val r = c.cgi(
                "music.search.SearchCgiService", "DoSearchForQQMusicDesktop",
                JSONObject().put("num_per_page", 3).put("page_num", 1).put("query", "周杰伦").put("search_type", t).put("searchid", "123456789").put("grp", 1),
                desktop = true,
            )
            val body = r?.optJSONObject("data")?.optJSONObject("body")
            println("QQ_SEARCH t=$t code=${r?.optInt("code")} bodyKeys=${keys(body)}")
            for (k in listOf("singer", "album", "songlist", "song")) {
                body?.optJSONObject(k)?.optJSONArray("list")?.optJSONObject(0)?.let { println("   $k[0]=" + it.toString().take(300)) }
            }
        }
        val hot = c.cgi("music.musicsearch.HotkeyService", "GetHotkeyForQQMusicMobile", JSONObject().put("searchid", "1").put("remoteplace", "txt.miniapp.wxada7aab80ba27074"))
        println("QQ_HOT code=${hot?.optInt("code")} " + hot?.optJSONObject("data")?.toString()?.take(300))
    }
}
