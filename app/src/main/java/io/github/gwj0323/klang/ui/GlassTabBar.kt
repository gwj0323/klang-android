package io.github.gwj0323.klang.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

data class TabItem(val label: String, val icon: ImageVector)

/** 栏内边距和胶囊高度：56dp 的栏里放 48dp 的胶囊。 */
private val BarInset = 4.dp
private val PillHeight = 48.dp

/**
 * 悬浮玻璃标签栏，画法、尺寸和手感参照 AndroidLiquidGlass 示例里的 LiquidBottomTabs（Apache-2.0）：
 * - 静止时选中项下面是一块淡灰胶囊；按住它或切换标签时，鼓起成透明玻璃，边缘折射图标并带色散；
 * - 拖动胶囊连续移动，整条栏跟着轻微偏移，松手吸附到最近的标签；点其他标签直接切换。
 *
 * 和示例不同：静止时不取样折射（外观一样，滚动列表更省），另外支持收起成圆形按钮 [collapse]。
 */
@Composable
fun GlassTabBar(
    items: List<TabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fullWidth: Dp = Dp.Unspecified,
    collapse: Float = 0f,
    onExpand: () -> Unit = {},
) {
    val shape = RoundedCornerShape(50)
    val dark = io.github.gwj0323.klang.ui.theme.LocalDarkTheme.current
    val content = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    val accent = MaterialTheme.colorScheme.primary
    val restColor = if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.1f)
    val page = LocalBackdrop.current
    val canRefract = LocalGlassEnabled.current && page != null && android.os.Build.VERSION.SDK_INT >= 33
    val currentOnSelect by rememberUpdatedState(onSelect)
    val last = items.size - 1

    BoxWithConstraints(modifier.height(DockHeight)) {
        // 收起过程中宽度在变，标签始终按展开时的宽度排布
        val fw = if (fullWidth != Dp.Unspecified) fullWidth else this@BoxWithConstraints.maxWidth
        val density = LocalDensity.current
        val fullPx = with(density) { fw.toPx() }
        val insetPx = with(density) { BarInset.toPx() }
        val tabWidth = (fw - BarInset * 2) / items.size
        val tabWidthPx by rememberUpdatedState(with(density) { tabWidth.toPx() })

        val scope = rememberCoroutineScope()
        val offsetAnimation = remember { Animatable(0f) }
        // 拖动时整条栏跟手偏移，最多 4dp
        val panelOffset by remember(fullPx, insetPx) {
            derivedStateOf {
                val f = (offsetAnimation.value / fullPx).coerceIn(-1f, 1f)
                insetPx * f.sign * EaseOut.transform(abs(f))
            }
        }
        val drag = remember(scope, last) {
            DampedDragAnimation(
                animationScope = scope,
                initialValue = selected.coerceIn(0, last).toFloat(),
                valueRange = 0f..last.toFloat(),
                pressedScale = 78f / 56f,
                onDragStopped = {
                    val target = targetValue.roundToInt().coerceIn(0, last)
                    animateToValue(target.toFloat())
                    scope.launch { offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) }
                    // 点当前标签也回调：二级页面里点它回到该标签首页
                    currentOnSelect(target)
                },
                onDrag = { amount ->
                    updateValue(targetValue + amount.x / tabWidthPx)
                    scope.launch { offsetAnimation.snapTo(offsetAnimation.value + amount.x) }
                },
            )
        }
        LaunchedEffect(drag, selected) {
            if (selected >= 0 && drag.targetValue != selected.toFloat()) drag.animateToValue(selected.toFloat())
        }
        val glow = remember(scope, drag) {
            InteractiveHighlight(scope) { size, _ -> Offset((drag.value + 0.5f) * tabWidthPx + panelOffset, size.height / 2f) }
        }

        val showPill = selected >= 0
        val moving by remember(drag, glow) {
            derivedStateOf {
                drag.pressProgress > 0.001f || abs(drag.scaleX - 1f) > 0.002f || abs(drag.scaleY - 1f) > 0.002f || glow.pressProgress > 0.001f
            }
        }
        val refract = canRefract && moving && showPill && collapse == 0f
        fun fade() = (1f - collapse * 1.8f).coerceIn(0f, 1f)
        // 不能折射时（系统太旧或关了液态玻璃），胶囊只轻微放大
        fun plainScale(s: Float) = if (canRefract) 1f else 1f + (s - 1f) * 0.2f
        fun pillSpan(): Pair<Float, Float> {
            val half = tabWidthPx / 2 * plainScale(drag.scaleX)
            val center = insetPx + tabWidthPx * (drag.value + 0.5f)
            return (center - half) to (center + half)
        }
        val overflow = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(fw)

        // 1. 栏本身：玻璃 + 普通颜色的图标
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = panelOffset }
                .liquidGlass(shape) {
                    val s = lerp(1f, 1f + 16.dp.toPx() / size.width, drag.pressProgress)
                    scaleX = s
                    scaleY = s
                }
                .clip(shape)
                .then(glow.modifier),
        ) {
            if (collapse > 0f) {
                // 收起后显示的单个图标：当前标签（在搜索页时显示首页）
                val item = items[selected.coerceAtLeast(0)]
                Icon(
                    item.icon,
                    item.label,
                    tint = if (selected >= 0) accent else content,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(26.dp)
                        .graphicsLayer { alpha = ((collapse - 0.4f) / 0.6f).coerceIn(0f, 1f) },
                )
            }
            if (collapse < 0.6f) {
                TabRow(
                    items,
                    content,
                    overflow
                        .fillMaxHeight()
                        .graphicsLayer { alpha = fade() }
                        .padding(BarInset)
                        .drawWithContent {
                            // 胶囊盖住的部分由上层的强调色图标来画
                            if (!showPill || refract) { drawContent(); return@drawWithContent }
                            val (l, r) = pillSpan()
                            clipRect(left = l - insetPx, right = r - insetPx, clipOp = ClipOp.Difference) { this@drawWithContent.drawContent() }
                        },
                    onClick = { currentOnSelect(it) },
                )
            }
        }

        // 2. 看不见的一层：强调色图标连同栏的玻璃，只给鼓起的胶囊取像用
        val tabs = rememberLayerBackdrop()
        if (refract) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clearAndSetSemantics {}
                    .graphicsLayer { alpha = 0f }
                    .layerBackdrop(tabs)
                    .graphicsLayer { translationX = panelOffset }
                    .width(fw)
                    .height(PillHeight)
                    .liquidGlass(shape, press = { drag.pressProgress })
                    .clip(shape)
                    .then(glow.modifier),
            ) {
                TabRow(items, accent, Modifier.fillMaxSize().padding(horizontal = BarInset), itemScale = { lerp(1f, 1.2f, drag.pressProgress) })
            }
        }

        // 3. 胶囊：手势都在它身上
        if (showPill && collapse < 0.6f) {
            Box(if (collapse > 0f) Modifier.fillMaxSize().clip(shape) else Modifier.fillMaxSize()) {
                val look = if (refract && page != null) {
                    Modifier.drawBackdrop(
                        backdrop = rememberCombinedBackdrop(page, tabs),
                        shape = { shape },
                        effects = {
                            val p = drag.pressProgress
                            lens(10.dp.toPx() * p, 14.dp.toPx() * p, chromaticAberration = true)
                        },
                        highlight = { Highlight.Default.copy(alpha = drag.pressProgress) },
                        shadow = { Shadow(alpha = drag.pressProgress) },
                        innerShadow = { InnerShadow(radius = 8.dp * drag.pressProgress, alpha = drag.pressProgress) },
                        layerBlock = {
                            val v = drag.velocity / 10f
                            scaleX = drag.scaleX / (1f - (v * 0.75f).coerceIn(-0.2f, 0.2f))
                            scaleY = drag.scaleY * (1f - (v * 0.25f).coerceIn(-0.2f, 0.2f))
                        },
                        onDrawSurface = {
                            val p = drag.pressProgress
                            drawRect(restColor, alpha = 1f - p)
                            drawRect(Color.Black.copy(alpha = 0.03f * p))
                        },
                    )
                } else {
                    Modifier
                        .graphicsLayer { scaleX = plainScale(drag.scaleX); scaleY = plainScale(drag.scaleY) }
                        .clip(shape)
                        .drawBehind { drawRect(restColor) }
                }
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = BarInset)
                        .graphicsLayer {
                            translationX = drag.value * tabWidthPx + panelOffset
                            alpha = fade()
                        }
                        .then(glow.gestureModifier)
                        .then(drag.modifier)
                        .then(look)
                        .height(PillHeight)
                        .width(tabWidth),
                )
                if (!refract) {
                    TabRow(
                        items,
                        accent,
                        overflow
                            .fillMaxHeight()
                            .clearAndSetSemantics {}
                            .graphicsLayer { alpha = fade(); translationX = panelOffset }
                            .padding(BarInset)
                            .drawWithContent {
                                val (l, r) = pillSpan()
                                clipRect(left = l - insetPx, right = r - insetPx) { this@drawWithContent.drawContent() }
                            },
                    )
                }
            }
        }

        // 收起成圆形按钮时：点一下展开底栏
        if (collapse > 0.5f) Box(Modifier.fillMaxSize().clip(shape).clickable(null, null, onClickLabel = "展开底栏", onClick = onExpand))
    }
}

@Composable
private fun TabRow(
    items: List<TabItem>,
    color: Color,
    modifier: Modifier,
    itemScale: (() -> Float)? = null,
    onClick: ((Int) -> Unit)? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { i, item ->
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (onClick != null) Modifier.clickable(null, null, role = Role.Tab) { onClick(i) } else Modifier)
                    .then(if (itemScale != null) Modifier.graphicsLayer { scaleX = itemScale(); scaleY = itemScale() } else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Icon(item.icon, null, tint = color, modifier = Modifier.size(24.dp))
                Text(item.label, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, color = color)
            }
        }
    }
}
