package com.jetpiggy.ginput.clipboard

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** 圖片放在哪裏：剪貼簿歷史和常用圖片各有一個資料夾，都在 noBackupFilesDir，不隨 Android 備份。 */
enum class ImageSource(val segment: String) {
    Clipboard("clipboard"),
    Saved("saved"),
    ;

    fun dir(context: Context): File = when (this) {
        Clipboard -> File(File(context.noBackupFilesDir, "clipboard"), "images")
        Saved -> File(File(context.noBackupFilesDir, "saved-images"), "images")
    }

    companion object {
        fun fromSegment(segment: String): ImageSource? = entries.firstOrNull { it.segment == segment }
    }
}

/** 一張存在手機上的圖片。 */
data class ImageRef(val source: ImageSource, val name: String) {
    fun file(context: Context): File = File(source.dir(context), name)
}

/** 讀入和儲存圖片檔。會碰檔案，不要在主執行緒呼叫。 */
object ImageFiles {

    /** 讀 uri 的圖片存進 source 的資料夾，回傳檔名；讀不到、不是收的類型或太大就是 null。 */
    fun import(resolver: ContentResolver, uri: Uri, source: ImageSource, context: Context): String? {
        val bytes = runCatching { resolver.openInputStream(uri)?.use(::readLimited) }.getOrNull() ?: return null
        return store(bytes, source.dir(context))
    }

    /** 把剪貼簿歷史的一張圖片抄到常用圖片；已經有就不用抄。 */
    fun copy(context: Context, name: String, from: ImageSource, to: ImageSource): Boolean {
        if (!ClipImage.isValidName(name)) return false
        val target = File(to.dir(context), name)
        if (target.exists()) return true
        val source = File(from.dir(context), name)
        if (!source.exists()) return false
        return runCatching { writeAtomically(target, source.readBytes()) }.isSuccess
    }

    /** 刪去 source 資料夾裏不在 keep 的圖片，包括寫了一半的檔案。 */
    fun deleteExcept(context: Context, source: ImageSource, keep: Set<String>) {
        source.dir(context).listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }

    private fun store(bytes: ByteArray, dir: File): String? {
        val name = ClipImage.nameFor(bytes) ?: return null
        val file = File(dir, name)
        if (!file.exists()) writeAtomically(file, bytes)
        return name
    }

    private fun writeAtomically(file: File, bytes: ByteArray) {
        val dir = checkNotNull(file.parentFile)
        dir.mkdirs()
        val partial = File(dir, "${file.name}.partial")
        partial.writeBytes(bytes)
        check(partial.renameTo(file)) { "無法儲存圖片" }
    }

    /** 最多讀 MAX_BYTES；再多就是太大，回傳 null。 */
    private fun readLimited(input: InputStream): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > ClipImage.MAX_BYTES) return null
        }
        return output.toByteArray()
    }
}
