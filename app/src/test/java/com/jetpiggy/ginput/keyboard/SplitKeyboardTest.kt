package com.jetpiggy.ginput.keyboard

import androidx.compose.ui.unit.dp
import com.jetpiggy.ginput.settings.SplitSpaceOrder
import com.jetpiggy.ginput.typing.SpaceChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplitKeyboardTest {

    private val threshold = 96f

    @Test
    fun spreadingTwoFingersApartSplitsTheKeyboard() {
        assertEquals(
            true,
            detectSplitPinch(
                startX1 = 300f, startY1 = 100f,
                startX2 = 500f, startY2 = 100f,
                x1 = 245f, y1 = 105f,
                x2 = 555f, y2 = 98f,
                thresholdPx = threshold,
            ),
        )
        // 右手拇指比左手拇指早落指（startX1 > startX2）也一樣。
        assertEquals(
            true,
            detectSplitPinch(
                startX1 = 500f, startY1 = 100f,
                startX2 = 300f, startY2 = 100f,
                x1 = 560f, y1 = 100f,
                x2 = 240f, y2 = 100f,
                thresholdPx = threshold,
            ),
        )
    }

    @Test
    fun pinchingTwoFingersTogetherMergesTheKeyboard() {
        assertEquals(
            false,
            detectSplitPinch(
                startX1 = 180f, startY1 = 120f,
                startX2 = 720f, startY2 = 120f,
                x1 = 240f, y1 = 118f,
                x2 = 660f, y2 = 124f,
                thresholdPx = threshold,
            ),
        )
        assertEquals(
            false,
            detectSplitPinch(
                startX1 = 720f, startY1 = 120f,
                startX2 = 180f, startY2 = 120f,
                x1 = 660f, y1 = 120f,
                x2 = 240f, y2 = 120f,
                thresholdPx = threshold,
            ),
        )
    }

    @Test
    fun anchoringOneThumbWhileMovingTheOtherStillTriggers() {
        assertEquals(
            true,
            detectSplitPinch(
                startX1 = 300f, startY1 = 100f,
                startX2 = 500f, startY2 = 100f,
                x1 = 310f, y1 = 104f,
                x2 = 615f, y2 = 102f,
                thresholdPx = threshold,
            ),
        )
        assertEquals(
            false,
            detectSplitPinch(
                startX1 = 200f, startY1 = 100f,
                startX2 = 700f, startY2 = 100f,
                x1 = 310f, y1 = 96f,
                x2 = 708f, y2 = 100f,
                thresholdPx = threshold,
            ),
        )
    }

    @Test
    fun smallTwoThumbTypingMovementsDoNotTrigger() {
        assertNull(
            detectSplitPinch(
                startX1 = 300f, startY1 = 100f,
                startX2 = 500f, startY2 = 100f,
                x1 = 275f, y1 = 102f,
                x2 = 525f, y2 = 99f,
                thresholdPx = threshold,
            ),
        )
    }

    @Test
    fun parallelTwoFingerHorizontalSwipeDoesNotTrigger() {
        assertNull(
            detectSplitPinch(
                startX1 = 200f, startY1 = 100f,
                startX2 = 400f, startY2 = 100f,
                x1 = 260f, y1 = 100f,
                x2 = 580f, y2 = 100f,
                thresholdPx = threshold,
            ),
        )
    }

    @Test
    fun mostlyVerticalMovementDoesNotTrigger() {
        assertNull(
            detectSplitPinch(
                startX1 = 300f, startY1 = 100f,
                startX2 = 500f, startY2 = 100f,
                x1 = 240f, y1 = 200f,
                x2 = 560f, y2 = 200f,
                thresholdPx = threshold,
            ),
        )
    }

    @Test
    fun sideColumnExpandsOnlyForCutout() {
        assertEquals(72.dp, sideColumnWidth(0.dp))
        assertEquals(84.dp, sideColumnWidth(24.dp))
    }

    @Test
    fun horizontalDragOnAdjustStripStepsSplitGapPredictably() {
        val stepPx = 40f
        // 向右拖一格（40px）加 5%，拖兩格加 10%，上限 40%。
        assertEquals(true to 25, splitGapAtDrag(startSplit = true, startGapPercent = 20, deltaX = stepPx, stepPx = stepPx, currentGap = 20))
        assertEquals(true to 30, splitGapAtDrag(startSplit = true, startGapPercent = 20, deltaX = stepPx * 2, stepPx = stepPx, currentGap = 20))
        assertEquals(true to 40, splitGapAtDrag(startSplit = true, startGapPercent = 20, deltaX = stepPx * 8, stepPx = stepPx, currentGap = 20))
        // 向左拖收窄中縫；推到少於 5% 時合併，同時保留原本記住的中縫百分比。
        assertEquals(true to 15, splitGapAtDrag(startSplit = true, startGapPercent = 20, deltaX = -stepPx, stepPx = stepPx, currentGap = 20))
        assertEquals(true to 10, splitGapAtDrag(startSplit = true, startGapPercent = 20, deltaX = -stepPx * 2, stepPx = stepPx, currentGap = 20))
        assertEquals(false to 15, splitGapAtDrag(startSplit = true, startGapPercent = 20, deltaX = -stepPx * 4, stepPx = stepPx, currentGap = 15))
        // 未分體時向右拖兩格就開啟分體。
        assertEquals(true to 10, splitGapAtDrag(startSplit = false, startGapPercent = 20, deltaX = stepPx * 2, stepPx = stepPx, currentGap = 20))
    }

    @Test
    fun splitSpaceAssignsEachHalfToItsOwnSpacebar() {
        assertEquals(SpaceChoice.Chinese, SplitSpaceOrder.ChineseLeft.choiceAt(left = true))
        assertEquals(SpaceChoice.English, SplitSpaceOrder.ChineseLeft.choiceAt(left = false))
        assertEquals(SpaceChoice.English, SplitSpaceOrder.EnglishLeft.choiceAt(left = true))
        assertEquals(SpaceChoice.Chinese, SplitSpaceOrder.EnglishLeft.choiceAt(left = false))
    }
}
