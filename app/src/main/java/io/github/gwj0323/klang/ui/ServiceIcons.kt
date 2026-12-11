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
 * 三个平台的简约线条图标（24×24，2dp 描边，自绘，不用官方标志）：
 * 网易云 = 云朵，QQ 音乐 = 音符，B 站 = 带天线的小电视。
 */
object ServiceIcons {
    private fun line(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Netease: ImageVector by lazy {
        line(
            "Netease",
            // 云朵
            "M7 18.5h10.5a4 4 0 0 0 0.6-7.95 6 6 0 0 0-11.5 1.2A3.4 3.4 0 0 0 7 18.5z",
        )
    }

    val QQ: ImageVector by lazy {
        line(
            "QQMusic",
            // 符杆 + 符尾
            "M10 17.5V5l8-1.5v3.5l-8 1.5",
            // 符头
            "M10 17.5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0z",
        )
    }

    val Bili: ImageVector by lazy {
        line(
            "Bili",
            // 天线
            "M8 3.5l2.5 2.5",
            "M16 3.5l-2.5 2.5",
            // 屏幕
            "M6 6.5h12a3 3 0 0 1 3 3v7.5a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V9.5a3 3 0 0 1 3-3z",
            // 两只眼睛
            "M8.5 12v1.5",
            "M15.5 12v1.5",
        )
    }

    fun of(source: SongSource): ImageVector? = when (source) {
        SongSource.NETEASE -> Netease
        SongSource.QQ -> QQ
        SongSource.BILIBILI -> Bili
        SongSource.LOCAL -> null
    }

    /** 平台的点缀色（已登录时图标用这个颜色）。 */
    fun color(source: SongSource): Color = when (source) {
        SongSource.NETEASE -> Color(0xFFE5484D)
        SongSource.QQ -> Color(0xFF30A46C)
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
