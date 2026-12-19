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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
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

/** 设置里的“通透度”0..100。给的是 State：只有真正读它的玻璃控件会跟着更新。 */
val LocalGlassClarity = staticCompositionLocalOf<androidx.compose.runtime.State<Int>> { androidx.compose.runtime.mutableIntStateOf(30) }

@Composable
fun Modifier.liquidGlass(shape: Shape, strong: Boolean = true): Modifier {
    val backdrop = LocalBackdrop.current
    val dark = io.github.gwj0323.klang.ui.theme.LocalDarkTheme.current
    // 底色厚薄由通透度决定。默认 30 时深色约 0.56、浅色约 0.66：
    // 浅色模式下黑字压在深色封面上、深色模式下白字压在白封面上，都还读得清
    val clarity = LocalGlassClarity.current.value.coerceIn(0, 100) / 100f
    val tint = if (dark) Color(0xFF1C1C1E).copy(alpha = 0.78f - 0.72f * clarity) else Color.White.copy(alpha = 0.9f - 0.8f * clarity)
    val blurRadius = (14f - 11f * clarity).dp * (if (strong) 1f else 0.4f)
    if (!LocalGlassEnabled.current) {
        // 关闭液态玻璃：不取背景、不折射，用接近不透明的面板色 + 一圈细描边
        val scheme = MaterialTheme.colorScheme
        return this
            .clip(shape)
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.97f))
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.6f), shape)
    }
    // 取不到背景就没有模糊，底色不能跟着变淡
    if (backdrop == null) return this.clip(shape).background(tint.copy(alpha = 0.85f))
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blurRadius.toPx())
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
    // 气泡位置（以“第几个标签”为单位的浮点数）。用一个逐帧积分的弹簧追目标：
    // 拖动时目标随手指连续变化，弹簧始终是同一段运动、速度连续，不会像反复重启动画那样一顿一顿
    val pos = remember { SpringFollower(selected.coerceAtLeast(0).toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(pos) { pos.run() }
    // 外部切换（比如从别处跳到某个标签）时，气泡滑过去
    LaunchedEffect(selected) {
        if (!dragging && selected >= 0) pos.moveTo(selected.toFloat(), SpringFollower.SETTLE_K, SpringFollower.SETTLE_ZETA)
    }
    val barScale by animateFloatAsState(if (dragging) 1.03f else 1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "bar-scale")
    val pillScale by animateFloatAsState(if (dragging) 1.12f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "pill-scale")
    val shape = RoundedCornerShape(50)
    val dark = io.github.gwj0323.klang.ui.theme.LocalDarkTheme.current
    val content = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val pillColor = if (dark) Color.White.copy(alpha = 0.16f) else accent.copy(alpha = 0.13f)
    val last = (items.size - 1).toFloat()
    val currentOnSelect by rememberUpdatedState(onSelect)
    val pillPad = with(LocalDensity.current) { 5.dp.toPx() }

    BoxWithConstraints(
        modifier
            .height(DockHeight)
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
                    // 按下：用柔和的弹簧滑向手指（轻点切换时就是这段运动），真正拖起来再换成跟手的硬弹簧
                    pos.moveTo(index(x), SpringFollower.SETTLE_K, SpringFollower.SETTLE_ZETA)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.position.x != x) {
                            x = change.position.x
                            change.consume()
                            // 跟手：只改目标，弹簧带着当前速度继续追，手指停下时气泡柔和地贴上去
                            pos.moveTo(index(x), SpringFollower.DRAG_K, SpringFollower.DRAG_ZETA)
                        }
                    }
                    dragging = false
                    // 松手：带着拖动时的速度吸附到最近的标签，略微回弹
                    val target = index(x).roundToInt()
                    pos.moveTo(target.toFloat(), SpringFollower.SETTLE_K, SpringFollower.SETTLE_ZETA)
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
        val showPill = selected >= 0 || dragging
        // 气泡被拉伸的程度：跑得越快越扁长（液态感），停下时恢复圆润
        fun stretch() = (abs(pos.velocity) * 0.035f).coerceAtMost(0.28f)
        // 气泡在横向上覆盖的范围（像素），图标的高亮层只画在这里面
        fun pillSpan(): Pair<Float, Float> {
            val half = (itemWidthPx / 2 - pillPad) * pillScale * (1f + stretch())
            val center = itemWidthPx * (pos.value + 0.5f)
            return (center - half) to (center + half)
        }
        // 气泡：普通的半透明胶囊（不再叠第二层折射，拖动时省掉一次整屏取样）
        if (showPill) {
            Box(
                Modifier
                    .width(itemWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = itemWidthPx * pos.value
                        val s = stretch()
                        scaleX = pillScale * (1f + s)
                        scaleY = pillScale * (1f - s * 0.25f)
                    }
                    .padding(5.dp)
                    .clip(shape)
                    .background(pillColor),
            )
        }
        // 两层同样的图标：底层是普通颜色，上层是强调色、只露出气泡盖住的部分。
        // 气泡滑过时图标颜色随之连续“流”过去，而不是到一半突然跳色；整个过程只走绘制阶段，不重组
        TabRow(
            items,
            content.copy(alpha = 0.75f),
            Modifier.fillMaxSize().drawWithContent {
                if (!showPill) { drawContent(); return@drawWithContent }
                val (l, r) = pillSpan()
                clipRect(left = l, right = r, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) { this@drawWithContent.drawContent() }
            },
        )
        if (showPill) {
            TabRow(
                items,
                accent,
                Modifier.fillMaxSize().drawWithContent {
                    val (l, r) = pillSpan()
                    clipRect(left = l, right = r) { this@drawWithContent.drawContent() }
                },
            )
        }
        }
    }
}

@Composable
private fun TabRow(items: List<TabItem>, color: Color, modifier: Modifier) {
    Row(modifier) {
        items.forEach { item ->
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Icon(item.icon, item.label, tint = color, modifier = Modifier.size(24.dp))
                Text(item.label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = color)
            }
        }
    }
}

/**
 * 逐帧积分的弹簧：目标可以随时改，位置和速度始终连续。
 * 只在离目标还远时跑帧循环，停稳后挂起，不白耗电。
 */
class SpringFollower(initial: Float) {
    var value by androidx.compose.runtime.mutableFloatStateOf(initial)
        private set
    var velocity by androidx.compose.runtime.mutableFloatStateOf(0f)
        private set
    private var target by androidx.compose.runtime.mutableFloatStateOf(initial)
    private var stiffness = SETTLE_K
    private var zeta = SETTLE_ZETA

    fun moveTo(t: Float, k: Float, dampingRatio: Float) {
        stiffness = k; zeta = dampingRatio; target = t
    }

    suspend fun run() {
        androidx.compose.runtime.snapshotFlow { target }.collect {
            var last = 0L
            while (true) {
                val settled = androidx.compose.runtime.withFrameNanos { now ->
                    val dt = if (last == 0L) 1f / 120f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                    last = now
                    // 小步长半隐式欧拉，刚度再高也稳定
                    var remaining = dt
                    var x = value; var v = velocity
                    val c = 2f * zeta * kotlin.math.sqrt(stiffness)
                    while (remaining > 0f) {
                        val h = minOf(remaining, 0.004f)
                        v += (stiffness * (target - x) - c * v) * h
                        x += v * h
                        remaining -= h
                    }
                    val done = abs(target - x) < 0.0008f && abs(v) < 0.02f
                    if (done) { value = target; velocity = 0f } else { value = x; velocity = v }
                    done
                }
                if (settled) break
            }
        }
    }

    companion object {
        /** 跟手：够硬、几乎不回弹，略带一点拖尾 */
        const val DRAG_K = 700f
        const val DRAG_ZETA = 0.92f
        /** 吸附 / 切换：柔一些，带一点点回弹 */
        const val SETTLE_K = 320f
        const val SETTLE_ZETA = 0.72f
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
            .size(DockHeight)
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
            .height(DockHeight)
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
        modifier.height(DockHeight).liquidGlass(RoundedCornerShape(50)).padding(start = 8.dp, end = 18.dp),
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

/** 底部浮动控件统一高度：标签栏、搜索按钮、迷你播放器一样高。 */
val DockHeight = 60.dp
val DockGap = 10.dp

/** 底栏离系统手势条的距离：留够空隙，拇指好按，也不容易误触上滑手势。 */
val DockBottom = 20.dp

/** 悬浮底栏占用的高度（内容区底部要留出这么多，才能滚到最后一行）。 */
fun dockHeight(hasMiniPlayer: Boolean) = if (hasMiniPlayer) DockHeight + DockGap + DockHeight + 12.dp else DockHeight + 12.dp
