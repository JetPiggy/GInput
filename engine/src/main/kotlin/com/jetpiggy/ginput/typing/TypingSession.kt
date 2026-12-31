package com.jetpiggy.ginput.typing

import com.jetpiggy.ginput.engine.Candidate
import com.jetpiggy.ginput.engine.CandidateEngine
import com.jetpiggy.ginput.engine.EmojiKeywords
import com.jetpiggy.ginput.engine.SentencePart

/** 游標處影響鍵盤狀態的資料：自動大寫和游標前文字；null 表示未查詢或查不到，保留現有狀態。 */
data class CursorContext(
    val capsMode: Boolean? = null,
    val textBefore: String? = null,
)

/** Delete 鍵向左掃開始時的游標位置和游標前文字。 */
data class BackwardContext(
    val cursor: Int,
    val textBefore: String,
)

/**
 * 一個文字框裏的打字過程：組字、寫入、候選字、改字、聯想、英漢詞典、Emoji 關鍵字、空白鍵模式、智能全形標點、相關符號和智能刪空格。
 * 對方的文字框每次取得焦點就開一個新的；所有方法都要在同一個執行緒呼叫。規則見 docs/spec/v1.md。
 */
class TypingSession(
    private val editor: Editor,
    private val field: FieldKind,
    /** 文字框支援組字；不支援（例如終端機）就把字母直接寫入，選中文時再刪掉。 */
    composingSupported: Boolean,
    private val settings: () -> TypingSettings,
    /** 字庫載入完成前是 null，那時只出英文。 */
    private val engine: () -> CandidateEngine?,
    /** 載入完成前是 null，那時不出 Emoji 關鍵字的 Emoji。 */
    private val emojiKeywords: () -> EmojiKeywords? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
    /** 記錄使用者選的字（記憶字和搭配記憶）；要求不學習的欄位（無痕模式）是 false。設定關了記憶字也不記錄。 */
    private val learning: Boolean = true,
    /** 提供英文建議的補全和英漢詞典的譯詞；欄位要求不出建議時是 false，只出照打的字母。 */
    private val offerCompletions: Boolean = true,
    private val onStateChanged: (KeyboardState) -> Unit = {},
    /** 每次寫入後通知寫入的類別（不含內容）。 */
    private val onWrite: (WriteKind) -> Unit = {},
    /** 欄位要求的自動大寫方式；背景查詢未回覆前先按本機文字即時推算。 */
    private val autoCapMode: AutoCapMode = AutoCapMode.None,
    /** 打開鍵盤時 EditorInfo 已帶有的初始狀態，第一幀即套用，避免 Shift 閃動。 */
    initialContext: CursorContext = CursorContext(),
    initialSelStart: Int = -1,
    initialSelEnd: Int = -1,
    /**
     * 向文字框查詢游標處的自動大寫和游標前文字，用來更新鍵盤狀態。
     * 預設立即同步查詢（供單元測試）；Android 輸入法改在背景執行，避免對方 App 卡住時阻塞主執行緒造成 ANR。
     */
    private val readCursorContext: (needCaps: Boolean, needTextBefore: Boolean, deliver: (CursorContext) -> Unit) -> Unit =
        { needCaps, needTextBefore, deliver ->
            deliver(
                CursorContext(
                    capsMode = if (needCaps) editor.capsModeAtCursor() else null,
                    textBefore = if (needTextBefore) editor.textBeforeCursor(PUNCTUATION_CONTEXT_LENGTH) else null,
                ),
            )
        },
    /** 向文字框讀取游標前最多 length 個字元（換相關符號和核對智能刪空格用）；Android 端改在背景執行。 */
    private val readTextBefore: (length: Int, deliver: (String?) -> Unit) -> Unit =
        { length, deliver -> deliver(editor.textBeforeCursor(length)) },
    /** 向文字框讀取游標位置和游標前文字（Delete 鍵向左掃選取用）；Android 端改在背景執行。 */
    private val readBackwardContext: (deliver: (BackwardContext?) -> Unit) -> Unit =
        { deliver ->
            val cursor = editor.cursorPosition()
            deliver(if (cursor == null) null else BackwardContext(cursor, editor.textBeforeCursor(BACKWARD_CONTEXT_LENGTH)))
        },
) {
    private val composing = composingSupported && field.allowsChinese
    private val composition = StringBuilder()
    private var candidates: List<Candidate> = emptyList()
    private var translations: List<String> = emptyList()
    private var completions: List<String> = emptyList()
    private var associations: List<String> = emptyList()
    private var keywordEmoji: List<String> = emptyList()
    private var relatedSymbols: List<String> = emptyList()

    /** 相關符號裏現在寫在文字框的那一個；取代之前先確認游標前仍然是它。 */
    private var writtenSymbol: String? = null
    private var shift = ShiftState.Off
    private var lastShiftTap = 0L

    /** 用空白鍵寫入英文之後、游標前的文字，以那個空格結尾；用來確認游標沒有移動過。 */
    private var autoSpace: String? = null

    /** 新的組字已經送出，但文字框還未回報組字的範圍。 */
    private var awaitingComposingEcho = false

    /** 連打的上文：組字開始時游標前的文字，分段寫入後是剛寫入的字詞。有些 App 稍後才套用寫入，所以不每次都讀文字框。 */
    private var contextBefore = ""

    /** 改字改好的字；Delete 刪到它用的字母、分段寫入了它或者組字清空，就不再保留。 */
    private var fixes: List<SentencePart> = emptyList()

    /** 剛改好字的整句：組字再變之前照樣顯示，其餘的字不會因為重新組句而變。 */
    private var heldSentence: List<SentencePart>? = null

    /** 改字時揀中的字和可以換上的字，候選列列出這些字。 */
    private var fixChoices: CharacterFixChoices? = null

    /** 最近一次已知（或樂觀推算）的游標前文字，用來即時決定智能全形標點；背景查到新值時會更新。 */
    private var textBeforeCursor = initialContext.textBefore.orEmpty()

    /** 每次會令先前背景查詢過期的操作都遞增；遲到的查詢結果不套用。 */
    private var contextRevision = 0

    /** 已結束（finish）：不再套用遲到的背景查詢，也不在結束期間的 selectionChanged 觸發新查詢；有新動作時自動重設。 */
    private var finished = false

    /** 長按 Delete 連刪或游標滑動進行中：暫停由 selectionChanged 觸發的查詢，等放手後一次過刷新。 */
    private var contextDeferred = false

    private var lastSelectionStart = initialSelStart
    private var lastSelectionEnd = initialSelEnd

    var state = KeyboardState()
        private set

    init {
        if (settings().autoCapitalize && initialContext.capsMode == true) {
            shift = ShiftState.Auto
        }
    }

    /** 目前已知游標前最多 length 個字元，供手寫辨識在對方 App 回應慢時作後備上文。 */
    fun knownTextBefore(length: Int): String = textBeforeCursor.takeLast(length)

    fun start() {
        finished = false
        contextDeferred = false
        finishAction()
    }

    /** 重新向文字框查詢游標處的自動大寫和游標前文字（例如長按 Delete 或游標滑動放手後）。 */
    fun refreshCursorContext() {
        contextDeferred = false
        if (finished) return
        if (composition.isNotEmpty()) return
        finishAction(refreshContext = true)
    }

    fun letter(letter: Char) {
        val typed = if (shift.uppercase) letter.uppercaseChar() else letter.lowercaseChar()
        if (shift != ShiftState.Locked) shift = ShiftState.Off
        clearFollowUps()
        if (!field.allowsChinese) {
            editor.commitText(typed.toString())
            appendLocalText(typed.toString())
            autoSpace = null
        } else {
            val startingComposition = composition.isEmpty()
            if (startingComposition) {
                awaitingComposingEcho = true
                contextBefore = if (settings().engine.continuousTyping) textBeforeCursor.takeLast(CHARACTER_CONTEXT_LENGTH) else ""
            }
            composition.append(typed)
            heldSentence = null
            if (composing) editor.setComposingText(composition.toString()) else editor.commitText(typed.toString())
            if (startingComposition) verifyAutoSpaceBeforeComposition()
            refreshCandidates()
        }
        finishAction()
    }

    /** pressed：分邊時按了空白鍵的哪一半；其他空白鍵模式不理會。 */
    fun space(pressed: SpaceChoice? = null) {
        clearFollowUps()
        when {
            composition.isEmpty() -> {
                editor.commitText(" ")
                appendLocalText(" ")
                autoSpace = null
            }
            settings().spaceMode.resolve(pressed) == SpaceChoice.Chinese && candidates.isNotEmpty() ->
                candidates.first().let {
                    writeChinese(it.text, WriteKind.Chinese, codeLength = it.codeLength, sentence = it.sentence, symbol = it.symbol)
                }
            else -> writeEnglish(typedEnglish(), withSpace = true)
        }
        finishAction()
    }

    /** 有組字時只把字母當英文寫入，不換行也不送出。 */
    fun enter() {
        clearFollowUps()
        if (composition.isNotEmpty()) {
            writeEnglish(typedEnglish(), withSpace = false)
        } else {
            editor.sendEnterKey()
            appendLocalText("\n")
            autoSpace = null
        }
        finishAction()
    }

    fun delete(refreshContext: Boolean = true) {
        if (composition.isEmpty()) {
            clearFollowUps()
            autoSpace = null
            editor.sendDeleteKey()
            dropLastLocalCodePoint()
        } else {
            composition.setLength(composition.length - 1)
            // 刪到改好的字用的字母，就取消那次改字。
            fixes = fixes.filter { it.end <= composition.length }
            heldSentence = null
            fixChoices = null
            when {
                !composing -> editor.sendDeleteKey()
                composition.isEmpty() -> {
                    editor.setComposingText("")
                    editor.finishComposingText()
                }
                else -> editor.setComposingText(composition.toString())
            }
            refreshCandidates()
        }
        finishAction(refreshContext = refreshContext)
    }

    /** 「，」「。」鍵和 123 頁的 ! ? : ; ( ) ~：按智能全形標點決定全形或半形，然後列出相關符號。 */
    fun punctuation(key: PunctuationKey) {
        // 有組字的話，字母會先當英文寫入，所以標點跟在英文後面，出半形。
        val fullWidth = !field.forcesHalfWidthPunctuation &&
            composition.isEmpty() &&
            Punctuation.fullWidth(key, textBeforeCursor)
        symbol(Punctuation.of(key, fullWidth), offerRelated = true)
    }

    /**
     * 123 頁、長按選單和數字鍵盤上的字元：有組字就先當英文寫入。
     * offerRelated：打出的符號有相關符號的話，在候選列列出（電郵和網址欄位只有「.」有）；欄位要支援組字，才可以取代。
     */
    fun symbol(text: String, offerRelated: Boolean = false) {
        clearFollowUps()
        editor.beginBatchEdit()
        if (composition.isNotEmpty()) writeEnglish(typedEnglish(), withSpace = false)
        if (shouldRemoveAutoSpace(text)) {
            deleteAutoSpace()
            dropLastLocalChars(1)
        }
        editor.commitText(text)
        editor.endBatchEdit()
        appendLocalText(text)
        autoSpace = null
        if (offerRelated && composing) {
            relatedSymbols = Punctuation.relatedTo(text, field)
            writtenSymbol = text.takeIf { relatedSymbols.isNotEmpty() }
        }
        finishAction()
    }

    /** 按候選列的相關符號：取代剛打的符號，列表留着可以再換。游標前已經不是那個符號，就在游標處寫入。 */
    fun relatedSymbol(text: String) {
        val written = writtenSymbol
        if (written == null) {
            symbol(text)
            return
        }
        val revision = ++contextRevision
        readTextBefore(written.length) { actual ->
            if (finished || revision != contextRevision || actual == null) return@readTextBefore
            if (actual != written) {
                symbol(text)
                return@readTextBefore
            }
            editor.beginBatchEdit()
            editor.deleteBeforeCursor(written.length)
            editor.commitText(text)
            editor.endBatchEdit()
            dropLastLocalChars(written.length)
            appendLocalText(text)
            writtenSymbol = text
            finishAction()
        }
    }

    fun candidate(text: String) {
        val candidate = candidates.firstOrNull { it.text == text }
        val codeLength = candidate?.codeLength ?: composition.length
        writeChinese(
            text,
            WriteKind.Chinese,
            codeLength = codeLength,
            sentence = candidate?.sentence == true,
            symbol = candidate?.symbol == true,
        )
        finishAction()
    }

    fun association(text: String) {
        writeChinese(text, WriteKind.Association)
        finishAction()
    }

    /** 手寫的候選字：和聯想一樣在游標處寫入，之後出聯想；不記錄成記憶字。 */
    fun handwriting(text: String) {
        leaveComposition()
        writeChinese(text, WriteKind.Handwriting)
        finishAction()
    }

    /** 英漢詞典的譯詞：整串組字換成 text，之後和選了候選字一樣，只是不記錄成記憶字。 */
    fun translation(text: String) {
        writeChinese(text, WriteKind.Translation)
        finishAction()
    }

    /** 忘記這個記憶字，候選字回到原來的次序。 */
    fun forget(text: String) {
        engine()?.forget(text)
        refreshCandidates()
        publish()
    }

    /**
     * 改字：揀了整句候選的第 index 個字，列出用同一段字母、以及改拆其他碼長時可以換上的字。
     * sentenceIndex 指定要改哪一條整句候選；省略時，如果正在改字就沿用同一條整句，否則用第一條整句候選。
     */
    fun startCharacterFix(index: Int, sentenceIndex: Int? = null) {
        val sentence = when {
            sentenceIndex != null -> candidates.filter { it.sentence }.getOrNull(sentenceIndex)?.parts?.takeIf { it.isNotEmpty() }
            fixChoices != null -> fixChoices?.sentence
            else -> sentenceParts()
        } ?: return
        val part = sentence.getOrNull(index) ?: return
        val engine = engine() ?: return
        val typed = composition.toString()
        val engineSettings = settings().engine
        clearFollowUps()
        fixChoices = CharacterFixChoices(
            sentence = sentence,
            part = part,
            choices = engine.fixChoices(typed, part, engineSettings),
            resegment = engine.fixResegmentChoices(typed, part, engineSettings, fixes),
        )
        publish()
    }

    /**
     * 改字：把揀中的字換成 text。
     * codeLength 與原本相同時，整句候選只換那個字、其餘的字不變；不同時（重切分界），其餘字母即時重新組句。
     * keepOpen 為 true 時（逐字點按面板），換完字仍留在改字狀態，方便接着改其他字或按寫入。
     */
    fun fixCharacter(text: String, codeLength: Int? = null, keepOpen: Boolean = false) {
        val current = fixChoices ?: return
        val part = current.part
        val sentence = current.sentence
        val newEnd = (part.start + (codeLength ?: (part.end - part.start))).coerceAtMost(composition.length)
        val fixed = SentencePart(text, part.start, newEnd)
        clearFollowUps()
        if (newEnd == part.end) {
            fixes = fixes.filter { it.end <= fixed.start || it.start >= fixed.end } + fixed
            heldSentence = sentence.map { if (it == part) fixed else it }
        } else {
            // 重切分界：把目前這條整句在 part.start 之前的字一併鎖定，避免編輯次選整句時前半句跳回首選。
            fixes = sentence.filter { it.end <= part.start } + fixed
            heldSentence = null
        }
        refreshCandidates()
        if (keepOpen) {
            val engine = engine()
            val updated = sentenceParts()
            if (engine != null && updated != null) {
                val nextIndex = updated.indexOfFirst { it.start == part.start }.takeIf { it >= 0 } ?: 0
                val nextPart = updated[nextIndex]
                val typed = composition.toString()
                val engineSettings = settings().engine
                fixChoices = CharacterFixChoices(
                    sentence = updated,
                    part = nextPart,
                    choices = engine.fixChoices(typed, nextPart, engineSettings),
                    resegment = engine.fixResegmentChoices(typed, nextPart, engineSettings, fixes),
                )
            }
        }
        publish()
    }

    private fun sentenceParts(): List<SentencePart>? = candidates.firstOrNull { it.sentence }?.parts?.takeIf { it.isNotEmpty() }

    /**
     * 游標滑動（在空白鍵或其他按鍵上左右滑動）：移動游標；select 就伸展選取（按住 Shift 時）。
     * 有組字的話，字母先留在文字框，當作英文。
     */
    fun moveCursor(steps: Int, select: Boolean = false, refreshContext: Boolean = true) {
        if (steps == 0) return
        leaveComposition()
        editor.moveCursor(steps, select)
        finishAction(refreshContext = refreshContext)
    }

    /**
     * Delete 鍵向左掃：選取游標前 words 個字詞；wholeLine 就選取到行首。
     * 英文和數字以連續的一串算一個字詞，中文和標點每個字算一個；空白不另算，連同前面的字詞一起選取。
     * words 為 0 就取消選取。
     */
    fun selectBackward(words: Int, wholeLine: Boolean) {
        val anchor = backwardAnchor
        val before = backwardText
        if (anchor != null && before != null) {
            applyBackwardSelection(anchor, before, words, wholeLine)
            return
        }
        pendingBackward = words to wholeLine
        if (backwardLoading) return
        leaveComposition()
        backwardLoading = true
        val swipeId = ++backwardSwipeId
        readBackwardContext { context ->
            if (finished || swipeId != backwardSwipeId) return@readBackwardContext
            backwardLoading = false
            val target = pendingBackward ?: return@readBackwardContext
            pendingBackward = null
            if (context == null) return@readBackwardContext
            backwardAnchor = context.cursor
            backwardText = context.textBefore
            applyBackwardSelection(context.cursor, context.textBefore, target.first, target.second)
        }
    }

    private fun applyBackwardSelection(anchor: Int, before: String, words: Int, wholeLine: Boolean) {
        val length = when {
            wholeLine -> before.length - (before.lastIndexOf('\n') + 1)
            else -> lengthOfWordsBefore(before, words)
        }.coerceAtMost(anchor)
        editor.setSelection(anchor - length, anchor)
        backwardLength = length
    }

    /** Delete 鍵放手：delete 為 true 就刪掉選取的字詞，否則還原游標。 */
    fun finishBackwardSelection(delete: Boolean) {
        backwardSwipeId++
        backwardLoading = false
        pendingBackward = null
        val anchor = backwardAnchor ?: return
        if (delete && backwardLength > 0) {
            editor.sendDeleteKey()
            dropLastLocalChars(backwardLength)
        } else {
            editor.setSelection(anchor, anchor)
        }
        backwardAnchor = null
        backwardText = null
        backwardLength = 0
        finishAction()
    }

    private var backwardAnchor: Int? = null
    private var backwardText: String? = null
    private var backwardLength = 0
    private var backwardLoading = false
    private var backwardSwipeId = 0
    private var pendingBackward: Pair<Int, Boolean>? = null

    private fun lengthOfWordsBefore(text: String, words: Int): Int {
        var index = text.length
        repeat(words) {
            while (index > 0 && text[index - 1].isWhitespace()) index--
            if (index == 0) return text.length
            if (text[index - 1].isAsciiLetterOrDigit()) {
                while (index > 0 && text[index - 1].isAsciiLetterOrDigit()) index--
            } else {
                index -= Character.charCount(text.codePointBefore(index))
            }
        }
        return text.length - index
    }

    private fun Char.isAsciiLetterOrDigit() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

    /** 組字留在文字框裏當作英文；同時收起聯想、放棄刪空格。 */
    private fun leaveComposition() {
        val finishing = composing && composition.isNotEmpty()
        if (composition.isNotEmpty()) {
            appendLocalText(composition.toString())
            clearComposition()
        }
        clearFollowUps()
        autoSpace = null
        // 先清除組字才結束：有些文字框在 finishComposingText 裏面即刻回報游標改變，見 selectionChanged。
        if (finishing) editor.finishComposingText()
    }

    /** 英文建議：寫入該字並加一個空格。 */
    fun englishSuggestion(word: String) {
        clearFollowUps()
        writeEnglish(word, withSpace = true, kind = WriteKind.EnglishSuggestion)
        finishAction()
    }

    /** 候選列的 ✕：收起聯想或相關符號。 */
    fun dismissFollowUps() {
        clearFollowUps()
        publish()
    }

    /** 按一下：下一個字母大寫；連按兩下：一直大寫。句首自動大寫時按一下就取消。 */
    fun shift() {
        contextRevision++
        val now = clock()
        shift = when (shift) {
            ShiftState.Off -> ShiftState.OneShot
            ShiftState.Auto -> ShiftState.Off
            ShiftState.OneShot -> if (now - lastShiftTap <= DOUBLE_TAP_MILLIS) ShiftState.Locked else ShiftState.Off
            ShiftState.Locked -> ShiftState.Off
        }
        lastShiftTap = now
        publish()
    }

    /** 文字框回報游標或組字範圍改變。使用者移動了游標，打過的字母就留在文字框，當作英文。 */
    fun selectionChanged(selectionStart: Int, selectionEnd: Int, compositionStart: Int, compositionEnd: Int) {
        val moved = selectionStart != lastSelectionStart || selectionEnd != lastSelectionEnd
        lastSelectionStart = selectionStart
        lastSelectionEnd = selectionEnd
        // 選取了文字，相關符號已經取代不到剛打的符號，即刻收起；游標移到別處則由背景讀回新位置的文字後收起。
        if (writtenSymbol != null && selectionStart != selectionEnd) {
            clearRelatedSymbols()
            publish()
        }
        if (!composing || composition.isEmpty()) {
            if (!finished && composition.isEmpty() && moved) {
                var clearedSymbol = false
                if (selectionStart == 0 && selectionEnd == 0) {
                    textBeforeCursor = ""
                    autoSpace = null
                    if (writtenSymbol != null) {
                        clearRelatedSymbols()
                        clearedSymbol = true
                    }
                }
                if (!contextDeferred) refreshCursorContext() else if (clearedSymbol) publish()
            }
            return
        }
        if (compositionStart < 0) {
            // 可能是寫入之前的回報，遲了才到。
            if (awaitingComposingEcho) return
        } else {
            awaitingComposingEcho = false
            if (selectionStart == selectionEnd && selectionEnd == compositionEnd) return
        }
        // 先清除組字才結束：有些文字框（例如和輸入法同一個行程的試打框）在 finishComposingText 裏面
        // 即刻回報游標改變，組字未清除的話又會再結束一次，無限循環。
        clearComposition()
        autoSpace = null
        editor.finishComposingText()
        finishAction()
    }

    /** 鍵盤收起或文字框失去焦點：組字留在文字框裏。 */
    fun finish() {
        finished = true
        contextDeferred = false
        contextRevision++
        backwardSwipeId++
        backwardLoading = false
        pendingBackward = null
        backwardAnchor = null
        backwardText = null
        backwardLength = 0
        val finishing = composing && composition.isNotEmpty()
        clearComposition()
        clearFollowUps()
        autoSpace = null
        // 先清除組字才結束，見 selectionChanged。
        if (finishing) editor.finishComposingText()
    }

    /**
     * kind：候選字（Chinese，要記錄成記憶字）、聯想或者譯詞。
     * codeLength：候選字用了組字前面多少個字母；其餘字母留在組字，繼續選字（分段寫入），這時不出聯想。
     * sentence：整句候選，不記錄成記憶字。開了連打的話，寫入的字和上文的搭配都記下（搭配記憶）。
     * symbol：符號碼的符號，不記錄成記憶字；和全形標點一樣刪掉空白鍵自動加上的空格。
     */
    private fun writeChinese(
        text: String,
        kind: WriteKind,
        codeLength: Int = composition.length,
        sentence: Boolean = false,
        symbol: Boolean = false,
    ) {
        clearFollowUps()
        val engineSettings = settings().engine
        val recordPairs = learning && engineSettings.rememberCandidates && engineSettings.continuousTyping
        // 聯想沒有組字，上文就是游標前的文字。
        val before = when {
            !recordPairs -> ""
            composition.isEmpty() -> textBeforeCursor.takeLast(CHARACTER_CONTEXT_LENGTH)
            else -> contextBefore
        }
        val rest = composition.substring(codeLength.coerceIn(0, composition.length))
        val removeSpace = shouldRemoveAutoSpace(text, symbol)
        editor.beginBatchEdit()
        when {
            composition.isEmpty() -> Unit
            !composing -> repeat(composition.length) { editor.sendDeleteKey() }
            removeSpace -> {
                editor.setComposingText("")
                editor.finishComposingText()
            }
            // 不用刪空格的話，commitText 會直接取代組字。
        }
        if (removeSpace) {
            deleteAutoSpace()
            dropLastLocalChars(1)
        }
        editor.commitText(text)
        if (rest.isNotEmpty()) {
            if (composing) editor.setComposingText(rest) else editor.commitText(rest)
        }
        editor.endBatchEdit()
        appendLocalText(text)
        // 分段寫入：留在組字裏的改好的字照樣保留。
        val keptFixes = fixes.filter { it.start >= codeLength }.map { it.copy(start = it.start - codeLength, end = it.end - codeLength) }
        clearComposition()
        autoSpace = null
        val engine = engine()
        val picked = kind == WriteKind.Chinese && !sentence && !symbol
        if (picked && learning && engineSettings.rememberCandidates) engine?.recordPick(text)
        if (recordPairs) engine?.rememberPairs(before, text)
        contextBefore = text
        if (rest.isEmpty()) {
            associations = engine?.associations(text, settings().engine).orEmpty()
            keywordEmoji = if (settings().emojiKeywords) keywordEmojiAfter(text) else emptyList()
        } else {
            composition.append(rest)
            fixes = keptFixes
            awaitingComposingEcho = true
            refreshCandidates()
        }
        onWrite(kind)
    }

    /** 把組字換成英文 word 寫入，可以在後面加一個空格。 */
    private fun writeEnglish(word: String, withSpace: Boolean, kind: WriteKind = WriteKind.English) {
        val typed = composition.toString()
        val trackSpace = withSpace && settings().smartSpaceRemoval
        val before = if (trackSpace) textBeforeCursor.takeLast(CONTEXT_LENGTH) else ""
        val text = if (withSpace) "$word " else word
        if (composing) {
            editor.commitText(text)
        } else if (word != typed) {
            // 直接寫入模式：字母已經在文字框裏，要換成 word。
            repeat(typed.length) { editor.sendDeleteKey() }
            editor.commitText(text)
        } else if (withSpace) {
            editor.commitText(" ")
        }
        appendLocalText(text)
        clearComposition()
        autoSpace = if (trackSpace) (before + text).takeLast(CONTEXT_LENGTH) else null
        onWrite(kind)
    }

    private fun shouldRemoveAutoSpace(text: String, symbol: Boolean = false): Boolean {
        val expected = autoSpace ?: return false
        return settings().smartSpaceRemoval &&
            (symbol || Punctuation.removesAutoSpace(text)) &&
            textBeforeCursor.endsWith(expected)
    }

    /**
     * 開始組字時在背景核對游標前是否仍然是空白鍵寫入的英文和空格（防文字框移動了游標但未回報）。
     * 組字可能已經送出，所以先把尾端已套用的組字前綴剝掉再比對；expected 以空格結尾，不會和組字字母重疊。
     */
    private fun verifyAutoSpaceBeforeComposition() {
        val expected = autoSpace ?: return
        if (!settings().smartSpaceRemoval) return
        readTextBefore(CONTEXT_LENGTH + MAX_COMPOSITION_VERIFY_PADDING) { raw ->
            if (finished || raw == null || autoSpace != expected) return@readTextBefore
            val before = stripAppliedCompositionPrefix(raw, composition.toString())
            if (!before.endsWith(expected)) autoSpace = null
        }
    }

    private fun stripAppliedCompositionPrefix(raw: String, composed: String): String {
        for (len in minOf(raw.length, composed.length) downTo 1) {
            if (raw.regionMatches(raw.length - len, composed, 0, len)) {
                return raw.dropLast(len)
            }
        }
        return raw
    }

    private fun deleteAutoSpace() {
        if (composing) editor.deleteBeforeCursor(1) else editor.sendDeleteKey()
    }

    /** 單獨一個小寫的 i 寫成 I。 */
    private fun typedEnglish(): String = composition.toString().let { if (it == "i") "I" else it }

    private fun refreshCandidates() {
        val typed = composition.toString()
        val engine = engine()
        val found = if (typed.isEmpty()) emptyList() else engine?.candidates(typed, settings().engine, contextBefore, fixes).orEmpty()
        // 剛改好字：改好的整句排在整句候選最前，其餘的字照舊，後面的次選整句保留。
        val held = heldSentence
        candidates = if (held == null) {
            found
        } else {
            val firstSentence = found.indexOfFirst { it.sentence }
            if (firstSentence < 0) {
                found
            } else {
                val heldCandidate = found[firstSentence].copy(text = held.joinToString("") { part -> part.text }, parts = held)
                (found.take(firstSentence) + heldCandidate + found.drop(firstSentence)).distinctBy { it.text }
            }
        }
        val suggest = typed.isNotEmpty() && offerCompletions
        completions = if (suggest) engine?.englishSuggestions(typed).orEmpty() else emptyList()
        translations = if (suggest && settings().englishChinese) engine?.translations(typed).orEmpty() else emptyList()
    }

    /** 游標前的文字以 Emoji 關鍵字結尾的話，相關的 Emoji。 */
    private fun keywordEmojiAfter(written: String): List<String> {
        val keywords = emojiKeywords() ?: return emptyList()
        val before = textBeforeCursor.takeLast(CONTEXT_LENGTH)
        return keywords.emojiAfter(if (before.endsWith(written)) before else written)
    }

    /** 收起寫入之後候選列接着出的東西：聯想、Emoji 關鍵字的 Emoji 和相關符號；也收起改字時可以換上的字。 */
    private fun clearFollowUps() {
        associations = emptyList()
        keywordEmoji = emptyList()
        fixChoices = null
        clearRelatedSymbols()
    }

    private fun clearRelatedSymbols() {
        relatedSymbols = emptyList()
        writtenSymbol = null
    }

    private fun clearComposition() {
        composition.clear()
        candidates = emptyList()
        translations = emptyList()
        completions = emptyList()
        fixes = emptyList()
        heldSentence = null
        fixChoices = null
        awaitingComposingEcho = false
    }

    private fun appendLocalText(text: String) {
        textBeforeCursor = (textBeforeCursor + text).takeLast(PUNCTUATION_CONTEXT_LENGTH)
    }

    private fun dropLastLocalChars(count: Int) {
        textBeforeCursor = textBeforeCursor.dropLast(count)
    }

    private fun dropLastLocalCodePoint() {
        if (textBeforeCursor.isEmpty()) return
        val drop = Character.charCount(textBeforeCursor.codePointBefore(textBeforeCursor.length))
        textBeforeCursor = textBeforeCursor.dropLast(drop)
    }

    private fun finishAction(refreshContext: Boolean = true) {
        finished = false
        contextDeferred = !refreshContext
        val revision = ++contextRevision
        val needCaps = shift != ShiftState.OneShot && shift != ShiftState.Locked &&
            settings().autoCapitalize && composition.isEmpty()
        val needTextBefore = composition.isEmpty() &&
            (!field.forcesHalfWidthPunctuation || settings().engine.continuousTyping || writtenSymbol != null)
        if (!needCaps && shift != ShiftState.OneShot && shift != ShiftState.Locked) {
            shift = ShiftState.Off
        } else if (needCaps && autoCapMode != AutoCapMode.None) {
            shift = if (autoCapMode.shouldCapitalize(textBeforeCursor)) ShiftState.Auto else ShiftState.Off
        }
        if (!refreshContext || (!needCaps && !needTextBefore)) {
            publish()
            return
        }
        var delivered = false
        readCursorContext(needCaps, needTextBefore) { context ->
            if (finished || revision != contextRevision) return@readCursorContext
            delivered = true
            applyCursorContext(context, needCaps, needTextBefore)
        }
        if (!delivered) publish()
    }

    private fun applyCursorContext(context: CursorContext, needCaps: Boolean, needTextBefore: Boolean) {
        if (needCaps && shift != ShiftState.OneShot && shift != ShiftState.Locked) {
            context.capsMode?.let { auto ->
                shift = if (auto && settings().autoCapitalize && composition.isEmpty()) ShiftState.Auto else ShiftState.Off
            }
        }
        if (needTextBefore) {
            context.textBefore?.let { before ->
                textBeforeCursor = before
                val written = writtenSymbol
                if (written != null && !before.endsWith(written)) {
                    clearRelatedSymbols()
                }
                val expectedSpace = autoSpace
                if (expectedSpace != null && !before.endsWith(expectedSpace)) {
                    autoSpace = null
                }
            }
        }
        publish()
    }

    private fun publish() {
        val typed = composition.toString()
        // 有組字的話，標點會跟在當英文寫入的字母後面，出半形。
        val smartPunctuation = !field.forcesHalfWidthPunctuation && typed.isEmpty()
        val before = if (smartPunctuation) textBeforeCursor else ""
        state = KeyboardState(
            composition = typed,
            candidates = candidates,
            translations = translations,
            englishSuggestions = if (typed.isEmpty()) emptyList() else (listOf(typedEnglish()) + completions).distinct(),
            associations = associations,
            keywordEmoji = keywordEmoji,
            markTopCandidate = settings().spaceMode.marksTopCandidate && candidates.isNotEmpty(),
            fullWidthPunctuation = smartPunctuation && Punctuation.fullWidthAfter(before),
            fullWidthCloseParenthesis = smartPunctuation && Punctuation.fullWidth(PunctuationKey.CloseParenthesis, before),
            relatedSymbols = relatedSymbols,
            writtenSymbol = writtenSymbol,
            characterFix = fixChoices,
            shift = shift,
        )
        onStateChanged(state)
    }

    companion object {
        /** 智能全形標點最多看游標前多少字元；「)」要找前面未配對的括號，所以比 CONTEXT_LENGTH 長。 */
        const val PUNCTUATION_CONTEXT_LENGTH = 200

        /** 向左掃選取時最多看游標前多少字元；整行選取也以此為限。 */
        const val BACKWARD_CONTEXT_LENGTH = 1000

        private const val CONTEXT_LENGTH = 32
        private const val MAX_COMPOSITION_VERIFY_PADDING = 32

        /** 上文只看游標前一個字；BMP 以外的字佔兩個 char。 */
        private const val CHARACTER_CONTEXT_LENGTH = 2
        private const val DOUBLE_TAP_MILLIS = 300L
    }
}
