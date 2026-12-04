package io.github.gwj0323.klang.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import io.github.gwj0323.klang.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** 从封面取出的几种颜色（沉浸背景用），对应 Windows 版“随封面主色变化的动态背景”。 */
data class CoverPalette(val colors: List<Color>, val accent: Color) {
    companion object {
        val DEFAULT = CoverPalette(
            listOf(Color(0xFF2B3A55), Color(0xFF3E5C76), Color(0xFF1D2D44), Color(0xFF51597A)),
            Color(0xFFA3C9EE),
        )
    }
}

@Composable
fun rememberCoverPalette(song: Song?): CoverPalette {
    val context = LocalContext.current
    var palette by remember { mutableStateOf(CoverPalette.DEFAULT) }
    LaunchedEffect(song?.key) {
        if (song == null) return@LaunchedEffect
        val bmp = ArtworkCache.bitmapFor(context, song, large = false) ?: return@LaunchedEffect
        palette = withContext(Dispatchers.Default) {
            val p = Palette.from(bmp).maximumColorCount(16).generate()
            val swatches = listOfNotNull(p.vibrantSwatch, p.darkVibrantSwatch, p.mutedSwatch, p.darkMutedSwatch, p.dominantSwatch, p.lightVibrantSwatch)
                .map { Color(it.rgb) }
                .distinct()
            if (swatches.isEmpty()) CoverPalette.DEFAULT
            else {
                // 背景压暗，保证白色文字可读；强调色提亮
                val bg = (swatches + swatches).take(4).map { darken(it, 0.55f) }
                val accent = (p.lightVibrantSwatch ?: p.vibrantSwatch ?: p.dominantSwatch)?.rgb?.let { lighten(Color(it)) } ?: CoverPalette.DEFAULT.accent
                CoverPalette(bg, accent)
            }
        }
    }
    return palette
}

private fun darken(c: Color, maxLightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(c.toArgb(), hsl)
    hsl[2] = hsl[2].coerceAtMost(maxLightness * 0.7f).coerceAtLeast(0.12f)
    hsl[1] = (hsl[1] * 0.9f).coerceAtMost(0.85f)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun lighten(c: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(c.toArgb(), hsl)
    hsl[2] = max(hsl[2], 0.72f)
    return Color(ColorUtils.HSLToColor(hsl))
}

/**
 * 流动背景：几团大的径向渐变沿各自的轨迹缓慢漂移，颜色随封面切换平滑过渡。
 * 播放时流动，暂停时减速。
 */
@Composable
fun FluidBackground(palette: CoverPalette, playing: Boolean, modifier: Modifier = Modifier) {
    val c0 by animateColorAsState(palette.colors.getOrElse(0) { Color.DarkGray }, Motion.emphasized(1200), label = "c0")
    val c1 by animateColorAsState(palette.colors.getOrElse(1) { Color.DarkGray }, Motion.emphasized(1200), label = "c1")
    val c2 by animateColorAsState(palette.colors.getOrElse(2) { Color.DarkGray }, Motion.emphasized(1200), label = "c2")
    val c3 by animateColorAsState(palette.colors.getOrElse(3) { Color.DarkGray }, Motion.emphasized(1200), label = "c3")

    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing) {
        var last = withFrameMillis { it }
        while (isActive) {
            withFrameMillis { now ->
                t += ((now - last) * if (playing) 1.0 else 0.25).toLong()
                last = now
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val s = t / 1000f
        drawRect(Color(0xFF0E1116))
        drawRect(Brush.verticalGradient(listOf(c2, c0)))
        fun blob(color: Color, cx: Float, cy: Float, r: Float) {
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = 0.85f), color.copy(alpha = 0f)), center = Offset(cx, cy), radius = r),
                radius = r,
                center = Offset(cx, cy),
            )
        }
        val r = max(w, h) * 0.65f
        blob(c1, w * (0.3f + 0.25f * sin(s * 0.13f)), h * (0.25f + 0.15f * cos(s * 0.11f)), r)
        blob(c3, w * (0.75f + 0.2f * cos(s * 0.09f)), h * (0.55f + 0.2f * sin(s * 0.07f)), r * 0.9f)
        blob(c0, w * (0.4f + 0.3f * sin(s * 0.05f + 2f)), h * (0.85f + 0.1f * cos(s * 0.12f)), r * 0.8f)
        blob(c2, w * (0.85f + 0.1f * sin(s * 0.08f + 1f)), h * (0.1f + 0.1f * sin(s * 0.1f)), r * 0.7f)
        // 整体压暗一层，保证歌词清晰
        drawRect(Color.Black.copy(alpha = 0.28f))
    }
}
