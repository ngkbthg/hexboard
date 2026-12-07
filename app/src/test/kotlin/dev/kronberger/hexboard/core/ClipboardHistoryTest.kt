package dev.kronberger.hexboard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryTest {

    @Test
    fun addsMostRecentFirstIgnoresBlankAndDeduplicates() {
        val history = ClipboardHistory(max = 5)
        history.add("")
        history.add("   \n\t  ")
        history.add("first")
        history.add("second")
        history.add("third")
        history.add("first")

        assertEquals(listOf("first", "third", "second"), history.items.map { it.text })
    }

    @Test
    fun pinsStayAtTopPreserveOrderAndSurviveClearUnpinned() {
        val history = ClipboardHistory(max = 5)
        history.add("a")
        history.add("b")
        history.add("c")
        history.togglePin("a")
        assertEquals(listOf(ClipItem("a", true), ClipItem("c", false), ClipItem("b", false)), history.items)

        // Re-copying a pinned item keeps it pinned and promotes it inside pinned group.
        history.togglePin("b")
        history.add("a")
        assertEquals(listOf(ClipItem("a", true), ClipItem("b", true), ClipItem("c", false)), history.items)

        history.clearUnpinned()
        assertEquals(listOf(ClipItem("a", true), ClipItem("b", true)), history.items)

        history.clearAll()
        assertTrue(history.items.isEmpty())
    }

    @Test
    fun enforcesMaxCapacityAndRemovesSingleItems() {
        val history = ClipboardHistory(max = 3)
        history.add("1")
        history.togglePin("1")
        history.add("2")
        history.add("3")
        history.add("4")

        assertEquals(listOf("1", "4", "3"), history.items.map { it.text })
        assertTrue(history.items.first().pinned)

        history.remove("3")
        assertEquals(listOf("1", "4"), history.items.map { it.text })
    }

    @Test
    fun capsHugeClipLength() {
        val history = ClipboardHistory()
        val huge = "x".repeat(ClipboardHistory.MAX_CLIP_LENGTH + 250)
        history.add(huge)
        assertEquals(ClipboardHistory.MAX_CLIP_LENGTH, history.items.single().text.length)
    }

    @Test
    fun serializeAndParseRoundTripMultilineVietnameseAndEmoji() {
        val history = ClipboardHistory(max = 10)
        history.add("Hello: world\nLine 2")
        history.add("Tiếng Việt:\r\nNước non 😀 🎉")
        history.togglePin("Hello: world\nLine 2")

        val encoded = history.serialize()
        val decoded = ClipboardHistory.parse(encoded, max = 10)
        assertEquals(history.items, decoded.items)
        assertTrue(decoded.items[0].pinned)
        assertFalse(decoded.items[1].pinned)
    }

    @Test
    fun parseHandlesNullAndCorruptInputGracefully() {
        assertTrue(ClipboardHistory.parse(null).items.isEmpty())
        assertTrue(ClipboardHistory.parse("bad\nX:abc:def\nU:999:short").items.isEmpty())
        val partial = ClipboardHistory.parse("corrupt\nU:2:ok\n")
        assertEquals(listOf(ClipItem("ok", false)), partial.items)
    }
}
