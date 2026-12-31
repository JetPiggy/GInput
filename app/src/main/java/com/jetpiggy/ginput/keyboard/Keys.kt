package com.jetpiggy.ginput.keyboard

import android.media.AudioManager
import android.view.View
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.settings.KeyLabels
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
internal data class KeyboardDimensions(
    val rowHeight: Dp,
    /** 數字行比其他行矮。 */
    val numberRowHeight: Dp,
    val barHeight: Dp,
    /** 字母鍵的大字：英文字母（字根小）、倉頡字根（英文小）和只有英文字母時。字根的字形較大，所以小一點。 */
    val letterSize: TextUnit,
    val radicalSize: TextUnit,
    val lettersOnlySize: TextUnit,
    /** 數字行的數字。 */
    val numberRowSize: TextUnit,
    /** 字母鍵角落的小字：右上角的字根或字母，以及左上角長按數字的提示。 */
    val cornerSize: TextUnit,
    val digitHintSize: TextUnit,
    val candidateSize: TextUnit,
    /** 候選列的英文建議。 */
    val englishSize: TextUnit,
    /** 按鍵放大預覽的最小闊度、高度和字級。 */
    val previewWidth: Dp,
    val previewHeight: Dp,
    val previewSize: TextUnit,
)

internal val PortraitDimensions = KeyboardDimensions(
    rowHeight = 54.dp,
    numberRowHeight = 46.dp,
    barHeight = 44.dp,
    letterSize = 21.sp,
    radicalSize = 20.sp,
    lettersOnlySize = 22.sp,
    numberRowSize = 18.sp,
    cornerSize = 11.sp,
    digitHintSize = 10.sp,
    candidateSize = 21.sp,
    englishSize = 17.sp,
    previewWidth = 46.dp,
    previewHeight = 52.dp,
    previewSize = 30.sp,
)

/** 手機打橫時螢幕矮：候選列和四行按鍵都是 38dp。這個版面沒有獨立的數字行，numberRowHeight 用不到。 */
internal val LandscapeDimensions = KeyboardDimensions(
    rowHeight = 38.dp,
    numberRowHeight = 32.dp,
    barHeight = 38.dp,
    letterSize = 17.sp,
    radicalSize = 16.sp,
    lettersOnlySize = 18.sp,
    numberRowSize = 15.sp,
    cornerSize = 11.sp,
    digitHintSize = 10.sp,
    candidateSize = 18.sp,
    englishSize = 15.sp,
    previewWidth = 46.dp,
    previewHeight = 40.dp,
    previewSize = 26.sp,
)

internal val LocalKeyboardDimensions = staticCompositionLocalOf { PortraitDimensions }

/** 鍵面四周的空位：左右各 3dp（鍵與鍵相隔 6dp），上下各 5dp。 */
internal val KeyPaddingX = 3.dp
internal val KeyPaddingY = 5.dp

/** 鍵盤四周的邊距：左右各 3dp，上下各 4dp。 */
internal val KeyboardPaddingX = 3.dp
internal val KeyboardPaddingY = 4.dp

/**
 * 按鍵盤高度的設定（scale）調整按鍵的高度。矮鍵盤的鍵面較矮，鍵面上的字也按鍵面高度同比例縮小，
 * 角落的小字和下面的大字才不會碰到；標準和高鍵盤的字保持設計稿的大小。候選列不受影響。
 */
internal fun KeyboardDimensions.withHeight(scale: Float): KeyboardDimensions {
    val scaledRow = rowHeight * scale
    val text = ((scaledRow - KeyPaddingY * 2) / (rowHeight - KeyPaddingY * 2)).coerceAtMost(1f)
    return copy(
        rowHeight = scaledRow,
        numberRowHeight = numberRowHeight * scale,
        letterSize = letterSize * text,
        radicalSize = radicalSize * text,
        lettersOnlySize = lettersOnlySize * text,
        numberRowSize = numberRowSize * text,
        cornerSize = cornerSize * text,
        digitHintSize = digitHintSize * text,
    )
}

private val KeyCorner = 6.dp

/** 鍵面的形狀；候選字和工具列按下時的底色也用這個圓角。 */
internal val KeyShape = RoundedCornerShape(KeyCorner)

private val PreviewShape = RoundedCornerShape(8.dp)

/**
 * 按鍵底部 1dp 的實色陰影，不模糊。要放在 clip 之前，否則會被切掉。
 * 只畫鍵面外面露出的一截：漸變主題的按鍵半透明，鍵面下面不可以透出陰影。
 */
internal fun Modifier.keyShadow(color: Color, corner: Dp = KeyCorner, depth: Dp = 1.dp): Modifier = drawWithCache {
    val radius = CornerRadius(corner.toPx())
    val face = Path().apply { addRoundRect(RoundRect(size.toRect(), radius)) }
    val offset = Offset(0f, depth.toPx())
    onDrawBehind {
        clipPath(face, ClipOp.Difference) {
            drawRoundRect(color = color, topLeft = offset, size = size, cornerRadius = radius)
        }
    }
}

/** 按鍵鍵面外框：一般主題不畫；飛豬貼紙用粗墨線、果凍鍵帽用柔白高光邊。 */
internal fun Modifier.keyBorder(colors: KeyboardColors, shape: RoundedCornerShape = KeyShape): Modifier {
    val border = colors.keyBorder ?: return this
    if (colors.keyBorderWidth <= 0.dp) return this
    return border(colors.keyBorderWidth, border, shape)
}

/** 按鍵的底色：字元鍵、功能鍵，以及 Shift 開了時的兩種藍色（Accent 是大寫鎖定，AccentSoft 是單次大寫）。 */
internal enum class KeyStyle { Character, Function, Accent, AccentSoft }

/** 按鍵音的種類，對應系統的按鍵音效。 */
internal enum class KeySound(val effect: Int) {
    Standard(AudioManager.FX_KEYPRESS_STANDARD),
    Space(AudioManager.FX_KEYPRESS_SPACEBAR),
    Delete(AudioManager.FX_KEYPRESS_DELETE),
    Enter(AudioManager.FX_KEYPRESS_RETURN),
}

/** 按鍵和候選字共用的觸感和聲音：震動照按鍵震動的設定（haptics）；audio 是 null 就不出按鍵音。 */
internal class KeyFeedback(private val haptics: KeyHaptics, private val audio: AudioManager?) {
    fun press(view: View, sound: KeySound = KeySound.Standard) {
        haptics.perform(view, KeyHaptic.Press)
        // 音量 -1 表示用系統預設的按鍵音量；系統靜音時不會發聲。
        audio?.playSoundEffect(sound.effect, -1f)
    }

    /** 游標滑動、Delete 鍵向左掃和改字揀字每移一格：輕震一下，不發聲。 */
    fun step(view: View) = haptics.perform(view, KeyHaptic.Step)

    /** 長按整句候選、開始揀字。 */
    fun longPress(view: View) = haptics.perform(view, KeyHaptic.LongPress)
}

internal val LocalKeyFeedback = staticCompositionLocalOf { KeyFeedback(KeyHaptics.System, audio = null) }

/** 按鍵放大預覽：按住字母或符號鍵時，在按鍵上方放大顯示那個字。owner 是按着的那個鍵。 */
@Immutable
internal data class KeyPreview(val owner: Any, val label: String, val bounds: Rect)

@Stable
internal class KeyPreviewState {
    var shown by mutableStateOf<KeyPreview?>(null)
        private set

    fun show(preview: KeyPreview) {
        shown = preview
    }

    fun hide(owner: Any) {
        if (shown?.owner === owner) shown = null
    }
}

/** 關了按鍵放大預覽時是 null。 */
internal val LocalKeyPreview = staticCompositionLocalOf<KeyPreviewState?> { null }

/**
 * 畫在鍵盤最上層的預覽；origin 和 width 是鍵盤在畫面上的位置和闊度。
 * 預覽的底邊貼着鍵頂；橫向時按鍵比預覽闊，預覽就和按鍵一樣闊。
 */
@Composable
internal fun KeyPreviewBubble(state: KeyPreviewState, origin: Offset, width: Float, colors: KeyboardColors) {
    val preview = state.shown ?: return
    val dimensions = LocalKeyboardDimensions.current
    val density = LocalDensity.current
    val isPiggyBubble = colors.style == KeyboardThemeStyle.JetPiggySticker
    val baseW = maxOf(with(density) { dimensions.previewWidth.toPx() }, preview.bounds.width)
    val baseH = with(density) { dimensions.previewHeight.toPx() }
    val bubbleWidth = if (isPiggyBubble) baseW * 1.48f else baseW
    val bubbleHeight = if (isPiggyBubble) baseH * 1.28f else baseH
    val x = (preview.bounds.center.x - origin.x - bubbleWidth / 2).coerceIn(0f, (width - bubbleWidth).coerceAtLeast(0f))
    val y = (preview.bounds.top - origin.y - bubbleHeight).coerceAtLeast(0f)
    if (isPiggyBubble) {
        Box(
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(with(density) { bubbleWidth.toDp() }, with(density) { bubbleHeight.toDp() }),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.brand_kb_popup_bubble),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize(),
            )
            // 豬耳在頂部佔約兩成高度，字往下微調到白色氣泡方框中央；氣泡底固定純白，配墨黑字。
            Text(
                text = preview.label,
                color = Color(0xFF161616),
                fontSize = previewFontSize(preview.label, dimensions.previewSize),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = with(density) { (bubbleHeight * 0.16f).toDp() }),
            )
        }
        return
    }
    Box(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(with(density) { bubbleWidth.toDp() }, with(density) { bubbleHeight.toDp() })
            .shadow(4.dp, PreviewShape)
            .background(colors.preview, PreviewShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = preview.label,
            color = colors.label,
            fontSize = previewFontSize(preview.label, dimensions.previewSize),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 漢字（例如倉頡字根）的字形較大，小 2sp；「……」這類兩個字的符號縮小，才放得進預覽。 */
private fun previewFontSize(label: String, size: TextUnit): TextUnit = when {
    label.codePointCount(0, label.length) != 1 -> size * 0.6f
    Character.UnicodeScript.of(label.codePointAt(0)) == Character.UnicodeScript.HAN -> (size.value - 2f).sp
    else -> size
}

/**
 * 打字的按鍵區（字母頁、123 頁、最底一行和數字鍵盤）裏是 true：一行裏不是按鍵的地方，
 * 例如 a 行兩端的空位和鍵盤左右的邊距，都算同一行最近的鍵。面板的一行有大片空位，不這樣做。
 */
internal val LocalNearestKeyInRow = staticCompositionLocalOf { false }

/** 比任何一行都闊。 */
private val WholeRow = 10_000.dp

/** 只改最小觸控範圍，其他照用原本的設定。 */
internal class TouchTargetConfiguration(
    base: ViewConfiguration,
    override val minimumTouchTargetSize: DpSize,
) : ViewConfiguration by base

/**
 * 一行按鍵。按在鍵面以外（鍵與鍵之間、行與行之間），就算這一行最近的鍵；上下只到這一行的範圍。
 * bottom 是鍵盤最底一行，連鍵盤底部的邊距也算。
 * 做法是加大這一行的最小觸控範圍（ViewConfiguration.minimumTouchTargetSize）：
 * Compose 把鍵面以外的觸控交給範圍內最近的鍵，按在鍵面上的仍然是那個鍵。
 */
@Composable
internal fun KeyRow(
    height: Dp = LocalKeyboardDimensions.current.rowHeight,
    bottom: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val base = LocalViewConfiguration.current
    val acrossRow = LocalNearestKeyInRow.current
    val touch = remember(base, height, bottom, acrossRow) {
        TouchTargetConfiguration(
            base,
            DpSize(
                width = if (acrossRow) WholeRow else base.minimumTouchTargetSize.width,
                height = height + if (bottom) KeyboardPaddingY * 2 else 0.dp,
            ),
        )
    }
    CompositionLocalProvider(LocalViewConfiguration provides touch) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            content = content,
        )
    }
}

/** 按下之後手指移動了怎樣處理。 */
internal sealed interface PressMode {
    /** 一般按鈕：手指移出範圍就取消。候選字、面板裏的項目和按鍵用這個。 */
    data object Button : PressMode

    /**
     * 打字用的按鍵：手指移開了，放手時仍然算按了一下；左右移過 SlideStart 就變成游標滑動。
     * shift 是 Shift 鍵：按住時其他鍵的游標滑動是選取，由它開始的游標滑動也是選取。
     */
    data class Key(val slide: CursorSlide, val shift: Boolean = false) : PressMode
}

/** 一次按壓怎樣完結。 */
private sealed interface PressEnd {
    data object Tap : PressEnd
    data object Cancel : PressEnd

    /** 開始游標滑動；direction 是 -1（向左）或 1（向右）。 */
    data class Slide(val direction: Int) : PressEnd
}

/**
 * 等這次按壓完結：放手是 Tap；被父層用了（例如列表開始捲動）是 Cancel，cancelOnLeave 而手指移出範圍也是 Cancel；
 * slideStart 不是 null 而手指左右移過這個距離，就是 Slide。
 */
private suspend fun AwaitPointerEventScope.awaitPressEnd(
    down: PointerInputChange,
    cancelOnLeave: Boolean,
    slideStart: Float?,
    slide: CursorSlide?,
): PressEnd {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return PressEnd.Cancel
        if (change.isConsumed) return PressEnd.Cancel
        if (!change.pressed) {
            change.consume()
            return PressEnd.Tap
        }
        if (cancelOnLeave && change.isOutOfBounds(size, extendedTouchPadding)) return PressEnd.Cancel
        // 兩隻手指同時按住（而又不是按住 Shift 選取文字）時，不啟動單指游標滑動，留給雙指手勢或雙手打字。
        val singleOrShift = slide?.shiftHeld == true || event.changes.count { it.pressed } <= 1
        val moved = change.position.x - down.position.x
        if (slideStart != null && singleOrShift && abs(moved) > slideStart) {
            change.consume()
            return PressEnd.Slide(if (moved < 0) -1 else 1)
        }
        // 父層在 Final 階段才處理同一個事件；它用了這個事件（例如開始捲動），就取消。
        val final = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
        if (final == null || final.isConsumed) return PressEnd.Cancel
    }
}

/** 用掉這隻手指之後的事件，直到放手。 */
private suspend fun AwaitPointerEventScope.awaitRelease(pointer: PointerId) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == pointer } ?: return
        change.consume()
        if (!change.pressed) return
    }
}

/**
 * 按鍵和候選字共用的按壓反饋：按下時震動（和按鍵音），底色變成 pressedColor；
 * 有 preview 就顯示按鍵放大預覽。description 是 TalkBack 讀出的標籤。
 * 放手才算按了一下；按住到長按時間就做 onLongPress，之後放手不再算按了一下。mode 決定手指移動了怎樣處理。
 * 有 onLongPressSlide 的話，按住到長按時間就交給它跟着這隻手指直到放手，不做 onLongPress；
 * onLongPress 仍然是 TalkBack 的長按動作。
 */
@Composable
internal fun PressableBox(
    modifier: Modifier,
    color: Color,
    pressedColor: Color,
    description: String,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onLongPressSlide: (suspend AwaitPointerEventScope.(down: PointerInputChange) -> Unit)? = null,
    longPressLabel: String? = null,
    stateDescription: String? = null,
    preview: String? = null,
    sound: KeySound = KeySound.Standard,
    mode: PressMode = PressMode.Button,
    borderColor: Color? = null,
    borderWidth: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val view = LocalView.current
    // pointerInput 只在 hasLongPress 或 mode 改變時重啟，避免重組時打斷正在進行的按壓；其他值經 State 讀最新的。
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnLongPressSlide by rememberUpdatedState(onLongPressSlide)
    val feedback by rememberUpdatedState(LocalKeyFeedback.current)
    val previews by rememberUpdatedState(if (preview != null) LocalKeyPreview.current else null)
    val currentPreview by rememberUpdatedState(preview)
    val currentSound by rememberUpdatedState(sound)
    val hasLongPress = onLongPress != null
    var pressed by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val owner = remember { Any() }
    DisposableEffect(owner) {
        onDispose { previews?.hide(owner) }
    }

    Box(
        modifier = modifier
            .then(if (preview != null) Modifier.onGloballyPositioned { bounds = it.boundsInRoot() } else Modifier)
            .clip(KeyShape)
            .background(if (pressed) pressedColor else color)
            .then(if (borderColor != null && borderWidth > 0.dp) Modifier.border(borderWidth, borderColor, KeyShape) else Modifier)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                if (stateDescription != null) this.stateDescription = stateDescription
                onClick { currentOnTap(); true }
                if (hasLongPress) onLongClick(label = longPressLabel) { currentOnLongPress?.invoke(); true }
            }
            .pointerInput(hasLongPress, mode) {
                val key = mode as? PressMode.Key
                // Shift 鍵要告訴其他鍵自己正被按住。
                val shift = if (key?.shift == true) key.slide else null
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pressed = true
                    feedback.press(view, currentSound)
                    val label = currentPreview
                    if (label != null) previews?.show(KeyPreview(owner, label, bounds))
                    shift?.pressShift()
                    try {
                        val slideStart = if (key != null) SlideStart.toPx() else null
                        val end = if (hasLongPress) {
                            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                awaitPressEnd(down, cancelOnLeave = key == null, slideStart, key?.slide)
                            }
                        } else {
                            awaitPressEnd(down, cancelOnLeave = key == null, slideStart, key?.slide)
                        }
                        when (end) {
                            null -> {
                                val slide = currentOnLongPressSlide
                                if (slide != null) {
                                    pressed = false
                                    slide(down)
                                } else {
                                    currentOnLongPress?.invoke()
                                    awaitRelease(down.id)
                                }
                            }
                            PressEnd.Tap -> {
                                pressed = false
                                previews?.hide(owner)
                                // 按住 Shift 期間用來選取過，放開就不切換大小寫。
                                if (shift?.releaseShift() != true) currentOnTap()
                            }
                            PressEnd.Cancel -> Unit
                            is PressEnd.Slide -> if (key != null) {
                                pressed = false
                                previews?.hide(owner)
                                followCursorSlide(down.id, key.slide, view, feedback, select = key.shift, firstStep = end.direction)
                            }
                        }
                    } finally {
                        pressed = false
                        previews?.hide(owner)
                        shift?.releaseShift()
                    }
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
internal fun RowScope.Key(
    colors: KeyboardColors,
    weight: Float,
    description: String,
    style: KeyStyle = KeyStyle.Character,
    /** 覆蓋按鍵底色（例如飛豬貼紙的紅披風 Enter、粉底 Emoji）；null 時按 style 取色。 */
    colorOverride: Color? = null,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    longPressLabel: String? = null,
    stateDescription: String? = null,
    preview: String? = null,
    sound: KeySound = KeySound.Standard,
    /** Shift 鍵：按住時其他鍵的游標滑動是選取，由它開始的游標滑動也是選取。 */
    shift: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    // 打字用的按鍵區才有游標滑動；面板裏的按鍵就像一般按鈕。
    val slide = LocalCursorSlide.current
    PressableBox(
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .padding(horizontal = KeyPaddingX, vertical = KeyPaddingY)
            .keyShadow(colors.keyShadow, depth = colors.keyShadowDepth),
        color = colorOverride ?: when (style) {
            KeyStyle.Character -> colors.key
            KeyStyle.Function -> colors.functionKey
            KeyStyle.Accent -> colors.accent
            KeyStyle.AccentSoft -> colors.accentSoft
        },
        pressedColor = colors.pressedKey,
        description = description,
        onTap = onTap,
        onLongPress = onLongPress,
        longPressLabel = longPressLabel,
        stateDescription = stateDescription,
        preview = preview,
        sound = sound,
        mode = if (slide != null) PressMode.Key(slide, shift) else PressMode.Button,
        borderColor = colors.keyBorder,
        borderWidth = colors.keyBorderWidth,
        content = content,
    )
}

/** 按鍵上的圖示，全部來自 Material Symbols Rounded。 */
@Composable
internal fun KeyIcon(@DrawableRes icon: Int, tint: Color, size: Dp = 22.dp) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(size),
    )
}

/** Emoji 面板和剪貼簿面板左下角的返回鍵，回到字母頁。 */
@Composable
internal fun RowScope.BackToLettersKey(colors: KeyboardColors, onTap: () -> Unit) {
    Key(
        colors,
        weight = 1.5f,
        description = stringResource(R.string.key_back_to_letters),
        style = KeyStyle.Function,
        onTap = onTap,
    ) {
        KeyIcon(R.drawable.ic_undo, colors.label)
    }
}

/**
 * 字母鍵：按按鍵標示的設定顯示英文字母和倉頡字根；digit 是長按輸入的數字，左上角有小字標示。
 * 鍵面分上下兩區：頂部放角落的小字，大字在下面置中，兩者不會重疊。
 * digitHints 表示第一行有長按數字的小字；只顯示英文字母時，每一行的大字都向下讓開一點，保持對齊。
 */
@Composable
internal fun RowScope.LetterKey(
    letter: Char,
    uppercase: Boolean,
    labels: KeyLabels,
    colors: KeyboardColors,
    onTap: () -> Unit,
    digit: Char? = null,
    digitHints: Boolean = false,
    onLongPress: (() -> Unit)? = null,
) {
    val dimensions = LocalKeyboardDimensions.current
    val shown = if (uppercase) letter.uppercase() else letter.toString()
    val radical = cangjieRadical(letter).toString()
    val (main, corner) = when (labels) {
        KeyLabels.LettersLarge -> shown to radical
        KeyLabels.RadicalsLarge -> radical to shown
        KeyLabels.LettersOnly -> shown to null
        KeyLabels.RadicalsOnly -> radical to null
    }
    val mainSize = when (labels) {
        KeyLabels.LettersLarge -> dimensions.letterSize
        KeyLabels.RadicalsLarge -> dimensions.radicalSize
        KeyLabels.LettersOnly -> dimensions.lettersOnlySize
        KeyLabels.RadicalsOnly -> dimensions.radicalSize
    }
    // 直向標準高度的鍵面高 44dp：角落小字佔頂部 12dp；只有單一標示時讓開 4dp 給數字提示。其他高度按比例。
    val face = dimensions.rowHeight - KeyPaddingY * 2
    val mainTop = face * when {
        corner != null -> 12f / 44f
        digitHints -> 4f / 44f
        else -> 0f
    }
    Key(
        colors,
        weight = 1f,
        description = if (labels == KeyLabels.LettersOnly) shown else stringResource(R.string.key_letter_radical, shown, radical),
        onTap = onTap,
        onLongPress = onLongPress,
        longPressLabel = digit?.toString(),
        preview = main,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = mainTop),
            contentAlignment = Alignment.Center,
        ) {
            // 橫向又選了矮鍵盤時，下區可能比字矮；讓字畫出界外，不要切掉頂部和底部。
            Text(text = main, color = colors.label, style = tightText(mainSize), overflow = TextOverflow.Visible)
        }
        if (corner != null) CornerLabel(corner, Alignment.TopEnd, dimensions.cornerSize, colors)
        if (digit != null) CornerLabel(digit.toString(), Alignment.TopStart, dimensions.digitHintSize, colors)
    }
}

/** 鍵面角落的小字：距頂 3dp，距左或右 4dp。 */
@Composable
private fun BoxScope.CornerLabel(text: String, alignment: Alignment, fontSize: TextUnit, colors: KeyboardColors) {
    Text(
        text = text,
        color = colors.secondaryLabel,
        style = tightText(fontSize),
        modifier = Modifier
            .align(alignment)
            .padding(start = 4.dp, top = 3.dp, end = 4.dp),
    )
}

/** 行高等於字級、上下不留空（像 CSS 的 line-height: 1），小字和大字的位置才準確。 */
internal fun tightText(fontSize: TextUnit) = TextStyle(
    fontSize = fontSize,
    lineHeight = fontSize,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
internal fun KeyLabel(
    text: String,
    colors: KeyboardColors,
    fontSize: TextUnit = 20.sp,
    fontWeight: FontWeight? = null,
) {
    Text(text = text, color = colors.label, fontSize = fontSize, fontWeight = fontWeight)
}
