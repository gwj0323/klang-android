package io.github.gwj0323.klang.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.SubcomposeAsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** 本地封面缩略图缓存：由系统 MediaStore 从音频文件里取内嵌封面并缩放。 */
object ArtworkCache {
    private val cache = LruCache<String, Bitmap>(120)
    private val misses: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun bucket(large: Boolean) = if (large) 1024 else 192

    fun peek(uri: Uri, px: Int): Bitmap? = cache.get("$uri@$px")

    suspend fun loadLocal(context: Context, uri: Uri, px: Int): Bitmap? {
        val key = "$uri@$px"
        cache.get(key)?.let { return it }
        if (key in misses) return null
        val bmp = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(px, px), null) }.getOrNull()
        }
        if (bmp != null) cache.put(key, bmp) else misses += key
        return bmp
    }

    /** 取一首歌的封面位图（取主色、做背景用）：本地取内嵌图，云端经 Coil 下载。 */
    suspend fun bitmapFor(context: Context, song: Song, large: Boolean = true): Bitmap? {
        val px = bucket(large)
        song.localUri?.let { return loadLocal(context, it, px) }
        val url = song.coverUrl ?: return null
        val req = ImageRequest.Builder(context).data(url).size(px).allowHardware(false).build()
        return (context.imageLoader.execute(req) as? SuccessResult)?.image?.toBitmap()
    }
}

/** 一首歌的封面：本地歌曲取内嵌封面，云端歌曲加载封面地址。 */
@Composable
fun SongArtwork(song: Song?, shape: Shape, modifier: Modifier = Modifier, large: Boolean = false) {
    when {
        song == null -> Placeholder(shape, modifier)
        song.localUri != null -> LocalArtwork(song.localUri, shape, modifier, large)
        else -> RemoteArtwork(song.coverUrl, shape, modifier)
    }
}

@Composable
fun RemoteArtwork(url: String?, shape: Shape, modifier: Modifier = Modifier) {
    if (url.isNullOrEmpty()) {
        Placeholder(shape, modifier)
        return
    }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        loading = { Placeholder(shape, Modifier.fillMaxSize()) },
        error = { Placeholder(shape, Modifier.fillMaxSize()) },
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
private fun LocalArtwork(uri: Uri, shape: Shape, modifier: Modifier, large: Boolean) {
    val context = LocalContext.current
    val px = ArtworkCache.bucket(large)
    val bitmap by produceState<ImageBitmap?>(initialValue = ArtworkCache.peek(uri, px)?.asImageBitmap(), uri, px) {
        value = (ArtworkCache.peek(uri, px) ?: ArtworkCache.loadLocal(context, uri, px))?.asImageBitmap()
    }
    val b = bitmap
    if (b == null) {
        Placeholder(shape, modifier)
    } else {
        Image(
            bitmap = b,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
        )
    }
}

@Composable
private fun Placeholder(shape: Shape, modifier: Modifier) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(0.4f),
        )
    }
}
