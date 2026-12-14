package com.jetpiggy.ginput.typing

import com.jetpiggy.ginput.engine.EngineSettings

/** 空白鍵模式：組字時按空白鍵做甚麼。 */
enum class SpaceMode {
    /** 把字母當英文寫入，再加一個空格（預設）。 */
    WriteEnglish,

    /** 有候選字就寫入首選字，沒有才當英文寫入。 */
    SelectChinese,

    /** 分邊：空白鍵分成兩半，一半等於 SelectChinese，一半等於 WriteEnglish；按了哪一半由鍵盤告訴 TypingSession.space。 */
    Split;

    /** 要標示首選字：空白鍵（或分邊的其中一半）會寫入它。 */
    val marksTopCandidate: Boolean
        get() = this != WriteEnglish

    /** 按空白鍵要做的事；pressed 是分邊時按了的那一半，其他模式不理會。 */
    fun resolve(pressed: SpaceChoice?): SpaceChoice = when (this) {
        WriteEnglish -> SpaceChoice.English
        SelectChinese -> SpaceChoice.Chinese
        Split -> pressed ?: SpaceChoice.English
    }
}

/** 按空白鍵要做的事：選中文（有候選字時寫入首選字）或寫英文。分邊的空白鍵每一半對應其中一樣。 */
enum class SpaceChoice {
    Chinese,
    English,
}

data class TypingSettings(
    val engine: EngineSettings = EngineSettings(),
    val spaceMode: SpaceMode = SpaceMode.WriteEnglish,
    /** 智能刪空格 */
    val smartSpaceRemoval: Boolean = true,
    /** 句首自動大寫（欄位也要接受自動大寫）；單獨的「i」寫成「I」不受這個設定影響。 */
    val autoCapitalize: Boolean = true,
    /** Emoji 關鍵字（預設關閉） */
    val emojiKeywords: Boolean = false,
    /** 英漢詞典（預設開啟）：打完整個英文字時，候選列也列出譯詞。 */
    val englishChinese: Boolean = true,
)

/** 對方文字框的類型，決定鍵盤佈局、能否打中文，以及標點的全形或半形。 */
enum class FieldKind {
    Text,
    Email,
    Url,
    Password,
    Number,
    Phone,
    DateTime;

    val usesNumberPad: Boolean
        get() = this == Number || this == Phone || this == DateTime

    /** 密碼和數字欄位只出英文和數字，不組字、不出候選字。 */
    val allowsChinese: Boolean
        get() = this == Text || this == Email || this == Url

    /** 這些欄位的標點一律半形。 */
    val forcesHalfWidthPunctuation: Boolean
        get() = this != Text
}

enum class ShiftState {
    Off,

    /** 句首自動大寫。 */
    Auto,

    /** 使用者按了一下 Shift：下一個字母大寫。 */
    OneShot,

    /** 連按兩下 Shift：一直大寫。 */
    Locked;

    val uppercase: Boolean
        get() = this != Off
}

/**
 * 欄位要求的自動大寫方式，對應 Android InputType 的 CAP_CHARACTERS、CAP_WORDS 和 CAP_SENTENCES。
 * 背景向文字框查詢尚未回覆時，先按游標前文字即時推算 Shift 狀態，免得快打時漏了大寫。
 */
enum class AutoCapMode {
    None,
    Characters,
    Words,
    Sentences;

    fun shouldCapitalize(textBefore: String): Boolean {
        if (this == None) return false
        if (this == Characters) return true
        var i = textBefore.length
        while (i > 0 && textBefore[i - 1] in CLOSING_QUOTES_AND_BRACKETS) i--
        var j = i
        while (j > 0 && (textBefore[j - 1] == ' ' || textBefore[j - 1] == '\t')) j--
        if (j == 0 || textBefore[j - 1] == '\n') return true
        if (this == Words) return j < i
        if (j == i) return false
        var k = j
        while (k > 0 && textBefore[k - 1] in CLOSING_QUOTES_AND_BRACKETS) k--
        if (k == 0) return false
        return when (textBefore[k - 1]) {
            '?', '!' -> true
            '.' -> (k < 2 || textBefore[k - 2] != '.') && k >= 2 && !textBefore[k - 2].isWhitespace()
            else -> false
        }
    }

    private companion object {
        const val CLOSING_QUOTES_AND_BRACKETS = "'\"”’)]}"
    }
}

/** 按智能全形標點出全形或半形的鍵：字母頁的「，」「。」和 123 頁的 ! ? : ; ( ) ~。 */
enum class PunctuationKey(val fullWidth: String, val halfWidth: String) {
    Comma("，", ","),
    Period("。", "."),
    Exclamation("！", "!"),
    Question("？", "?"),
    Colon("：", ":"),
    Semicolon("；", ";"),
    OpenParenthesis("（", "("),
    CloseParenthesis("）", ")"),
    Tilde("～", "~"),
    ;

    companion object {
        /** 123 頁上半形寫法是 symbol 的鍵；不是這些鍵就是 null。 */
        fun ofHalfWidth(symbol: String): PunctuationKey? = entries.firstOrNull { it.halfWidth == symbol }
    }
}

/** 寫入了哪一類文字。只有類別，不含內容，給使用統計數次數。 */
enum class WriteKind {
    /** 按候選字，或用空白鍵選中文。 */
    Chinese,

    /** 聯想。 */
    Association,

    /** 把組字當英文寫入（空白鍵、Enter 或標點）。 */
    English,

    /** 英文建議。 */
    EnglishSuggestion,

    /** 英漢詞典的譯詞。 */
    Translation,

    /** 手寫的候選字；不數進使用統計。 */
    Handwriting,
}
