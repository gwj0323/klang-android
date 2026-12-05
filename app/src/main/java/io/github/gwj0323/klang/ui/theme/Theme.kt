package io.github.gwj0323.klang.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils

// Android 12 以下没有系统取色时用的北欧冷色调，与 Windows 版的配色一致的方向
private val LightColors = lightColorScheme(
    primary = Color(0xFF3B5B7A),
    secondary = Color(0xFF56687A),
    tertiary = Color(0xFF6B5C7B),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA3C9EE),
    secondary = Color(0xFFBCC8D6),
    tertiary = Color(0xFFD5BEE6),
)

/** 取 seed 的色相 / 饱和度，换成指定亮度。 */
private fun tone(seed: Color, lightness: Float, maxSat: Float = 0.75f): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    hsl[1] = hsl[1].coerceIn(0.25f, maxSat)
    hsl[2] = lightness
    return Color(ColorUtils.HSLToColor(hsl))
}

/** 用封面主色替换强调色（主色、主色容器），背景和文字保持系统配色，保证可读。 */
private fun ColorScheme.withSeed(seed: Color, dark: Boolean): ColorScheme =
    if (dark) copy(
        primary = tone(seed, 0.74f),
        onPrimary = tone(seed, 0.16f),
        primaryContainer = tone(seed, 0.26f, 0.5f),
        onPrimaryContainer = tone(seed, 0.88f),
    ) else copy(
        primary = tone(seed, 0.36f),
        onPrimary = Color.White,
        primaryContainer = tone(seed, 0.88f, 0.6f),
        onPrimaryContainer = tone(seed, 0.18f),
    )

/**
 * 跟随系统深浅色；Android 12+ 使用 Material You 动态取色，对应 Windows 版“使用系统主题”。
 * seed 不为空时，强调色跟随当前歌曲封面（换歌时平滑过渡）。
 */
/** 当前是否深色（用户可在设置里强制深 / 浅色，不能直接用 isSystemInDarkTheme）。 */
val LocalDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun KlangTheme(seed: Color? = null, darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val dark = darkTheme
    val context = LocalContext.current
    val base = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    val target = if (seed != null) base.withSeed(seed, dark) else base
    val spec = tween<Color>(600, easing = io.github.gwj0323.klang.ui.Motion.Emphasized)
    val primary by animateColorAsState(target.primary, spec, label = "primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "onPrimaryContainer")
    val scheme = target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
    )
    MaterialTheme(colorScheme = scheme) {
        // 不在 Surface 里的文字和图标（玻璃迷你播放条、悬浮控件等）默认是黑色，暗色模式下会看不见；
        // 这里统一给一个跟随深浅色的默认前景色
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, LocalDarkTheme provides dark, content = content)
    }
}
