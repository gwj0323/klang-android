package io.github.gwj0323.klang.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.lyrics.LyricLine
import io.github.gwj0323.klang.lyrics.LyricWord
import kotlin.math.PI
import kotlin.math.sin

/**
 * 逐字歌词的一行（只用于带逐字时间的行，普通行不走这里）。
 *
 * 画法：整行排版一次，然后按“字”切成小块单独画——
 * - 每个字先画暗色底，再按演唱进度画亮色，亮暗交界是一段柔和渐变（不是硬切）；
 * - 唱到的字轻轻上浮一点，唱完保持在上浮位置；
 * - 拖长音的字（≥ 1 秒）演唱时带一点辉光，越到中间越亮。
 * 当前行切走时，上浮和暗色底都用动画收回，不会突然跳一下。
 */
@Composable
fun KaraokeLine(line: LyricLine, positionMs: Long, isActive: Boolean, style: TextStyle, color: Color = Color.White) {
    val words = line.words ?: return
    // 当前行：未唱部分变暗；离开当前行：渐渐恢复整行同一亮度
    val focus by animateFloatAsState(if (isActive) 1f else 0f, Motion.emphasized(420), label = "karaoke-focus")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val liftPx = with(density) { 2.5.dp.toPx() }
    val fadePx = with(density) { 14.dp.toPx() }
    val glowPx = with(density) { 10.dp.toPx() }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth
        val text = line.wordText
        val layout = remember(text, widthPx, style) {
            measurer.measure(text, style, constraints = Constraints(maxWidth = widthPx))
        }
        val pieces = remember(layout, words) { buildPieces(layout, text, words) }
        // 和普通行一样高（上浮的几像素画在边界外，不占位置），逐字行和普通行行距一致
        val heightDp = with(density) { layout.size.height.toDp() }

        Canvas(Modifier.fillMaxWidth().height(heightDp)) {
            if (focus <= 0.001f) {
                // 普通状态（非当前行、动画已结束）：整行一次画完
                drawText(layout, color = color)
                return@Canvas
            }
            val dim = color.copy(alpha = color.alpha * (1f - 0.62f * focus))
            for (p in pieces) drawPiece(layout, p, positionMs, focus, dim, color, liftPx, fadePx, glowPx)
        }
    }
}

/** 一个字在某一排上的那一段（字被折行时会分成两段）。 */
@Immutable
private class Piece(
    val word: LyricWord,
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    /** 这一段在整个字里所占的进度区间（按宽度分配）。 */
    val from: Float,
    val to: Float,
    val longNote: Boolean,
)

private fun buildPieces(layout: TextLayoutResult, text: String, words: List<LyricWord>): List<Piece> {
    val out = ArrayList<Piece>(words.size + 2)
    // 各字在拼接文本里的下标（拼接时做过 trimStart，扣掉开头的空白）
    val joined = words.joinToString("") { it.text }
    var cursor = -(joined.length - joined.trimStart().length)
    for (w in words) {
        val s = cursor.coerceIn(0, text.length)
        cursor += w.text.length
        val e = cursor.coerceIn(0, text.length)
        if (e <= s) continue
        val firstLine = layout.getLineForOffset(s)
        val lastLine = layout.getLineForOffset(e - 1)
        val segs = ArrayList<Triple<Int, Float, Float>>()
        for (ln in firstLine..lastLine) {
            val a = if (ln == firstLine) layout.getHorizontalPosition(s, true) else layout.getLineLeft(ln)
            // 段尾：字的结尾还在这一排就取结尾位置，否则到这一排的行尾
            val b = if (ln == lastLine && e < text.length && layout.getLineForOffset(e) == ln) {
                layout.getHorizontalPosition(e, true)
            } else layout.getLineRight(ln)
            val l = minOf(a, b)
            val r = maxOf(a, b)
            if (r > l) segs += Triple(ln, l, r)
        }
        val total = segs.sumOf { (it.third - it.second).toDouble() }.toFloat().coerceAtLeast(1f)
        val longNote = w.endMs - w.startMs >= 1000 && w.text.trim().length <= 4
        var acc = 0f
        for ((ln, l, r) in segs) {
            val f0 = acc / total
            acc += r - l
            out += Piece(w, l, r, layout.getLineTop(ln), layout.getLineBottom(ln), f0, acc / total, longNote)
        }
    }
    return out
}

private fun easeOutCubic(x: Float): Float {
    val t = 1f - x.coerceIn(0f, 1f)
    return 1f - t * t * t
}

private fun DrawScope.drawPiece(
    layout: TextLayoutResult,
    p: Piece,
    positionMs: Long,
    focus: Float,
    dim: Color,
    lit: Color,
    liftPx: Float,
    fadePx: Float,
    glowPx: Float,
) {
    val w = p.word
    val dur = (w.endMs - w.startMs).coerceAtLeast(1)
    val wordProgress = ((positionMs - w.startMs).toFloat() / dur).coerceIn(0f, 1f)
    // 这一段自己的进度
    val span = (p.to - p.from).coerceAtLeast(1e-4f)
    val prog = ((wordProgress - p.from) / span).coerceIn(0f, 1f)
    // 上浮跟着整个字走，前 60% 的时间里升到位；离开当前行时随 focus 收回
    val lift = -liftPx * easeOutCubic(wordProgress / 0.6f) * focus
    translate(top = lift) {
        // 拖长音：字后面一团柔光，演唱到一半时最亮（画在裁剪区外，不会被字的边界切出硬边）
        if (p.longNote && positionMs in w.startMs until w.endMs) {
            val g = sin(PI * wordProgress).toFloat() * focus
            if (g > 0.02f) {
                val cx = (p.left + p.right) / 2
                val cy = (p.top + p.bottom) / 2
                val r = maxOf(p.right - p.left, p.bottom - p.top) * 0.75f + glowPx
                drawCircle(
                    Brush.radialGradient(listOf(lit.copy(alpha = 0.22f * g), lit.copy(alpha = 0f)), Offset(cx, cy), r),
                    radius = r,
                    center = Offset(cx, cy),
                )
            }
        }
        // 裁剪区随字一起上浮，左右按字的边界切（折行处不会串到别的字）
        clipRect(left = p.left, top = p.top, right = p.right, bottom = p.bottom) {
            drawText(layout, color = dim)
            if (prog <= 0f) return@clipRect
            if (prog >= 1f) {
                drawText(layout, color = lit)
            } else {
                val width = p.right - p.left
                val fade = minOf(fadePx, width)
                val edge = p.left - fade / 2 + (width + fade) * prog
                drawText(
                    layout,
                    brush = Brush.horizontalGradient(
                        0f to lit, 1f to lit.copy(alpha = 0f),
                        startX = edge - fade / 2, endX = edge + fade / 2, tileMode = TileMode.Clamp,
                    ),
                )
            }
        }
    }
}
