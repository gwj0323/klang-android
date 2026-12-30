package io.github.gwj0323.klang.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gwj0323.klang.graph

enum class HapticKind { Tap, LongPress, Toggle }

/** 触感反馈（设置里可关）。返回一个调用即震动的函数。 */
@Composable
fun rememberHaptics(): (HapticKind) -> Unit {
    val context = LocalContext.current
    val enabled by remember { context.graph.settings.haptics.flow }.collectAsStateWithLifecycle()
    return remember(context, enabled) { { kind -> if (enabled) vibrate(context, kind) } }
}

/**
 * 直接用马达，不走 View 的触感常量：那些常量在不少手机上没有对应的振动，调用了也没反应。
 * 仍按“触摸反馈”这一类来振，系统里关了触摸振动就不振。
 */
fun vibrate(context: Context, kind: HapticKind) {
    val vibrator = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }
    if (vibrator == null || !vibrator.hasVibrator()) return
    val id = if (kind == HapticKind.LongPress) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
    val unsupported = Build.VERSION.SDK_INT >= 30 && vibrator.areAllEffectsSupported(id) == Vibrator.VIBRATION_EFFECT_SUPPORT_NO
    val effect = if (unsupported) {
        VibrationEffect.createOneShot(if (kind == HapticKind.LongPress) 30 else 18, VibrationEffect.DEFAULT_AMPLITUDE)
    } else {
        VibrationEffect.createPredefined(id)
    }
    runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect)
        }
    }
}

/** 系统的“触摸振动”是不是关着（关着时应用里开了也不会振）。 */
fun systemHapticsOff(context: Context): Boolean =
    Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0
