package io.github.gwj0323.klang.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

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

/** 跟随系统深浅色；Android 12+ 使用 Material You 动态取色，对应 Windows 版“使用系统主题”。 */
@Composable
fun KlangTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
