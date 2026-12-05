package io.github.gwj0323.klang.data

import android.content.Context
import android.os.Environment
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.AppGraph
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** 一首已下载的歌。 */
data class DownloadedSong(val song: Song, val path: String, val sizeBytes: Long, val quality: String, val atMs: Long) {
    val file: File get() = File(path)
}

/** 下载队列里一首歌的状态。 */
sealed interface DownloadState {
    data object Queued : DownloadState
    data class Running(val progress: Float) : DownloadState
    data class Failed(val reason: String) : DownloadState
}

/**
 * 离线下载：把云端歌曲按当前首选音质完整下载到应用专属的音乐目录（卸载时一起删除，不需要存储权限），
 * 歌词顺带缓存。播放时优先用本地文件，没网也能听。逐首排队下载。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class DownloadStore(private val context: Context, private val graph: AppGraph) {
    private val index = File(context.filesDir, "downloads.json")
    private val dir: File
        get() = (context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(context.filesDir, "downloads")).apply { mkdirs() }

    private val _items = MutableStateFlow<List<DownloadedSong>>(emptyList())
    val items: StateFlow<List<DownloadedSong>> = _items.asStateFlow()

    private val _tasks = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val tasks: StateFlow<Map<String, DownloadState>> = _tasks.asStateFlow()

    /** 已下载的 key 集合（列表里显示下载标记用）。 */
    private val _keys = MutableStateFlow<Set<String>>(emptySet())
    val keys: StateFlow<Set<String>> = _keys.asStateFlow()

    private val queue = Channel<Song>(Channel.UNLIMITED)
    private val saves = Channel<List<DownloadedSong>>(Channel.CONFLATED)
    private val pending = LinkedHashMap<String, Song>()

    init {
        // 索引在后台读，播放服务查本地文件走 fileFor（内存里没有时直接看索引里的路径）
        graph.appScope.launch(Dispatchers.IO) {
            val list = runCatching { parse(JSONArray(index.readText())) }.getOrDefault(emptyList()).filter { it.file.isFile }
            // 读索引期间可能已经有歌下完了：合并而不是覆盖
            synchronized(this@DownloadStore) {
                val fresh = _items.value
                publish(list.filterNot { old -> fresh.any { it.song.key == old.song.key } } + fresh, save = fresh.isNotEmpty())
            }
        }
        // 索引写盘只留最新一份，按顺序写，避免两次保存交错时旧列表盖掉新列表
        graph.appScope.launch(Dispatchers.IO) {
            for (list in saves) {
                runCatching {
                    index.writeAtomically(JSONArray().apply {
                        list.forEach { put(JSONObject().put("song", it.song.toJson()).put("path", it.path).put("size", it.sizeBytes).put("q", it.quality).put("at", it.atMs)) }
                    }.toString())
                }
            }
        }
        graph.appScope.launch(Dispatchers.IO) {
            for (song in queue) {
                if (song.key !in _tasks.value) continue // 已取消
                runCatching { download(song) }
                    .onSuccess { synchronized(pending) { pending.remove(song.key) } }
                    .onFailure { e ->
                        // 失败的歌留在 pending 里，"重试失败"和队列里显示歌名都要用
                        _tasks.update { it + (song.key to DownloadState.Failed(e.message ?: e.javaClass.simpleName)) }
                    }
            }
        }
    }

    /** 队列里某个任务对应的歌（显示歌名用）。 */
    fun songOf(key: String): Song? = synchronized(pending) { pending[key] }

    /** 已下载的本地文件；没有则 null。 */
    fun fileFor(key: String): File? = _items.value.firstOrNull { it.song.key == key }?.file?.takeIf { it.isFile }

    /** 加入下载队列：只收云端、没下过、也没在队列里的歌。返回加入的数量。 */
    fun enqueue(songs: List<Song>): Int {
        var n = 0
        val have = _keys.value
        for (s in songs) {
            if (s.isLocal || s.unavailable || s.key in have) continue
            val st = _tasks.value[s.key]
            if (st != null && st !is DownloadState.Failed) continue
            _tasks.update { it + (s.key to DownloadState.Queued) }
            synchronized(pending) { pending[s.key] = s }
            queue.trySend(s)
            n++
        }
        return n
    }

    fun retryFailed() {
        val failed = _tasks.value.filterValues { it is DownloadState.Failed }.keys
        val songs = synchronized(pending) { failed.mapNotNull { pending[it] } }
        _tasks.update { it - failed }
        enqueue(songs)
    }

    fun cancel(key: String) {
        _tasks.update { it - key }
        synchronized(pending) { pending.remove(key) }
    }

    fun cancelAll() {
        _tasks.value = emptyMap()
        synchronized(pending) { pending.clear() }
    }

    fun delete(key: String) {
        synchronized(this) {
            val item = _items.value.firstOrNull { it.song.key == key } ?: return
            item.file.delete()
            publish(_items.value - item)
        }
    }

    fun deleteAll() {
        synchronized(this) {
            _items.value.forEach { it.file.delete() }
            publish(emptyList())
        }
    }

    val totalBytes: Long get() = _items.value.sumOf { it.sizeBytes }

    private suspend fun download(song: Song) {
        val quality = if (song.source == io.github.gwj0323.klang.model.SongSource.QQ) graph.settings.qqQuality.value else graph.settings.neteaseQuality.value
        val (url, headers) = graph.streamResolver.resolveForDownload(song.playUri)
        val ext = url.substringBefore('?').substringAfterLast('.', "mp3").lowercase().takeIf { it.length in 2..4 } ?: "mp3"
        val name = (song.artist.ifEmpty { "未知歌手" } + " - " + song.title).replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
        val target = File(dir, "$name [${song.source.key}-${song.id}].$ext")
        val tmp = File(dir, target.name + ".part")
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        try {
        graph.http.newCall(req).execute().use { rsp ->
            if (!rsp.isSuccessful) throw IOException("服务器返回 ${rsp.code}")
            val body = rsp.body
            val total = body.contentLength()
            var done = 0L
            var lastReport = 0L
            body.byteStream().use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!coroutineContext.isActive || song.key !in _tasks.value) {
                            tmp.delete()
                            return
                        }
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport > 256 * 1024) {
                            lastReport = done
                            val p = if (total > 0) done.toFloat() / total else 0f
                            _tasks.update { it + (song.key to DownloadState.Running(p)) }
                        }
                    }
                }
            }
            if (total > 0 && done < total) throw IOException("下载不完整")
        }
        } catch (e: Throwable) {
            // 断网、超时等中途失败：不留半截的 .part 文件
            tmp.delete()
            throw e
        }
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("无法保存文件")
        // 顺便把歌词缓存下来，离线也有歌词
        runCatching { graph.lyrics.load(song, allowOnline = true) }
        val item = DownloadedSong(song, target.absolutePath, target.length(), quality, System.currentTimeMillis())
        synchronized(this) { publish(_items.value.filterNot { it.song.key == song.key } + item) }
        _tasks.update { it - song.key }
    }

    /** 调用方需持有 this 的锁（读改写 _items）。 */
    private fun publish(list: List<DownloadedSong>, save: Boolean = true) {
        _items.value = list
        _keys.value = list.mapTo(HashSet()) { it.song.key }
        if (save) saves.trySend(list)
    }

    private fun parse(arr: JSONArray): List<DownloadedSong> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val song = o.optJSONObject("song")?.let(Song::fromJson) ?: return@mapNotNull null
        DownloadedSong(song, o.optString("path"), o.optLong("size"), o.optString("q"), o.optLong("at"))
    }
}
