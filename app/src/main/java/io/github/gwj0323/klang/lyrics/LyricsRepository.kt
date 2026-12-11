package io.github.gwj0323.klang.lyrics

import android.content.Context
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.AppGraph
import io.github.gwj0323.klang.model.LyricBundle
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * 歌词来源，对应 Windows 版的多来源策略：
 * - 网易云 / QQ 音乐曲目：用各自平台的歌词（网易云带逐字歌词、翻译、罗马音）；
 * - 本地歌曲：缓存 → 网易云按歌名歌手时长匹配（能拿到逐字和翻译）→ LRCLIB。
 * 结果缓存在应用私有目录；每首歌的时间偏移也存在这里。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class LyricsRepository(context: Context, private val graph: AppGraph) {
    private val cacheDir = File(context.filesDir, "lyrics")
    private val offsetPrefs = context.getSharedPreferences("lyric_offsets", Context.MODE_PRIVATE)

    /** 本次运行里确认查不到的歌曲，避免反复请求。网络错误不记入。 */
    private val misses: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun load(song: Song, allowOnline: Boolean): LyricBundle? = withContext(Dispatchers.IO) {
        val isCloud = song.source != SongSource.LOCAL
        // 本地歌曲先看用户授权的歌词文件夹里有没有同名 .lrc（不缓存，改了文件马上生效）
        if (!isCloud) runCatching { graph.lrcFolder.findBlocking(song) }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.let { return@withContext LyricBundle(it) }

        val file = File(cacheDir, safeName(song.key) + ".json")
        readCache(file)?.let { return@withContext it }
        if ((!isCloud && !allowOnline) || song.key in misses) return@withContext null

        val bundle = try {
            when (song.source) {
                SongSource.NETEASE -> graph.netease.lyrics(song.id)
                SongSource.QQ -> graph.qq.lyrics(song.id)
                SongSource.LOCAL -> fetchForLocal(song)
                // B 站没有歌词：用标题里解析出的歌名 + 歌手去网易云匹配，再退到 LRCLIB
                SongSource.BILIBILI -> fetchForLocal(song.copy(album = ""))
            }
        } catch (e: IOException) {
            return@withContext null
        } catch (e: org.json.JSONException) {
            null
        }

        if (bundle != null && !bundle.isEmpty) {
            writeCache(file, bundle)
            bundle
        } else {
            misses += song.key
            null
        }
    }

    /** 本地歌曲：先在网易云按歌名 + 歌手搜，时长差 3 秒内才算同一首；再退到 LRCLIB。 */
    private suspend fun fetchForLocal(song: Song): LyricBundle? {
        runCatching {
            val q = listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" ")
            val hits = graph.netease.search(q, 10)
            val match = hits.firstOrNull { hit ->
                (song.durationMs <= 0 || hit.durationMs <= 0 || abs(hit.durationMs - song.durationMs) <= 3000) &&
                    hit.title.equals(song.title, ignoreCase = true)
            } ?: hits.firstOrNull { hit ->
                song.durationMs > 0 && hit.durationMs > 0 && abs(hit.durationMs - song.durationMs) <= 2000
            }
            match?.let { graph.netease.lyrics(it.id) }?.takeIf { !it.isEmpty }
        }.getOrNull()?.let { return it }

        return LrclibClient.fetchSynced(song.title, song.artist, song.album, song.durationMs)?.let { LyricBundle(it) }
    }

    /** 用户手动换的歌词（比如在搜索结果里挑的），覆盖缓存。 */
    suspend fun saveChosen(song: Song, bundle: LyricBundle) = withContext(Dispatchers.IO) {
        misses -= song.key
        writeCache(File(cacheDir, safeName(song.key) + ".json"), bundle)
    }

    suspend fun clear(song: Song) = withContext(Dispatchers.IO) {
        misses -= song.key
        File(cacheDir, safeName(song.key) + ".json").delete()
    }

    // ---- 时间校准（整体提前 / 延后，按歌曲保存） ----

    fun offsetMs(song: Song): Long = offsetPrefs.getLong(song.key, 0L)

    fun setOffsetMs(song: Song, ms: Long) {
        offsetPrefs.edit().apply { if (ms == 0L) remove(song.key) else putLong(song.key, ms) }.apply()
    }

    private fun readCache(file: File): LyricBundle? {
        if (!file.isFile) return null
        return runCatching {
            val o = JSONObject(file.readText())
            // 旧缓存没有 words：那时逐字歌词直接写在 lrc 里，解析时会自动识别
            LyricBundle(o.optString("lrc"), o.optString("trans"), o.optString("roma"), o.optString("words"))
        }.getOrNull()?.takeIf { !it.isEmpty }
    }

    private fun writeCache(file: File, b: LyricBundle) {
        runCatching {
            cacheDir.mkdirs()
            file.writeText(JSONObject().put("lrc", b.lrc).put("trans", b.trans).put("roma", b.roma).put("words", b.words).toString())
        }
    }

    private fun safeName(key: String) = key.replace(Regex("[^A-Za-z0-9_.-]"), "_")
}
