package com.jetpiggy.ginput.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.view.inputmethod.EditorInfoCompat
import com.jetpiggy.ginput.typing.AutoCapMode
import com.jetpiggy.ginput.typing.CursorContext
import com.jetpiggy.ginput.typing.FieldKind

internal fun EditorInfo.fieldKind(): FieldKind = fieldKind(inputType)

/** inputType 決定的欄位種類。只收數字的密碼（例如 PIN）仍然用數字鍵盤；是不是密碼要看 isPassword。 */
internal fun fieldKind(inputType: Int): FieldKind {
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_NUMBER -> FieldKind.Number
        InputType.TYPE_CLASS_PHONE -> FieldKind.Phone
        InputType.TYPE_CLASS_DATETIME -> FieldKind.DateTime
        InputType.TYPE_CLASS_TEXT -> when {
            isPassword(inputType) -> FieldKind.Password
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.Email
            variation == InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.Url
            else -> FieldKind.Text
        }
        else -> FieldKind.Text
    }
}

/** 密碼欄位，包括只收數字的密碼（例如 PIN）：不記錄剪貼簿歷史，也不數使用次數。 */
internal fun EditorInfo.isPassword(): Boolean = isPassword(inputType)

internal fun isPassword(inputType: Int): Boolean {
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT ->
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}

/** InputType 為 TYPE_NULL 的欄位（例如終端機）不支援組字。 */
internal fun EditorInfo.supportsComposing(): Boolean = inputType != InputType.TYPE_NULL

/** 欄位要求不顯示咪高峰鍵：工具列不出語音輸入按鈕。 */
internal fun EditorInfo.disallowsMicrophone(): Boolean = disallowsMicrophone(privateImeOptions)

/** privateImeOptions 有 noMicrophoneKey（前面是輸入法的套件名稱），或舊式的 nm。 */
internal fun disallowsMicrophone(privateImeOptions: String?): Boolean =
    privateImeOptions.orEmpty().split(',').map(String::trim).any { it == "nm" || it.endsWith(".noMicrophoneKey") }

/** 欄位沒有要求不學習（例如無痕模式）：可以記錄記憶字、最近使用的 Emoji 和剪貼簿歷史。 */
internal fun EditorInfo.allowsLearning(): Boolean = (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0

/**
 * 欄位要求的自動大寫方式（文字欄位且設有大寫旗標）。
 * 數字欄位的 SIGNED 和 DECIMAL 旗標數值和大寫旗標相同，所以要連類別一起看；沒有要求就不必向文字框查詢。
 */
internal fun EditorInfo.autoCapMode(): AutoCapMode = autoCapMode(inputType)

internal fun autoCapMode(inputType: Int): AutoCapMode {
    if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return AutoCapMode.None
    return when {
        (inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0 -> AutoCapMode.Characters
        (inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0 -> AutoCapMode.Words
        (inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0 -> AutoCapMode.Sentences
        else -> AutoCapMode.None
    }
}

internal fun EditorInfo.requestsAutoCapitalize(): Boolean = autoCapMode() != AutoCapMode.None

internal fun requestsAutoCapitalize(inputType: Int): Boolean = autoCapMode(inputType) != AutoCapMode.None

/** 打開鍵盤時 EditorInfo 已帶有的初始大寫狀態和游標前文字，不用跨行程查詢即可在第一幀套用。 */
internal fun EditorInfo.initialCursorContext(maxLength: Int): CursorContext = CursorContext(
    capsMode = if (requestsAutoCapitalize()) initialCapsMode != 0 else false,
    textBefore = EditorInfoCompat.getInitialTextBeforeCursor(this, maxLength, 0)?.toString(),
)
