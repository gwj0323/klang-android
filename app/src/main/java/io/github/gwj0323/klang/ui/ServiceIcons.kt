package io.github.gwj0323.klang.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import io.github.gwj0323.klang.model.SongSource

/**
 * 三个平台的图标（24×24，画在平台色圆底上的单色图形，自绘的简化造型）：
 * 网易云 = 圆环里一个卷起的音符，QQ 音乐 = 带弧形符尾的八分音符，B 站 = 带天线的小电视。
 */
object ServiceIcons {
    private class Glyph(val strokes: List<String> = emptyList(), val fills: List<String> = emptyList(), val width: Float = 2.2f)

    private fun build(name: String, g: Glyph): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            g.fills.forEach { d -> addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black)) }
            g.strokes.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = g.width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Netease: ImageVector by lazy {
        build(
            "Netease",
            Glyph(
                strokes = listOf(
                    // 外圈：从左上起笔，逆时针绕一大圈，到右上收笔（顶上留一个缺口）
                    "M7.6 6.4A7.6 7.6 0 1 0 17.4 7.2",
                    // 里面的音符：小圆圈（符头）……
                    "M13.9 13.4A2.5 2.5 0 1 1 11.4 10.9",
                    // ……右侧向上的符杆，从缺口穿出后向左卷回，接上外圈的走势
                    "M13.9 13.4V8.4C13.9 6.3 12.6 5.1 10.6 5.3",
                ),
                width = 2f,
            ),
        )
    }

    val QQ: ImageVector by lazy {
        build(
            "QQMusic",
            Glyph(
                // 实心符头
                fills = listOf("M12.1 16.4a2.8 2.6 0 1 1-5.6 0 2.8 2.6 0 1 1 5.6 0z"),
                strokes = listOf(
                    // 符杆
                    "M12 16.4V4.8",
                    // 弧形符尾：先向右下甩出，再往回勾
                    "M12 4.8c0.5 2.2 2.4 3.2 4.1 4.3 1.5 1 1.8 2.9 0.9 4.5",
                ),
            ),
        )
    }

    val Bili: ImageVector by lazy {
        build(
            "Bili",
            Glyph(
                strokes = listOf(
                    // 天线
                    "M8 3.5l2.5 2.5",
                    "M16 3.5l-2.5 2.5",
                    // 屏幕
                    "M6 6.5h12a3 3 0 0 1 3 3v7.5a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V9.5a3 3 0 0 1 3-3z",
                    // 两只眼睛
                    "M8.5 12v1.5",
                    "M15.5 12v1.5",
                ),
                width = 2f,
            ),
        )
    }

    fun of(source: SongSource): ImageVector? = when (source) {
        SongSource.NETEASE -> Netease
        SongSource.QQ -> QQ
        SongSource.BILIBILI -> Bili
        SongSource.LOCAL -> null
    }

    /** 平台色（已登录时作为图标的圆底）。 */
    fun color(source: SongSource): Color = when (source) {
        SongSource.NETEASE -> Color(0xFFEC4141)
        SongSource.QQ -> Color(0xFF31C27C)
        SongSource.BILIBILI -> Color(0xFFFB7299)
        SongSource.LOCAL -> Color.Gray
    }

    fun name(source: SongSource): String = when (source) {
        SongSource.NETEASE -> "网易云音乐"
        SongSource.QQ -> "QQ 音乐"
        SongSource.BILIBILI -> "哔哩哔哩"
        SongSource.LOCAL -> "本地"
    }
}
