package com.jetpiggy.ginput.clipboard

import java.security.MessageDigest

/**
 * 剪貼簿歷史和常用圖片收的圖片類型（docs/spec/v1.md 的「剪貼簿和常用短語」）。
 * 類型按檔案開頭的位元組判斷，不信剪貼簿或相片挑選器報的類型。
 */
enum class ImageType(val mimeType: String, val extension: String) {
    Png("image/png", "png"),
    Jpeg("image/jpeg", "jpg"),
    Webp("image/webp", "webp"),
    Gif("image/gif", "gif"),
    ;

    companion object {
        /** 由檔案開頭（最少 12 個位元組）判斷類型；不是收的類型就是 null。 */
        fun detect(head: ByteArray): ImageType? = when {
            head.startsWith(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A) -> Png
            head.startsWith(0xFF, 0xD8, 0xFF) -> Jpeg
            head.startsWith('G', 'I', 'F', '8') -> Gif
            head.startsWith('R', 'I', 'F', 'F') && head.size >= 12 &&
                head.copyOfRange(8, 12).contentEquals("WEBP".toByteArray()) -> Webp
            else -> null
        }

        /** 由 ClipImage.nameFor 的檔名得出類型。 */
        fun fromName(name: String): ImageType? = entries.firstOrNull { name.endsWith(".${it.extension}") }

        private fun ByteArray.startsWith(vararg bytes: Any): Boolean =
            size >= bytes.size && bytes.indices.all { index ->
                val expected = when (val byte = bytes[index]) {
                    is Char -> byte.code
                    else -> byte as Int
                }
                this[index].toInt() and 0xFF == expected
            }
    }
}

/** 圖片檔的命名：內容的 SHA-256 加副檔名，所以同一張圖片只有一個檔，也用來去重。 */
object ClipImage {

    /** 每張圖片最大的位元組數（5 MB）。 */
    const val MAX_BYTES = 5 * 1024 * 1024

    private val NAME = Regex("[0-9a-f]{64}\\.(png|jpg|webp|gif)")

    /** 不是收的類型、空的或太大的圖片是 null。 */
    fun nameFor(bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        val type = ImageType.detect(bytes.copyOf(minOf(bytes.size, 12))) ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) } + "." + type.extension
    }

    /** 只接受 nameFor 產生的檔名，免得讀到資料夾以外的檔案。 */
    fun isValidName(name: String): Boolean = NAME.matches(name)

    fun isGif(name: String): Boolean = ImageType.fromName(name) == ImageType.Gif

    /**
     * 文字框接受不接受這張圖片：accepted 是文字框聲明的類型（EditorInfo 的 content MIME types），
     * 可以有萬用字元，例如「image/」加星號。不轉換類型：只接受 PNG 的文字框，GIF 就不接受。
     */
    fun accepts(name: String, accepted: List<String>): Boolean {
        val type = ImageType.fromName(name)?.mimeType ?: return false
        return accepted.any { mimeMatches(type, it) }
    }

    private fun mimeMatches(type: String, pattern: String): Boolean {
        val (kind, sub) = type.split('/', limit = 2)
        val parts = pattern.trim().lowercase().split('/', limit = 2)
        if (parts.size != 2) return false
        return (parts[0] == "*" || parts[0] == kind) && (parts[1] == "*" || parts[1] == sub)
    }
}
