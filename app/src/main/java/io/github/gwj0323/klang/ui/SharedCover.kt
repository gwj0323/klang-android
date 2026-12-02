package io.github.gwj0323.klang.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/** 迷你播放器和播放页共用的封面过渡：两边各自所在的 AnimatedVisibility 作用域。 */
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalCoverVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val coverBounds = BoundsTransform { _, _ -> tween(380, easing = FastOutSlowInEasing) }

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
