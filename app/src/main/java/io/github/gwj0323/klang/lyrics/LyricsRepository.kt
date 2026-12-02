package io.github.gwj0323.klang.lyrics

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class LyricsRequest(
    /** 缓存键（MediaStore 曲目 ID）。 */
    val key: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
)

/** 歌词来源：先查本地缓存，再（允许时）联网查 LRCLIB；找到的写进应用私有目录的缓存。 */
class LyricsRepository(context: Context) {
    private val cacheDir = File(context.filesDir, "lyrics")

    /** 本次运行里确认查不到的曲目，避免反复请求。网络错误不记入。 */
    private val misses: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun load(req: LyricsRequest, allowOnline: Boolean): String? = withContext(Dispatchers.IO) {
        val file = File(cacheDir, safeName(req.key) + ".lrc")
        if (file.isFile) {
            return@withContext runCatching { file.readText() }.getOrNull()
        }
        if (!allowOnline || req.key in misses) return@withContext null

        val lrc = try {
            LrclibClient.fetchSynced(req.title, req.artist, req.album, req.durationMs)
        } catch (e: IOException) {
            return@withContext null
        } catch (e: org.json.JSONException) {
            null
        }

        if (lrc != null) {
            runCatching {
                cacheDir.mkdirs()
                file.writeText(lrc)
            }
        } else {
            misses += req.key
        }
        lrc
    }

    private fun safeName(key: String) = key.replace(Regex("[^A-Za-z0-9_.-]"), "_")
}
