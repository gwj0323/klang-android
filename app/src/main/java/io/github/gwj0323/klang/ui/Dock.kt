package io.github.gwj0323.klang.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.lerp
import io.github.gwj0323.klang.PlayerUiState

/**
 * 监听页面滚动，决定底栏是否收起：
 * 内容往上走（向下浏览）就收起；列表已经到顶、手指还在往下拉（向上滑动到顶部）就还原。
 * 挂在列表和标题栏之间，所以“到顶后多出来的下拉”会先经过这里，再交给大标题 / 下拉刷新。
 */
class DockScroll : NestedScrollConnection {
    var compact by mutableStateOf(false)

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y < -1f) compact = true
        else if (available.y > 0.5f) compact = false
        return Offset.Zero
    }
}

val LocalDockScroll = staticCompositionLocalOf<DockScroll?> { null }

@Composable
fun ProvideDockScroll(dock: DockScroll, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDockScroll provides dock, content = content)

/** 页面内容外包一层，让滚动经过 [DockScroll]。 */
@Composable
fun DockScrollArea(content: @Composable () -> Unit) {
    val dock = LocalDockScroll.current
    if (dock == null) content() else Box(Modifier.nestedScroll(dock)) { content() }
}

/**
 * 悬浮底栏。展开：上面迷你播放器，下面标签栏 + 搜索按钮。
 * 收起（向下滚动时，类似 Apple Music）：一行三个——当前标签的圆形按钮、迷你播放器胶囊、搜索按钮。
 * 两种形态之间用同一个进度值插值位置和宽度，迷你播放器是同一个组件移动过去，封面共享动画不受影响。
 */
@Composable
fun GlassDock(
    compact: Boolean,
    player: PlayerUiState,
    tabItems: List<TabItem>,
    selected: Int,
    searchSelected: Boolean,
    onSelect: (Int) -> Unit,
    onSearch: () -> Unit,
    onExpand: () -> Unit,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p by animateFloatAsState(if (compact) 1f else 0f, Motion.emphasized(420), label = "dock")
    val haptic = rememberHaptics()
    val hasSong = player.song != null
    // 标签栏、搜索按钮、迷你播放器同一高度
    val circle = DockHeight
    val gap = DockGap
    val mini = DockHeight

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val full = maxWidth
        val expandedHeight = if (hasSong) mini + gap + circle else circle
        Box(Modifier.fillMaxWidth().height(lerp(expandedHeight, circle, p))) {
            val tabFull = full - circle - gap
            GlassTabBar(
                items = tabItems,
                selected = selected,
                onSelect = { haptic(HapticKind.Tap); onSelect(it) },
                fullWidth = tabFull,
                collapse = p,
                onExpand = onExpand,
                modifier = Modifier.align(Alignment.BottomStart).zIndex(1f).width(lerp(tabFull, circle, p)),
            )
            GlassCircleButton(
                icon = Icons.Default.Search,
                description = "搜索",
                selected = searchSelected,
                onClick = { haptic(HapticKind.Tap); onSearch() },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
            // 没有歌时展开态不显示迷你播放器，收起态显示“未在播放”占位
            if (hasSong || p > 0.01f) {
                GlassMiniPlayer(
                    state = player,
                    compact = compact,
                    onOpen = onOpenPlayer,
                    onTogglePlay = { haptic(HapticKind.Tap); onTogglePlay() },
                    onNext = { haptic(HapticKind.Tap); onNext() },
                    onPrevious = { haptic(HapticKind.Tap); onPrevious() },
                    modifier = Modifier
                        .offset(x = lerp(0.dp, circle + gap, p), y = lerp(0.dp, (circle - mini) / 2, p))
                        .width(lerp(full, full - (circle + gap) * 2, p))
                        .graphicsLayer { if (!hasSong) alpha = p },
                )
            }
        }
    }
}
