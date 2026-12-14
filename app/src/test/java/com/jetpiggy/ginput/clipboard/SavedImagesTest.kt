package com.jetpiggy.ginput.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedImagesTest {

    private fun name(n: Int, extension: String = "png") = "%064x".format(n) + "." + extension

    @Test
    fun newestFirstAndAddingAgainMovesToTheFront() {
        val images = SavedImages().add(name(1)).add(name(2, "gif")).add(name(1))
        assertEquals(listOf(name(1), name(2, "gif")), images.items)
    }

    @Test
    fun keepsAtMostFiftyImages() {
        val full = (1..SavedImages.MAX_IMAGES).fold(SavedImages()) { images, n -> images.add(name(n)) }
        assertTrue(full.full)
        assertSame(full, full.add(name(999)))
        // 滿了仍然可以把已有的移到最前。
        assertEquals(name(1), full.add(name(1)).items.first())
        assertFalse(full.remove(name(3)).full)
    }

    @Test
    fun invalidNamesAreIgnored() {
        assertEquals(SavedImages(), SavedImages().add("../list.json"))
    }

    @Test
    fun movingStaysInsideTheList() {
        val images = SavedImages(listOf(name(1), name(2), name(3)))
        assertEquals(listOf(name(2), name(1), name(3)), images.move(name(2), -1).items)
        assertEquals(listOf(name(2), name(3), name(1)), images.move(name(1), 10).items)
        assertSame(images, images.move(name(1), -1))
        assertSame(images, images.move(name(9), 1))
    }

    @Test
    fun storageFollowsTheRules() {
        val images = SavedImages(listOf(name(1), name(2, "webp")))
        assertEquals(images, SavedImages.fromJson(images.toJson()))
        val stored = SavedImages.fromJson("""["${name(1)}", "${name(1)}", 5, "evil.png", "${name(3, "jpg")}"]""")
        assertEquals(listOf(name(1), name(3, "jpg")), stored.items)
        assertEquals(SavedImages(), SavedImages.fromJson("not json"))
        assertEquals(SavedImages(), SavedImages.fromJson(null))
    }
}
