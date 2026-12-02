package io.github.gwj0323.klang.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID

/** 先写临时文件再改名，避免写到一半被杀进程时留下半个文件。 */
internal fun File.writeAtomically(text: String) {
    parentFile?.mkdirs()
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        delete()
        tmp.renameTo(this)
    }
}

// ---------------- 本地歌单与收藏 ----------------

data class LocalPlaylist(val id: String, val name: String, val songs: List<Song>, val createdAt: Long) {
    val isFavorites: Boolean get() = id == PlaylistStore.FAVORITES_ID
}

/**
 * 本地歌单（可以混放本地和云端歌曲），对应 Windows 版的歌单。“我的收藏”是一个固定歌单。
 * 存成一个 JSON 文件，改动后在后台写盘。
 */
class PlaylistStore(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "playlists.json")

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists: StateFlow<List<LocalPlaylist>> = _playlists.asStateFlow()

    private val _favoriteKeys = MutableStateFlow<Set<String>>(emptySet())
    val favoriteKeys: StateFlow<Set<String>> = _favoriteKeys.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching { parse(JSONArray(file.readText())) }.getOrDefault(emptyList())
            val withFav = if (loaded.any { it.isFavorites }) loaded
            else listOf(LocalPlaylist(FAVORITES_ID, "我的收藏", emptyList(), 0L)) + loaded
            publish(withFav, save = false)
        }
    }

    fun create(name: String): String {
        val id = UUID.randomUUID().toString()
        publish(_playlists.value + LocalPlaylist(id, name.trim().ifEmpty { "新建歌单" }, emptyList(), System.currentTimeMillis()))
        return id
    }

    fun rename(id: String, name: String) =
        publish(_playlists.value.map { if (it.id == id && name.isNotBlank()) it.copy(name = name.trim()) else it })

    fun delete(id: String) {
        if (id == FAVORITES_ID) return
        publish(_playlists.value.filterNot { it.id == id })
    }

    /** 加歌（已在歌单里的跳过）。返回实际加入的数量。 */
    fun add(id: String, songs: List<Song>): Int {
        var added = 0
        publish(_playlists.value.map { p ->
            if (p.id != id) return@map p
            val have = p.songs.mapTo(HashSet()) { it.key }
            val fresh = songs.filter { have.add(it.key) }
            added = fresh.size
            p.copy(songs = p.songs + fresh)
        })
        return added
    }

    fun remove(id: String, key: String) =
        publish(_playlists.value.map { if (it.id == id) it.copy(songs = it.songs.filterNot { s -> s.key == key }) else it })

    fun toggleFavorite(song: Song): Boolean {
        val fav = song.key in _favoriteKeys.value
        if (fav) remove(FAVORITES_ID, song.key) else add(FAVORITES_ID, listOf(song))
        return !fav
    }

    private fun publish(list: List<LocalPlaylist>, save: Boolean = true) {
        _playlists.value = list
        _favoriteKeys.value = list.firstOrNull { it.isFavorites }?.songs?.mapTo(HashSet()) { it.key }.orEmpty()
        if (save) scope.launch(Dispatchers.IO) { runCatching { file.writeAtomically(toJson(list).toString()) } }
    }

    private fun toJson(list: List<LocalPlaylist>) = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().put("id", p.id).put("name", p.name).put("created", p.createdAt)
                .put("songs", JSONArray().apply { p.songs.forEach { put(it.toJson()) } }))
        }
    }

    private fun parse(arr: JSONArray): List<LocalPlaylist> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val songs = o.optJSONArray("songs") ?: JSONArray()
        LocalPlaylist(
            id = o.optString("id").ifEmpty { return@mapNotNull null },
            name = o.optString("name"),
            songs = (0 until songs.length()).mapNotNull { j -> songs.optJSONObject(j)?.let(Song::fromJson) },
            createdAt = o.optLong("created"),
        )
    }

    companion object {
        const val FAVORITES_ID = "favorites"
    }
}

// ---------------- 播放队列快照 ----------------

data class QueueSnapshot(val songs: List<Song>, val index: Int, val positionMs: Long)

/** 退出后恢复上次的播放队列和进度（Windows 版“重启后恢复上次播放的歌曲和队列”）。 */
class QueueStore(context: Context) {
    private val file = File(context.filesDir, "queue.json")

    suspend fun save(s: QueueSnapshot) = withContext(Dispatchers.IO) {
        runCatching {
            file.writeAtomically(
                JSONObject().put("index", s.index).put("pos", s.positionMs)
                    .put("songs", JSONArray().apply { s.songs.forEach { put(it.toJson()) } }).toString()
            )
        }
    }

    fun loadBlocking(): QueueSnapshot? = runCatching {
        val o = JSONObject(file.readText())
        val arr = o.optJSONArray("songs") ?: return null
        val songs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Song::fromJson) }
        if (songs.isEmpty()) null else QueueSnapshot(songs, o.optInt("index").coerceIn(0, songs.lastIndex), o.optLong("pos"))
    }.getOrNull()

    suspend fun load(): QueueSnapshot? = withContext(Dispatchers.IO) { loadBlocking() }
}

// ---------------- 收听记录 ----------------

/** 一次收听：听了多久、是否基本听完（≥ 80%）。 */
data class PlayRecord(val song: Song, val atMs: Long, val listenedMs: Long, val completed: Boolean)

/**
 * 收听记录，对应 Windows 版 ListeningService：只保存在本机，用来做听歌统计和报告。
 * 每行一条 JSON，追加写入。
 */
class HistoryStore(context: Context) {
    private val file = File(context.filesDir, "history.jsonl")

    suspend fun append(r: PlayRecord) = withContext(Dispatchers.IO) {
        runCatching {
            file.appendText(
                JSONObject().put("song", r.song.toJson()).put("at", r.atMs).put("ms", r.listenedMs).put("done", r.completed).toString() + "\n"
            )
        }
    }

    suspend fun all(): List<PlayRecord> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyList()
        file.readLines().mapNotNull { line ->
            runCatching {
                val o = JSONObject(line)
                PlayRecord(Song.fromJson(o.getJSONObject("song"))!!, o.optLong("at"), o.optLong("ms"), o.optBoolean("done"))
            }.getOrNull()
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) { file.delete() }
}

// ---------------- 本地 .lrc 歌词文件夹 ----------------

/**
 * 用户授权的歌词文件夹（SAF）。Android 10 起应用不能直接读音乐旁边的 .lrc，
 * 需要用户在系统文件选择器里选一次文件夹。按文件名（不含扩展名）建索引，最多往下找 4 层。
 */
class LrcFolderIndex(private val context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _treeUri = MutableStateFlow(prefs.getString(KEY, null)?.let(Uri::parse))
    val treeUri: StateFlow<Uri?> = _treeUri.asStateFlow()

    @Volatile
    private var index: Map<String, Uri>? = null

    fun setTree(uri: Uri?) {
        prefs.edit().apply { if (uri == null) remove(KEY) else putString(KEY, uri.toString()) }.apply()
        _treeUri.update { uri }
        index = null
    }

    /** 按“文件名.lrc”或“歌名.lrc”找歌词，读出文本（自动识别 UTF-8 / GBK）。 */
    fun findBlocking(song: Song): String? {
        val tree = _treeUri.value ?: return null
        val idx = index ?: build(tree).also { index = it }
        val candidates = listOfNotNull(
            song.fileName?.substringBeforeLast('.'),
            song.title,
            if (song.artist.isNotBlank()) "${song.artist} - ${song.title}" else null,
            if (song.artist.isNotBlank()) "${song.title} - ${song.artist}" else null,
        ).map { it.lowercase() }
        val uri = candidates.firstNotNullOfOrNull { idx[it] } ?: return null
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return null
        return decodeText(bytes)
    }

    private fun build(tree: Uri): Map<String, Uri> {
        val out = HashMap<String, Uri>()
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return out
        fun walk(docId: String, depth: Int) {
            if (depth > 4) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            runCatching {
                context.contentResolver.query(
                    children,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
                    null, null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val name = c.getString(1) ?: continue
                        if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) walk(id, depth + 1)
                        else if (name.endsWith(".lrc", ignoreCase = true)) {
                            out[name.dropLast(4).lowercase()] = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        }
                    }
                }
            }
        }
        walk(rootId, 0)
        return out
    }

    private companion object {
        const val KEY = "lrc_tree"

        /** 歌词文件常见 GBK 编码：先按 UTF-8 严格解码，失败再用 GB18030。 */
        fun decodeText(bytes: ByteArray): String {
            val data = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) bytes.copyOfRange(3, bytes.size) else bytes
            return try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString()
            } catch (e: CharacterCodingException) {
                String(data, Charset.forName("GB18030"))
            }
        }
    }
}
