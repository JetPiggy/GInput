package com.jetpiggy.ginput.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipImageTest {

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private val png = bytes(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 1, 2, 3)
    private val jpeg = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 16, 'J'.code, 'F'.code, 'I'.code, 'F'.code, 0, 1)
    private val gif = "GIF89a".toByteArray() + ByteArray(10)
    private val webp = "RIFF".toByteArray() + bytes(36, 0, 0, 0) + "WEBPVP8 ".toByteArray()

    @Test
    fun typesComeFromTheFileItself() {
        assertEquals(ImageType.Png, ImageType.detect(png))
        assertEquals(ImageType.Jpeg, ImageType.detect(jpeg))
        assertEquals(ImageType.Gif, ImageType.detect(gif))
        assertEquals(ImageType.Webp, ImageType.detect(webp))
        // RIFF 但不是 WebP（例如 WAV 聲音檔）、文字和太短的資料都不收。
        assertNull(ImageType.detect("RIFF".toByteArray() + bytes(36, 0, 0, 0) + "WAVE".toByteArray()))
        assertNull(ImageType.detect("hello world!".toByteArray()))
        assertNull(ImageType.detect(bytes(0xFF, 0xD8)))
    }

    @Test
    fun namesAreTheContentHashAndType() {
        val name = ClipImage.nameFor(gif)!!
        assertTrue(ClipImage.isValidName(name))
        assertTrue(name.endsWith(".gif"))
        assertTrue(ClipImage.isGif(name))
        assertEquals(name, ClipImage.nameFor(gif.copyOf()))
        assertNotEquals(name, ClipImage.nameFor(gif + byteArrayOf(1)))
        assertEquals(ImageType.Png, ImageType.fromName(ClipImage.nameFor(png)!!))
    }

    @Test
    fun emptyUnknownAndTooLargeFilesHaveNoName() {
        assertNull(ClipImage.nameFor(ByteArray(0)))
        assertNull(ClipImage.nameFor("plain text".toByteArray()))
        assertNull(ClipImage.nameFor(png + ByteArray(ClipImage.MAX_BYTES)))
        assertTrue(ClipImage.nameFor(png + ByteArray(ClipImage.MAX_BYTES - png.size)) != null)
    }

    @Test
    fun onlyGeneratedNamesAreValid() {
        assertFalse(ClipImage.isValidName("../../shared_prefs/settings.xml"))
        assertFalse(ClipImage.isValidName("a".repeat(64) + ".svg"))
        assertFalse(ClipImage.isValidName("A".repeat(64) + ".png"))
        assertTrue(ClipImage.isValidName("0".repeat(64) + ".webp"))
    }

    @Test
    fun theFieldDecidesWhichImagesItTakes() {
        val gifName = "1".repeat(64) + ".gif"
        val pngName = "2".repeat(64) + ".png"
        assertTrue(ClipImage.accepts(gifName, listOf("image/gif")))
        assertTrue(ClipImage.accepts(gifName, listOf("image/*")))
        assertTrue(ClipImage.accepts(pngName, listOf("*/*")))
        assertTrue(ClipImage.accepts(pngName, listOf("IMAGE/PNG")))
        // 只接受 PNG 的文字框不收 GIF，也不轉成靜態圖。
        assertFalse(ClipImage.accepts(gifName, listOf("image/png", "image/jpeg")))
        assertFalse(ClipImage.accepts(pngName, emptyList()))
        assertFalse(ClipImage.accepts(pngName, listOf("video/*", "text/plain")))
    }
}
