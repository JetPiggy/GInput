package com.jetpiggy.ginput.clipboard

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 加入常用圖片的結果：rejected 是類型不支援、讀不到或太大的張數，full 是因為滿了而沒有加入的張數。 */
data class SavedImagesResult(val added: Int, val rejected: Int, val full: Int)

/**
 * 常用圖片：清單和圖片都在 noBackupFilesDir，不隨 Android 備份（圖片可能很大，Android 備份每個 App 只有 25 MB）。
 * 設定 App 和輸入法在同一個行程，共用這個物件：任何一方改了，另一方即時更新。只在主執行緒呼叫 update 和 add。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedImageStore private constructor(private val context: Context) {

    private val state = MutableStateFlow(read())
    val images: StateFlow<SavedImages> = state.asStateFlow()

    // 所有檔案工作逐件在背景做，次序和改動一樣；讀入圖片也在這裏，免得和刪除檔案同時進行。
    private val files = Dispatchers.IO.limitedParallelism(1)
    private val io = CoroutineScope(SupervisorJob() + files)

    init {
        // 刪去清單以外的圖片，例如上次寫了一半的檔案。排在所有寫入之前。
        val keep = state.value.items.toSet()
        io.launch { ImageFiles.deleteExcept(context, ImageSource.Saved, keep) }
    }

    fun update(transform: (SavedImages) -> SavedImages) {
        val before = state.value
        val next = transform(before)
        if (next == before) return
        state.value = next
        val removed = before.items - next.items.toSet()
        io.launch {
            runCatching {
                write(next)
                removed.forEach { File(ImageSource.Saved.dir(context), it).delete() }
            }.onFailure { Log.e(TAG, "無法儲存常用圖片", it) }
        }
    }

    /** 由相片挑選器加入；第一張排最前。 */
    suspend fun addUris(uris: List<Uri>): SavedImagesResult {
        val names = withContext(files) {
            uris.map { ImageFiles.import(context.contentResolver, it, ImageSource.Saved, context) }
        }
        return addNames(names.filterNotNull().distinct(), rejected = names.count { it == null })
    }

    /** 把剪貼簿歷史的一張圖片存成常用圖片。 */
    suspend fun addFromClipboard(name: String): SavedImagesResult {
        val copied = withContext(files) { ImageFiles.copy(context, name, ImageSource.Clipboard, ImageSource.Saved) }
        return addNames(if (copied) listOf(name) else emptyList(), rejected = if (copied) 0 else 1)
    }

    private fun addNames(names: List<String>, rejected: Int): SavedImagesResult {
        var added = 0
        var full = 0
        update { current ->
            names.asReversed().fold(current) { images, name ->
                val next = images.add(name)
                if (next == images && name !in images.items) full++ else added++
                next
            }
        }
        // 滿了而沒有加入的圖片，檔案已經抄了，要刪掉。
        if (full > 0) {
            val keep = state.value.items.toSet()
            io.launch { names.filter { it !in keep }.forEach { File(ImageSource.Saved.dir(context), it).delete() } }
        }
        return SavedImagesResult(added = added, rejected = rejected, full = full)
    }

    private fun listFile() = File(File(context.noBackupFilesDir, "saved-images"), "list.json")

    private fun read(): SavedImages {
        val file = listFile()
        if (!file.exists()) return SavedImages()
        return runCatching { SavedImages.fromJson(file.readText()) }.getOrDefault(SavedImages())
    }

    private fun write(images: SavedImages) {
        val file = listFile()
        val dir = checkNotNull(file.parentFile)
        dir.mkdirs()
        val partial = File(dir, "${file.name}.partial")
        partial.writeText(images.toJson())
        check(partial.renameTo(file)) { "無法儲存常用圖片" }
    }

    companion object {
        private const val TAG = "GInput"

        @Volatile
        private var instance: SavedImageStore? = null

        fun get(context: Context): SavedImageStore =
            instance ?: synchronized(this) {
                instance ?: SavedImageStore(context.applicationContext).also { instance = it }
            }
    }
}
