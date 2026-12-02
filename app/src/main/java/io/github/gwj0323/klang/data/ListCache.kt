package io.github.gwj0323.klang.data

import android.content.Context
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 云端列表的本地缓存，对应 Windows 版 CloudListCache：打开过的歌单、首页推荐和歌单列表，
 * 下次先显示缓存（瞬间出来），同时在后台向平台要最新的，变了再换上。
 * 内存一份、磁盘（filesDir/cloud_lists）一份，重启后也能立即显示。
 */
class ListCache(context: Context) {
    private val dir = File(context.filesDir, "cloud_lists")
    private val mem = ConcurrentHashMap<String, String>()

    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    private suspend fun read(key: String): String? = mem[key] ?: withContext(Dispatchers.IO) {
        runCatching { file(key).takeIf { it.isFile }?.readText() }.getOrNull()?.also { mem[key] = it }
    }

    private suspend fun write(key: String, json: String) {
        mem[key] = json
        withContext(Dispatchers.IO) { runCatching { file(key).writeAtomically(json) } }
    }

    suspend fun songs(key: String): List<Song>? = read(key)?.let { s ->
        runCatching {
            val arr = JSONArray(s)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Song::fromJson) }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    suspend fun saveSongs(key: String, songs: List<Song>) =
        write(key, JSONArray().apply { songs.forEach { put(it.toJson()) } }.toString())

    suspend fun playlists(key: String): List<CloudPlaylist>? = read(key)?.let { s ->
        runCatching {
            val arr = JSONArray(s)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                CloudPlaylist(
                    source = SongSource.of(o.optString("s")) ?: return@mapNotNull null,
                    id = o.optString("id"),
                    name = o.optString("n"),
                    trackCount = o.optInt("c"),
                    coverUrl = o.optString("cv").ifEmpty { null },
                    isLiked = o.optBoolean("l"),
                    subtitle = o.optString("sub"),
                )
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    suspend fun savePlaylists(key: String, list: List<CloudPlaylist>) = write(
        key,
        JSONArray().apply {
            list.forEach {
                put(JSONObject().put("s", it.source.key).put("id", it.id).put("n", it.name).put("c", it.trackCount)
                    .put("cv", it.coverUrl.orEmpty()).put("l", it.isLiked).put("sub", it.subtitle))
            }
        }.toString(),
    )

    /** 退出登录：删掉这个来源的缓存（换账号后不该看到上一个账号的歌单）。 */
    suspend fun clear(source: SongSource) = withContext(Dispatchers.IO) {
        val prefix = source.key + "_"
        mem.keys.filter { it.startsWith(prefix) }.forEach { mem.remove(it) }
        dir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    companion object {
        /** 两份列表的歌和顺序一样就不用替换界面。 */
        fun same(a: List<Song>, b: List<Song>) = a.size == b.size && a.indices.all { a[it].key == b[it].key && a[it].title == b[it].title }
    }
}
