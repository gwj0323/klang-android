package io.github.gwj0323.klang.ui

import android.content.Context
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** 封面缩略图缓存：由系统 MediaStore 从音频文件里取内嵌封面并缩放。 */
private object ArtworkCache {
    private val cache = LruCache<String, ImageBitmap>(120)
    private val misses: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** 只分两档尺寸，列表和大图各自复用。 */
    fun bucket(large: Boolean) = if (large) 1024 else 192

    fun peek(uri: Uri, px: Int): ImageBitmap? = cache.get("$uri@$px")

    suspend fun load(context: Context, uri: Uri, px: Int): ImageBitmap? {
        val key = "$uri@$px"
        cache.get(key)?.let { return it }
        if (key in misses) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(uri, Size(px, px), null).asImageBitmap()
            }.getOrNull()
        }?.also { cache.put(key, it) } ?: run {
            misses += key
            null
        }
    }
}

@Composable
fun Artwork(
    uri: Uri?,
    shape: Shape,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val context = LocalContext.current
    val px = ArtworkCache.bucket(large)
    val bitmap by produceState(initialValue = uri?.let { ArtworkCache.peek(it, px) }, uri, px) {
        value = uri?.let { ArtworkCache.peek(it, px) ?: ArtworkCache.load(context, it, px) }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(
                bitmap = b,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(0.4f),
            )
        }
    }
}
