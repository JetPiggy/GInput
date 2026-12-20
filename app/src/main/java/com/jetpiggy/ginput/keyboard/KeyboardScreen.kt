package com.jetpiggy.ginput.keyboard

import android.content.res.Configuration
import android.media.AudioManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.cloudtext.CloudTextState
import com.jetpiggy.ginput.cloudtext.CloudTool
import com.jetpiggy.ginput.emoji.EmojiCategory
import com.jetpiggy.ginput.handwriting.InkStrokes
import com.jetpiggy.ginput.settings.KeyLabels
import com.jetpiggy.ginput.settings.KeyboardHeight
import com.jetpiggy.ginput.settings.KeyboardSettings
import com.jetpiggy.ginput.settings.SplitGap
import com.jetpiggy.ginput.settings.SplitSpaceOrder
import com.jetpiggy.ginput.typing.FieldKind
import com.jetpiggy.ginput.typing.KeyboardState
import com.jetpiggy.ginput.typing.Punctuation
import com.jetpiggy.ginput.typing.PunctuationKey
import com.jetpiggy.ginput.typing.ShiftState
import com.jetpiggy.ginput.usagestats.UsageEvent

private enum class Page { Letters, Symbols, MoreSymbols, Emoji, Clipboard, Handwriting, Translate, Rewrite }

/** 123 頁的兩組符號。以半形寫的 ! ? : ; ( ) ~ 按智能全形標點出全形或半形，見 PunctuationKey。 */
private val CommonSymbols = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
    listOf("@", "#", "\$", "%", "&", "-", "+", "(", ")"),
    listOf("*", "\"", "/", ":", "^", "!", "?"),
)

private val MoreSymbols = listOf(
    listOf("、", "「", "」", "『", "』", "《", "》", "……", "——", "·"),
    listOf("'", "\\", "_", "=", "[", "]", "{", "}", "<", ">"),
    listOf("~", ";", "|", "`", "°", "€", "£"),
)

@Composable
fun KeyboardScreen(
    state: KeyboardState,
    settings: KeyboardSettings,
    field: FieldKind,
    emojiCategories: List<EmojiCategory>,
    recentEmoji: List<String>,
    clipboard: ClipboardContent,
    onKey: (KeyAction) -> Unit,
    /** 導航列在鍵盤視窗裏佔的位置，鍵盤要讓出來。 */
    navigationBar: NavigationBarSpace,
    /** 工具列最右邊的語音輸入按鈕；手機橫向版面在右側欄。 */
    voiceInput: VoiceInputKey = VoiceInputKey.Hidden,
    /** 翻譯面板和改寫面板的內容。 */
    cloudText: CloudTextState = CloudTextState(),
    /** 設定打開了手寫：工具列有「手寫」。 */
    handwritingEnabled: Boolean = false,
    /** 簡體中文輸出模式是否已開啟。 */
    simplifiedChinese: Boolean = false,
    /** 手寫模型的狀態和手寫的候選字。 */
    handwriting: HandwritingState = HandwritingState(),
    /** 手寫板的筆跡改變了，交去辨識。 */
    onHandwritingInk: (InkStrokes) -> Unit = {},
    /** 只有鍵盤自己知道的動作（打開候選字格、標點選單、游標滑動），給使用統計。 */
    onUsage: (UsageEvent) -> Unit = {},
    /** 更新了 GInput 之後，還未按「知道了」的新版簡介。 */
    whatsNew: Boolean = false,
    /** 有未在設定頁看過的新版本或公告：工具列的「設定」加一個小點。 */
    settingsBadge: Boolean = false,
    /** 手機有其他可以切換的輸入法：手機橫向版面的側欄才顯示切換輸入法。 */
    canSwitchInputMethod: Boolean = false,
    /** 用主題的深色還是淺色那組顏色；預設按設定的 themeMode。 */
    dark: Boolean = settings.themeMode.dark(isSystemInDarkTheme()),
) {
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val layout = keyboardLayout(smallestWidthDp = configuration.smallestScreenWidthDp, landscape = landscape)
    val screenHeight = configuration.screenHeightDp.dp
    // 調整高度模式：換了文字框、轉了方向或收起鍵盤就關上。
    var adjustment by remember(field, landscape) { mutableStateOf<HeightAdjustment?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { adjustment = null }
    val heightPercent = adjustment?.percent ?: settings.height.percent(landscape)
    val dimensions = keyboardDimensions(layout, heightPercent / 100f, settings.numberRow, screenHeight)
    val context = LocalContext.current
    val feedback = remember(settings.vibration, settings.keySound) {
        KeyFeedback(
            haptics = KeyHaptics.create(context, settings.vibration),
            audio = if (settings.keySound) context.getSystemService(AudioManager::class.java) else null,
        )
    }
    val previews = remember(settings.keyPreview) { if (settings.keyPreview) KeyPreviewState() else null }
    CompositionLocalProvider(
        LocalKeyboardDimensions provides dimensions,
        LocalKeyFeedback provides feedback,
        LocalKeyPreview provides previews,
    ) {
        KeyboardContent(
            state, settings, field, emojiCategories, recentEmoji, clipboard, onKey, navigationBar, voiceInput, cloudText,
            handwritingEnabled, simplifiedChinese, handwriting, onHandwritingInk, onUsage, whatsNew, settingsBadge, layout,
            isLandscape = landscape,
            canSwitchInputMethod = canSwitchInputMethod,
            adjustment = adjustment,
            onAdjustHeight = { open ->
                adjustment = if (open) {
                    HeightAdjustment(
                        initial = settings.height.percent(landscape),
                        max = maxHeightPercent(layout, settings.numberRow, screenHeight),
                        canSplit = landscape,
                        initialSplit = settings.splitKeyboard,
                        initialGapPercent = settings.splitGapPercent,
                    )
                } else {
                    null
                }
            },
            onSaveHeight = { onKey(KeyAction.SetKeyboardHeight(landscape, it)) },
            onSaveSplit = { enabled, gapPercent -> onKey(KeyAction.SetSplitKeyboard(enabled, gapPercent)) },
            colors = settings.theme.colors(dark),
        )
    }
}

@Composable
private fun KeyboardContent(
    state: KeyboardState,
    settings: KeyboardSettings,
    field: FieldKind,
    emojiCategories: List<EmojiCategory>,
    recentEmoji: List<String>,
    clipboard: ClipboardContent,
    onKey: (KeyAction) -> Unit,
    navigationBar: NavigationBarSpace,
    voiceInput: VoiceInputKey,
    cloudText: CloudTextState,
    handwritingEnabled: Boolean,
    simplifiedChinese: Boolean,
    handwriting: HandwritingState,
    onHandwritingInk: (InkStrokes) -> Unit,
    onUsage: (UsageEvent) -> Unit,
    whatsNew: Boolean,
    settingsBadge: Boolean,
    layout: KeyboardLayout,
    isLandscape: Boolean,
    canSwitchInputMethod: Boolean,
    /** 打開了的調整高度模式；沒有打開是 null。 */
    adjustment: HeightAdjustment?,
    onAdjustHeight: (open: Boolean) -> Unit,
    /** 存入目前方向的鍵盤高度（百分比）。 */
    onSaveHeight: (Int) -> Unit,
    /** 存入分體鍵盤的開關和中縫闊度（百分比）。 */
    onSaveSplit: (enabled: Boolean, gapPercent: Int) -> Unit,
    colors: KeyboardColors,
) {
    val previews = LocalKeyPreview.current
    // 換了文字框就回到字母頁。
    var page by remember(field) { mutableStateOf(Page.Letters) }
    var menu by remember(field) { mutableStateOf<BarMenu?>(null) }
    // 組字一變（包括選了字），候選字格和長按後的確認就收起。
    var gridOpen by remember(state.composition) { mutableStateOf(false) }
    var prompt by remember(state.composition) { mutableStateOf<BarPrompt?>(null) }
    // 手機橫向版面開着數字行時，按了工具鍵才暫時把候選列換成工具列；關了數字行、換了文字框或頁面就收起。
    var toolsOpen by remember(field, page, settings.numberRow) { mutableStateOf(false) }
    // 按任何鍵都會關上選單、確認和工具列。
    val handle: (KeyAction) -> Unit = { action ->
        menu = null
        prompt = null
        toolsOpen = false
        // 改字換了字，組字不變，候選字格要另外收起。
        if (action is KeyAction.FixCharacter) gridOpen = false
        onKey(action)
    }
    val currentHandle by rememberUpdatedState(handle)
    val currentOnKey by rememberUpdatedState(onKey)
    val currentOnUsage by rememberUpdatedState(onUsage)
    val slide = remember {
        CursorSlide(
            onMove = { steps, select -> currentHandle(KeyAction.MoveCursor(steps, select)) },
            onStart = { currentOnUsage(UsageEvent.CursorSwipe) },
            onEnd = { currentOnKey(KeyAction.RefreshCursorContext) },
        )
    }
    // 手機橫向版面沒有獨立的數字行：開着數字行時數字在候選列空閒時顯示，關了就直接顯示工具列。
    val phoneLandscape = layout == KeyboardLayout.PhoneLandscape
    val numberRow = layout.hasNumberRow(settings.numberRow)
    val barDigits = layout.showsBarDigits(settings.numberRow)
    val effectiveSplit = if (adjustment?.canSplit == true) adjustment.split else settings.splitKeyboard
    val effectiveGap = if (adjustment?.canSplit == true) adjustment.gapPercent else settings.splitGapPercent
    val showingWhatsNew = whatsNew && field != FieldKind.Password
    val showingGrid = gridOpen && state.candidates.isNotEmpty()
    val onTypingPage = page == Page.Letters || page == Page.Symbols || page == Page.MoreSymbols
    val canPinchSplit = isLandscape && !field.usesNumberPad && !showingWhatsNew && !showingGrid && onTypingPage
    val splitActive = canPinchSplit && effectiveSplit
    val splitGap = effectiveGap.takeIf { splitActive }
    // 按鍵區（不計候選列）的高度。候選字格、各個面板和 123 頁用同一高度，切換時鍵盤不會跳動。
    val dimensions = LocalKeyboardDimensions.current
    val keyArea = dimensions.rowHeight * 4 + if (numberRow) dimensions.numberRowHeight else 0.dp
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val cutoutLeft = with(density) { navigationBar.cutout.left.toDp() }
    val cutoutRight = with(density) { navigationBar.cutout.right.toDp() }
    // 系統沒有顯示輸入法的按鈕時，側欄才有收起鍵盤和切換輸入法。
    val sideSystemKeys = phoneLandscape && !navigationBar.systemButtons
    val area = remember { KeyboardArea() }
    // 手寫板的筆跡；換了文字框或收起了鍵盤就丟掉。
    val inkPad = remember(field, handwriting.hidden) { InkPad() }
    val inHandwriting = page == Page.Handwriting
    // 在設定關掉了手寫，手寫板就回到字母頁。
    LaunchedEffect(handwritingEnabled) {
        if (!handwritingEnabled && page == Page.Handwriting) page = Page.Letters
    }
    // 由手寫板去了別的頁面（例如工具列的剪貼簿），未寫入的筆跡就丟掉。
    LaunchedEffect(inHandwriting) {
        if (!inHandwriting && !inkPad.isEmpty) {
            inkPad.clear()
            onKey(KeyAction.CloseHandwriting)
        }
    }

    CompositionLocalProvider(LocalKeyboardArea provides area) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .keyboardArea(area)
                .keyboardBackground(colors)
                .navigationBarSpace(navigationBar, bottomGap = if (phoneLandscape) LandscapeBottomGap else null)
                .onGloballyPositioned {
                    origin = it.positionInRoot()
                    width = it.size.width.toFloat()
                },
        ) {
            KeyboardColumns(
                leftWidth = when {
                    phoneLandscape -> sideColumnWidth(cutoutLeft, compact = splitActive)
                    layout == KeyboardLayout.Tablet && splitActive -> maxOf(cutoutLeft, TabletSplitEdgeMargin)
                    else -> cutoutLeft
                },
                rightWidth = when {
                    phoneLandscape -> sideColumnWidth(cutoutRight, compact = splitActive)
                    layout == KeyboardLayout.Tablet && splitActive -> maxOf(cutoutRight, TabletSplitEdgeMargin)
                    else -> cutoutRight
                },
                middleMaxWidth = if (layout == KeyboardLayout.Tablet && !splitActive) TabletMaxWidth else Dp.Infinity,
                blockSides = layout != KeyboardLayout.Phone,
                left = {
                    if (phoneLandscape) {
                        LeftSideColumn(
                            cutout = cutoutLeft,
                            toolsKey = barDigits && !field.usesNumberPad,
                            toolsOpen = toolsOpen,
                            settingsBadge = settingsBadge,
                            switchInputMethod = sideSystemKeys && canSwitchInputMethod,
                            hideKeyboard = sideSystemKeys,
                            colors = colors,
                            onToggleTools = {
                                val open = !toolsOpen
                                menu = null
                                prompt = null
                                gridOpen = false
                                toolsOpen = open
                            },
                            onKey = handle,
                        )
                    }
                },
                right = {
                    if (phoneLandscape) {
                        // 數字鍵盤沒有候選列，提示不了啟用語音輸入法，所以只在可以用時顯示。
                        RightSideColumn(
                            cutout = cutoutRight,
                            voiceInput = voiceInput == VoiceInputKey.Available ||
                                (voiceInput == VoiceInputKey.NotEnabled && !field.usesNumberPad),
                            colors = colors,
                            onVoiceInput = {
                                if (voiceInput == VoiceInputKey.Available) {
                                    handle(KeyAction.VoiceInput)
                                } else {
                                    toolsOpen = false
                                    prompt = BarPrompt.NoVoiceInput
                                }
                            },
                        )
                    }
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = KeyboardPaddingX, vertical = KeyboardPaddingY),
                ) {
                    if (field.usesNumberPad) {
                        TypingKeys(slide) { NumberPad(field, colors, handle) }
                    } else {
                        // 調整高度模式：候選列上面多一條調整列，下面的候選列和按鍵照常可以打字。
                        if (adjustment != null) {
                            HeightAdjustStrip(
                                adjustment = adjustment,
                                keyArea = keyArea,
                                colors = colors,
                                onSave = onSaveHeight,
                                onSaveSplit = onSaveSplit,
                                onReset = {
                                    adjustment.percent = minOf(KeyboardHeight.STANDARD, adjustment.max)
                                    onSaveHeight(KeyboardHeight.STANDARD)
                                    if (adjustment.canSplit) {
                                        adjustment.split = false
                                        adjustment.gapPercent = SplitGap.DEFAULT
                                        onSaveSplit(false, SplitGap.DEFAULT)
                                    }
                                },
                                onDone = { onAdjustHeight(false) },
                            )
                        }
                        CandidateBar(
                            state = state,
                            menu = menu,
                            prompt = prompt,
                            gridOpen = gridOpen,
                            toolsOpen = toolsOpen && barDigits,
                            digits = barDigits,
                            splitGapPercent = splitGap.takeIf { barDigits },
                            voiceInBar = layout.voiceInputInBar,
                            voiceInput = voiceInput,
                            settingsBadge = settingsBadge,
                            cloudTools = field != FieldKind.Password,
                            handwritingTool = handwritingEnabled && field != FieldKind.Password,
                            chineseTools = field.allowsChinese,
                            simplifiedChinese = simplifiedChinese,
                            handwritingCandidates = if (inHandwriting) handwriting.candidates else emptyList(),
                            radicals = settings.radicals,
                            colors = colors,
                            onKey = handle,
                            onCloseMenu = { menu = null },
                            onPrompt = { prompt = it },
                            onClosePrompt = { prompt = null },
                            onToggleGrid = {
                                if (!gridOpen) onUsage(UsageEvent.CandidateGrid)
                                gridOpen = !gridOpen
                            },
                            onOpenClipboard = {
                                handle(KeyAction.OpenClipboard)
                                page = Page.Clipboard
                            },
                            onOpenHandwriting = {
                                handle(KeyAction.OpenHandwriting)
                                page = Page.Handwriting
                            },
                            onPickHandwriting = { text ->
                                inkPad.clear()
                                handle(KeyAction.PickHandwriting(text))
                            },
                            onOpenCloudTool = { tool ->
                                handle(KeyAction.OpenCloudTool(tool))
                                page = if (tool == CloudTool.Translation) Page.Translate else Page.Rewrite
                            },
                            onAdjustHeight = {
                                menu = null
                                prompt = null
                                gridOpen = false
                                toolsOpen = false
                                if (!onTypingPage) page = Page.Letters
                                onAdjustHeight(true)
                            },
                        )
                        when {
                            // 密碼欄位不顯示，等下次在一般文字框打開鍵盤。
                            showingWhatsNew ->
                                WhatsNewPanel(keyArea, colors, onDismiss = { handle(KeyAction.DismissWhatsNew) })
                            showingGrid ->
                                CandidateGrid(state, keyArea, colors, handle, onAskForget = { prompt = BarPrompt.Forget(it) })
                            page == Page.Emoji -> EmojiPanel(
                                categories = emojiCategories,
                                recents = recentEmoji,
                                keyArea = keyArea,
                                colors = colors,
                                onKey = handle,
                                onShowVariants = { variants -> menu = BarMenu(variants) { KeyAction.CommitEmoji(it) } },
                                onBackToLetters = { page = Page.Letters },
                            )
                            page == Page.Clipboard -> ClipboardPanel(
                                content = clipboard,
                                keyArea = keyArea,
                                colors = colors,
                                onKey = { action ->
                                    handle(action)
                                    // 寫入一項或貼上之後回到字母頁。
                                    if (
                                        action is KeyAction.WriteClipboardItem || action is KeyAction.WritePhrase ||
                                        action is KeyAction.WriteImage || action == KeyAction.Paste
                                    ) {
                                        page = Page.Letters
                                    }
                                },
                                onPrompt = { prompt = it },
                                // 長按後的確認只關於面板裏的項目，離開面板就收起。
                                onBackToLetters = {
                                    prompt = null
                                    page = Page.Letters
                                },
                            )
                            page == Page.Handwriting -> HandwritingPanel(
                                pad = inkPad,
                                handwriting = handwriting,
                                state = state,
                                keyArea = keyArea,
                                colors = colors,
                                slide = slide,
                                onKey = handle,
                                onInk = onHandwritingInk,
                                onBackToLetters = {
                                    handle(KeyAction.CloseHandwriting)
                                    page = Page.Letters
                                },
                            )
                            // 兩個面板共用同一個位置，在兩者之間切換時面板不會重新建立。
                            page == Page.Translate || page == Page.Rewrite -> CloudTextPanel(
                                tool = if (page == Page.Translate) CloudTool.Translation else CloudTool.Rewrite,
                                state = cloudText,
                                keyArea = keyArea,
                                colors = colors,
                                onKey = handle,
                                onApply = {
                                    handle(KeyAction.ApplyTextResult)
                                    page = Page.Letters
                                },
                                onBackToLetters = { page = Page.Letters },
                            )
                            else -> TypingKeys(slide) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .splitPinchGesture(
                                            enabled = canPinchSplit,
                                            currentlySplit = effectiveSplit,
                                            slide = slide,
                                            onSplitChange = { next ->
                                                if (adjustment?.canSplit == true) adjustment.split = next
                                                onSaveSplit(next, effectiveGap)
                                            },
                                        ),
                                ) {
                                    when (page) {
                                        Page.Symbols -> FillRows(keyArea) {
                                            SymbolRows(
                                                rows = CommonSymbols,
                                                state = state,
                                                switchLabel = stringResource(R.string.key_more),
                                                switchDescription = stringResource(R.string.key_more_symbols),
                                                splitGap = splitGap,
                                                colors = colors,
                                                onKey = handle,
                                                onSwitch = { page = Page.MoreSymbols },
                                            )
                                        }
                                        Page.MoreSymbols -> FillRows(keyArea) {
                                            SymbolRows(
                                                rows = MoreSymbols,
                                                state = state,
                                                switchLabel = stringResource(R.string.key_common),
                                                switchDescription = stringResource(R.string.key_common_symbols),
                                                splitGap = splitGap,
                                                colors = colors,
                                                onKey = handle,
                                                onSwitch = { page = Page.Symbols },
                                            )
                                        }
                                        else -> LetterRows(state.shift, settings, numberRow, splitGap, colors, handle)
                                    }
                                    BottomRow(
                                        field = field,
                                        lettersShown = page == Page.Letters,
                                        fullWidth = state.fullWidthPunctuation,
                                        // 密碼這類不打中文的欄位，空白鍵不分邊。
                                        splitSpace = settings.splitSpace.takeIf { field.allowsChinese },
                                        splitGap = splitGap,
                                        colors = colors,
                                        onKey = handle,
                                        onOpenEmoji = { page = Page.Emoji },
                                        onSwitchPage = { page = if (page == Page.Letters) Page.Symbols else Page.Letters },
                                        onOpenMenu = {
                                            onUsage(UsageEvent.PunctuationMenu)
                                            toolsOpen = false
                                            menu = BarMenu(Punctuation.more(state.fullWidthPunctuation)) { KeyAction.Text(it) }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (previews != null) KeyPreviewBubble(previews, origin, width, colors)
        }
    }
}

/**
 * 打字用的按鍵區：字母頁、123 頁、最底一行和數字鍵盤。這裏的按鍵可以游標滑動，
 * 一行裏不是按鍵的地方（a 行兩端的空位、鍵盤左右的邊距）都算同一行最近的鍵。
 */
@Composable
internal fun TypingKeys(slide: CursorSlide, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalCursorSlide provides slide,
        LocalNearestKeyInRow provides true,
        content = content,
    )
}

/** 123 頁只有三行符號，加上最底一行；開了數字行時三行符號加高，令按鍵區的高度和字母頁一樣。 */
@Composable
private fun FillRows(keyArea: Dp, content: @Composable () -> Unit) {
    val dimensions = LocalKeyboardDimensions.current
    CompositionLocalProvider(
        LocalKeyboardDimensions provides dimensions.copy(rowHeight = (keyArea - dimensions.rowHeight) / 3f),
        content = content,
    )
}

@Composable
private fun LetterRows(
    shift: ShiftState,
    settings: KeyboardSettings,
    /** 開了數字行；手機橫向版面一律沒有。 */
    numberRow: Boolean,
    splitGap: Int?,
    colors: KeyboardColors,
    onKey: (KeyAction) -> Unit,
) {
    @Composable
    fun RowScope.letterKeys(letters: String) {
        for (letter in letters) {
            // 有數字行就不用長按字母打數字。
            val digit = if (numberRow) null else topRowDigit(letter)
            LetterKey(
                letter = letter,
                uppercase = shift.uppercase,
                labels = if (settings.radicals) settings.labels else KeyLabels.LettersOnly,
                colors = colors,
                onTap = { onKey(KeyAction.Letter(letter)) },
                digit = digit,
                digitHints = !numberRow,
                onLongPress = digit?.let { d -> { onKey(KeyAction.Text(d.toString())) } },
            )
        }
    }

    if (numberRow) NumberRow(colors, splitGap, onKey)
    if (splitGap == null) {
        QWERTY_ROWS.forEachIndexed { index, letters ->
            KeyRow {
                when (index) {
                    1 -> Spacer(Modifier.weight(0.5f))
                    2 -> ShiftKey(shift, colors, onKey)
                }
                letterKeys(letters)
                when (index) {
                    1 -> Spacer(Modifier.weight(0.5f))
                    2 -> DeleteKey(colors, weight = 1.5f, onKey = onKey)
                }
            }
        }
    } else {
        SplitKeyRow(
            gapPercent = splitGap,
            left = { letterKeys("qwert") },
            right = { letterKeys("yuiop") },
        )
        SplitKeyRow(
            gapPercent = splitGap,
            left = {
                Spacer(Modifier.weight(0.25f))
                letterKeys("asdfg")
            },
            right = {
                Spacer(Modifier.weight(0.45f))
                letterKeys("hjkl")
                Spacer(Modifier.weight(0.35f))
            },
        )
        // 按 Gboard 的分體切法，左右兩半都保留 B（月），左右手拇指都按得到。
        SplitKeyRow(
            gapPercent = splitGap,
            left = {
                ShiftKey(shift, colors, onKey, weight = 1.35f)
                letterKeys("zxcvb")
            },
            right = {
                letterKeys("bnm")
                DeleteKey(colors, weight = 1.45f, onKey = onKey)
            },
        )
    }
}

/** 數字行：字母上面常駐的一行數字鍵，設定裏開啟；比其他行矮。分體時拆成左 1–5、右 6–0。 */
@Composable
private fun NumberRow(colors: KeyboardColors, splitGap: Int?, onKey: (KeyAction) -> Unit) {
    val dimensions = LocalKeyboardDimensions.current
    @Composable
    fun RowScope.digitKeys(digits: String) {
        for (digit in digits) {
            val text = digit.toString()
            Key(colors, weight = 1f, description = text, preview = text, onTap = { onKey(KeyAction.Text(text)) }) {
                KeyLabel(text, colors, fontSize = dimensions.numberRowSize)
            }
        }
    }

    if (splitGap == null) {
        KeyRow(height = dimensions.numberRowHeight) { digitKeys("1234567890") }
    } else {
        SplitKeyRow(
            gapPercent = splitGap,
            height = dimensions.numberRowHeight,
            left = { digitKeys("12345") },
            right = { digitKeys("67890") },
        )
    }
}

/** Shift：未開是空心圖示；單次大寫是淺藍底、實心圖示；大寫鎖定是藍底、鎖定圖示。 */
@Composable
private fun RowScope.ShiftKey(
    shift: ShiftState,
    colors: KeyboardColors,
    onKey: (KeyAction) -> Unit,
    weight: Float = 1.5f,
) {
    Key(
        colors,
        weight = weight,
        description = stringResource(R.string.key_shift),
        style = when (shift) {
            ShiftState.Off -> KeyStyle.Function
            ShiftState.Locked -> KeyStyle.Accent
            ShiftState.OneShot, ShiftState.Auto -> KeyStyle.AccentSoft
        },
        stateDescription = when (shift) {
            ShiftState.Off -> null
            ShiftState.Locked -> stringResource(R.string.state_caps_lock)
            ShiftState.OneShot, ShiftState.Auto -> stringResource(R.string.state_uppercase)
        },
        onTap = { onKey(KeyAction.Shift) },
        shift = true,
    ) {
        when (shift) {
            ShiftState.Off -> KeyIcon(R.drawable.ic_shift, colors.label)
            ShiftState.Locked -> KeyIcon(R.drawable.ic_shift_lock, colors.onAccent)
            ShiftState.OneShot, ShiftState.Auto -> KeyIcon(R.drawable.ic_shift_filled, colors.onAccentSoft)
        }
    }
}

/** 功能鍵上的文字，例如「123」「ABC」「全形」。 */
@Composable
private fun FunctionLabel(text: String, colors: KeyboardColors) {
    KeyLabel(text, colors, fontSize = 15.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun SymbolRows(
    rows: List<List<String>>,
    state: KeyboardState,
    switchLabel: String,
    switchDescription: String,
    splitGap: Int?,
    colors: KeyboardColors,
    onKey: (KeyAction) -> Unit,
    onSwitch: () -> Unit,
) {
    @Composable
    fun RowScope.switchKey(weight: Float) {
        Key(colors, weight = weight, description = switchDescription, style = KeyStyle.Function, onTap = onSwitch) {
            FunctionLabel(switchLabel, colors)
        }
    }

    @Composable
    fun RowScope.symbolKeys(symbols: List<String>) {
        for (symbol in symbols) {
            // 智能全形標點的鍵：標示和打出的都跟前一個字。
            val smart = PunctuationKey.ofHalfWidth(symbol)
            val shown = smart?.let(state::punctuation) ?: symbol
            val action = smart?.let { KeyAction.SmartPunctuation(it) } ?: KeyAction.Text(symbol)
            Key(colors, weight = 1f, description = shown, preview = shown, onTap = { onKey(action) }) {
                KeyLabel(shown, colors, fontSize = if (shown.length > 1) 14.sp else 20.sp)
            }
        }
    }

    rows.forEachIndexed { index, symbols ->
        val last = index == rows.lastIndex
        if (splitGap == null) {
            KeyRow {
                if (last) switchKey(weight = 1.5f)
                val margin = (10f - symbols.size - if (last) 3f else 0f) / 2f
                if (margin > 0f) Spacer(Modifier.weight(margin))
                symbolKeys(symbols)
                if (margin > 0f) Spacer(Modifier.weight(margin))
                if (last) DeleteKey(colors, weight = 1.5f, onKey = onKey)
            }
        } else {
            val mid = (symbols.size + 1) / 2
            val leftSymbols = symbols.subList(0, mid)
            val rightSymbols = symbols.subList(mid, symbols.size)
            SplitKeyRow(
                gapPercent = splitGap,
                left = {
                    if (last) switchKey(weight = 1.35f)
                    symbolKeys(leftSymbols)
                },
                right = {
                    val pad = if (!last && rightSymbols.size < 5) (5f - rightSymbols.size) / 2f else 0f
                    if (pad > 0f) Spacer(Modifier.weight(pad))
                    if (last) Spacer(Modifier.weight(0.35f))
                    symbolKeys(rightSymbols)
                    if (pad > 0f) Spacer(Modifier.weight(pad))
                    if (last) DeleteKey(colors, weight = 1.45f, onKey = onKey)
                },
            )
        }
    }
}

@Composable
private fun BottomRow(
    field: FieldKind,
    lettersShown: Boolean,
    fullWidth: Boolean,
    splitSpace: SplitSpaceOrder?,
    splitGap: Int?,
    colors: KeyboardColors,
    onKey: (KeyAction) -> Unit,
    onOpenEmoji: () -> Unit,
    onSwitchPage: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    @Composable
    fun RowScope.pageSwitchKey(weight: Float) {
        Key(
            colors,
            weight = weight,
            description = stringResource(if (lettersShown) R.string.key_symbols else R.string.key_letters),
            style = KeyStyle.Function,
            onTap = onSwitchPage,
        ) {
            FunctionLabel(if (lettersShown) "123" else "ABC", colors)
        }
    }

    @Composable
    fun RowScope.emojiKey() {
        Key(
            colors,
            weight = 1f,
            description = stringResource(R.string.key_emoji),
            style = KeyStyle.Function,
            onTap = onOpenEmoji,
            onLongPress = { onKey(KeyAction.ShowInputMethodPicker) },
            longPressLabel = stringResource(R.string.key_switch_keyboard),
        ) {
            KeyIcon(R.drawable.ic_mood, colors.label)
        }
    }

    @Composable
    fun RowScope.atKey(weight: Float) {
        Key(colors, weight = weight, description = "@", preview = "@", onTap = { onKey(KeyAction.Text("@")) }) {
            KeyLabel("@", colors)
        }
    }

    @Composable
    fun RowScope.dotKey(weight: Float) {
        Key(colors, weight = weight, description = ".", preview = ".", onTap = { onKey(KeyAction.Text(".")) }) {
            KeyLabel(".", colors)
        }
    }

    @Composable
    fun RowScope.commaAndPeriodKeys(weight: Float) {
        val comma = if (fullWidth) "，" else ","
        val period = if (fullWidth) "。" else "."
        val more = stringResource(R.string.key_more_punctuation)
        Key(
            colors,
            weight = weight,
            description = stringResource(R.string.key_comma),
            preview = comma,
            onTap = { onKey(KeyAction.SmartPunctuation(PunctuationKey.Comma)) },
            onLongPress = onOpenMenu,
            longPressLabel = more,
        ) {
            KeyLabel(comma, colors)
        }
        Key(
            colors,
            weight = weight,
            description = stringResource(R.string.key_period),
            preview = period,
            onTap = { onKey(KeyAction.SmartPunctuation(PunctuationKey.Period)) },
            onLongPress = onOpenMenu,
            longPressLabel = more,
        ) {
            KeyLabel(period, colors)
        }
    }

    @Composable
    fun RowScope.enterKey(weight: Float) {
        Key(
            colors,
            weight = weight,
            description = stringResource(R.string.key_enter),
            style = KeyStyle.Function,
            sound = KeySound.Enter,
            onTap = { onKey(KeyAction.Enter) },
        ) {
            KeyIcon(R.drawable.ic_keyboard_return, colors.label)
        }
    }

    if (splitGap == null) {
        KeyRow(bottom = true) {
            pageSwitchKey(weight = 1.5f)
            emojiKey()
            // 電郵欄位：@ 在空白鍵左邊，只有「.」，.com 在打「.」之後的相關符號。網址欄位用一般的「，」「。」鍵（出半形）。
            if (field == FieldKind.Email) {
                atKey(weight = 1f)
                SpaceKey(colors, weight = 4f, onKey = onKey, split = splitSpace)
                dotKey(weight = 1f)
            } else {
                SpaceKey(colors, weight = 4f, onKey = onKey, split = splitSpace)
                commaAndPeriodKeys(weight = 1f)
            }
            enterKey(weight = 1.5f)
        }
    } else {
        SplitKeyRow(
            gapPercent = splitGap,
            bottom = true,
            left = {
                pageSwitchKey(weight = 1.35f)
                emojiKey()
                if (field == FieldKind.Email) {
                    atKey(weight = 0.95f)
                    SpaceKey(colors, weight = 2f, onKey = onKey, fixedChoice = splitSpace?.choiceAt(left = true))
                } else {
                    SpaceKey(colors, weight = 2.65f, onKey = onKey, fixedChoice = splitSpace?.choiceAt(left = true))
                }
            },
            right = {
                if (field == FieldKind.Email) {
                    SpaceKey(colors, weight = 2.65f, onKey = onKey, fixedChoice = splitSpace?.choiceAt(left = false))
                    dotKey(weight = 1f)
                } else {
                    SpaceKey(colors, weight = 2.2f, onKey = onKey, fixedChoice = splitSpace?.choiceAt(left = false))
                    commaAndPeriodKeys(weight = 0.9f)
                }
                enterKey(weight = 1.35f)
            },
        )
    }
}
