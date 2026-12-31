package com.jetpiggy.ginput.keyboard

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.max
import kotlin.math.roundToInt

/** 整個鍵盤（連導航列讓出的位置）的版面位置和大小：鋪在鍵盤一部分上面的底色或底圖用它對齊。 */
internal class KeyboardArea {
    var coordinates: LayoutCoordinates? = null
        private set
    var size by mutableStateOf(Size.Zero)
        private set

    fun update(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        size = coordinates.size.toSize()
    }
}

internal val LocalKeyboardArea = staticCompositionLocalOf<KeyboardArea?> { null }

/** 記下整個鍵盤的範圍，放在鍵盤最外層、讓出導航列的位置之前。 */
internal fun Modifier.keyboardArea(area: KeyboardArea): Modifier = onGloballyPositioned { area.update(it) }

/**
 * 主題的底色或底圖：純色、漸變、重複手繪暗紋、內置品牌全景插畫，或使用者自選的相片底圖。
 * 全部按整個鍵盤（KeyboardArea）的座標對齊，所以鋪在候選列或按鍵區上面的一層（例如改字揀字時的整句）
 * 和下面的底圖完全接得上。不在鍵盤裏（例如設定頁的小樣本）就按自己的大小畫。
 */
internal fun Modifier.keyboardBackground(colors: KeyboardColors): Modifier {
    val hasRichBackground = colors.customBackground != null ||
        colors.backgroundRes != null ||
        colors.patternRes != null ||
        colors.gradient != null
    if (!hasRichBackground) return background(colors.background)
    return composed {
        val area = LocalKeyboardArea.current
        val density = LocalDensity.current
        // 這一塊在鍵盤裏的位置，用鍵盤自己的座標，不受設定頁預覽的縮放影響。
        var offset by remember { mutableStateOf(Offset.Zero) }
        val resBitmap = colors.backgroundRes?.let { ImageBitmap.imageResource(it) }
        val patternBitmap = colors.patternRes?.let { ImageBitmap.imageResource(it) }
        val patternBrush = remember(patternBitmap, density) {
            patternBitmap?.let { bmp ->
                val androidBmp = bmp.asAndroidBitmap()
                val tilePx = with(density) { 260.dp.toPx() }
                val scale = tilePx / androidBmp.width.coerceAtLeast(1)
                val shader = BitmapShader(androidBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                shader.setLocalMatrix(Matrix().apply { setScale(scale, scale) })
                ShaderBrush(shader)
            }
        }
        onGloballyPositioned { coordinates ->
            val keyboard = area?.coordinates
            offset = if (keyboard != null && keyboard.isAttached) keyboard.localPositionOf(coordinates, Offset.Zero) else Offset.Zero
        }.drawBehind {
            val whole = area?.size?.takeUnless { it.isEmpty() } ?: size
            val image = colors.customBackground ?: resBitmap
            if (image != null) {
                clipRect {
                    drawAlignedCropImage(
                        image = image,
                        whole = whole,
                        offset = offset,
                        // 飛豬雲海把雲海與公仔放在底部，貼底對齊；自訂相片居中裁切。
                        alignBottom = colors.customBackground == null,
                    )
                }
            } else if (patternBrush != null) {
                drawRect(colors.background)
                clipRect {
                    drawRect(brush = patternBrush)
                }
            } else if (colors.gradient != null) {
                val (start, end) = colors.gradient.line(whole)
                drawRect(Brush.linearGradient(colors.gradient.colors, start - offset, end - offset))
            } else {
                drawRect(colors.background)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAlignedCropImage(
    image: ImageBitmap,
    whole: Size,
    offset: Offset,
    alignBottom: Boolean,
) {
    if (image.width <= 0 || image.height <= 0 || whole.width <= 0f || whole.height <= 0f) return
    val scale = max(whole.width / image.width, whole.height / image.height)
    val dstW = (image.width * scale).roundToInt().coerceAtLeast(1)
    val dstH = (image.height * scale).roundToInt().coerceAtLeast(1)
    val dstX = ((whole.width - dstW) / 2f - offset.x).roundToInt()
    val dstY = if (alignBottom) {
        (whole.height - dstH - offset.y).roundToInt()
    } else {
        ((whole.height - dstH) / 2f - offset.y).roundToInt()
    }
    drawImage(
        image = image,
        dstOffset = IntOffset(dstX, dstY),
        dstSize = IntSize(dstW, dstH),
    )
}
