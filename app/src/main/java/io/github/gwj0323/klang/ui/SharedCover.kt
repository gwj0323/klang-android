package io.github.gwj0323.klang.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density

/** 全应用统一的非线性曲线（Material 3 emphasized）：起步快、收尾慢，没有匀速段。 */
object Motion {
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    fun <T> emphasized(durationMillis: Int, delayMillis: Int = 0): TweenSpec<T> = tween(durationMillis, delayMillis, Emphasized)
    fun <T> decelerate(durationMillis: Int, delayMillis: Int = 0): TweenSpec<T> = tween(durationMillis, delayMillis, EmphasizedDecelerate)
    fun <T> accelerate(durationMillis: Int, delayMillis: Int = 0): TweenSpec<T> = tween(durationMillis, delayMillis, EmphasizedAccelerate)

    /** 封面在迷你播放器和播放页之间飞行的时长。 */
    const val COVER_MS = 420
}

/** 迷你播放器和播放页共用的封面过渡：两边各自所在的 AnimatedVisibility 作用域。 */
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalCoverVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val coverBounds = BoundsTransform { _, _ -> Motion.emphasized(Motion.COVER_MS) }

/** 给当前歌曲的封面加上共享元素过渡；不在过渡作用域里时什么也不做。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCover(key: String): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val visibility = LocalCoverVisibility.current ?: return this
    return with(shared) {
        this@sharedCover.sharedElement(
            rememberSharedContentState("cover:$key"),
            animatedVisibilityScope = visibility,
            boundsTransform = coverBounds,
        )
    }
}

/**
 * 封面圆角跟着过渡一起变：显示时是 [visiblePercent]，进出场时从 / 到 [hiddenPercent]。
 * 迷你播放器 50%（圆形）↔ 播放页 6%（圆角方形），飞行过程中逐渐过渡，而不是到终点瞬间切换。
 */
@Composable
fun coverShape(visiblePercent: Float, hiddenPercent: Float): Shape {
    val visibility = LocalCoverVisibility.current ?: return RoundedCornerShape(PercentCorner(visiblePercent))
    val percent by visibility.transition.animateFloat(
        transitionSpec = { Motion.emphasized(Motion.COVER_MS) },
        label = "cover-corner",
    ) { if (it == EnterExitState.Visible) visiblePercent else hiddenPercent }
    return RoundedCornerShape(PercentCorner(percent))
}

/** 按短边百分比算圆角（可以是小数，动画时连续变化；50% = 圆形）。 */
private data class PercentCorner(val percent: Float) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float = shapeSize.minDimension * percent / 100f
}
