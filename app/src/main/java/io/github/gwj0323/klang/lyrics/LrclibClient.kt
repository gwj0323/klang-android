package io.github.gwj0323.klang.lyrics

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * LRCLIB（lrclib.net）开放歌词库，对应 Windows 版 LrclibService。
 * 请求里只有歌名、歌手、专辑和时长，用通用的客户端标识。
 * 找不到返回 null；网络错误抛 IOException（调用方据此决定要不要记成“没有歌词”）。
 */
object LrclibClient {
    private const val USER_AGENT = "Klang-Android (https://github.com/gwj0323/klang)"
    private const val TIMEOUT_MS = 10_000

    @Throws(IOException::class)
    fun fetchSynced(title: String, artist: String, album: String, durationMs: Long): String? {
        val t = title.trim()
        if (t.isEmpty()) return null
        val hasArtist = artist.isNotBlank()
        val hasAlbum = album.isNotBlank()
        val durSec = durationMs / 1000.0

        // 1) 精确匹配（要歌手和时长）
        if (hasArtist && durSec > 0) {
            val url = buildString {
                append("https://lrclib.net/api/get?track_name=").append(enc(t))
                append("&artist_name=").append(enc(artist))
                if (hasAlbum) append("&album_name=").append(enc(album))
                append("&duration=").append(durSec.roundToInt())
            }
            get(url)?.let { body -> synced(JSONObject(body))?.let { return it } }
        }

        // 2) 模糊搜索：取时长最接近的一条，差太多的多半是别的版本
        val searchUrl = "https://lrclib.net/api/search?track_name=" + enc(t) +
            (if (hasArtist) "&artist_name=" + enc(artist) else "")
        val body = get(searchUrl) ?: return null
        val arr = JSONArray(body)
        var best: String? = null
        var bestDiff = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val s = synced(e) ?: continue
            val d = e.optDouble("duration", 0.0)
            val diff = if (durSec <= 0 || d <= 0) 0.0 else abs(d - durSec)
            if (diff > 6) continue
            if (diff < bestDiff) {
                best = s
                bestDiff = diff
            }
        }
        return best
    }

    private fun synced(e: JSONObject): String? {
        if (e.optBoolean("instrumental", false)) return null
        val s = e.optString("syncedLyrics", "")
        return s.takeIf { it.isNotBlank() && s != "null" }
    }

    /** 404 视为“没有”，返回 null；其他非 2xx 抛异常。 */
    private fun get(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 200..299) throw IOException("LRCLIB HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
