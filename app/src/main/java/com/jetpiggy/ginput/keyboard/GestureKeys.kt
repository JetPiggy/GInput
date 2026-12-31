package com.jetpiggy.ginput.keyboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.settings.SplitSpaceOrder
import com.jetpiggy.ginput.typing.SpaceChoice
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Delete 鍵向左掃，每掃過這個距離多選取一個字詞。 */
private val WordStep = 28.dp

/** 手指掃到離鍵盤左邊這個距離以內，就選取整行。 */
private val LineEdge = 32.dp

private const val REPEAT_DELAY_MILLIS = 400L
private const val REPEAT_FIRST_INTERVAL_MILLIS = 90L
private const val REPEAT_SPEEDUP_MILLIS = 6L
private const val REPEAT_FASTEST_INTERVAL_MILLIS = 30L

/**
 * 空白鍵：按一下打空格；按住左右掃，移過 touch slop 就開始游標滑動，不用像其他鍵移那麼遠。
 * split 不是 null 就分邊：左右兩半各自選中文或寫英文，按了哪一半看手指按下的位置。
 * fixedChoice 不是 null（分體鍵盤加空白鍵分邊）時，整條空白鍵固定負責其中一邊的功能，並標示「中」或「英」。
 */
@Composable
internal fun RowScope.SpaceKey(
    colors: KeyboardColors,
    weight: Float,
    onKey: (KeyAction) -> Unit,
    split: SplitSpaceOrder? = null,
    fixedChoice: SpaceChoice? = null,
    /** 分體鍵盤右半邊的空白鍵：飛豬貼紙用來放小噴射雲，左半邊／一般空白鍵放「篤豬鼻」。 */
    splitRightHalf: Boolean = false,
) {
    val view = LocalView.current
    val slide = LocalCursorSlide.current
    val currentOnKey by rememberUpdatedState(onKey)
    val currentSplit by rememberUpdatedState(split)
    val currentFixed by rememberUpdatedState(fixedChoice)
    val feedback by rememberUpdatedState(LocalKeyFeedback.current)
    val dimensions = LocalKeyboardDimensions.current
    val description = when (fixedChoice) {
        SpaceChoice.Chinese -> stringResource(R.string.key_space_chinese)
        SpaceChoice.English -> stringResource(R.string.key_space_english)
        null -> stringResource(R.string.key_space)
    }
    var pressed by remember { mutableStateOf(false) }
    /** 分邊時按着的那一半。 */
    var pressedHalf by remember { mutableStateOf<SpaceChoice?>(null) }
    val baseColor = colors.spaceKeyColor ?: colors.key

    Box(
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .padding(horizontal = KeyPaddingX, vertical = KeyPaddingY)
            .keyShadow(colors.keyShadow, depth = colors.keyShadowDepth)
            .clip(KeyShape)
            .background(if (pressed && split == null) colors.pressedKey else baseColor)
            .keyBorder(colors)
            .then(
                // 分邊時兩半各自是一個按鈕（SplitSpaceHalves）。
                if (split != null) {
                    Modifier
                } else {
                    Modifier.clearAndSetSemantics {
                        contentDescription = description
                        role = Role.Button
                        onClick {
                            val fixed = currentFixed
                            currentOnKey(if (fixed == null) KeyAction.Space else KeyAction.SplitSpace(fixed))
                            true
                        }
                    }
                },
            )
            .pointerInput(slide) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val half = currentFixed ?: currentSplit?.choiceAt(left = down.position.x < size.width / 2f)
                    pressed = true
                    pressedHalf = half
                    feedback.press(view, KeySound.Space)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                currentOnKey(if (half == null) KeyAction.Space else KeyAction.SplitSpace(half))
                                break
                            }
                            val singleOrShift = slide?.shiftHeld == true || event.changes.count { it.pressed } <= 1
                            if (slide != null && singleOrShift && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                pressedHalf = null
                                followCursorSlide(down.id, slide, view, feedback)
                                break
                            }
                        }
                    } finally {
                        pressed = false
                        pressedHalf = null
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // 品牌主題空白鍵裝飾：飛豬貼紙印「篤豬鼻」（分體右半印小噴射雲）；飛豬雲海淺色印趴雲午睡飛豬。
        when {
            colors.style == KeyboardThemeStyle.JetPiggySticker -> {
                val res = if (splitRightHalf) R.drawable.brand_kb_enter_cloud else R.drawable.brand_kb_boop_snoot
                val artAlpha = if (split != null || fixedChoice != null) 0.42f else 1f
                Image(
                    painter = painterResource(res),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxHeight(if (splitRightHalf) 0.62f else 0.78f)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .alpha(artAlpha),
                )
            }
            colors.style == KeyboardThemeStyle.JetPiggyCloudSea && colors.darkNavigationIcons && split == null && fixedChoice == null && !splitRightHalf -> {
                Image(
                    painter = painterResource(R.drawable.brand_kb_cloud_nap),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxHeight(0.84f)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .alpha(0.92f),
                )
            }
        }
        when {
            split != null -> SplitSpaceHalves(split, pressedHalf, colors) { currentOnKey(KeyAction.SplitSpace(it)) }
            fixedChoice != null -> Text(
                text = stringResource(
                    if (fixedChoice == SpaceChoice.Chinese) R.string.key_space_label_chinese else R.string.key_space_label_english,
                ),
                color = if (colors.style == KeyboardThemeStyle.JetPiggySticker) Color(0xFF161616) else colors.secondaryLabel,
                style = tightText(dimensions.cornerSize),
            )
        }
    }
}

/** 分邊次序下，左半或右半是哪一樣。 */
internal fun SplitSpaceOrder.choiceAt(left: Boolean): SpaceChoice =
    if ((this == SplitSpaceOrder.ChineseLeft) == left) SpaceChoice.Chinese else SpaceChoice.English

/**
 * 分邊空白鍵的鍵面：兩半各有一個小字（「中」「英」，和鍵角落的小字一樣大），在那一半的中間；
 * 中間的分隔線用次要字色加透明度，深色主題也看得到。按着的那一半變深色。
 */
@Composable
private fun BoxScope.SplitSpaceHalves(
    split: SplitSpaceOrder,
    pressedHalf: SpaceChoice?,
    colors: KeyboardColors,
    onClick: (SpaceChoice) -> Unit,
) {
    val dimensions = LocalKeyboardDimensions.current
    val labels = mapOf(
        SpaceChoice.Chinese to stringResource(R.string.key_space_label_chinese),
        SpaceChoice.English to stringResource(R.string.key_space_label_english),
    )
    val descriptions = mapOf(
        SpaceChoice.Chinese to stringResource(R.string.key_space_chinese),
        SpaceChoice.English to stringResource(R.string.key_space_english),
    )
    val splitTextColor = if (colors.style == KeyboardThemeStyle.JetPiggySticker) Color(0xFF161616) else colors.secondaryLabel
    Row(Modifier.fillMaxSize()) {
        for (left in listOf(true, false)) {
            val choice = split.choiceAt(left)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (pressedHalf == choice) colors.pressedKey else Color.Transparent)
                    .clearAndSetSemantics {
                        contentDescription = descriptions.getValue(choice)
                        role = Role.Button
                        onClick { onClick(choice); true }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(labels.getValue(choice), color = splitTextColor, style = tightText(dimensions.cornerSize))
            }
        }
    }
    Box(
        Modifier
            .align(Alignment.Center)
            .width(1.dp)
            .fillMaxHeight(SPLIT_DIVIDER_HEIGHT)
            .background(splitTextColor.copy(alpha = SPLIT_DIVIDER_ALPHA)),
    )
}

/** 分邊空白鍵中間的分隔線：佔鍵高的四成，次要字色的 40%。 */
private const val SPLIT_DIVIDER_HEIGHT = 0.4f
private const val SPLIT_DIVIDER_ALPHA = 0.4f

/**
 * Delete 鍵：按一下刪一個字；按住連續刪除並逐漸加速；
 * 向左掃逐個字詞選取，放手就刪除，掃到最左邊選取整行，掃回原位就取消。
 */
@Composable
internal fun RowScope.DeleteKey(colors: KeyboardColors, weight: Float, onKey: (KeyAction) -> Unit) {
    val view = LocalView.current
    val density = LocalDensity.current
    val wordStepPx = with(density) { WordStep.toPx() }
    val edgePx = with(density) { LineEdge.toPx() }
    val scope = rememberCoroutineScope()
    val currentOnKey by rememberUpdatedState(onKey)
    val feedback by rememberUpdatedState(LocalKeyFeedback.current)
    val description = stringResource(R.string.key_delete)
    var pressed by remember { mutableStateOf(false) }
    var keyLeft by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .padding(horizontal = KeyPaddingX, vertical = KeyPaddingY)
            .onGloballyPositioned { keyLeft = it.positionInRoot().x }
            .keyShadow(colors.keyShadow, depth = colors.keyShadowDepth)
            .clip(KeyShape)
            .background(if (pressed) colors.pressedKey else colors.functionKey)
            .keyBorder(colors)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { currentOnKey(KeyAction.Delete); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    pressed = true
                    feedback.press(view, KeySound.Delete)
                    var repeating = false
                    var selecting = false
                    var selection = 0 to false
                    val repeat = scope.launch {
                        delay(REPEAT_DELAY_MILLIS)
                        repeating = true
                        var interval = REPEAT_FIRST_INTERVAL_MILLIS
                        while (true) {
                            currentOnKey(KeyAction.DeleteRepeat)
                            feedback.press(view, KeySound.Delete)
                            delay(interval)
                            interval = (interval - REPEAT_SPEEDUP_MILLIS).coerceAtLeast(REPEAT_FASTEST_INTERVAL_MILLIS)
                        }
                    }
                    var settled = false
                    var cancelled = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) {
                                cancelled = true
                                repeat.cancel()
                                break
                            }
                            if (!change.pressed) break
                            val leftward = down.position.x - change.position.x
                            val slop = viewConfiguration.touchSlop
                            if (!repeating && !selecting && event.changes.count { it.pressed } <= 1 && leftward > slop) {
                                selecting = true
                                repeat.cancel()
                            }
                            if (selecting) {
                                change.consume()
                                val wholeLine = keyLeft + change.position.x < edgePx
                                val words = when {
                                    wholeLine || leftward <= slop -> 0
                                    else -> ((leftward - slop) / wordStepPx).toInt() + 1
                                }
                                val next = words to wholeLine
                                if (next != selection) {
                                    selection = next
                                    currentOnKey(KeyAction.SelectBackward(words, wholeLine))
                                    feedback.step(view)
                                }
                            }
                        }
                        settled = true
                    } finally {
                        repeat.cancel()
                        pressed = false
                        // 手勢中途被系統取消時也要解除延後查詢，免得旗標一直留着。
                        if (!settled && repeating) currentOnKey(KeyAction.RefreshCursorContext)
                    }
                    when {
                        cancelled -> if (repeating) currentOnKey(KeyAction.RefreshCursorContext) else if (selecting) {
                            currentOnKey(KeyAction.FinishBackwardSelection(delete = false))
                        }
                        selecting -> currentOnKey(
                            KeyAction.FinishBackwardSelection(delete = selection.first > 0 || selection.second),
                        )
                        repeating -> currentOnKey(KeyAction.RefreshCursorContext)
                        else -> currentOnKey(KeyAction.Delete)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        KeyIcon(R.drawable.ic_backspace, colors.label)
    }
}
