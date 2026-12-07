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
import dev.kronberger.hexboard.core.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeEditingIntegrationTest {

    private class MockEditingInputConnection(
        var supportedContextActions: Set<Int> = setOf(
            android.R.id.selectAll,
            android.R.id.cut,
            android.R.id.copy,
            android.R.id.paste,
            android.R.id.undo,
            android.R.id.redo,
        ),
    ) : InputConnection {

        private val buf = StringBuilder()
        var selStart = 0
            private set
        var selEnd = 0
            private set
        var systemClipboard: String? = null
        val contextActionsPerformed = mutableListOf<Int>()

        val text: String get() = buf.toString()

        fun seed(content: String, start: Int = content.length, end: Int = start) {
            buf.clear()
            buf.append(content)
            selStart = start.coerceIn(0, buf.length)
            selEnd = end.coerceIn(selStart, buf.length)
        }

        override fun performContextMenuAction(id: Int): Boolean {
            if (id !in supportedContextActions) return false
            contextActionsPerformed += id
            when (id) {
                android.R.id.selectAll -> {
                    selStart = 0
                    selEnd = buf.length
                }
                android.R.id.copy -> {
                    if (selEnd > selStart) systemClipboard = buf.substring(selStart, selEnd)
                }
                android.R.id.cut -> {
                    if (selEnd > selStart) {
                        systemClipboard = buf.substring(selStart, selEnd)
                        buf.delete(selStart, selEnd)
                        selEnd = selStart
                    }
                }
                android.R.id.paste -> {
                    val clip = systemClipboard.orEmpty()
                    buf.replace(selStart, selEnd, clip)
                    selStart += clip.length
                    selEnd = selStart
                }
            }
            return true
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val s = text?.toString().orEmpty()
            buf.replace(selStart, selEnd, s)
            val pos = if (newCursorPosition > 0) {
                (selStart + s.length + newCursorPosition - 1).coerceIn(0, buf.length)
            } else {
                (selStart + newCursorPosition).coerceIn(0, buf.length)
            }
            selStart = pos
            selEnd = pos
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            val before = beforeLength.coerceAtMost(selStart)
            val after = afterLength.coerceAtMost(buf.length - selEnd)
            if (after > 0) buf.delete(selEnd, selEnd + after)
            if (before > 0) {
                buf.delete(selStart - before, selStart)
                selStart -= before
                selEnd -= before
            }
            return true
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence =
            buf.substring((selStart - n).coerceAtLeast(0), selStart)

        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence =
            buf.substring(selEnd, (selEnd + n).coerceAtMost(buf.length))

        override fun getSelectedText(flags: Int): CharSequence? =
            if (selStart == selEnd) null else buf.substring(selStart, selEnd)

        override fun setSelection(start: Int, end: Int): Boolean {
            selStart = minOf(start, end).coerceIn(0, buf.length)
            selEnd = maxOf(start, end).coerceIn(0, buf.length)
            return true
        }

        override fun beginBatchEdit() = true
        override fun endBatchEdit() = true
        override fun setComposingText(text: CharSequence?, newCursorPosition: Int) = false
        override fun finishComposingText() = true
        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) = false
        override fun setComposingRegion(start: Int, end: Int) = false
        override fun getCursorCapsMode(reqModes: Int) = 0
        override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
        override fun commitCompletion(text: CompletionInfo?) = false
        override fun commitCorrection(correctionInfo: CorrectionInfo?) = false
        override fun performEditorAction(editorAction: Int) = false
        override fun sendKeyEvent(event: KeyEvent?) = false
        override fun clearMetaKeyStates(states: Int) = false
        override fun reportFullscreenMode(enabled: Boolean) = false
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

    @Test
    fun contextMenuEditingActionsSelectCopyCutPasteUndoRedoAndSyncTelex() {
        val ic = MockEditingInputConnection()
        val cursor = Cursor()
        val telex = TelexInputController()
        var recallCleared = 0
        val ctrlKeys = mutableListOf<Pair<Int, Boolean>>()

        ic.seed("hello")
        cursor.reset(5, 5)
        telex.syncFromEditor(ic, cursor, enabled = true)
        assertEquals("hello", telex.engine.currentWord)

        // SelectAll selects everything, clears recall, and resets active Telex word.
        assertTrue(
            EditingActionHandler.perform(
                KeyAction.SelectAll, ic, cursor, telex,
                clearRecall = { recallCleared++ },
                readClipboard = { ic.systemClipboard },
                writeClipboard = { ic.systemClipboard = it },
                sendCtrlKey = { k, s -> ctrlKeys += k to s },
            ),
        )
        assertEquals(0, ic.selStart)
        assertEquals(5, ic.selEnd)
        assertEquals("", telex.engine.currentWord)
        assertEquals(1, recallCleared)

        // Copy copies selection; Cut replaces selection and empties text.
        EditingActionHandler.perform(
            KeyAction.Copy, ic, cursor, telex,
            clearRecall = { recallCleared++ },
            readClipboard = { ic.systemClipboard },
            writeClipboard = { ic.systemClipboard = it },
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        assertEquals("hello", ic.systemClipboard)

        EditingActionHandler.perform(
            KeyAction.Cut, ic, cursor, telex,
            clearRecall = { recallCleared++ },
            readClipboard = { ic.systemClipboard },
            writeClipboard = { ic.systemClipboard = it },
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        assertEquals("", ic.text)
        assertEquals("hello", ic.systemClipboard)

        // Paste pastes copied text via context menu; Undo & Redo hit context menu IDs.
        EditingActionHandler.perform(
            KeyAction.Paste, ic, cursor, telex,
            clearRecall = { recallCleared++ },
            readClipboard = { ic.systemClipboard },
            writeClipboard = { ic.systemClipboard = it },
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        assertEquals("hello", ic.text)

        EditingActionHandler.perform(
            KeyAction.Undo, ic, cursor, telex,
            clearRecall = { recallCleared++ },
            readClipboard = { ic.systemClipboard },
            writeClipboard = { ic.systemClipboard = it },
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        EditingActionHandler.perform(
            KeyAction.Redo, ic, cursor, telex,
            clearRecall = { recallCleared++ },
            readClipboard = { ic.systemClipboard },
            writeClipboard = { ic.systemClipboard = it },
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )

        assertEquals(
            listOf(
                android.R.id.selectAll,
                android.R.id.copy,
                android.R.id.cut,
                android.R.id.paste,
                android.R.id.undo,
                android.R.id.redo,
            ),
            ic.contextActionsPerformed,
        )
        assertTrue(ctrlKeys.isEmpty())
    }

    @Test
    fun fallsBackToCtrlKeysAndDirectClipboardWhenContextMenuReturnsFalse() {
        val ic = MockEditingInputConnection(supportedContextActions = emptySet())
        val cursor = Cursor()
        val telex = TelexInputController()
        var storedClip: String? = null
        val ctrlKeys = mutableListOf<Pair<Int, Boolean>>()

        ic.seed("abc", 0, 3)
        cursor.reset(0, 3)

        // Copy with active selection writes directly to clipboard fallback without needing Ctrl+C.
        EditingActionHandler.perform(
            KeyAction.Copy, ic, cursor, telex,
            clearRecall = {},
            readClipboard = { storedClip },
            writeClipboard = { storedClip = it },
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        assertEquals("abc", storedClip)
        assertTrue(ctrlKeys.isEmpty())

        // Copy without selection, SelectAll, Cut, Undo, Redo fall back to Ctrl+key combos.
        ic.seed("abc", 3, 3)
        cursor.reset(3, 3)
        for (action in listOf(KeyAction.Copy, KeyAction.SelectAll, KeyAction.Cut, KeyAction.Undo, KeyAction.Redo)) {
            EditingActionHandler.perform(
                action, ic, cursor, telex,
                clearRecall = {},
                readClipboard = { storedClip },
                writeClipboard = { storedClip = it },
                sendCtrlKey = { k, s -> ctrlKeys += k to s },
            )
        }
        assertEquals(
            listOf(
                KeyEvent.KEYCODE_C to false,
                KeyEvent.KEYCODE_A to false,
                KeyEvent.KEYCODE_X to false,
                KeyEvent.KEYCODE_Z to false,
                KeyEvent.KEYCODE_Z to true,
            ),
            ctrlKeys,
        )

        // Paste with available clipboard falls back to literal commitText.
        EditingActionHandler.perform(
            KeyAction.Paste, ic, cursor, telex,
            clearRecall = {},
            readClipboard = { " toans w" },
            writeClipboard = {},
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        assertEquals("abc toans w", ic.text)

        // Paste with empty clipboard falls back to Ctrl+V.
        EditingActionHandler.perform(
            KeyAction.Paste, ic, cursor, telex,
            clearRecall = {},
            readClipboard = { null },
            writeClipboard = {},
            sendCtrlKey = { k, s -> ctrlKeys += k to s },
        )
        assertEquals(KeyEvent.KEYCODE_V to false, ctrlKeys.last())
        assertFalse(EditingActionHandler.perform(KeyAction.Space, ic, cursor, telex, {}, { null }, {}, { _, _ -> }))
    }

    @Test
    fun clipboardPanelPasteCommitsLiterallyWithoutTelexAndResetsNextWord() {
        val ic = MockEditingInputConnection()
        val cursor = Cursor()
        cursor.reset(0, 0)
        val telex = TelexInputController()
        var recallCleared = 0

        // Simulate typing a partial Telex word "vie".
        for (ch in listOf("v", "i", "e")) {
            telex.commitTypedText(ic, cursor, ch, previewFrom = -1, enabled = true, sendBackspaceKey = {})
        }
        assertEquals("vie", ic.text)
        assertEquals("vie", telex.engine.currentWord)

        // Paste raw Telex-like string from clipboard panel: must stay literal and reset Telex state.
        EditingActionHandler.pastePlainText("tnam toans ", ic, cursor, telex) { recallCleared++ }
        assertEquals("vietnam toans ", ic.text)
        assertEquals(1, recallCleared)
        assertEquals("", telex.engine.currentWord)

        // Subsequent word transforms normally with Telex.
        for (ch in listOf("n", "u", "o", "c", "s", "w")) {
            telex.commitTypedText(ic, cursor, ch, previewFrom = -1, enabled = true, sendBackspaceKey = {})
        }
        assertEquals("vietnam toans nước", ic.text)
    }
}
