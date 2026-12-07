package dev.kronberger.hexboard

import android.view.inputmethod.InputConnection
import dev.kronberger.hexboard.core.Cursor
import dev.kronberger.hexboard.core.TelexEngine

/**
 * Coordinates [TelexEngine] with Android's [InputConnection] and Hexboard's [Cursor].
 *
 * Hydrates the trailing word directly from the editor before typing or after
 * cursor/deletion events so spacing, backspacing across spaces, and cursor
 * re-entry stay synchronized without corrupting surrounding text.
 */
class TelexInputController(val engine: TelexEngine = TelexEngine()) {

    /** Editor offset at the end of [engine]'s active word, or -1 if unsynced/empty. */
    private var syncedCursor = -1

    fun reset() {
        engine.reset()
        syncedCursor = -1
    }

    /**
     * Synchronize [engine] with the word immediately preceding the cursor in [ic].
     * Resets instead when [enabled] is false, there is a selection, or the cursor
     * sits inside an existing word (a word character follows the cursor).
     */
    fun syncFromEditor(ic: InputConnection, cursor: Cursor, enabled: Boolean) {
        if (!enabled || !cursor.known || cursor.start != cursor.end) {
            reset()
            return
        }
        val after = ic.getTextAfterCursor(1, 0)
        if (!after.isNullOrEmpty() && TelexEngine.isWordChar(after[0])) {
            reset()
            return
        }
        val before = ic.getTextBeforeCursor(CONTEXT_LOOKBACK, 0) ?: run {
            reset()
            return
        }
        val word = extractTrailingWord(before)
        if (word.isEmpty()) {
            reset()
        } else if (word != engine.currentWord || syncedCursor != cursor.start) {
            engine.hydrate(word)
            syncedCursor = cursor.start
        } else {
            engine.reevaluateBypass()
        }
    }

    /**
     * Process [text] through [engine] and apply the minimal differential edit to [ic],
     * clearing any active provisional preview cleanly before deleting committed characters.
     */
    fun commitTypedText(
        ic: InputConnection,
        cursor: Cursor,
        text: String,
        previewFrom: Int,
        enabled: Boolean,
        sendBackspaceKey: () -> Unit,
    ) {
        val hadPreview = previewFrom >= 0
        val selStart = if (cursor.known) minOf(cursor.start, cursor.end) else cursor.start
        val from = if (hadPreview) previewFrom else selStart
        if (!enabled) {
            reset()
            ic.commitText(text, 1)
            if (cursor.known) cursor.movedBySelf(from + text.length)
            return
        }
        if (cursor.known && cursor.start != cursor.end) {
            reset()
        }

        var availableBefore = Int.MAX_VALUE
        if (cursor.known && cursor.start == cursor.end) {
            val after = ic.getTextAfterCursor(1, 0)
            if (!after.isNullOrEmpty() && TelexEngine.isWordChar(after[0])) {
                reset()
                ic.commitText(text, 1)
                cursor.movedBySelf(from + text.length)
                return
            }
            val previewLen = if (hadPreview) (cursor.start - previewFrom).coerceAtLeast(0) else 0
            val fetchedBefore = ic.getTextBeforeCursor(CONTEXT_LOOKBACK + previewLen, 0)
            if (fetchedBefore != null) {
                val rawBefore = fetchedBefore.toString()
                val committedBefore =
                    if (previewLen > 0 && rawBefore.length >= previewLen) rawBefore.dropLast(previewLen) else rawBefore
                availableBefore = committedBefore.length
                val contextWord = extractTrailingWord(committedBefore)
                if (contextWord != engine.currentWord || syncedCursor != from) {
                    if (contextWord.isEmpty()) {
                        engine.reset()
                    } else {
                        engine.hydrate(contextWord)
                    }
                }
            }
        }

        val edit = engine.processText(text)
        val safeDelete = edit.deleteCount.coerceIn(0, availableBefore)
        if (safeDelete == 0) {
            ic.commitText(edit.insertText, 1)
        } else if (cursor.known) {
            ic.beginBatchEdit()
            if (hadPreview) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            ic.deleteSurroundingText(safeDelete, 0)
            if (edit.insertText.isNotEmpty()) ic.commitText(edit.insertText, 1)
            ic.endBatchEdit()
        } else {
            if (!ic.deleteSurroundingText(safeDelete, 0)) {
                repeat(safeDelete) { sendBackspaceKey() }
            }
            if (edit.insertText.isNotEmpty()) ic.commitText(edit.insertText, 1)
        }

        if (cursor.known) {
            val newCursor = (from - safeDelete).coerceAtLeast(0) + edit.insertText.length
            cursor.movedBySelf(newCursor)
            syncedCursor = if (engine.currentWord.isNotEmpty()) newCursor else -1
        } else {
            syncedCursor = -1
        }
    }

    /**
     * Keep [engine] synchronized after a single backspace, selection delete, or scrub delete.
     */
    fun onAfterDelete(ic: InputConnection, cursor: Cursor, deletedText: String?, enabled: Boolean) {
        if (!enabled) {
            reset()
            return
        }
        if (!cursor.known) {
            if (deletedText == null || deletedText.length == 1) {
                engine.handleBackspace()
            } else {
                reset()
            }
            syncedCursor = -1
            return
        }
        if (
            deletedText != null &&
            deletedText.length == 1 &&
            engine.currentWord.isNotEmpty() &&
            deletedText[0] == engine.currentWord.last() &&
            syncedCursor == cursor.start + 1
        ) {
            engine.handleBackspace()
            syncedCursor = if (engine.currentWord.isNotEmpty()) cursor.start else -1
            return
        }
        syncFromEditor(ic, cursor, enabled = true)
    }

    companion object {
        const val CONTEXT_LOOKBACK = 32

        /** Extract the contiguous Latin/Vietnamese word immediately preceding the cursor. */
        fun extractTrailingWord(before: CharSequence?): String {
            if (before.isNullOrEmpty()) return ""
            var start = before.length
            while (start > 0 && TelexEngine.isWordChar(before[start - 1])) {
                start--
            }
            return if (start == before.length) "" else before.subSequence(start, before.length).toString()
        }
    }
}
