package com.jetpiggy.ginput.engine

import com.github.houbb.opencc4j.util.ZhHkConverterUtil

/** 離線繁簡中文轉換介面。 */
interface ChineseConverter {
    /** 繁體轉簡體（保留英文大小寫與沒有對應簡體的粵語字）。 */
    fun toSimplified(text: String): String

    /** 簡體轉繁體（香港繁體用字，保留英文大小寫）。 */
    fun toTraditional(text: String): String

    /**
     * 一鍵繁簡互換：自動判斷原文偏繁體還是偏簡體，轉為另一種字體。
     * 若兩邊改動字數相同且不為零，依 [preferTraditional] 決定方向；完全沒有可轉換字元時原樣回傳。
     */
    fun toggleScript(text: String, preferTraditional: Boolean = false): String {
        if (text.isEmpty()) return text
        val simplified = toSimplified(text)
        val traditional = toTraditional(text)
        val diffToSimplified = countChangedCodePoints(text, simplified)
        val diffToTraditional = countChangedCodePoints(text, traditional)
        return when {
            diffToSimplified > diffToTraditional -> simplified
            diffToTraditional > diffToSimplified -> traditional
            diffToSimplified > 0 -> if (preferTraditional) traditional else simplified
            else -> text
        }
    }

    private fun countChangedCodePoints(original: String, converted: String): Int {
        val a = original.codePoints().toArray()
        val b = converted.codePoints().toArray()
        val common = minOf(a.size, b.size)
        var diff = kotlin.math.abs(a.size - b.size)
        for (i in 0 until common) {
            if (a[i] != b[i]) diff++
        }
        return diff
    }
}

/**
 * 基於 opencc4j（Apache License 2.0）的香港繁體與簡體雙向轉換器。
 * 字典在首次呼叫時載入，建議在背景執行緒先呼叫 [warmUp]。
 */
object OpenCcChineseConverter : ChineseConverter {
    override fun toSimplified(text: String): String =
        if (text.isEmpty()) text else ZhHkConverterUtil.toSimple(text)

    override fun toTraditional(text: String): String =
        if (text.isEmpty()) text else ZhHkConverterUtil.toTraditional(text)

    /** 預先在背景載入繁簡詞庫，避免第一次按下轉換鍵時延遲。 */
    fun warmUp() {
        ZhHkConverterUtil.toSimple("繁體")
        ZhHkConverterUtil.toTraditional("简体")
    }
}
