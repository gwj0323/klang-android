package io.github.gwj0323.klang.model

import android.content.ContentUris
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

enum class SongSource(val key: String) {
    LOCAL("local"),
    NETEASE("netease"),
    QQ("qq");

    companion object {
        fun of(key: String?): SongSource? = entries.firstOrNull { it.key == key }
    }
}

/**
 * 一首歌：本地（MediaStore）或云端（网易云 / QQ 音乐）。未知的歌手 / 专辑用空字符串，界面负责占位文字。
 * 云端歌曲的播放地址在播放服务里按需解析（地址会过期），这里只保存歌曲 ID。
 */
data class Song(
    val source: SongSource,
    /** 本地：MediaStore ID；网易云：歌曲 ID；QQ 音乐：歌曲 mid。 */
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** 云端封面地址（本地歌曲为空，封面从文件内嵌图取）。 */
    val coverUrl: String? = null,
    val localUri: Uri? = null,
    val albumId: Long = 0,
    val mimeType: String? = null,
    /** QQ 音乐的媒体文件 mid（拼音频文件名要用）。 */
    val mediaMid: String? = null,
) {
    /** 全局唯一键，也是播放队列里的 mediaId。 */
    val key: String get() = "${source.key}:$id"

    val isLocal: Boolean get() = source == SongSource.LOCAL

    /** 播放地址：本地是 content://，云端是 klang://来源/ID（播放服务解析成真实地址）。 */
    val playUri: Uri
        get() = when (source) {
            SongSource.LOCAL -> localUri!!
            SongSource.QQ -> ("klang://qq/$id" + (mediaMid?.let { "?mm=$it" } ?: "")).toUri()
            SongSource.NETEASE -> "klang://netease/$id".toUri()
        }

    /** 通知栏 / 锁屏用的封面。 */
    val artworkUri: Uri?
        get() = when {
            !coverUrl.isNullOrEmpty() -> coverUrl.toUri()
            isLocal && albumId != 0L -> ContentUris.withAppendedId(ALBUM_ART_BASE, albumId)
            else -> null
        }

    fun toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_SOURCE, source.key)
            putString(EXTRA_ID, id)
            putLong(EXTRA_DURATION, durationMs)
            coverUrl?.let { putString(EXTRA_COVER, it) }
            localUri?.let { putString(EXTRA_LOCAL_URI, it.toString()) }
            putLong(EXTRA_ALBUM_ID, albumId)
            mediaMid?.let { putString(EXTRA_MEDIA_MID, it) }
        }
        return MediaItem.Builder()
            .setMediaId(key)
            .setUri(playUri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(playUri).setExtras(extras).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist.ifEmpty { null })
                    .setAlbumTitle(album.ifEmpty { null })
                    .setArtworkUri(artworkUri)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    companion object {
        private val ALBUM_ART_BASE: Uri = "content://media/external/audio/albumart".toUri()

        const val EXTRA_SOURCE = "klang.source"
        const val EXTRA_ID = "klang.id"
        const val EXTRA_DURATION = "klang.duration"
        const val EXTRA_COVER = "klang.cover"
        const val EXTRA_LOCAL_URI = "klang.local_uri"
        const val EXTRA_ALBUM_ID = "klang.album_id"
        const val EXTRA_MEDIA_MID = "klang.media_mid"

        /** 从播放队列里的 MediaItem 还原歌曲（队列恢复、当前曲目信息都靠它）。 */
        fun fromMediaItem(item: MediaItem): Song? {
            val md = item.mediaMetadata
            val ex = md.extras ?: item.requestMetadata.extras ?: return null
            val source = SongSource.of(ex.getString(EXTRA_SOURCE)) ?: return null
            val id = ex.getString(EXTRA_ID) ?: return null
            return Song(
                source = source,
                id = id,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                durationMs = ex.getLong(EXTRA_DURATION),
                coverUrl = ex.getString(EXTRA_COVER),
                localUri = ex.getString(EXTRA_LOCAL_URI)?.toUri(),
                albumId = ex.getLong(EXTRA_ALBUM_ID),
                mediaMid = ex.getString(EXTRA_MEDIA_MID),
            )
        }
    }
}

/** 云端歌单。 */
data class CloudPlaylist(
    val source: SongSource,
    val id: String,
    val name: String,
    val trackCount: Int,
    val coverUrl: String?,
    /** “我喜欢的音乐” / “我喜欢”。 */
    val isLiked: Boolean = false,
)

/** 歌词三件套：主歌词（LRC / 增强 LRC）、翻译、罗马音。 */
data class LyricBundle(val lrc: String, val trans: String = "", val roma: String = "") {
    val isEmpty: Boolean get() = lrc.isBlank()

    companion object {
        val EMPTY = LyricBundle("")
    }
}

/** 一条评论。 */
data class Comment(
    val nickname: String,
    val avatarUrl: String?,
    val content: String,
    val likes: Long,
    val timeMs: Long,
    val replyTo: String?,
)
