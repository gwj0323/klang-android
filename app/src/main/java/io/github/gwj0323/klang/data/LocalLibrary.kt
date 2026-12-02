package io.github.gwj0323.klang.data

import android.content.ContentUris
import android.content.Context
import android.icu.text.Collator
import android.provider.MediaStore
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 通过 MediaStore 读取本机音乐。系统已经替我们扫描过存储并解析了标签，
 * 这里只做一次查询，不碰文件本身，所以只需要 READ_MEDIA_AUDIO 权限。
 */
class LocalLibrary(private val context: Context) {

    suspend fun queryTracks(): List<Song> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.RELATIVE_PATH,
        )
        // 只要“音乐”，并跳过几秒长的提示音
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val args = arrayOf(MIN_DURATION_MS.toString())

        val tracks = ArrayList<Song>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val fileName = c.getString(nameCol)
                val title = clean(c.getString(titleCol))
                    .ifEmpty { fileName?.substringBeforeLast('.').orEmpty() }
                tracks += Song(
                    source = SongSource.LOCAL,
                    id = id.toString(),
                    localUri = ContentUris.withAppendedId(collection, id),
                    title = title,
                    artist = clean(c.getString(artistCol)),
                    album = clean(c.getString(albumCol)),
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durationCol),
                    mimeType = c.getString(mimeCol),
                    dateAdded = c.getLong(addedCol),
                    folder = c.getString(pathCol)?.trimEnd('/'),
                    fileName = fileName,
                )
            }
        }

        // 按当前语言排序：中文环境下按拼音
        val collator = Collator.getInstance(Locale.getDefault())
        tracks.sortWith { a, b -> collator.compare(a.title, b.title) }
        tracks
    }

    private fun clean(s: String?): String {
        val v = s?.trim().orEmpty()
        return if (v == MediaStore.UNKNOWN_STRING) "" else v
    }

    private companion object {
        const val MIN_DURATION_MS = 5_000L
    }
}
