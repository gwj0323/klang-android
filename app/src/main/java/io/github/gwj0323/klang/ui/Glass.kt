package io.github.gwj0323.klang.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import io.github.gwj0323.klang.PlayerUiState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** 页面内容的“背景层”：悬浮的玻璃控件从这里取像，做折射和模糊。 */
val LocalBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * 液态玻璃表面：对身后的内容做 vibrancy（提饱和）+ 模糊 + 透镜折射（Android 13+），
 * 再叠一层很淡的底色和高光。没有 backdrop 时退化为半透明底色。
 */
/** 设置里的“液态玻璃”开关。 */
val LocalGlassEnabled = staticCompositionLocalOf { true }

@Composable
fun Modifier.liquidGlass(shape: Shape, strong: Boolean = true): Modifier {
    val backdrop = LocalBackdrop.current
    val dark = io.github.gwj0323.klang.ui.theme.LocalDarkTheme.current
    val tint = if (dark) Color(0xFF1C1C1E).copy(alpha = 0.42f) else Color.White.copy(alpha = 0.38f)
    if (!LocalGlassEnabled.current) {
        // 关闭液态玻璃：不取背景、不折射，用接近不透明的面板色 + 一圈细描边
        val scheme = MaterialTheme.colorScheme
        return this
            .clip(shape)
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.97f))
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.6f), shape)
    }
    if (backdrop == null) return this.clip(shape).background(tint.copy(alpha = 0.85f))
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(if (strong) 6.dp.toPx() else 3.dp.toPx())
            // 色散要多采样三次，开销大、肉眼几乎看不出来，关掉
            lens(refractionHeight = 18.dp.toPx(), refractionAmount = (if (strong) 36 else 24).dp.toPx(), chromaticAberration = false)
        },
        onDrawSurface = { drawRect(tint) },
        // 不画外阴影：底栏淡入淡出时，阴影会先于玻璃出现，在屏幕底部闪一下
        shadow = null,
    )
}

/** iOS 式点击反馈：按下缩小、松手回弹，没有水波纹（播放 / 暂停这类按钮用水波纹会出现方形阴影）。 */
@Composable
fun Modifier.bouncyClick(enabled: Boolean = true, pressedScale: Float = 0.86f, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) pressedScale else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "bouncy")
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
}

/** 播放 / 暂停图标：切换时缩放 + 淡入淡出，而不是生硬地换图。 */
@Composable
fun PlayPauseIcon(isPlaying: Boolean, tint: Color, size: androidx.compose.ui.unit.Dp) {
    androidx.compose.animation.AnimatedContent(
        targetState = isPlaying,
        transitionSpec = {
            (androidx.compose.animation.scaleIn(initialScale = 0.6f) + androidx.compose.animation.fadeIn()) togetherWith
                (androidx.compose.animation.scaleOut(targetScale = 0.6f) + androidx.compose.animation.fadeOut())
        },
        label = "play-pause",
    ) { playing ->
        Icon(
            if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (playing) "暂停" else "播放",
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
fun ProvideBackdrop(backdrop: LayerBackdrop, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBackdrop provides backdrop, content = content)
}

data class TabItem(val label: String, val icon: ImageVector)

/**
 * 悬浮玻璃标签栏（iOS 26/27 风格）：
 * - 整条胶囊是液态玻璃，选中项下面有一块玻璃“气泡”；
 * - 按住后左右拖动，气泡跟着手指连续移动（按住时气泡和整条栏略微放大），手指下的图标实时高亮；
 * - 松手后气泡用弹簧吸附到最近的标签并切换。轻点也可以直接切换。
 */
@Composable
fun GlassTabBar(
    items: List<TabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fullWidth: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
    collapse: Float = 0f,
    onExpand: () -> Unit = {},
) {
    val collapsed = collapse > 0.5f
    val scope = rememberCoroutineScope()
    // 气泡位置（以“第几个标签”为单位的浮点数）。拖动时手指位置直接写进去，松手后弹簧动画接管
    val pos = remember { Animatable(selected.coerceAtLeast(0).toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    // 外部切换（比如从别处跳到某个标签）时，气泡滑过去
    LaunchedEffect(selected) {
        if (!dragging && selected >= 0) pos.animateTo(selected.toFloat(), spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
    }
    val barScale by animateFloatAsState(if (dragging) 1.03f else 1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "bar-scale")
    val pillScale by animateFloatAsState(if (dragging) 1.12f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "pill-scale")
    val shape = RoundedCornerShape(50)
    val dark = io.github.gwj0323.klang.ui.theme.LocalDarkTheme.current
    val content = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val pillColor = if (dark) Color.White.copy(alpha = 0.16f) else accent.copy(alpha = 0.13f)
    val last = (items.size - 1).toFloat()
    // 只有高亮的标签变了才重组；气泡逐帧移动只走绘制阶段，不触发重组
    val active by remember(selected) { androidx.compose.runtime.derivedStateOf { if (dragging) pos.value.roundToInt() else selected } }
    val currentOnSelect by rememberUpdatedState(onSelect)

    BoxWithConstraints(
        modifier
            .height(64.dp)
            .graphicsLayer { scaleX = barScale; scaleY = barScale }
            .liquidGlass(shape)
            .clip(shape)
            .pointerInput(items.size, collapsed) {
                // 收起成圆形按钮时：点一下展开底栏
                if (collapsed) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation()
                        if (up != null) onExpand()
                    }
                    return@pointerInput
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat() / items.size
                    fun index(x: Float) = (x / w - 0.5f).coerceIn(0f, last)
                    dragging = true
                    var x = down.position.x
                    scope.launch { pos.animateTo(index(x), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) }
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.position.x != x) {
                            x = change.position.x
                            change.consume()
                            // 跟手：高刚度、无回弹的弹簧追手指（新目标会接替上一段动画并继承速度），比逐帧硬跳更顺
                            val t = index(x)
                            scope.launch { pos.animateTo(t, spring(dampingRatio = 1f, stiffness = 1800f), initialVelocity = pos.velocity) }
                        }
                    }
                    dragging = false
                    val target = index(x).roundToInt()
                    scope.launch { pos.animateTo(target.toFloat(), spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), initialVelocity = pos.velocity) }
                    // 点当前标签也回调：二级页面里点它回到该标签首页
                    currentOnSelect(target)
                }
            },
    ) {
        // 收起过程中宽度在变，标签按展开时的宽度排布，超出部分被裁掉并淡出
        val fw = if (fullWidth != androidx.compose.ui.unit.Dp.Unspecified) fullWidth else maxWidth
        val itemWidthPx = with(LocalDensity.current) { fw.toPx() } / items.size
        val itemWidth = fw / items.size
        // 收起后显示的单个图标：当前标签（在搜索页时显示首页）
        if (collapse > 0f) {
            Icon(
                items[selected.coerceAtLeast(0)].icon,
                items[selected.coerceAtLeast(0)].label,
                tint = if (selected >= 0) accent else content.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(26.dp)
                    .graphicsLayer { alpha = ((collapse - 0.4f) / 0.6f).coerceIn(0f, 1f) },
            )
        }
        Box(
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(fw)
                .fillMaxHeight()
                .graphicsLayer { alpha = (1f - collapse * 1.8f).coerceIn(0f, 1f) },
        ) {
        // 气泡：普通的半透明胶囊（不再叠第二层折射，拖动时省掉一次整屏取样）
        if (selected >= 0 || dragging) {
            Box(
                Modifier
                    .width(itemWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = itemWidthPx * pos.value
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .padding(5.dp)
                    .clip(shape)
                    .background(pillColor),
            )
        }
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, item ->
                val isSel = i == active
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Icon(item.icon, item.label, tint = if (isSel) accent else content.copy(alpha = 0.75f), modifier = Modifier.size(24.dp))
                    Text(
                        item.label,
                        fontSize = 11.sp,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSel) accent else content.copy(alpha = 0.75f),
                    )
                }
            }
        }
        }
    }
}

/** 标签栏旁边单独的圆形玻璃搜索按钮（iOS 26/27 的样式）。 */
@Composable
fun GlassCircleButton(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 1.08f else 1f, spring(dampingRatio = 0.5f), label = "btn-scale")
    Box(
        modifier
            .size(64.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .liquidGlass(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            description,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            modifier = Modifier.size(26.dp),
        )
    }
}

/**
 * 悬浮玻璃迷你播放器：点击或上滑打开播放页，左右滑动切歌（跟手位移，松手回弹）。
 */
@Composable
fun GlassMiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val song = state.song
    if (song == null) {
        NotPlayingPill(modifier)
        return
    }
    val scope = rememberCoroutineScope()
    val dragX = remember { Animatable(0f) }
    val shape = RoundedCornerShape(50)
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }

    Box(
        modifier
            .height(60.dp)
            .liquidGlass(shape)
            .pointerInput(song.key) {
                var totalY = 0f
                detectDragGestures(
                    onDragStart = { totalY = 0f },
                    onDragEnd = {
                        scope.launch {
                            when {
                                totalY < -threshold * 0.6f -> onOpen()
                                dragX.value <= -threshold -> onNext()
                                dragX.value >= threshold -> onPrevious()
                            }
                            dragX.animateTo(0f, spring(dampingRatio = 0.6f))
                        }
                    },
                    onDragCancel = { scope.launch { dragX.animateTo(0f) } },
                ) { change, amount ->
                    change.consume()
                    totalY += amount.y
                    if (abs(amount.x) > abs(amount.y)) scope.launch { dragX.snapTo(dragX.value + amount.x) }
                }
            }
            .bouncyClick(pressedScale = 0.97f, onClick = onOpen),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .offset { IntOffset((dragX.value * 0.5f).roundToInt(), 0) }
                .padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongArtwork(song, coverShape(visiblePercent = 50f, hiddenPercent = 6f), Modifier.sharedCover(song.key).size(44.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    song.artist.ifEmpty { "未知歌手" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.size(44.dp).bouncyClick(onClick = onTogglePlay), contentAlignment = Alignment.Center) {
                if (state.isBuffering && !state.isPlaying) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    PlayPauseIcon(state.isPlaying, MaterialTheme.colorScheme.onSurface, 28.dp)
                }
            }
            // 收起成一行时位置有限，只留播放 / 暂停
            AnimatedVisibility(
                visible = !compact,
                enter = expandHorizontally(Motion.emphasized(420)) + fadeIn(Motion.decelerate(240, delayMillis = 120)),
                exit = shrinkHorizontally(Motion.emphasized(420)) + fadeOut(Motion.accelerate(120)),
            ) {
                Box(Modifier.size(44.dp).bouncyClick(enabled = state.hasNext, onClick = onNext), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SkipNext, "下一首", modifier = Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (state.hasNext) 1f else 0.4f))
                }
            }
        }
    }
}

/** 没有在播放时的占位胶囊（只在底栏收起时出现）。 */
@Composable
private fun NotPlayingPill(modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.height(60.dp).liquidGlass(RoundedCornerShape(50)).padding(start = 8.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(scheme.onSurface.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.MusicNote, null, tint = scheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.size(24.dp)) }
        Spacer(Modifier.width(12.dp))
        Text("未在播放", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
        Icon(Icons.Default.PlayArrow, null, tint = scheme.onSurface.copy(alpha = 0.35f), modifier = Modifier.size(28.dp))
    }
}

/** 悬浮底栏占用的高度（内容区底部要留出这么多，才能滚到最后一行）。 */
fun dockHeight(hasMiniPlayer: Boolean) = if (hasMiniPlayer) (60 + 10 + 64 + 12).dp else (64 + 12).dp
