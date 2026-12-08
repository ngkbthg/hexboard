package dev.kronberger.hexboard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun preservesLongClipsUnderCapAndMarksTruncatedBeyondMaxWithoutSplittingSurrogates() {
        val history = ClipboardHistory()

        val longClip = "x".repeat(20_000)
        history.add(longClip)
        assertEquals(20_000, history.items.first().text.length)
        assertFalse(history.items.first().truncated)

        val hugeAscii = "y".repeat(ClipboardHistory.MAX_CLIP_LENGTH + 250)
        history.add(hugeAscii)
        val trimmedAscii = history.items.first()
        assertEquals(ClipboardHistory.MAX_CLIP_LENGTH, trimmedAscii.text.length)
        assertTrue(trimmedAscii.truncated)

        // Re-adding/pasting the already-trimmed text retains the truncated flag.
        history.add(trimmedAscii.text)
        assertTrue(history.items.first().truncated)

        // Boundary straddling a UTF-16 surrogate pair backs off by 1 instead of emitting a dangling high surrogate.
        val boundarySurrogate = "a".repeat(ClipboardHistory.MAX_CLIP_LENGTH - 1) + "😀tail"
        history.add(boundarySurrogate)
        val trimmedEmoji = history.items.first()
        assertEquals(ClipboardHistory.MAX_CLIP_LENGTH - 1, trimmedEmoji.text.length)
        assertTrue(trimmedEmoji.truncated)
        assertFalse(Character.isHighSurrogate(trimmedEmoji.text.last()))
    }

    @Test
    fun captureDoesNotListenReadOrStoreWhileDisabled() {
        var registrations = 0
        var unregistrations = 0
        var readCalls = 0
        val capture = ClipboardCapture(
            registerListener = { registrations++ },
            unregisterListener = { unregistrations++ },
        )

        capture.sync(false)
        assertFalse(capture.listening)
        assertEquals(0, registrations)
        assertEquals(0, unregistrations)

        capture.capture(enabled = false) {
            readCalls++
            "secret clip"
        }
        capture.record(enabled = false, text = "pasted clip")

        assertEquals(0, readCalls)
        assertTrue(capture.history.items.isEmpty())
    }

    @Test
    fun captureRegistersIdempotentlyAndClearsHistoryWhenDisabledOrShutDown() {
        var registrations = 0
        var unregistrations = 0
        val capture = ClipboardCapture(
            registerListener = { registrations++ },
            unregisterListener = { unregistrations++ },
        )

        capture.sync(true)
        capture.sync(true)
        assertTrue(capture.listening)
        assertEquals(1, registrations)

        capture.capture(enabled = true) { "first" }
        capture.record(enabled = true, text = "second")
        capture.history.togglePin("first")
        assertEquals(listOf("first", "second"), capture.history.items.map { it.text })

        // Switching off unregisters immediately and clears all clips (including pinned ones).
        capture.sync(false)
        assertFalse(capture.listening)
        assertEquals(1, unregistrations)
        assertTrue(capture.history.items.isEmpty())

        // Capturing/recording with enabled = false while listening unregisters and clears.
        capture.sync(true)
        assertEquals(2, registrations)
        capture.record(enabled = true, text = "third")
        var readCalls = 0
        capture.capture(enabled = false) {
            readCalls++
            "should not read"
        }
        assertEquals(0, readCalls)
        assertFalse(capture.listening)
        assertEquals(2, unregistrations)
        assertTrue(capture.history.items.isEmpty())

        // shutdown unregisters and wipes history cleanly.
        capture.sync(true)
        capture.record(enabled = true, text = "fourth")
        capture.shutdown()
        assertFalse(capture.listening)
        assertEquals(3, unregistrations)
        assertTrue(capture.history.items.isEmpty())
    }

    @Test
    fun captureUnregistersWhenInputViewHidesWithoutClearingHistory() {
        var registrations = 0
        var unregistrations = 0
        val capture = ClipboardCapture(
            registerListener = { registrations++ },
            unregisterListener = { unregistrations++ },
        )

        // Setting enabled while keyboard hidden does not register listener.
        capture.sync(enabled = true, active = false)
        assertFalse(capture.listening)
        assertEquals(0, registrations)

        // Opening input view registers listener; clips accumulate in memory.
        capture.sync(enabled = true, active = true)
        assertTrue(capture.listening)
        assertEquals(1, registrations)
        capture.record(enabled = true, text = "kept across hide")

        // Closing input view unregisters listener but keeps captured in-memory clips.
        capture.sync(enabled = true, active = false)
        assertFalse(capture.listening)
        assertEquals(1, unregistrations)
        assertEquals(listOf("kept across hide"), capture.history.items.map { it.text })

        // Re-opening input view re-registers listener; disabling setting wipes all clips.
        capture.sync(enabled = true, active = true)
        assertEquals(2, registrations)
        capture.sync(enabled = false, active = true)
        assertFalse(capture.listening)
        assertEquals(2, unregistrations)
        assertTrue(capture.history.items.isEmpty())
    }
}
