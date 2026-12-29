package io.github.gwj0323.klang.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.edit
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import io.github.gwj0323.klang.model.Song
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * 把下载好的歌放进手机公共的 Music/Klang 目录，并登记到系统媒体库：
 * 曲库、文件管理器和其他播放器都能看到，卸载本应用后文件也还在。
 * 写自己创建的媒体文件不需要存储权限（Android 10 起）。
 */
class SharedMusic(private val context: Context, private val http: OkHttpClient) {
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("tagging", Context.MODE_PRIVATE)

    init {
        // 上次写标签写到一半进程没了：可能是这个文件让标签库崩溃，以后不再给它写，避免每次启动都闪退
        prefs.getString(KEY_BUSY, null)?.let { bad ->
            prefs.edit { putBoolean("skip:$bad", true).remove(KEY_BUSY) }
        }
    }

    /** 按文件头判断真实格式：平台给的地址后缀不一定对，后缀错了媒体库会认不出来。 */
    fun extensionOf(file: File, fallback: String): String {
        val h = ByteArray(12)
        val n = file.inputStream().use { it.read(h) }
        if (n < 12) return fallback
        fun ascii(from: Int, len: Int) = String(h, from, len, Charsets.ISO_8859_1)
        return when {
            ascii(0, 4) == "fLaC" -> "flac"
            ascii(4, 4) == "ftyp" -> "m4a"
            ascii(0, 4) == "OggS" -> "ogg"
            ascii(0, 4) == "RIFF" -> "wav"
            ascii(0, 3) == "ID3" -> "mp3"
            else -> fallback
        }
    }

    /** 把歌名、歌手、专辑和封面写进文件：平台给的音频大多没有标签，别的播放器只能显示文件名。失败不影响下载。 */
    fun writeTags(file: File, song: Song) {
        if (prefs.getBoolean("skip:${song.key}", false)) return
        val cover = io.github.gwj0323.klang.ui.hiResCover(song.coverUrl)?.let(::fetchCover)
        prefs.edit(commit = true) { putString(KEY_BUSY, song.key) }
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                // 标签库用完会自己关掉传进去的描述符，所以每次都给一份复制的
                val map = HashMap(TagLib.getMetadata(pfd.dup().detachFd(), false)?.propertyMap ?: HashMap())
                fun set(key: String, v: String) { if (v.isNotBlank()) map[key] = arrayOf(v) }
                set("TITLE", song.title)
                set("ARTIST", song.artist)
                set("ALBUM", song.album)
                if (!TagLib.savePropertyMap(pfd.dup().detachFd(), map)) Log.w(TAG, "标签没有写进去：${file.name}")
                if (cover != null) TagLib.savePictures(pfd.dup().detachFd(), arrayOf(Picture(cover.first, "", "Front Cover", cover.second)))
            }
        } catch (e: Exception) {
            Log.w(TAG, "写标签失败", e)
        } finally {
            prefs.edit(commit = true) { remove(KEY_BUSY) }
        }
    }

    private fun fetchCover(url: String): Pair<ByteArray, String>? = runCatching {
        http.newCall(Request.Builder().url(url).build()).execute().use { rsp ->
            if (!rsp.isSuccessful) return null
            val b = rsp.body.bytes()
            val mime = when {
                b.size < 8 || b.size > 5_000_000 -> null
                b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "image/jpeg"
                b[0] == 0x89.toByte() && b[1] == 0x50.toByte() -> "image/png"
                else -> null
            }
            mime?.let { b to it }
        }
    }.getOrNull()

    /** 复制进 Music/Klang。重名时系统会自动加 (1)。写完之前其他应用看不到半截文件。 */
    fun publish(file: File, song: Song, ext: String): Uri {
        val name = (song.artist.ifEmpty { "未知歌手" } + " - " + song.title)
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trimStart('.').take(80).trim()
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.$ext")
            put(MediaStore.Audio.Media.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "$FOLDER/")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("无法写入音乐目录")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("无法写入音乐目录")).use { out ->
                file.inputStream().use { it.copyTo(out, 256 * 1024) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return uri
    }

    /** 文件还在不在（可能被用户在文件管理器里删了）。查询出错时当作还在。 */
    fun exists(uri: Uri): Boolean = runCatching {
        resolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { it.moveToFirst() } ?: true
    }.getOrDefault(true)

    /** 真的打开一次：媒体库里有时会留着文件已经没了的记录。 */
    fun readable(uri: Uri): Boolean = runCatching { resolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)

    /** 删除文件；重装过应用后，以前下载的文件不再归本应用管，系统会拒绝。 */
    fun delete(uri: Uri): Boolean = runCatching { resolver.delete(uri, null, null) > 0 || !exists(uri) }.getOrDefault(false)

    companion object {
        const val FOLDER = "Music/Klang"
        private const val KEY_BUSY = "busy"
        private const val TAG = "SharedMusic"
    }
}
