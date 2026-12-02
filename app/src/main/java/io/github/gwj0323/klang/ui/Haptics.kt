package io.github.gwj0323.klang.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gwj0323.klang.graph

enum class HapticKind { Tap, LongPress, Toggle }

/** 触感反馈（设置里可关）。返回一个调用即震动的函数。 */
@Composable
fun rememberHaptics(): (HapticKind) -> Unit {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val enabled by remember { context.graph.settings.haptics.flow }.collectAsStateWithLifecycle()
    return remember(haptic, enabled) {
        { kind ->
            if (enabled) haptic.performHapticFeedback(
                when (kind) {
                    HapticKind.Tap -> HapticFeedbackType.ContextClick
                    HapticKind.LongPress -> HapticFeedbackType.LongPress
                    HapticKind.Toggle -> HapticFeedbackType.ToggleOn
                }
            )
        }
    }
}
