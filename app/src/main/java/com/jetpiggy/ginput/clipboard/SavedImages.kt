package com.jetpiggy.ginput.clipboard

import org.json.JSONArray

/**
 * 常用圖片（docs/spec/v1.md 的「剪貼簿和常用短語」）：最多 MAX_IMAGES 張，不重複，記的是 ClipImage.nameFor 的檔名。
 * 不可變，每次改動回傳新的一份。
 */
data class SavedImages(val items: List<String> = emptyList()) {

    val full: Boolean
        get() = items.size >= MAX_IMAGES

    /** 加到最前；已經有的移到最前。檔名不對，或滿了的時候加入新的，都原樣回傳。 */
    fun add(name: String): SavedImages = when {
        !ClipImage.isValidName(name) -> this
        name in items -> copy(items = listOf(name) + (items - name))
        full -> this
        else -> copy(items = listOf(name) + items)
    }

    fun remove(name: String): SavedImages = copy(items = items - name)

    /** 把 name 移前（offset 為負）或移後。 */
    fun move(name: String, offset: Int): SavedImages {
        val from = items.indexOf(name)
        if (from < 0) return this
        val to = (from + offset).coerceIn(items.indices)
        if (from == to) return this
        return copy(items = items.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun toJson(): String = JSONArray(items).toString()

    companion object {
        const val MAX_IMAGES = 50

        /** 讀 toJson 的內容；格式不對就當作沒有，不合規則的項目略過。 */
        fun fromJson(json: String?): SavedImages {
            val array = json?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return SavedImages()
            val items = (0 until array.length())
                .mapNotNull { array.opt(it) as? String }
                .filter(ClipImage::isValidName)
                .distinct()
                .take(MAX_IMAGES)
            return SavedImages(items)
        }
    }
}
