package com.jetpiggy.ginput.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 自訂鍵盤相片底圖的狀態：圖片解碼後常駐在記憶體給設定預覽和輸入法共用。
 * bottomLuminance 是圖片底部 15% 的平均相對亮度，用來決定 Android 底部導航列圖示用深色還是白色。
 */
@Immutable
internal data class CustomBackgroundState(
    val bitmap: ImageBitmap? = null,
    val bottomLuminance: Float? = null,
    val version: Long = 0L,
) {
    val hasPhoto: Boolean get() = bitmap != null
}

/**
 * 管理使用者透過系統相片挑選器選擇的自訂鍵盤底圖：
 * 圖片壓縮成輕量 WebP 存放在 noBackupFilesDir（只存在這部手機、不備份、不上傳、不要求相簿權限）。
 */
internal class CustomBackgroundStore private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file: File get() = File(appContext.noBackupFilesDir, FILE_NAME)
    private val _state = MutableStateFlow(CustomBackgroundState())
    val state: StateFlow<CustomBackgroundState> = _state.asStateFlow()

    init {
        scope.launch { loadFromDisk() }
    }

    private fun loadFromDisk() {
        val target = file
        if (!target.isFile) return
        runCatching {
            val decoded = BitmapFactory.decodeFile(target.absolutePath) ?: return
            _state.value = CustomBackgroundState(
                bitmap = decoded.asImageBitmap(),
                bottomLuminance = computeBottomLuminance(decoded),
                version = target.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
            )
        }.onFailure {
            Log.e(TAG, "無法讀取自訂鍵盤底圖", it)
        }
    }

    /** 由系統相片挑選器的 Uri 讀入圖片、按鍵盤需要縮小並存成 WebP，失敗時不改動原本底圖。 */
    suspend fun importUri(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(appContext.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val largest = max(w, h)
                if (largest > MAX_DIMENSION_PX && w > 0 && h > 0) {
                    val scale = MAX_DIMENSION_PX.toFloat() / largest
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
            val tmp = File(appContext.noBackupFilesDir, "$FILE_NAME.tmp")
            FileOutputStream(tmp).use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                check(bitmap.compress(format, WEBP_QUALITY, out)) { "壓縮自訂鍵盤底圖失敗" }
            }
            val dest = file
            if (dest.exists() && !dest.delete()) {
                tmp.delete()
                error("無法覆蓋舊的自訂鍵盤底圖")
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            val lum = computeBottomLuminance(bitmap)
            _state.value = CustomBackgroundState(
                bitmap = bitmap.asImageBitmap(),
                bottomLuminance = lum,
                version = System.currentTimeMillis(),
            )
            true
        }.onFailure {
            Log.e(TAG, "匯入自訂鍵盤底圖失敗", it)
        }.getOrDefault(false)
    }

    /** 刪除已儲存的自訂底圖。 */
    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { file.delete() }
        _state.value = CustomBackgroundState(version = System.currentTimeMillis())
    }

    companion object {
        private const val TAG = "CustomBackgroundStore"
        private const val FILE_NAME = "theme_background.webp"
        private const val MAX_DIMENSION_PX = 1280
        private const val WEBP_QUALITY = 84

        @Volatile
        private var instance: CustomBackgroundStore? = null

        fun get(context: Context): CustomBackgroundStore =
            instance ?: synchronized(this) {
                instance ?: CustomBackgroundStore(context.applicationContext).also { instance = it }
            }

        /** 取圖片最底 15% 區域均勻抽樣計算平均相對亮度，避免導航列圖示與相片底部撞色。 */
        internal fun computeBottomLuminance(bitmap: Bitmap): Float {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return 0.5f
            val yStart = (h * 0.85f).toInt().coerceIn(0, h - 1)
            val xStep = (w / 16).coerceAtLeast(1)
            val yStep = ((h - yStart) / 6).coerceAtLeast(1)
            var sum = 0.0
            var count = 0
            var y = yStart
            while (y < h) {
                var x = 0
                while (x < w) {
                    sum += Color(bitmap.getPixel(x, y)).luminance()
                    count++
                    x += xStep
                }
                y += yStep
            }
            return if (count > 0) (sum / count).toFloat() else 0.5f
        }
    }
}
