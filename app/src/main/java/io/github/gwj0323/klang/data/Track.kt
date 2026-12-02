package io.github.gwj0323.klang.data

import android.content.ContentUris
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** 一首本地歌曲（来自 MediaStore）。未知的歌手 / 专辑用空字符串表示，界面负责显示占位文字。 */
data class Track(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val mimeType: String?,
) {
    /** 系统为专辑生成的封面；通知栏和锁屏用它。 */
    val albumArtUri: Uri
        get() = ContentUris.withAppendedId(ALBUM_ART_BASE, albumId)

    /** 播放队列里用曲目 URI 作为 mediaId，播放服务据此还原出可播放的 URI。 */
    val mediaId: String
        get() = uri.toString()

    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist.ifEmpty { null })
                .setAlbumTitle(album.ifEmpty { null })
                .setArtworkUri(albumArtUri)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
        )
        .build()

    private companion object {
        val ALBUM_ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")
    }
}
