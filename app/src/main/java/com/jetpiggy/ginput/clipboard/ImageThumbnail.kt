package com.jetpiggy.ginput.clipboard

import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 圖片的縮圖：最長的一邊縮到 maxSize，GIF 和動態 WebP 會播放動畫。用 Android 的 ImageDecoder，不加程式庫。
 * 未載入完或讀不到時，佔 placeholder 的位置。
 */
@Composable
fun ImageThumbnail(
    file: File,
    maxSize: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    placeholder: Modifier = Modifier.size(maxSize),
) {
    val maxPx = with(LocalDensity.current) { maxSize.roundToPx() }
    var drawable by remember(file, maxPx) { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(file, maxPx) {
        drawable = withContext(Dispatchers.IO) { runCatching { decode(file, maxPx) }.getOrNull() }
    }
    val loaded = drawable
    if (loaded == null) {
        Box(modifier.then(placeholder))
        return
    }
    val painter = remember(loaded) {
        if (loaded is BitmapDrawable) BitmapPainter(loaded.bitmap.asImageBitmap()) else AnimatedDrawablePainter(loaded)
    }
    DisposableEffect(loaded) {
        (loaded as? Animatable)?.start()
        onDispose { (loaded as? Animatable)?.stop() }
    }
    Image(painter = painter, contentDescription = null, modifier = modifier, contentScale = contentScale, alpha = alpha)
}

private fun decode(file: File, maxPx: Int): Drawable =
    ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val width = info.size.width
        val height = info.size.height
        val scale = minOf(1f, maxPx.toFloat() / max(width, height))
        if (scale < 1f) decoder.setTargetSize(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))
    }

/** 把會動的 Drawable（AnimatedImageDrawable）畫在 Compose 上：每換一格就重畫。 */
private class AnimatedDrawablePainter(private val drawable: Drawable) : Painter() {
    private var frame by mutableIntStateOf(0)
    private val handler = Handler(Looper.getMainLooper())

    init {
        drawable.callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) {
                frame++
            }

            override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
                handler.postAtTime(what, `when`)
            }

            override fun unscheduleDrawable(who: Drawable, what: Runnable) {
                handler.removeCallbacks(what)
            }
        }
    }

    override val intrinsicSize: Size
        get() = Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())

    override fun applyAlpha(alpha: Float): Boolean {
        drawable.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        return true
    }

    override fun DrawScope.onDraw() {
        frame // 讀一次，換格時重畫。
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawable.draw(canvas.nativeCanvas)
        }
    }
}
