package dev.kronberger.hexboard

import android.os.Bundle
import android.os.Handler
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import dev.kronberger.hexboard.core.Cursor
import dev.kronberger.hexboard.core.TelexEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeTelexIntegrationTest {

    private sealed interface Op {
        data class Delete(val before: Int, val after: Int) : Op
        data class Commit(val text: String) : Op
        data class Preview(val text: String) : Op
        data object FinishComposing : Op
        data object BlindBackspaceKey : Op
    }

    private class FakeInputConnection : InputConnection {
        private val buf = StringBuilder()
        var selStart = 0
            private set
        var selEnd = 0
            private set
        private var compStart = -1
        private var compEnd = -1
        var batchDepth = 0
            private set
        var blindMode = false
        var beforeFetchCount = 0
        var afterFetchCount = 0
        val ops = mutableListOf<Op>()

        val text: String get() = buf.toString()

        fun seed(content: String, start: Int = content.length, end: Int = start) {
            buf.clear()
            buf.append(content)
            selStart = start
            selEnd = end
            compStart = -1
            compEnd = -1
        }

        override fun beginBatchEdit(): Boolean {
            batchDepth++
            return true
        }

        override fun endBatchEdit(): Boolean {
            assertTrue("endBatchEdit underflow", batchDepth > 0)
            batchDepth--
            return true
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val s = text?.toString().orEmpty()
            ops += Op.Commit(s)
            val start = if (compStart >= 0) compStart else selStart
            val end = if (compStart >= 0) compEnd else selEnd
            buf.replace(start, end, s)
            compStart = -1
            compEnd = -1
            val pos = if (newCursorPosition > 0) {
                (start + s.length + newCursorPosition - 1).coerceIn(0, buf.length)
            } else {
                (start + newCursorPosition).coerceIn(0, buf.length)
            }
            selStart = pos
            selEnd = pos
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val s = text?.toString().orEmpty()
            ops += Op.Preview(s)
            val start = if (compStart >= 0) compStart else selStart
            val end = if (compStart >= 0) compEnd else selEnd
            buf.replace(start, end, s)
            compStart = start
            compEnd = start + s.length
            val pos = if (newCursorPosition > 0) {
                (compEnd + newCursorPosition - 1).coerceIn(0, buf.length)
            } else {
                (compStart + newCursorPosition).coerceIn(0, buf.length)
            }
            selStart = pos
            selEnd = pos
            return true
        }

        override fun finishComposingText(): Boolean {
            ops += Op.FinishComposing
            compStart = -1
            compEnd = -1
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            ops += Op.Delete(beforeLength, afterLength)
            assertTrue("beforeLength must be >= 0, got $beforeLength", beforeLength >= 0)
            assertTrue("afterLength must be >= 0, got $afterLength", afterLength >= 0)
            if (blindMode) return false
            assertTrue(
                "deleteSurroundingText($beforeLength, $afterLength) out of bounds for selStart=$selStart, text='$buf'",
                beforeLength <= selStart,
            )
            assertTrue(
                "deleteSurroundingText($beforeLength, $afterLength) after out of bounds for selEnd=$selEnd, len=${buf.length}",
                afterLength <= buf.length - selEnd,
            )
            if (afterLength > 0) {
                buf.delete(selEnd, selEnd + afterLength)
            }
            if (beforeLength > 0) {
                buf.delete(selStart - beforeLength, selStart)
                selStart -= beforeLength
                selEnd -= beforeLength
                if (compStart >= 0) {
                    compStart = (compStart - beforeLength).coerceAtLeast(0)
                    compEnd = (compEnd - beforeLength).coerceAtLeast(compStart)
                }
            }
            return true
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
            beforeFetchCount++
            if (blindMode) return null
            if (n <= 0 || selStart <= 0) return ""
            return buf.substring((selStart - n).coerceAtLeast(0), selStart)
        }

        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? {
            afterFetchCount++
            if (blindMode) return null
            if (n <= 0 || selEnd >= buf.length) return ""
            return buf.substring(selEnd, (selEnd + n).coerceAtMost(buf.length))
        }

        override fun getSelectedText(flags: Int): CharSequence? {
            if (blindMode || selStart == selEnd) return null
            return buf.substring(selStart, selEnd)
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            selStart = minOf(start, end).coerceIn(0, buf.length)
            selEnd = maxOf(start, end).coerceIn(0, buf.length)
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) = false
        override fun setComposingRegion(start: Int, end: Int) = false
        override fun getCursorCapsMode(reqModes: Int) = 0
        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
        override fun commitCompletion(text: CompletionInfo?) = false
        override fun commitCorrection(correctionInfo: CorrectionInfo?) = false
        override fun clearMetaKeyStates(states: Int) = false
        override fun reportFullscreenMode(enabled: Boolean) = false
        override fun performEditorAction(editorAction: Int) = false
        override fun performContextMenuAction(id: Int) = false
        override fun sendKeyEvent(event: KeyEvent?) = false
        override fun performPrivateCommand(action: String?, data: Bundle?) = false
        override fun requestCursorUpdates(cursorUpdateMode: Int) = false
        override fun getHandler(): Handler? = null
        override fun closeConnection() = Unit
        override fun commitContent(
            inputContentInfo: android.view.inputmethod.InputContentInfo,
            flags: Int,
            opts: Bundle?,
        ) = false
    }

    private class Harness {
        val ic = FakeInputConnection()
        val cursor = Cursor().apply { reset(0, 0) }
        val controller = TelexInputController()
        var telexEnabled = true
        var blindDeletes = 0

        fun type(text: String) {
            for (ch in text) {
                controller.commitTypedText(ic, cursor, ch.toString(), previewFrom = -1, telexEnabled) {
                    blindDeletes++
                    ic.ops += Op.BlindBackspaceKey
                }
            }
        }

        fun previewThenType(text: String) {
            val start = cursor.start
            ic.setComposingText(text, 1)
            cursor.movedBySelf(start + text.length)
            controller.commitTypedText(ic, cursor, text, previewFrom = start, telexEnabled) {
                blindDeletes++
                ic.ops += Op.BlindBackspaceKey
            }
        }

        fun backspace(count: Int = 1) {
            repeat(count) {
                if (cursor.known && cursor.start < cursor.end) {
                    val start = cursor.start
                    val selected = ic.getSelectedText(0)?.toString()
                    ic.commitText("", 1)
                    cursor.movedBySelf(start)
                    controller.onAfterDelete(ic, cursor, selected, telexEnabled)
                } else if (ic.blindMode || !cursor.known) {
                    blindDeletes++
                    controller.onAfterDelete(ic, cursor, if (!cursor.known) null else "", telexEnabled)
                } else if (ic.selStart > 0) {
                    val deleted = ic.text.substring(ic.selStart - 1, ic.selStart)
                    ic.deleteSurroundingText(1, 0)
                    cursor.movedBySelf(cursor.start - 1)
                    controller.onAfterDelete(ic, cursor, deleted, telexEnabled)
                }
            }
        }

        fun scrubDelete(chars: Int) {
            val start = (ic.selStart - chars).coerceAtLeast(0)
            val end = ic.selEnd
            val deleted = ic.text.substring(start, end)
            ic.beginBatchEdit()
            ic.setSelection(start, end)
            ic.commitText("", 1)
            ic.endBatchEdit()
            cursor.movedBySelf(start)
            controller.onAfterDelete(ic, cursor, deleted, telexEnabled)
        }

        fun moveCursorExternally(start: Int, end: Int = start) {
            ic.setSelection(start, end)
            if (cursor.reported(ic.selStart, ic.selEnd)) {
                controller.syncFromEditor(ic, cursor, telexEnabled)
            }
        }
    }

    @Test
    fun spaceThenBackspaceThenToneTransformsPreviousWordCleanly() {
        val h = Harness()
        h.type("an ")
        assertEquals("an ", h.ic.text)

        h.backspace()
        assertEquals("an", h.ic.text)

        h.ic.ops.clear()
        h.type("s")
        assertEquals("án", h.ic.text)
        assertEquals(listOf(Op.Delete(2, 0), Op.Commit("án")), h.ic.ops)
        assertEquals(0, h.ic.batchDepth)
    }

    @Test
    fun spaceThenTwoBackspacesInsideTonedWordRevertsOrRetonesWithoutDuplication() {
        val h1 = Harness()
        h1.type("hocj ")
        assertEquals("học ", h1.ic.text)
        h1.backspace(2)
        assertEquals("họ", h1.ic.text)
        h1.type("j")
        assertEquals("hoj", h1.ic.text)

        val h2 = Harness()
        h2.type("hocj ")
        h2.backspace(2)
        h2.type("c")
        assertEquals("học", h2.ic.text)

        val h3 = Harness()
        h3.type("hocj ")
        h3.backspace(2)
        h3.type("s")
        assertEquals("hó", h3.ic.text)
    }

    @Test
    fun cursorMovedAwayAndBackToEndOfWordHydratesForTelex() {
        val h = Harness()
        h.type("viet")
        assertEquals("viet", h.ic.text)
        h.type(" nam")
        assertEquals("viet nam", h.ic.text)

        // Move cursor to end, then back to end of "viet" (index 4).
        h.moveCursorExternally(0)
        h.moveCursorExternally(4)
        h.type("ej")
        assertEquals("việt nam", h.ic.text)
        assertEquals(4, h.ic.selStart)
    }

    @Test
    fun cursorMovedBackToEndOfSingleWordHydratesCleanly() {
        val h = Harness()
        h.type("viet")
        h.moveCursorExternally(0)
        h.moveCursorExternally(4)
        h.type("ej")
        assertEquals("việt", h.ic.text)
    }

    @Test
    fun spaceBackspaceWTransformsTuoiToTuoiHorn() {
        val h = Harness()
        h.type("tuoi ")
        assertEquals("tuoi ", h.ic.text)
        h.backspace()
        h.type("w")
        assertEquals("tươi", h.ic.text)
    }

    @Test
    fun strictWLeavesStandaloneAndConsonantWWordsUntouched() {
        val h = Harness()
        h.type("web win www tw word window")
        assertEquals("web win www tw word window", h.ic.text)
    }

    @Test
    fun toneBeforeWReanchorsToRightVowelInCompoundUo() {
        val h = Harness()
        h.type("nuocsw")
        assertEquals("nước", h.ic.text)
    }

    @Test
    fun toneReplacementAndZRemovalWorkInOrder() {
        val h = Harness()
        h.type("toans")
        assertEquals("toán", h.ic.text)
        h.type("f")
        assertEquals("toàn", h.ic.text)
        h.type("z")
        assertEquals("toan", h.ic.text)
    }

    @Test
    fun casePreservationAcrossSpaceAndBackspaceSync() {
        val h1 = Harness()
        h1.type("VIET ")
        h1.backspace()
        h1.type("e")
        assertEquals("VIÊT", h1.ic.text)
        h1.type("j")
        assertEquals("VIỆT", h1.ic.text)

        val h2 = Harness()
        h2.type("Viet ")
        h2.backspace()
        h2.type("e")
        assertEquals("Viêt", h2.ic.text)
        h2.type("j")
        assertEquals("Việt", h2.ic.text)
    }

    @Test
    fun backspacingTransformedWordAndContinuingDoesNotDuplicate() {
        val h1 = Harness()
        h1.type("tieengs")
        assertEquals("tiếng", h1.ic.text)
        h1.backspace()
        assertEquals("tiến", h1.ic.text)
        h1.type("g")
        assertEquals("tiếng", h1.ic.text)

        val h2 = Harness()
        h2.type("tieengs")
        h2.backspace(2)
        assertEquals("tiế", h2.ic.text)
        h2.type("p")
        assertEquals("tiếp", h2.ic.text)
    }

    @Test
    fun midWordCursorEditDoesNotMangleSurroundingWord() {
        val h = Harness()
        h.type("hello")
        h.moveCursorExternally(2)
        h.type("e")
        assertEquals("heello", h.ic.text)
    }

    @Test
    fun selectionDeleteAndScrubDeleteRehydrateTrailingWord() {
        val h1 = Harness()
        h1.type("an hello")
        h1.moveCursorExternally(2, 8) // select " hello"
        h1.backspace()
        assertEquals("an", h1.ic.text)
        h1.type("s")
        assertEquals("án", h1.ic.text)

        val h2 = Harness()
        h2.type("viet world")
        h2.scrubDelete(6) // deletes " world"
        assertEquals("viet", h2.ic.text)
        h2.type("ej")
        assertEquals("việt", h2.ic.text)
    }

    @Test
    fun englishWordsTechTermsUrlsAndEmailsRemainClean() {
        val h = Harness()
        h.type("good add off offf class window www http:// user@email.com script linux android hexboard")
        assertEquals(
            "good add of off class window www http:// user@email.com script linux android hexboard",
            h.ic.text,
        )
    }

    @Test
    fun doubleKeyRevertSurvivesSpaceAndBackspace() {
        val h = Harness()
        h.type("aaa ")
        assertEquals("aa ", h.ic.text)
        h.backspace()
        h.type("s")
        assertEquals("aas", h.ic.text)
    }

    @Test
    fun longPressPreviewBeforeCommitClearsPreviewBeforeDeletingCommittedChar() {
        val h = Harness()
        h.type("ca")
        assertEquals("ca", h.ic.text)
        h.previewThenType("a")
        assertEquals("câ", h.ic.text)
        assertEquals(0, h.ic.batchDepth)
    }

    @Test
    fun disabledTelexCommitsLiterallyWithoutSurroundingDeletes() {
        val h = Harness()
        h.telexEnabled = false
        h.type("vieetj an ")
        assertTrue(h.ic.ops.none { it is Op.Delete })
        h.backspace()
        h.ic.ops.clear()
        h.type("s")
        assertEquals("vieetj ans", h.ic.text)
        assertTrue(h.ic.ops.none { it is Op.Delete })
    }

    @Test
    fun blindEditorFallsBackToBackspaceKeyEventsWhenDeleteSurroundingTextFails() {
        val h = Harness()
        h.ic.blindMode = true
        h.cursor.reset(-1, -1)
        h.type("as")
        assertEquals(1, h.blindDeletes)
        assertTrue(h.ic.ops.contains(Op.BlindBackspaceKey))
        assertTrue(h.ic.ops.contains(Op.Commit("á")))
    }

    @Test
    fun staleAsyncCursorReportDoesNotTriggerExternalSyncReset() {
        val h = Harness()
        h.type("vi")
        // Pending cursor positions are 1 and 2; stale report of 1 must be ignored.
        assertEquals(false, h.cursor.reported(1, 1))
        h.type("eetj")
        assertEquals("việt", h.ic.text)
    }

    @Test
    fun backspacingFromInvalidWordBackToValidPrefixResumesTelex() {
        // calfdv -> backspace 4x -> ca -> s == cá
        val h1 = Harness()
        h1.type("calfdv")
        assertEquals("calfdv", h1.ic.text)
        h1.backspace(4)
        assertEquals("ca", h1.ic.text)
        h1.ic.ops.clear()
        h1.type("s")
        assertEquals("cá", h1.ic.text)
        assertEquals(listOf(Op.Delete(1, 0), Op.Commit("á")), h1.ic.ops)

        // calfdv -> backspace 3x -> cal -> s == cals (still invalid coda)
        val h2 = Harness()
        h2.type("calfdv")
        h2.backspace(3)
        assertEquals("cal", h2.ic.text)
        h2.type("s")
        assertEquals("cals", h2.ic.text)

        // scrub delete 4 chars from calfdv -> ca -> s == cá
        val h3 = Harness()
        h3.type("calfdv")
        h3.scrubDelete(4)
        assertEquals("ca", h3.ic.text)
        h3.type("s")
        assertEquals("cá", h3.ic.text)

        // cursor moved away, back to end of calfdv, then backspace 4x -> s == cá
        val h4 = Harness()
        h4.type("calfdv")
        h4.moveCursorExternally(0)
        h4.moveCursorExternally(6)
        h4.backspace(4)
        assertEquals("ca", h4.ic.text)
        h4.type("s")
        assertEquals("cá", h4.ic.text)

        // caslfdv -> backspace 5x -> ca -> s == cá -> l == casl
        val h5 = Harness()
        h5.type("caslfdv")
        assertEquals("caslfdv", h5.ic.text)
        h5.backspace(5)
        assertEquals("ca", h5.ic.text)
        h5.type("s")
        assertEquals("cá", h5.ic.text)
        h5.type("l")
        assertEquals("casl", h5.ic.text)
    }

    @Test
    fun typingOverReversedSelectionTracksCursorAndResumesTelex() {
        val h = Harness()
        h.type("hello world")
        // Simulate an editor reporting reversed selection bounds (end before start).
        h.ic.seed("hello world", 6, 11)
        h.cursor.reset(11, 6)
        h.controller.syncFromEditor(h.ic, h.cursor, enabled = true)

        h.type("vieetj")
        assertEquals("hello việt", h.ic.text)
        assertEquals(10, h.cursor.start)
        assertEquals(10, h.cursor.end)
    }

    @Test
    fun steadyTypingSkipsPerKeystrokeContextIpcReads() {
        val h = Harness()
        // Initial sync happens once on the first unsynced keystroke (cursor already at 0, syncedCursor = -1).
        h.type("xin chaof vieetj nam")
        assertEquals("xin chào việt nam", h.ic.text)
        assertEquals(1, h.ic.beforeFetchCount)
        assertEquals(1, h.ic.afterFetchCount)

        // Editor confirms our committed selection before external cursor navigation begins.
        h.cursor.reported(h.ic.selStart, h.ic.selEnd)

        // External cursor movement triggers syncFromEditor once; subsequent typing uses 0 IPC calls.
        h.moveCursorExternally(3) // end of "xin", followed by space
        assertEquals(2, h.ic.beforeFetchCount)
        assertEquals(2, h.ic.afterFetchCount)
        h.type(" ")
        h.type("telex")
        assertEquals(2, h.ic.beforeFetchCount)
        assertEquals(2, h.ic.afterFetchCount)

        h.cursor.reported(h.ic.selStart, h.ic.selEnd)

        // Mid-word cursor placement fetches once during syncFromEditor, then commits without IPC calls.
        h.moveCursorExternally(1) // inside "xin"
        assertEquals(2, h.ic.beforeFetchCount)
        assertEquals(3, h.ic.afterFetchCount)
        h.type("ab")
        assertEquals("xabin telex chào việt nam", h.ic.text)
        assertEquals(2, h.ic.beforeFetchCount)
        assertEquals(3, h.ic.afterFetchCount)
    }

    @Test
    fun traditionalToneRepositionsOnBackspaceInInputConnection() {
        val ic = FakeInputConnection()
        val cursor = Cursor().apply { reset(0, 0) }
        val controller = TelexInputController(TelexEngine(modernTone = false))

        for (ch in "hoanf") {
            controller.commitTypedText(ic, cursor, ch.toString(), previewFrom = -1, enabled = true) {}
        }
        assertEquals("hoàn", ic.text)
        assertEquals(4, ic.selStart)

        // Deleting 'n' must shift traditional tone from 'à' back onto 'ò' -> "hòa".
        val deleted = ic.text.substring(ic.selStart - 1, ic.selStart)
        ic.deleteSurroundingText(1, 0)
        cursor.movedBySelf(cursor.start - 1)
        controller.onAfterDelete(ic, cursor, deleted, enabled = true)

        assertEquals("hòa", ic.text)
        assertEquals(3, ic.selStart)
        assertEquals(3, cursor.start)

        // Re-typing 'n' moves traditional tone forward again -> "hoàn".
        controller.commitTypedText(ic, cursor, "n", previewFrom = -1, enabled = true) {}
        assertEquals("hoàn", ic.text)
        assertEquals(4, ic.selStart)
    }
}
