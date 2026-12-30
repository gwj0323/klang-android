package io.github.gwj0323.klang.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.setValue
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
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
fun Modifier.liquidGlass(
    shape: Shape,
    strong: Boolean = true,
    /** 折射和高光的强度 0..1，不给就是一直全开。 */
    press: (() -> Float)? = null,
    layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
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
            .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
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
            val p = press?.invoke() ?: 1f
            lens(refractionHeight = 24.dp.toPx() * p, refractionAmount = 24.dp.toPx() * p, chromaticAberration = false)
        },
        highlight = { com.kyant.backdrop.highlight.Highlight.Default.let { h -> if (press != null) h.copy(alpha = press()) else h } },
        layerBlock = layerBlock,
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
val DockHeight = 56.dp
val DockGap = 10.dp

/** 底栏离系统手势条的距离：留够空隙，拇指好按，也不容易误触上滑手势。 */
val DockBottom = 20.dp

/** 悬浮底栏占用的高度（内容区底部要留出这么多，才能滚到最后一行）。 */
fun dockHeight(hasMiniPlayer: Boolean) = if (hasMiniPlayer) DockHeight + DockGap + DockHeight + 12.dp else DockHeight + 12.dp
