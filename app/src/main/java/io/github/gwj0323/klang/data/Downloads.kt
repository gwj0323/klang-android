package io.github.gwj0323.klang.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.core.net.toUri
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
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** 一首已下载的歌。 */
data class DownloadedSong(
    val song: Song,
    /** content:// = 公共音乐目录里的文件；普通路径 = 0.8.6 及以前存在应用私有目录里、还没搬出来的。 */
    val location: String,
    val sizeBytes: Long,
    val quality: String,
    val atMs: Long,
) {
    val isShared: Boolean get() = location.startsWith("content://")
    val file: File get() = File(location)
    val uri: Uri get() = if (isShared) location.toUri() else Uri.fromFile(file)
}

/** 下载队列里一首歌的状态。 */
sealed interface DownloadState {
    data object Queued : DownloadState
    data class Running(val progress: Float) : DownloadState
    data class Failed(val reason: String) : DownloadState
}

/**
 * 离线下载：把云端歌曲按当前首选音质完整下载，写好标签后放进公共的 Music/Klang（见 [SharedMusic]），
 * 曲库和其他播放器都能看到。歌词顺带缓存。播放时优先用本地文件，没网也能听。逐首排队下载。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class DownloadStore(private val context: Context, private val graph: AppGraph) {
    private val index = File(context.filesDir, "downloads.json")
    private val shared = SharedMusic(context, graph.http)
    /** 应用私有目录：下载中的临时文件放这里；0.8.6 及以前下载好的歌也在这里。 */
    private val workDir: File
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
        val loaded = graph.appScope.launch(Dispatchers.IO) {
            // 上次没下完的半截文件
            workDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
            val list = runCatching { parse(JSONArray(index.readText())) }.getOrDefault(emptyList()).filter { it.isShared || it.file.isFile }
            // 读索引期间可能已经有歌下完了：合并而不是覆盖
            synchronized(this@DownloadStore) {
                val fresh = _items.value
                publish(list.filterNot { old -> fresh.any { it.song.key == old.song.key } } + fresh, save = fresh.isNotEmpty())
            }
        }
        // 索引写盘只留最新一份，按顺序写，避免两次保存交错时旧列表盖掉新列表
        graph.appScope.launch(Dispatchers.IO) {
            for (list in saves) {
                runCatching { writeIndex(list) }
            }
        }
        // 旧版本下载的歌逐首搬到公共音乐目录
        graph.appScope.launch(Dispatchers.IO) {
            loaded.join()
            for (item in _items.value.filterNot { it.isShared }) {
                runCatching { moveToShared(item) }.onFailure { Log.w("Downloads", "搬移失败，下次启动再试：${item.file.name}", it) }
            }
        }
        graph.appScope.launch(Dispatchers.IO) {
            loaded.join()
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

    /** 已下载歌曲的地址；没有则 null。不查文件在不在（整个队列会逐首调用），文件没了由播放出错时处理。 */
    fun uriFor(key: String): Uri? = _items.value.firstOrNull { it.song.key == key }?.uri

    private fun missing(item: DownloadedSong) = if (item.isShared) !shared.exists(item.uri) else !item.file.isFile

    /** 去掉文件已经不在的记录（用户在文件管理器或其他播放器里删了）。 */
    fun reconcile() {
        val gone = _items.value.filter(::missing)
        if (gone.isNotEmpty()) synchronized(this) { publish(_items.value - gone.toSet()) }
    }

    /** 播放这首的本地文件失败时：文件确实没了就去掉记录，之后改为在线播放。 */
    fun forgetIfMissing(key: String) {
        val item = _items.value.firstOrNull { it.song.key == key } ?: return
        val ok = if (item.isShared) shared.readable(item.uri) else item.file.isFile
        if (!ok) synchronized(this) { publish(_items.value - item) }
    }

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

    /** 删除下载的文件，返回没删掉的数量（重装应用后，以前下载的文件系统不让删）。 */
    suspend fun delete(items: List<DownloadedSong>): Int = withContext(Dispatchers.IO) {
        val done = items.filter { if (it.isShared) shared.delete(it.uri) else it.file.delete() || !it.file.exists() }
        val keys = done.mapTo(HashSet()) { it.song.key }
        synchronized(this@DownloadStore) { publish(_items.value.filterNot { it.song.key in keys }) }
        items.size - done.size
    }

    val totalBytes: Long get() = _items.value.sumOf { it.sizeBytes }

    private suspend fun download(song: Song) {
        val quality = graph.qualityFor(song.source)
        val (url, headers) = graph.streamResolver.resolveForDownload(song.playUri)
        // B 站音频是 .m4s（MP4 容器的音频轨），存成 .m4a 方便其他播放器识别
        val ext = url.substringBefore('?').substringAfterLast('.', "mp3").lowercase().takeIf { it.length in 2..4 }
            ?.let { if (it == "m4s") "m4a" else it } ?: "mp3"
        val tmp = File(workDir, song.key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".part")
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
        val item = try {
            share(tmp, song, ext, quality, System.currentTimeMillis())
        } finally {
            tmp.delete()
        }
        // 顺便把歌词缓存下来，离线也有歌词
        runCatching { graph.lyrics.load(song, allowOnline = true) }
        synchronized(this) { publish(_items.value.filterNot { it.song.key == song.key } + item) }
        _tasks.update { it - song.key }
    }

    /** 写标签并放进公共音乐目录。 */
    private fun share(tmp: File, song: Song, ext: String, quality: String, atMs: Long): DownloadedSong {
        shared.writeTags(tmp, song)
        val uri = shared.publish(tmp, song, shared.extensionOf(tmp, ext))
        return DownloadedSong(song, uri.toString(), tmp.length(), quality, atMs)
    }

    /** 先复制、登记好，再删旧文件：中途断掉也不会丢歌。 */
    private fun moveToShared(old: DownloadedSong) {
        val tmp = File(workDir, "move.part")
        try {
            old.file.copyTo(tmp, overwrite = true)
            val new = share(tmp, old.song, old.file.extension.ifEmpty { "mp3" }, old.quality, old.atMs)
            val list = synchronized(this) {
                // 搬的过程中被用户删掉了
                if (old !in _items.value) null
                else _items.value.map { if (it == old) new else it }.also { publish(it) }
            }
            if (list == null) {
                shared.delete(new.uri)
                return
            }
            writeIndex(list)
            old.file.delete()
        } finally {
            tmp.delete()
        }
    }

    private fun writeIndex(list: List<DownloadedSong>) = synchronized(index) {
        index.writeAtomically(JSONArray().apply {
            list.forEach { put(JSONObject().put("song", it.song.toJson()).put("path", it.location).put("size", it.sizeBytes).put("q", it.quality).put("at", it.atMs)) }
        }.toString())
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
