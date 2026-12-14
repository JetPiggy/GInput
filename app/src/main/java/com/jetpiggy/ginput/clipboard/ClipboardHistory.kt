package com.jetpiggy.ginput.clipboard

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** 剪貼簿歷史一項的內容：文字，或者一張圖片（ClipImage.nameFor 的檔名）。 */
sealed interface ClipContent {
    data class Text(val text: String) : ClipContent

    data class Image(val name: String) : ClipContent
}

/** 剪貼簿歷史的一項；copiedAt 是複製的時間（System.currentTimeMillis）。 */
data class ClipboardItem(val content: ClipContent, val copiedAt: Long)

/**
 * 剪貼簿歷史（docs/spec/v1.md 的「剪貼簿和常用短語」）：最新複製的在前，文字和圖片合共最多 MAX_ITEMS 項，
 * 複製後過了保留時間就過期。保留時間是設定（keepMillis），null 是不限時間。
 * lastSeen 是見過的最新一次複製的時間，不論有沒有記下；GInput 啟動時用來判斷系統剪貼簿裏的內容是否見過。
 * 圖片的檔案由 ClipboardHistoryFile 管理，這裏只記檔名。不可變，每次改動回傳新的一份。
 */
data class ClipboardHistory(val items: List<ClipboardItem> = emptyList(), val lastSeen: Long = 0) {

    /** 記下 copiedAt 複製的文字：同樣的文字移到最前。空白或太長的文字不記，只當作見過。 */
    fun add(text: String, copiedAt: Long): ClipboardHistory =
        if (accepts(text)) add(ClipContent.Text(text), copiedAt) else seen(copiedAt)

    /** 記下 copiedAt 複製的圖片：同一張圖片（同一個檔名）移到最前。 */
    fun addImage(name: String, copiedAt: Long): ClipboardHistory =
        if (ClipImage.isValidName(name)) add(ClipContent.Image(name), copiedAt) else seen(copiedAt)

    private fun add(content: ClipContent, copiedAt: Long): ClipboardHistory {
        val items = (listOf(ClipboardItem(content, copiedAt)) + items.filter { it.content != content })
            .sortedByDescending { it.copiedAt }
            .take(MAX_ITEMS)
        return seen(copiedAt).copy(items = items)
    }

    /** 見過 copiedAt 的那次複製，但不記下（例如在密碼欄位複製的）。 */
    fun seen(copiedAt: Long): ClipboardHistory = if (copiedAt > lastSeen) copy(lastSeen = copiedAt) else this

    /** 刪除一項；不影響系統剪貼簿。 */
    fun remove(content: ClipContent): ClipboardHistory = copy(items = items.filter { it.content != content })

    /** 刪去 now 時已過期的項目。 */
    fun fresh(now: Long, keepMillis: Long?): ClipboardHistory {
        val kept = items.filter { !expired(it.copiedAt, now, keepMillis) }
        return if (kept.size == items.size) this else copy(items = kept)
    }

    /** 最早複製的一項過期的時間；沒有項目或不限時間就是 null。 */
    fun nextExpiry(keepMillis: Long?): Long? = keepMillis?.let { keep -> items.minOfOrNull { it.copiedAt }?.plus(keep) }

    /** 歷史裏全部圖片的檔名。 */
    val imageNames: Set<String>
        get() = items.mapNotNullTo(mutableSetOf()) { (it.content as? ClipContent.Image)?.name }

    fun toJson(): String = JSONObject()
        .put(LAST_SEEN, lastSeen)
        .put(
            ITEMS,
            JSONArray(
                items.map { item ->
                    val json = JSONObject().put(COPIED_AT, item.copiedAt)
                    when (val content = item.content) {
                        is ClipContent.Text -> json.put(TEXT, content.text)
                        is ClipContent.Image -> json.put(IMAGE, content.name)
                    }
                },
            ),
        )
        .toString()

    companion object {
        const val MAX_ITEMS = 20

        /** 超過這個字數的文字不記。 */
        const val MAX_LENGTH = 10_000

        private const val LAST_SEEN = "lastSeen"
        private const val ITEMS = "items"
        private const val TEXT = "text"
        private const val IMAGE = "image"
        private const val COPIED_AT = "copiedAt"

        fun accepts(text: String): Boolean = text.isNotBlank() && text.codePointCount(0, text.length) <= MAX_LENGTH

        /** 複製超過 keepMillis 就過期；時鐘向後調了超過 keepMillis 的話也當作過期，免得留得太久。null 是不限時間，不會過期。 */
        fun expired(copiedAt: Long, now: Long, keepMillis: Long?): Boolean = keepMillis != null && abs(now - copiedAt) >= keepMillis

        /** 讀 toJson 的內容；格式不對的項目略過。內容可能是使用者複製的文字，出錯時不要記錄例外的訊息。 */
        fun fromJson(json: String): ClipboardHistory {
            val root = JSONObject(json)
            val array = root.optJSONArray(ITEMS) ?: JSONArray()
            val items = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val copiedAt = item.optLong(COPIED_AT, -1).takeIf { it >= 0 } ?: return@mapNotNull null
                val text = item.opt(TEXT) as? String
                val image = item.opt(IMAGE) as? String
                when {
                    text != null -> ClipboardItem(ClipContent.Text(text), copiedAt)
                    image != null -> ClipboardItem(ClipContent.Image(image), copiedAt)
                    else -> null
                }
            }
            // 由舊到新逐項加入，同樣套用去重和上限。
            return items.sortedBy { it.copiedAt }
                .fold(ClipboardHistory(lastSeen = root.optLong(LAST_SEEN, 0))) { history, item ->
                    when (val content = item.content) {
                        is ClipContent.Text -> history.add(content.text, item.copiedAt)
                        is ClipContent.Image -> history.addImage(content.name, item.copiedAt)
                    }
                }
        }
    }
}
