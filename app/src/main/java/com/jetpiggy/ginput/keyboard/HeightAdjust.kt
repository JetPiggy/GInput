package com.jetpiggy.ginput.keyboard

import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.settings.KeyboardHeight
import com.jetpiggy.ginput.settings.SplitGap
import kotlin.math.abs

/**
 * 調整高度模式（docs/spec/v1.md「外觀和手感」的鍵盤高度，以及打橫時的「分體鍵盤」）：
 * 長按工具列的「設定」打開，候選列上面多了 HeightAdjustStrip，下面的候選列和按鍵照常可以打字，一邊調整一邊試打。
 * max 是這部裝置最高可以拉到的百分比（平板受螢幕高度限制）；canSplit 為 true（打橫）時也可以左右拖動調整分體中縫闊度。
 */
@Stable
internal class HeightAdjustment(
    initial: Int,
    val max: Int,
    val canSplit: Boolean = false,
    initialSplit: Boolean = false,
    initialGapPercent: Int = SplitGap.DEFAULT,
) {
    /** 正在顯示的高度百分比：拖動時即時改變，鍵盤跟着變高變矮。 */
    var percent by mutableIntStateOf(initial.coerceAtMost(max))

    /** 打橫時是否分成左右兩半。 */
    var split by mutableStateOf(initialSplit)

    /** 分體鍵盤的中縫闊度百分比（SplitGap.MIN 至 SplitGap.MAX）。 */
    var gapPercent by mutableIntStateOf(SplitGap.nearest(initialGapPercent.toFloat()))
}

/** 調整列左邊的握把：兩條短橫線。 */
private val GripWidth = 18.dp
private val GripThickness = 2.dp
private val GripGap = 4.dp

/** 左右拖動調整列時，每移過這個距離改一格中縫闊度（5%），靈敏度跟上下調高度一致。 */
internal val SplitGapStepDistance = 20.dp

private enum class DragAxis { Undecided, Vertical, Horizontal }

/** 依水平拖動距離計算分體狀態與中縫百分比；向左推到少於最小闊度一半時合併，並保留原本記住的中縫百分比。 */
internal fun splitGapAtDrag(
    startSplit: Boolean,
    startGapPercent: Int,
    deltaX: Float,
    stepPx: Float,
    currentGap: Int,
): Pair<Boolean, Int> {
    val startEffectiveGap = if (startSplit) startGapPercent else 0
    val step = stepPx.coerceAtLeast(1f)
    val raw = startEffectiveGap + (deltaX / step) * SplitGap.STEP
    return if (raw < SplitGap.MIN / 2f) {
        false to currentGap
    } else {
        true to SplitGap.nearest(raw)
    }
}

/**
 * 一隻手指拖動調整列：上下拖動改鍵盤高度；canSplit 時左右拖動改分體中縫闊度（推回最窄就合併）。
 * 鍵盤變高變矮時視窗也跟着移動，視窗裏的座標會追不上，所以一律用手指在螢幕上的 rawX / rawY 計算。
 */
private class StripDrag(
    val startX: Float,
    val startY: Float,
    val startPercent: Int,
    private val startHeight: Float,
    val startSplit: Boolean,
    val startGapPercent: Int,
    private val gapStepPx: Float,
) {
    var axis = DragAxis.Undecided

    fun percentAt(y: Float): Int = KeyboardHeight.nearest(startPercent * (startHeight - (y - startY)) / startHeight)

    fun splitAt(x: Float, currentGap: Int): Pair<Boolean, Int> =
        splitGapAtDrag(startSplit, startGapPercent, x - startX, gapStepPx, currentGap)
}

/** 調整列的觸控狀態，只在觸控事件裏讀寫，不用重組。 */
private class StripTouch {
    var drag: StripDrag? = null
}

/**
 * 調整列：左邊是握把、目前的百分比和說明，用一隻手指按住上下拖動改高度（打橫時左右拖動改分體中縫闊度），每過一格輕震一下，
 * 放手就存入設定；右邊是「分體／合併」（打橫時）、「還原」和「完成」。
 * TalkBack 把拖動的範圍當作調整桿，每次加減一格，即時存入。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HeightAdjustStrip(
    adjustment: HeightAdjustment,
    keyArea: Dp,
    colors: KeyboardColors,
    onSave: (Int) -> Unit,
    onSaveSplit: (enabled: Boolean, gapPercent: Int) -> Unit = { _, _ -> },
    onReset: () -> Unit,
    onDone: () -> Unit,
) {
    val view = LocalView.current
    val slop = LocalViewConfiguration.current.touchSlop
    val feedback by rememberUpdatedState(LocalKeyFeedback.current)
    val currentOnSave by rememberUpdatedState(onSave)
    val currentOnSaveSplit by rememberUpdatedState(onSaveSplit)
    val density = LocalDensity.current
    val keyAreaPx by rememberUpdatedState(with(density) { keyArea.toPx() })
    val gapStepPx by rememberUpdatedState(with(density) { SplitGapStepDistance.toPx() })
    val touch = remember(adjustment) { StripTouch() }
    val percent = adjustment.percent
    val label = stringResource(R.string.keyboard_height)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(LocalKeyboardDimensions.current.barHeight)
            // 底部一條分隔線，和下面的候選列分開。
            .drawBehind {
                val line = 1.dp.toPx()
                drawRect(colors.divider, Offset(0f, size.height - line), Size(size.width, line))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                // Compose 的觸控事件不提供螢幕座標，所以直接讀 MotionEvent 的 rawX 和 rawY。
                .pointerInteropFilter { motion ->
                    when (motion.actionMasked) {
                        MotionEvent.ACTION_DOWN -> touch.drag = StripDrag(
                            startX = motion.rawX,
                            startY = motion.rawY,
                            startPercent = adjustment.percent,
                            startHeight = keyAreaPx,
                            startSplit = adjustment.split,
                            startGapPercent = adjustment.gapPercent,
                            gapStepPx = gapStepPx,
                        )
                        MotionEvent.ACTION_MOVE -> touch.drag?.let { drag ->
                            if (drag.axis == DragAxis.Undecided) {
                                val dx = abs(motion.rawX - drag.startX)
                                val dy = abs(motion.rawY - drag.startY)
                                if (dx > slop || dy > slop) {
                                    drag.axis = if (!adjustment.canSplit || dy >= dx) DragAxis.Vertical else DragAxis.Horizontal
                                }
                            }
                            when (drag.axis) {
                                DragAxis.Vertical -> {
                                    val next = drag.percentAt(motion.rawY).coerceAtMost(adjustment.max)
                                    if (next != adjustment.percent) {
                                        adjustment.percent = next
                                        feedback.step(view)
                                    }
                                }
                                DragAxis.Horizontal -> {
                                    val (nextSplit, nextGap) = drag.splitAt(motion.rawX, adjustment.gapPercent)
                                    if (nextSplit != adjustment.split || nextGap != adjustment.gapPercent) {
                                        adjustment.split = nextSplit
                                        adjustment.gapPercent = nextGap
                                        feedback.step(view)
                                    }
                                }
                                DragAxis.Undecided -> Unit
                            }
                        }
                        // 放手、取消或多了一隻手指：停止拖動，有改動就存入。
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> touch.drag?.let { drag ->
                            touch.drag = null
                            if (adjustment.percent != drag.startPercent) currentOnSave(adjustment.percent)
                            if (adjustment.split != drag.startSplit || adjustment.gapPercent != drag.startGapPercent) {
                                currentOnSaveSplit(adjustment.split, adjustment.gapPercent)
                            }
                        }
                    }
                    true
                }
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = "$percent%"
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = percent.toFloat(),
                        range = KeyboardHeight.MIN.toFloat()..adjustment.max.toFloat(),
                        steps = ((adjustment.max - KeyboardHeight.MIN) / KeyboardHeight.STEP - 1).coerceAtLeast(0),
                    )
                    setProgress { target ->
                        val next = KeyboardHeight.nearest(target).coerceAtMost(adjustment.max)
                        if (next != adjustment.percent) {
                            adjustment.percent = next
                            currentOnSave(next)
                        }
                        true
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(GripGap)) {
                repeat(2) {
                    Box(
                        Modifier
                            .size(GripWidth, GripThickness)
                            .background(colors.label, CircleShape),
                    )
                }
            }
            val heightText = stringResource(R.string.height_percent, percent)
            val readout = if (adjustment.canSplit && adjustment.split) {
                "$heightText · " + stringResource(R.string.adjust_split_percent, adjustment.gapPercent)
            } else {
                heightText
            }
            Text(
                text = readout,
                color = colors.label,
                fontSize = 15.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp),
            )
            Text(
                text = stringResource(if (adjustment.canSplit) R.string.adjust_landscape_hint else R.string.adjust_height_hint),
                color = colors.secondaryLabel,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (adjustment.canSplit) {
            if (adjustment.split) {
                GapStepButton(
                    symbol = "−",
                    description = stringResource(R.string.adjust_split_narrower),
                    enabled = adjustment.gapPercent > SplitGap.MIN,
                    colors = colors,
                ) {
                    val next = (adjustment.gapPercent - SplitGap.STEP).coerceAtLeast(SplitGap.MIN)
                    if (next != adjustment.gapPercent) {
                        adjustment.gapPercent = next
                        feedback.step(view)
                        currentOnSaveSplit(true, next)
                    }
                }
                GapStepButton(
                    symbol = "+",
                    description = stringResource(R.string.adjust_split_wider),
                    enabled = adjustment.gapPercent < SplitGap.MAX,
                    colors = colors,
                ) {
                    val next = (adjustment.gapPercent + SplitGap.STEP).coerceAtMost(SplitGap.MAX)
                    if (next != adjustment.gapPercent) {
                        adjustment.gapPercent = next
                        feedback.step(view)
                        currentOnSaveSplit(true, next)
                    }
                }
            }
            BarItem(
                text = stringResource(if (adjustment.split) R.string.adjust_merge_button else R.string.adjust_split_button),
                colors = colors,
                english = true,
                onTap = {
                    val next = !adjustment.split
                    adjustment.split = next
                    currentOnSaveSplit(next, adjustment.gapPercent)
                },
            )
        }
        BarItem(stringResource(R.string.adjust_height_reset), colors, english = true, onTap = onReset)
        BarItem(stringResource(R.string.adjust_height_done), colors, marked = true, english = true, onTap = onDone)
    }
}

/** 調整列裏逐格收窄／拉闊分體中縫的按鈕（− / +）。 */
@Composable
private fun GapStepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    colors: KeyboardColors,
    onTap: () -> Unit,
) {
    PressableBox(
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 2.dp, vertical = 4.dp),
        color = colors.functionKey,
        pressedColor = colors.pressedKey,
        description = description,
        onTap = { if (enabled) onTap() },
    ) {
        Text(
            text = symbol,
            color = if (enabled) colors.label else colors.secondaryLabel.copy(alpha = 0.4f),
            fontSize = 17.sp,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}
