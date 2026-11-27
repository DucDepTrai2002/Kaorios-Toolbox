package com.kousei.kaorios.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kousei.kaorios.ui.glass.cardAccentOverlayBrush
import com.kousei.kaorios.ui.haptics.LocalHapticSelectionEnabled
import com.kousei.kaorios.ui.haptics.performKaoriosSelectionHaptic
import com.kousei.kaorios.ui.theme.LocalCardDimAmount
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle
import com.kousei.kaorios.ui.theme.appCardContainerColor
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

data class FloatingTabItem(
    val icon: ImageVector,
    val label: String
)

/**
 * Thanh tab nổi dưới màn hình với bubble indicator dạng metaball.
 *
 * **Gradient & Liquid Glass:** khi [backdrop] không null và theme là [UiStyle.GRADIENT] hoặc
 * [UiStyle.LIQUID_GLASS], vỏ thanh dùng [Backdrop](https://kyant.gitbook.io/backdrop)
 * (`drawBackdrop` blur + lens + vibrancy) như demo
 * [LiquidBottomTabs](https://github.com/Kyant0/AndroidLiquidGlass). [MainScreen] bọc **chỉ** nền +
 * nội dung (GlassSurface + pager) bằng `layerBackdrop`; **không** đặt thanh tab **trong**
 * cùng layer đó (tránh loop prepareTree / crash RenderThread).
 * Ở [UiStyle.GRADIENT], thêm overlay `cardAccentOverlayBrush` lên trên backdrop để tông màu
 * gradient rõ. Ở [UiStyle.LIQUID_GLASS], bỏ overlay để refraction chiếm trọn.
 *
 * Gesture:
 *  - Tap bình thường → [onTabSelected] ngay, bubble morph sang tab đích.
 *  - Long-press (~150ms) + kéo ngang → bubble bám ngón tay, biến dạng theo offset (stretch),
 *    haptic "tick" khi qua snap point, thả ra → spring overshoot về tab gần nhất.
 */
@Composable
fun FloatingTabBar(
    items: List<FloatingTabItem>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    backdrop: Backdrop? = null
) {
    val density = LocalDensity.current
    val blurPx = with(density) { 10.dp.toPx() }
    val lensPx = with(density) { 22.dp.toPx() }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val view = LocalView.current
    val hapticEnabled = LocalHapticSelectionEnabled.current
    val style = LocalUiStyle.current
    val cardDim = LocalCardDimAmount.current
    val fillAlpha = (1f - cardDim).coerceIn(0f, 1f)
    val shape = RoundedCornerShape(22.dp)

    val containerColorBase = appCardContainerColor()
    val gradientCardsEnabled = com.kousei.kaorios.ui.theme.LocalGradientCardsEnabled.current
    val isBackdropStyle = style == UiStyle.GRADIENT || style == UiStyle.LIQUID_GLASS
    // Luôn translucent để thanh có cảm giác "glass" trên cả Floating / Gradient / Liquid Glass.
    val containerColor = when (style) {
        UiStyle.GRADIENT -> {
            if (gradientCardsEnabled) {
                if (dark) containerColorBase.copy(alpha = 0.52f) else containerColorBase.copy(alpha = 0.72f)
            } else {
                if (dark) containerColorBase.copy(alpha = 0.82f) else containerColorBase.copy(alpha = 0.92f)
            }
        }
        UiStyle.LIQUID_GLASS -> {
            // Lớp trong suốt hơn để refraction của backdrop hiện rõ.
            if (dark) containerColorBase.copy(alpha = 0.30f) else containerColorBase.copy(alpha = 0.42f)
        }
        UiStyle.FLOATING -> if (dark) containerColorBase.copy(alpha = 0.82f) else containerColorBase.copy(alpha = 0.92f)
        else -> containerColorBase
    }
    val gradientAccent = if (style == UiStyle.GRADIENT && gradientCardsEnabled) cardAccentOverlayBrush(alpha = 0.55f) else null
    // Viền bao siêu mỏng, đủ rõ để tách thanh khỏi nền (không giảm alpha theo độ mờ thẻ).
    val borderColor = when {
        style == UiStyle.GRADIENT && gradientCardsEnabled -> if (dark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.75f)
        style == UiStyle.LIQUID_GLASS -> if (dark) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.58f)
        dark -> Color.White.copy(alpha = 0.22f)
        else -> Color.Black.copy(alpha = 0.12f)
    }

    val scope = rememberCoroutineScope()
    val positionFraction = remember { Animatable(selectedIndex.toFloat()) }
    val stretch = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var lastHapticIndex by remember { mutableStateOf(selectedIndex) }

    /** Bong bóng xà phòng: tâm tại điểm long-press, nở khi giữ, co nhanh khi thả. */
    var soapHold by remember { mutableStateOf(false) }
    var soapOrigin by remember { mutableStateOf(Offset.Zero) }
    val soapPhase by animateFloatAsState(
        targetValue = if (soapHold) 1f else 0f,
        animationSpec = if (soapHold) {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        } else {
            tween(durationMillis = 200)
        },
        label = "soapBubble"
    )

    LaunchedEffect(selectedIndex) {
        if (!isDragging) {
            positionFraction.animateTo(
                selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 80.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
        ) {
            // Lớp 1: Liquid Glass (Kyant Backdrop) hoặc nền cổ điển.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = fillAlpha }
                    .shadow(
                        elevation = if (backdrop != null && isBackdropStyle) 14.dp else 8.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = if (dark) 0.12f else 0.08f),
                        spotColor = Color.Black.copy(alpha = if (dark) 0.22f else 0.14f)
                    )
                    .then(
                        when {
                            backdrop != null && isBackdropStyle ->
                                Modifier.drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { Capsule() },
                                    effects = {
                                        vibrancy()
                                        blur(blurPx)
                                        lens(lensPx, lensPx)
                                    },
                                    onDrawSurface = {
                                        drawRect(containerColor)
                                        val ga = gradientAccent
                                        if (ga != null) drawRect(brush = ga)
                                    }
                                )
                            else ->
                                Modifier
                                    .clip(shape)
                                    .background(containerColor, shape)
                                    .then(if (gradientAccent != null) Modifier.background(gradientAccent, shape) else Modifier)
                        }
                    )
            )
            // Lớp 2: vùng chạm + vẽ bong bóng + metaball (không nhân alpha fill để hiệu ứng vẫn rõ).
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(shape)
                    .pointerInput(items.size) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val slotWidth = size.width / items.size.toFloat()
                            val longPress = awaitLongPressOrCancellation(down.id)
                            if (longPress == null) {
                                val idx = (down.position.x / slotWidth).toInt().coerceIn(0, items.size - 1)
                                view.performKaoriosSelectionHaptic(hapticEnabled)
                                onTabSelected(idx)
                                return@awaitEachGesture
                            }
                            isDragging = true
                            soapOrigin = longPress.position
                            soapHold = true
                            view.performKaoriosSelectionHaptic(hapticEnabled)
                            val startFraction = (longPress.position.x / slotWidth - 0.5f)
                                .coerceIn(0f, (items.size - 1).toFloat())
                            scope.launch {
                                positionFraction.animateTo(
                                    startFraction,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessHigh
                                    )
                                )
                            }
                            var pointer: PointerInputChange = longPress
                            while (pointer.pressed) {
                                val next = awaitPointerEventOrNull(pointer.id) ?: break
                                val dx = next.positionChange().x
                                val frac = (next.position.x / slotWidth - 0.5f)
                                    .coerceIn(0f, (items.size - 1).toFloat())
                                scope.launch {
                                    positionFraction.snapTo(frac)
                                    stretch.snapTo((abs(dx) / slotWidth).coerceAtMost(0.8f))
                                }
                                val nearest = frac.roundToInt().coerceIn(0, items.size - 1)
                                if (nearest != lastHapticIndex) {
                                    lastHapticIndex = nearest
                                    view.performKaoriosSelectionHaptic(hapticEnabled)
                                }
                                pointer = next
                                next.consume()
                            }
                            val target = positionFraction.value.roundToInt().coerceIn(0, items.size - 1)
                            isDragging = false
                            soapHold = false
                            scope.launch {
                                stretch.animateTo(0f, animationSpec = tween(180))
                            }
                            scope.launch {
                                positionFraction.animateTo(
                                    target.toFloat(),
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                            if (target != selectedIndex) {
                                view.performKaoriosSelectionHaptic(hapticEnabled)
                                onTabSelected(target)
                            }
                        }
                    }
                    .drawBehind {
                        drawSoapBubble(
                            center = soapOrigin,
                            progress = soapPhase * fillAlpha,
                            barSize = size,
                            dark = dark,
                            gradientStyle = style == UiStyle.GRADIENT && gradientCardsEnabled
                        )
                        drawMetaballBubble(
                            itemCount = items.size,
                            fraction = positionFraction.value,
                            stretch = stretch.value,
                            dark = dark,
                            fillAlpha = fillAlpha
                        )
                    }
            )
            // Lớp 3: viền — luôn đậm, không theo fillAlpha.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(0.6.dp, borderColor, shape)
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    FloatingTabSlot(
                        item = item,
                        positionFraction = positionFraction.value,
                        index = index,
                        modifier = Modifier
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingTabSlot(
    item: FloatingTabItem,
    positionFraction: Float,
    index: Int,
    modifier: Modifier = Modifier
) {
    val distance = abs(positionFraction - index).coerceAtMost(1f)
    val activeness = 1f - distance
    val contentColor by animateColorAsState(
        targetValue = if (activeness > 0.5f) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "tabColor"
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            modifier = Modifier.size(18.dp),
            tint = contentColor
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp),
            color = contentColor
        )
    }
}

/**
 * Bong bóng xà phòng nở từ điểm chạm khi giữ thanh: gradient ánh cầu vồng mỏng + vành sáng film.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSoapBubble(
    center: Offset,
    progress: Float,
    barSize: Size,
    dark: Boolean,
    gradientStyle: Boolean
) {
    if (progress <= 0.01f) return
    val maxR = hypot(barSize.width, barSize.height) * 0.62f * progress
    val ringAlpha = if (dark) 0.38f else 0.48f
    if (gradientStyle) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.42f * progress),
                    0.28f to Color(0xFFB8F0FF).copy(alpha = 0.32f * progress),
                    0.48f to Color(0xFFE8A8FF).copy(alpha = 0.26f * progress),
                    0.68f to Color(0xFFFFD0F0).copy(alpha = 0.14f * progress),
                    1f to Color.Transparent
                ),
                center = center,
                radius = maxR
            ),
            radius = maxR,
            center = center
        )
    } else {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.28f * progress),
                    0.4f to Color(0xFFC8E8FF).copy(alpha = 0.18f * progress),
                    0.72f to Color(0xFFE0D4FF).copy(alpha = 0.10f * progress),
                    1f to Color.Transparent
                ),
                center = center,
                radius = maxR
            ),
            radius = maxR,
            center = center
        )
    }
    // Vành film mỏng + highlight góc (specular)
    drawCircle(
        color = Color.White.copy(alpha = ringAlpha * progress),
        radius = maxR * 0.985f,
        center = center,
        style = Stroke(width = 1.2.dp.toPx() * progress.coerceAtLeast(0.15f))
    )
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to Color.White.copy(alpha = 0.55f * progress),
                0.22f to Color.White.copy(alpha = 0.12f * progress),
                1f to Color.Transparent
            ),
            center = Offset(center.x - maxR * 0.22f, center.y - maxR * 0.28f),
            radius = maxR * 0.38f
        ),
        radius = maxR * 0.34f,
        center = Offset(center.x - maxR * 0.18f, center.y - maxR * 0.22f)
    )
}

/**
 * Vẽ bubble metaball phía sau icons. Dùng kỹ thuật: vẽ pill chính + "giọt" bám theo stretch,
 * hai hình overlap tạo cảm giác kết nối mềm. Để liquid thật sự cần blur + threshold filter,
 * nhưng `drawBehind` không hỗ trợ RenderEffect trực tiếp — nên ta vẽ 3 layer alpha để giả merge.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMetaballBubble(
    itemCount: Int,
    fraction: Float,
    stretch: Float,
    dark: Boolean,
    fillAlpha: Float
) {
    if (itemCount <= 0) return
    val a = fillAlpha.coerceIn(0f, 1f)
    val slotWidth = size.width / itemCount.toFloat()
    val centerX = slotWidth * (fraction + 0.5f)
    val centerY = size.height / 2f
    val pillWidth = slotWidth * 0.78f * (1f + stretch * 0.35f)
    val pillHeight = size.height * 0.68f
    val pillColor = if (dark) Color.White.copy(alpha = 0.14f * a) else Color.Black.copy(alpha = 0.08f * a)
    val glowColor = if (dark) Color.White.copy(alpha = 0.06f * a) else Color.Black.copy(alpha = 0.04f * a)

    // Outer soft glow
    drawRoundRect(
        color = glowColor,
        topLeft = Offset(centerX - pillWidth / 2f - 6.dp.toPx(), centerY - pillHeight / 2f - 6.dp.toPx()),
        size = Size(pillWidth + 12.dp.toPx(), pillHeight + 12.dp.toPx()),
        cornerRadius = CornerRadius((pillHeight + 12.dp.toPx()) / 2f, (pillHeight + 12.dp.toPx()) / 2f)
    )
    // Main pill
    drawRoundRect(
        color = pillColor,
        topLeft = Offset(centerX - pillWidth / 2f, centerY - pillHeight / 2f),
        size = Size(pillWidth, pillHeight),
        cornerRadius = CornerRadius(pillHeight / 2f, pillHeight / 2f)
    )
    // Drop "tail" khi drag — tạo giọt nhỏ phía ngược chiều
    if (stretch > 0.05f) {
        val tailOffset = slotWidth * 0.25f * stretch
        val tailRadius = pillHeight * (0.38f - stretch * 0.08f).coerceAtLeast(0.25f)
        drawCircle(
            color = pillColor,
            radius = tailRadius,
            center = Offset(centerX - tailOffset, centerY)
        )
    }
    // Specular highlight trên cùng
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to (if (dark) Color.White.copy(alpha = 0.18f * a) else Color.White.copy(alpha = 0.6f * a)),
            0.6f to Color.Transparent,
            1f to Color.Transparent
        ),
        topLeft = Offset(centerX - pillWidth / 2f, centerY - pillHeight / 2f),
        size = Size(pillWidth, pillHeight),
        cornerRadius = CornerRadius(pillHeight / 2f, pillHeight / 2f)
    )
}

/**
 * Dùng tay với PointerEventPass để lấy từng sự kiện kế tiếp của pointer đã biết id. Trả về null
 * nếu pointer bị nhấc lên hoặc hủy.
 */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.awaitPointerEventOrNull(
    pointerId: androidx.compose.ui.input.pointer.PointerId
): PointerInputChange? {
    val event = awaitPointerEvent()
    val change = event.changes.firstOrNull { it.id == pointerId } ?: return null
    if (!change.pressed) return null
    return change
}
