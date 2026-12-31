package com.jetpiggy.ginput.keyboard

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.annotation.DrawableRes
import kotlin.math.abs

/** 雙指朝拉開或捏合的方向移過這個距離，就先接管觸控並取消底下按鍵的按壓。 */
internal val SplitPinchLock = 20.dp

/** 雙指向外拉開或向內捏合超過這個距離，就開關分體鍵盤。 */
internal val SplitPinchThreshold = 48.dp

/** 平板打橫開了分體鍵盤時，左右兩半與螢幕邊緣最少留的距離。 */
internal val TabletSplitEdgeMargin = 8.dp

/**
 * 判斷兩隻手指是否做出了拉開（回傳 true）或捏合（回傳 false）手勢；未達門檻或方向不符就回傳 null。
 * 要求水平移動多於垂直移動，而且兩指不是同方向平行橫掃，避免雙手快打或誤掃觸發。
 */
internal fun detectSplitPinch(
    startX1: Float,
    startY1: Float,
    startX2: Float,
    startY2: Float,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    thresholdPx: Float,
): Boolean? {
    val (dxLeft, dxRight) = if (startX1 <= startX2) {
        (x1 - startX1) to (x2 - startX2)
    } else {
        (x2 - startX2) to (x1 - startX1)
    }
    val horizontal = abs(dxLeft) + abs(dxRight)
    val vertical = abs(y1 - startY1) + abs(y2 - startY2)
    if (horizontal <= vertical) return null
    val spanDelta = abs(x2 - x1) - abs(startX2 - startX1)
    // 容許一隻拇指大致定住、另一隻向外拉或向內收，但不容許兩指大幅同向滑動。
    val anchorSlop = thresholdPx * 0.25f
    return when {
        spanDelta >= thresholdPx && dxLeft <= anchorSlop && dxRight >= -anchorSlop -> true
        spanDelta <= -thresholdPx && dxLeft >= -anchorSlop && dxRight <= anchorSlop -> false
        else -> null
    }
}

/**
 * 在打字按鍵區偵測雙指拉開（開啟分體鍵盤）和雙指捏合（合併鍵盤）。
 * 在 Initial 階段觀察：未達鎖定距離前不攔截事件，雙手交替快打不受影響；按住 Shift 選取文字（shiftHeld）或已在單指游標滑動時也不介入。
 * 一旦兩指明顯拉開或捏合（SplitPinchLock），先用掉事件取消底下按鍵的按壓；超過門檻（SplitPinchThreshold）就切換分體狀態。
 */
@Composable
internal fun Modifier.splitPinchGesture(
    enabled: Boolean,
    currentlySplit: Boolean,
    slide: CursorSlide?,
    onSplitChange: (Boolean) -> Unit,
): Modifier {
    if (!enabled) return this
    val view = LocalView.current
    val feedback by rememberUpdatedState(LocalKeyFeedback.current)
    val currentSplit by rememberUpdatedState(currentlySplit)
    val currentOnChange by rememberUpdatedState(onSplitChange)
    return pointerInput(slide) {
        val lockPx = SplitPinchLock.toPx()
        val thresholdPx = SplitPinchThreshold.toPx()
        awaitEachGesture {
            var firstId: PointerId? = null
            var secondId: PointerId? = null
            var start1 = Offset.Zero
            var start2 = Offset.Zero
            var locked = false
            var triggered = false
            var ignored = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val active = event.changes.filter { it.pressed }
                if (active.isEmpty()) break

                if (slide?.shiftHeld == true || (!locked && slide?.sliding == true)) {
                    ignored = true
                }
                if (ignored) continue

                if (triggered) {
                    event.changes.forEach { it.consume() }
                    continue
                }

                if (firstId == null || active.none { it.id == firstId }) {
                    firstId = active.first().id
                    start1 = active.first().position
                    secondId = null
                }
                if (secondId == null && active.size >= 2) {
                    val first = active.first { it.id == firstId }
                    val second = active.first { it.id != firstId }
                    start1 = first.position
                    secondId = second.id
                    start2 = second.position
                } else if (secondId != null && active.none { it.id == secondId }) {
                    secondId = null
                }

                val p1 = firstId?.let { id -> active.firstOrNull { it.id == id } }
                val p2 = secondId?.let { id -> active.firstOrNull { it.id == id } }
                if (p1 != null && p2 != null && active.size == 2) {
                    if (!locked) {
                        val lockDirection = detectSplitPinch(
                            startX1 = start1.x,
                            startY1 = start1.y,
                            startX2 = start2.x,
                            startY2 = start2.y,
                            x1 = p1.position.x,
                            y1 = p1.position.y,
                            x2 = p2.position.x,
                            y2 = p2.position.y,
                            thresholdPx = lockPx,
                        )
                        if (lockDirection != null && lockDirection != currentSplit) {
                            locked = true
                        }
                    }
                    val detected = detectSplitPinch(
                        startX1 = start1.x,
                        startY1 = start1.y,
                        startX2 = start2.x,
                        startY2 = start2.y,
                        x1 = p1.position.x,
                        y1 = p1.position.y,
                        x2 = p2.position.x,
                        y2 = p2.position.y,
                        thresholdPx = thresholdPx,
                    )
                    if (detected != null && detected != currentSplit) {
                        locked = true
                        triggered = true
                        event.changes.forEach { it.consume() }
                        feedback.longPress(view)
                        currentOnChange(detected)
                        continue
                    }
                }
                if (locked) {
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }
}

/**
 * 分體鍵盤的一行：左半按鍵、中間空位（gapPercent，佔整行闊度的百分比）和右半按鍵。
 * 中間空位不用最小觸控範圍並自己接住單指觸控，按到中縫不會誤觸兩旁的按鍵。
 * 手機橫向分體時，middle 可放工具鍵（頂行）或語音輸入鍵（底行），同樣限定在自身範圍內觸控。
 */
@Composable
internal fun SplitKeyRow(
    gapPercent: Int,
    height: Dp = LocalKeyboardDimensions.current.rowHeight,
    bottom: Boolean = false,
    middle: (@Composable BoxScope.() -> Unit)? = null,
    left: @Composable RowScope.() -> Unit,
    right: @Composable RowScope.() -> Unit,
) {
    val halfWeight = (100f - gapPercent).coerceAtLeast(10f) / 2f
    val gapWeight = gapPercent.coerceAtLeast(1).toFloat()
    val base = LocalViewConfiguration.current
    val exact = remember(base) { TouchTargetConfiguration(base, DpSize.Zero) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        Box(Modifier.weight(halfWeight)) {
            KeyRow(height = height, bottom = bottom, content = left)
        }
        CompositionLocalProvider(LocalViewConfiguration provides exact) {
            Box(
                modifier = Modifier
                    .weight(gapWeight)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        awaitEachGesture { awaitFirstDown().consume() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                middle?.invoke(this)
            }
        }
        Box(Modifier.weight(halfWeight)) {
            KeyRow(height = height, bottom = bottom, content = right)
        }
    }
}

/** 分體中縫內的小按鈕（手機橫向分體時頂行的工具鍵和底行的語音鍵），闊度收斂在中縫裏，不誤觸兩旁按鍵。 */
@Composable
internal fun MiddleGapButton(
    @DrawableRes icon: Int,
    description: String,
    colors: KeyboardColors,
    badge: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    longPressLabel: String? = null,
    onTap: () -> Unit,
) {
    PressableBox(
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 44.dp)
            .fillMaxSize()
            .padding(horizontal = 3.dp, vertical = KeyPaddingY)
            .keyShadow(colors.keyShadow, depth = colors.keyShadowDepth),
        color = colors.functionKey,
        pressedColor = colors.pressedKey,
        description = description,
        onTap = onTap,
        onLongPress = onLongPress,
        longPressLabel = longPressLabel,
        borderColor = colors.keyBorder,
        borderWidth = colors.keyBorderWidth,
    ) {
        Box {
            KeyIcon(icon, colors.label, size = 20.dp)
            if (badge) IconBadge(colors)
        }
    }
}
