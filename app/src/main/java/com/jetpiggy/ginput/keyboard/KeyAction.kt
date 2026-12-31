package com.jetpiggy.ginput.keyboard

import com.jetpiggy.ginput.clipboard.ClipContent
import com.jetpiggy.ginput.clipboard.ImageRef
import com.jetpiggy.ginput.cloudtext.CloudTool
import com.jetpiggy.ginput.cloudtext.TextTask
import com.jetpiggy.ginput.typing.PunctuationKey
import com.jetpiggy.ginput.typing.SpaceChoice

/** 鍵盤交給輸入法處理的動作。 */
sealed interface KeyAction {
    /** 字母鍵，letter 一律是小寫；大小寫由 Shift 狀態決定。 */
    data class Letter(val letter: Char) : KeyAction

    /** 照樣寫入的字元：數字、123 頁的符號、標點選單、數字鍵盤。有相關符號的話，候選列會列出。 */
    data class Text(val text: String) : KeyAction

    /** 「，」「。」鍵和 123 頁的 ! ? : ; ( ) ~，按智能全形標點決定全形或半形。 */
    data class SmartPunctuation(val key: PunctuationKey) : KeyAction
    data object Space : KeyAction

    /** 分邊空白鍵的其中一半：選中文或寫英文。 */
    data class SplitSpace(val choice: SpaceChoice) : KeyAction
    data object Enter : KeyAction
    data object Delete : KeyAction

    /** 長按 Delete 連續刪除的每一下；放手後才送出 RefreshCursorContext 查一次游標處的狀態。 */
    data object DeleteRepeat : KeyAction
    data object Shift : KeyAction
    data class PickCandidate(val text: String) : KeyAction
    data class PickEnglish(val word: String) : KeyAction
    data class PickAssociation(val text: String) : KeyAction

    /** 英漢詞典的譯詞。 */
    data class PickTranslation(val text: String) : KeyAction

    /** 候選列的相關符號：取代剛打的符號。 */
    data class PickRelatedSymbol(val text: String) : KeyAction

    /** 候選列的 ✕：收起聯想或相關符號。 */
    data object DismissFollowUps : KeyAction

    /** 忘記記憶字，讓它回到原來的位置。 */
    data class ForgetCandidate(val text: String) : KeyAction

    /** 改字：揀了整句候選的第 index 個字，列出可以換上的字和改拆碼長的選項。sentenceIndex 指定第幾條整句。 */
    data class StartCharacterFix(val index: Int, val sentenceIndex: Int? = null) : KeyAction

    /** 改字：把揀中的字換成 text；codeLength 不同時重切分界，keepOpen 為 true 時留在逐字點按改字面板。 */
    data class FixCharacter(val text: String, val codeLength: Int? = null, val keepOpen: Boolean = false) : KeyAction

    /** Emoji 面板或膚色選單裏的 Emoji；會記進「最近使用」。 */
    data class CommitEmoji(val emoji: String) : KeyAction

    /** Emoji 關鍵字找到、排在聯想前面的 Emoji；也記進「最近使用」。 */
    data class PickKeywordEmoji(val emoji: String) : KeyAction

    /** 剪貼簿面板裏剪貼簿歷史的一項。 */
    data class WriteClipboardItem(val text: String) : KeyAction

    /** 剪貼簿面板裏的常用短語。 */
    data class WritePhrase(val text: String) : KeyAction

    /** 把剪貼簿歷史的一項存成常用短語。 */
    data class SavePhrase(val text: String) : KeyAction

    /** 從剪貼簿歷史刪除一項（文字或圖片）；不影響系統剪貼簿。 */
    data class DeleteClipboardItem(val content: ClipContent) : KeyAction
    data class DeletePhrase(val text: String) : KeyAction

    /** 剪貼簿歷史或常用圖片的一張圖片：文字框接受這種圖片才會出現（Commit Content API）。 */
    data class WriteImage(val image: ImageRef) : KeyAction

    /** 把剪貼簿歷史的一張圖片存成常用圖片。 */
    data class SaveImage(val name: String) : KeyAction
    data class DeleteSavedImage(val name: String) : KeyAction

    /** 工具列的「剪貼簿」：打開剪貼簿面板。 */
    data object OpenClipboard : KeyAction

    /** 打開設定 App 的常用短語頁。 */
    data object ManagePhrases : KeyAction

    /** 打開設定 App 的常用圖片頁。 */
    data object ManageImages : KeyAction

    /** 游標滑動：steps 是負數向左，正數向右；select 就伸展選取（按住 Shift 時）。 */
    data class MoveCursor(val steps: Int, val select: Boolean = false) : KeyAction

    /** 長按 Delete 連刪或游標滑動放手後，重新查詢一次游標處的自動大寫和智能全形標點。 */
    data object RefreshCursorContext : KeyAction

    /** Delete 鍵向左掃：選取游標前 words 個字詞；wholeLine 就選取到行首。 */
    data class SelectBackward(val words: Int, val wholeLine: Boolean) : KeyAction

    /** Delete 鍵放手：delete 為 true 就刪掉選取的字詞，否則還原游標。 */
    data class FinishBackwardSelection(val delete: Boolean) : KeyAction
    data object HideKeyboard : KeyAction

    /** 剪貼簿面板最頂一行的複製、貼上和全選。 */
    data object Copy : KeyAction
    data object Paste : KeyAction
    data object SelectAll : KeyAction
    data object OpenSettings : KeyAction
    data object ShowInputMethodPicker : KeyAction

    /** 工具列的語音輸入：切換到手機已啟用的語音輸入法。 */
    data object VoiceInput : KeyAction

    /** 手機未啟用語音輸入法時，打開系統的輸入法設定。 */
    data object VoiceInputSettings : KeyAction

    /** 工具列的「翻譯」或「改寫」：打開翻譯面板或改寫面板，並讀取原文。 */
    data class OpenCloudTool(val tool: CloudTool) : KeyAction

    /** 同意第一次使用時的說明。 */
    data object AcceptCloudNotice : KeyAction

    /** 翻譯面板或改寫面板的選項：把原文送出處理。 */
    data class RunTextTask(val task: TextTask) : KeyAction

    /** 用結果取代原文。 */
    data object ApplyTextResult : KeyAction

    /** 離開翻譯面板或改寫面板；未完成的處理不再理會。 */
    data object CloseCloudTool : KeyAction

    /** 工具列的「手寫」：打開手寫板；模型未下載好就開始下載。 */
    data object OpenHandwriting : KeyAction

    /** 第一次按「手寫」時，在說明按「開啟」：同意 ML Kit 傳送診斷資料，開始下載模型（ADR 0015）。 */
    data object AcceptHandwriting : KeyAction

    /** 手寫的候選字：寫入它，之後照常出聯想。 */
    data class PickHandwriting(val text: String) : KeyAction

    /** 手寫模型下載失敗後按「再試」。 */
    data object RetryHandwritingDownload : KeyAction

    /** 離開手寫板：不再理會未完成的辨識。 */
    data object CloseHandwriting : KeyAction

    /** 新版簡介的「知道了」：之後不再顯示這個版本的簡介。 */
    data object DismissWhatsNew : KeyAction

    /** 調整高度模式改了鍵盤高度：存入直向或打橫（landscape）的百分比。 */
    data class SetKeyboardHeight(val landscape: Boolean, val percent: Int) : KeyAction

    /** 開關分體鍵盤或調整中縫闊度的百分比（gapPercent 為 null 時沿用已存的闊度）。 */
    data class SetSplitKeyboard(val enabled: Boolean, val gapPercent: Int? = null) : KeyAction
}
