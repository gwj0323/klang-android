package io.github.gwj0323.klang.data

import android.content.Context
import android.os.StatFs
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 存储占用的一类。 */
enum class StorageKind(val label: String, val hint: String, val clearable: Boolean) {
    AUDIO("歌曲缓存", "听过的云端歌曲，再听时不用重新下载", true),
    DOWNLOADS("已下载歌曲", "保存在手机的 Music/Klang 文件夹", false),
    IMAGES("封面图片", "歌单、专辑和歌手图片", true),
    LYRICS("歌词", "下载过的歌词和翻译", true),
    LISTS("歌单列表", "首页和歌单内容的离线副本", true),
    OTHER("其他", "临时文件、分享图片、崩溃日志等", true),
}

data class StorageUsage(
    val parts: Map<StorageKind, Long>,
    /** 手机剩余空间。 */
    val freeBytes: Long,
    val totalBytes: Long,
) {
    val appTotal: Long get() = parts.values.sum()
}

@androidx.annotation.OptIn(UnstableApi::class)
object StorageScanner {
    private fun sizeOf(f: File?): Long {
        if (f == null || !f.exists()) return 0
        if (f.isFile) return f.length()
        return f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun scan(context: Context): StorageUsage = withContext(Dispatchers.IO) {
        val g = context.graph
        val cache = context.cacheDir
        val files = context.filesDir
        val audio = runCatching { g.audioCache.cacheSpace }.getOrDefault(sizeOf(File(cache, "audio")))
        val images = sizeOf(File(cache, "image_cache"))
        val other = (cache.listFiles().orEmpty().filter { it.name != "audio" && it.name != "image_cache" }.sumOf { sizeOf(it) }) +
            sizeOf(File(files, "crash"))
        val stat = runCatching { StatFs(files.absolutePath) }.getOrNull()
        StorageUsage(
            parts = linkedMapOf(
                StorageKind.AUDIO to audio,
                StorageKind.DOWNLOADS to g.downloads.totalBytes,
                StorageKind.IMAGES to images,
                StorageKind.LYRICS to sizeOf(File(files, "lyrics")),
                StorageKind.LISTS to sizeOf(File(files, "cloud_lists")),
                StorageKind.OTHER to other,
            ),
            freeBytes = stat?.availableBytes ?: 0,
            totalBytes = stat?.totalBytes ?: 0,
        )
    }

    /** 清理一类缓存，返回释放的字节数。下载的歌曲不在这里删（到下载管理里删）。 */
    suspend fun clear(context: Context, kind: StorageKind): Long = withContext(Dispatchers.IO) {
        val before = scan(context).parts[kind] ?: 0
        val g = context.graph
        when (kind) {
            StorageKind.AUDIO -> g.audioCache.let { c -> c.keys.toList().forEach { runCatching { c.removeResource(it) } } }
            StorageKind.IMAGES -> {
                val loader = coil3.SingletonImageLoader.get(context)
                loader.diskCache?.clear()
                loader.memoryCache?.clear()
            }
            StorageKind.LYRICS -> File(context.filesDir, "lyrics").listFiles()?.forEach { it.deleteRecursively() }
            StorageKind.LISTS -> File(context.filesDir, "cloud_lists").listFiles()?.forEach { it.deleteRecursively() }
            StorageKind.OTHER -> {
                context.cacheDir.listFiles()?.filter { it.name != "audio" && it.name != "image_cache" }?.forEach { it.deleteRecursively() }
                File(context.filesDir, "crash").listFiles()?.forEach { it.delete() }
            }
            StorageKind.DOWNLOADS -> Unit
        }
        val after = scan(context).parts[kind] ?: 0
        (before - after).coerceAtLeast(0)
    }

    fun format(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
        else -> "$bytes B"
    }
}
