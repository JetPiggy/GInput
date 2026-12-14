package com.jetpiggy.ginput.clipboard

import com.jetpiggy.ginput.clipboard.ClipboardHistory.Companion.MAX_ITEMS
import com.jetpiggy.ginput.settings.ClipboardRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ClipboardHistoryTest {

    private val ClipboardHistory.texts get() = items.map { (it.content as ClipContent.Text).text }

    private val png = "a".repeat(64) + ".png"
    private val gif = "b".repeat(64) + ".gif"

    @Test
    fun newestFirstAndCopyingAgainMovesToTheFront() {
        val history = ClipboardHistory()
            .add("一", 1_000)
            .add("二", 2_000)
            .add("一", 3_000)
        assertEquals(listOf("一", "二"), history.texts)
        assertEquals(3_000, history.items.first().copiedAt)
        assertEquals(3_000, history.lastSeen)
    }

    @Test
    fun keepsAtMostTwentyItems() {
        val history = (1..MAX_ITEMS + 5).fold(ClipboardHistory()) { history, n -> history.add("$n", n * 1_000L) }
        assertEquals(MAX_ITEMS, history.items.size)
        assertEquals(ClipContent.Text("${MAX_ITEMS + 5}"), history.items.first().content)
        assertEquals(ClipContent.Text("6"), history.items.last().content)
    }

    @Test
    fun blankAndVeryLongTextIsOnlySeen() {
        val history = ClipboardHistory()
            .add("  \n", 1_000)
            .add("字".repeat(ClipboardHistory.MAX_LENGTH + 1), 2_000)
        assertEquals(emptyList<String>(), history.texts)
        assertEquals(2_000, history.lastSeen)
        assertEquals(listOf("字".repeat(ClipboardHistory.MAX_LENGTH)), history.add("字".repeat(ClipboardHistory.MAX_LENGTH), 3_000).texts)
    }

    @Test
    fun seenCopiesAreNotRecorded() {
        val history = ClipboardHistory().add("一", 1_000).seen(5_000).seen(4_000)
        assertEquals(listOf("一"), history.texts)
        assertEquals(5_000, history.lastSeen)
    }

    @Test
    fun itemsExpireAfterTheChosenTime() {
        val hour = ClipboardRetention.Hour.millis!!
        val history = ClipboardHistory().add("舊", 0).add("新", 10_000)
        assertEquals(hour, history.nextExpiry(hour))
        assertSame(history, history.fresh(hour - 1, hour))
        val fresh = history.fresh(hour, hour)
        assertEquals(listOf("新"), fresh.texts)
        assertEquals(10_000 + hour, fresh.nextExpiry(hour))
        assertNull(fresh.fresh(10_000 + hour, hour).nextExpiry(hour))
        // 時鐘向後調了超過保留時間，也當作過期。
        assertEquals(emptyList<String>(), history.fresh(-hour, hour).texts)
        // 保留 7 日的話，一小時後仍在。
        val week = ClipboardRetention.Week.millis!!
        assertSame(history, history.fresh(hour, week))
        assertEquals(week, history.nextExpiry(week))
    }

    @Test
    fun unlimitedItemsNeverExpire() {
        val history = ClipboardHistory().add("舊", 0)
        assertSame(history, history.fresh(Long.MAX_VALUE, keepMillis = null))
        assertNull(history.nextExpiry(keepMillis = null))
        assertFalse(ClipboardHistory.expired(0, Long.MAX_VALUE, keepMillis = null))
    }

    @Test
    fun removingDoesNotForgetWhatWasSeen() {
        val history = ClipboardHistory().add("一", 1_000).add("二", 2_000).remove(ClipContent.Text("二"))
        assertEquals(listOf("一"), history.texts)
        assertEquals(2_000, history.lastSeen)
    }

    @Test
    fun storageKeepsTextExactly() {
        val history = ClipboardHistory()
            .add("地址：\n九龍\t旺角 \"一號\"", 1_000)
            .add("😀 emoji", 2_000)
            .seen(3_000)
        assertEquals(history, ClipboardHistory.fromJson(history.toJson()))
    }

    @Test
    fun storedItemsFollowTheRules() {
        val json = """
            {"lastSeen": 9000, "items": [
                {"text": "一", "copiedAt": 1000},
                {"text": "一", "copiedAt": 3000},
                {"text": "   ", "copiedAt": 2000},
                {"text": 5, "copiedAt": 2000},
                {"copiedAt": 2000},
                {"text": "二", "copiedAt": 2000}
            ]}
        """
        val history = ClipboardHistory.fromJson(json)
        assertEquals(listOf("一", "二"), history.texts)
        assertEquals(3_000, history.items.first().copiedAt)
        assertEquals(9_000, history.lastSeen)
    }

    @Test
    fun imagesShareTheListWithTextAndAreDedupedByContent() {
        val history = ClipboardHistory()
            .add("一", 1_000)
            .addImage(png, 2_000)
            .addImage(gif, 3_000)
            .addImage(png, 4_000)
        assertEquals(
            listOf(ClipContent.Image(png), ClipContent.Image(gif), ClipContent.Text("一")),
            history.items.map { it.content },
        )
        assertEquals(setOf(png, gif), history.imageNames)
        // 圖片和文字合共最多 20 項。
        val full = (1..MAX_ITEMS).fold(history) { h, n -> h.add("$n", 10_000L + n) }
        assertEquals(MAX_ITEMS, full.items.size)
        assertEquals(emptySet<String>(), full.imageNames)
    }

    @Test
    fun imageNamesMustComeFromClipImage() {
        val history = ClipboardHistory().addImage("../history.json", 1_000)
        assertEquals(emptyList<ClipboardItem>(), history.items)
        assertEquals(1_000, history.lastSeen)
    }

    @Test
    fun removingAnImageKeepsTheText() {
        val history = ClipboardHistory().add("一", 1_000).addImage(png, 2_000).remove(ClipContent.Image(png))
        assertEquals(listOf("一"), history.texts)
        assertEquals(emptySet<String>(), history.imageNames)
    }

    @Test
    fun storageKeepsImagesAndReadsOldFiles() {
        val history = ClipboardHistory().add("一", 1_000).addImage(gif, 2_000)
        assertEquals(history, ClipboardHistory.fromJson(history.toJson()))
        val json = """{"lastSeen": 5000, "items": [
            {"image": "$png", "copiedAt": 2000},
            {"image": "evil.png", "copiedAt": 3000},
            {"text": "舊版", "copiedAt": 1000}
        ]}"""
        val stored = ClipboardHistory.fromJson(json)
        assertEquals(listOf(ClipContent.Image(png), ClipContent.Text("舊版")), stored.items.map { it.content })
    }
}
