package io.github.gwj0323.klang.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.gwj0323.klang.lyrics.LyricLine
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 歌词分享卡片：勾选最多 4 句，生成一张带封面、歌名和封面配色背景的图片，用系统分享发出去。
 */
@Composable
fun LyricShareDialog(song: Song, lines: List<LyricLine>, current: Int, palette: CoverPalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val texts = remember(lines) { lines.map { it.text }.withIndex().filter { it.value.isNotBlank() } }
    val selected = remember {
        mutableStateListOf<Int>().apply { if (current >= 0 && lines.getOrNull(current)?.text?.isNotBlank() == true) add(current) }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = texts.indexOfFirst { it.index >= current - 2 }.coerceAtLeast(0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分享歌词卡片") },
        text = {
            Column {
                // 预览
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(palette.colors.take(2).ifEmpty { CoverPalette.DEFAULT.colors.take(2) }), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val chosen = selected.sorted().mapNotNull { lines.getOrNull(it)?.text }
                    if (chosen.isEmpty()) Text("在下面勾选要分享的歌词", color = Color.White.copy(alpha = 0.7f))
                    chosen.forEach { Text(it, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium) }
                    Spacer(Modifier.height(6.dp))
                    Text("— ${song.title} · ${song.artist.ifEmpty { "未知歌手" }}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                if (texts.isEmpty()) {
                    Text("这首歌没有歌词", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("最多选 4 句（${selected.size}/4）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), state = listState) {
                        itemsIndexed(texts, key = { _, t -> t.index }) { _, t ->
                            val on = t.index in selected
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    if (on) selected.remove(t.index) else if (selected.size < 4) selected.add(t.index)
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(8.dp))
                                Text(t.value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(220.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = {
                val chosen = selected.sorted().mapNotNull { lines.getOrNull(it)?.text }
                scope.launch {
                    val cover = ArtworkCache.bitmapFor(context, song, large = true)
                    val intent = withContext(Dispatchers.Default) { buildShareIntent(context, song, chosen, palette, cover) }
                    context.startActivity(Intent.createChooser(intent, "分享歌词"))
                    onDismiss()
                }
            }) { Text("分享") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun buildShareIntent(context: Context, song: Song, lines: List<String>, palette: CoverPalette, cover: Bitmap?): Intent {
    val w = 1080
    val pad = 96f
    val textW = (w - pad * 2).toInt()
    val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 64f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFFFFF.toInt()
        textSize = 40f
    }
    val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FFFFFF.toInt()
        textSize = 34f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val lyricLayout = StaticLayout.Builder.obtain(lines.joinToString("\n"), 0, lines.joinToString("\n").length, lyricPaint, textW)
        .setLineSpacing(22f, 1f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    val meta = "${song.title}\n${song.artist.ifEmpty { "未知歌手" }}"
    val metaLayout = StaticLayout.Builder.obtain(meta, 0, meta.length, metaPaint, textW - 200).setLineSpacing(8f, 1f).build()

    val coverSize = 360f
    val h = (pad + coverSize + 80f + lyricLayout.height + 100f + maxOf(metaLayout.height.toFloat(), 160f) + pad).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val cols = palette.colors.ifEmpty { CoverPalette.DEFAULT.colors }
    c.drawPaint(Paint().apply {
        shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), cols.first().toArgb(), cols.getOrElse(1) { cols.first() }.toArgb(), Shader.TileMode.CLAMP)
    })
    // 封面（圆角）
    val rect = RectF(pad, pad, pad + coverSize, pad + coverSize)
    if (cover != null) {
        val save = c.save()
        val path = android.graphics.Path().apply { addRoundRect(rect, 36f, 36f, android.graphics.Path.Direction.CW) }
        c.clipPath(path)
        c.drawBitmap(cover, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        c.restoreToCount(save)
    } else {
        c.drawRoundRect(rect, 36f, 36f, Paint().apply { color = 0x33FFFFFF })
    }
    // 歌词
    c.save()
    c.translate(pad, pad + coverSize + 80f)
    lyricLayout.draw(c)
    c.restore()
    // 歌名 / 歌手 + 品牌
    val bottomY = pad + coverSize + 80f + lyricLayout.height + 100f
    c.drawRect(pad, bottomY - 40f, pad + 80f, bottomY - 34f, Paint().apply { color = palette.accent.toArgb() })
    c.save()
    c.translate(pad, bottomY)
    metaLayout.draw(c)
    c.restore()
    c.drawText("Klang", w - pad - brandPaint.measureText("Klang"), bottomY + 40f, brandPaint)

    val file = File(context.cacheDir, "share/lyric-card.png").apply { parentFile?.mkdirs() }
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    return Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, "${lines.joinToString(" / ")} —— ${song.title} · ${song.artist}")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
