package dev.kronberger.hexboard

import android.os.Build
import android.view.inputmethod.InputConnection
import dev.kronberger.hexboard.core.Cursor
import dev.kronberger.hexboard.core.TelexEngine

internal data class SurroundingContext(val before: CharSequence, val after: CharSequence)

private fun defaultReadSurrounding(
    ic: InputConnection,
    beforeLength: Int,
    afterLength: Int,
): SurroundingContext? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ic.getSurroundingText(beforeLength, afterLength, 0)?.let { st ->
            TelexInputController.sliceSurrounding(st.text, st.selectionStart, st.selectionEnd)?.let { return it }
        }
    }
    val after = ic.getTextAfterCursor(afterLength, 0)
    if (!after.isNullOrEmpty() && TelexEngine.isWordChar(after[0])) {
        return SurroundingContext(before = "", after = after)
    }
    val before = ic.getTextBeforeCursor(beforeLength, 0) ?: return null
    return SurroundingContext(before = before, after = after ?: "")
}

/**
 * Coordinates [TelexEngine] with Android's [InputConnection] and Hexboard's [Cursor].
 *
 * Hydrates the trailing word directly from the editor before typing or after
 * cursor/deletion events so spacing, backspacing across spaces, and cursor
 * re-entry stay synchronized without corrupting surrounding text.
 */
class TelexInputController internal constructor(
    val engine: TelexEngine,
    private val readSurrounding: (InputConnection, Int, Int) -> SurroundingContext?,
) {
    constructor(engine: TelexEngine = TelexEngine()) : this(engine, ::defaultReadSurrounding)

    /** Editor offset where [engine] (or [syncedAfterIsWord]) was last synchronized, or -1 if unsynced. */
    private var syncedCursor = -1

    /** Whether a word character immediately follows [syncedCursor] (mid-word cursor position). */
    private var syncedAfterIsWord = false

    fun reset() {
        engine.reset()
        syncedCursor = -1
        syncedAfterIsWord = false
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
        val ctx = readSurrounding(ic, CONTEXT_LOOKBACK, 1) ?: run {
            reset()
            return
        }
        if (ctx.after.isNotEmpty() && TelexEngine.isWordChar(ctx.after[0])) {
            engine.reset()
            syncedCursor = cursor.start
            syncedAfterIsWord = true
            return
        }
        syncedAfterIsWord = false
        val word = extractTrailingWord(ctx.before)
        if (word.isEmpty()) {
            engine.reset()
            syncedCursor = cursor.start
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
        val hadSelection = cursor.known && cursor.start != cursor.end
        if (hadSelection) {
            reset()
        }

        var availableBefore = Int.MAX_VALUE
        var contextSynced = true
        if (cursor.known && !hadSelection) {
            if (syncedCursor == from) {
                if (syncedAfterIsWord) {
                    engine.reset()
                    ic.commitText(text, 1)
                    val newCursor = from + text.length
                    cursor.movedBySelf(newCursor)
                    syncedCursor = newCursor
                    return
                }
                availableBefore = from.coerceAtLeast(0)
            } else {
                val previewLen = if (hadPreview) (cursor.start - previewFrom).coerceAtLeast(0) else 0
                val ctx = readSurrounding(ic, CONTEXT_LOOKBACK + previewLen, 1)
                if (ctx != null) {
                    if (ctx.after.isNotEmpty() && TelexEngine.isWordChar(ctx.after[0])) {
                        engine.reset()
                        ic.commitText(text, 1)
                        val newCursor = from + text.length
                        cursor.movedBySelf(newCursor)
                        syncedCursor = newCursor
                        syncedAfterIsWord = true
                        return
                    }
                    syncedAfterIsWord = false
                    val rawBefore = ctx.before.toString()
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
                } else {
                    syncedAfterIsWord = false
                    contextSynced = false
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
            if (hadSelection || !contextSynced) {
                syncedCursor = -1
                syncedAfterIsWord = false
            } else {
                syncedCursor = newCursor
            }
        } else {
            syncedCursor = -1
            syncedAfterIsWord = false
        }
    }

    /**
     * Delete [deletedText] immediately before the cursor, combining any Telex tone
     * repositioning into a single editor batch edit and lazily resetting sync state
     * on non-fast-path deletions.
     */
    fun deleteBeforeCursor(
        ic: InputConnection,
        cursor: Cursor,
        deletedText: String,
        enabled: Boolean,
    ) {
        val length = deletedText.length
        if (length <= 0) return
        val from = cursor.start
        val targetAfterDelete = (from - length).coerceAtLeast(0)
        if (
            enabled &&
            cursor.known &&
            cursor.start == cursor.end &&
            !syncedAfterIsWord &&
            length == 1 &&
            engine.currentWord.isNotEmpty() &&
            deletedText[0] == engine.currentWord.last() &&
            syncedCursor == from
        ) {
            val edit = engine.handleBackspaceWithEdit()
            if (edit != null && (edit.deleteCount > 0 || edit.insertText.isNotEmpty())) {
                val safeEditDelete = edit.deleteCount.coerceIn(0, targetAfterDelete)
                ic.beginBatchEdit()
                ic.deleteSurroundingText(length + safeEditDelete, 0)
                if (edit.insertText.isNotEmpty()) ic.commitText(edit.insertText, 1)
                ic.endBatchEdit()
                val newCursor = (targetAfterDelete - safeEditDelete).coerceAtLeast(0) + edit.insertText.length
                cursor.movedBySelf(newCursor)
                syncedCursor = if (engine.currentWord.isNotEmpty()) newCursor else -1
                return
            }
            ic.deleteSurroundingText(length, 0)
            cursor.movedBySelf(targetAfterDelete)
            syncedCursor = if (engine.currentWord.isNotEmpty()) targetAfterDelete else -1
            return
        }
        ic.deleteSurroundingText(length, 0)
        if (cursor.known) cursor.movedBySelf(targetAfterDelete)
        if (!enabled) {
            reset()
        } else if (!cursor.known) {
            if (length == 1) engine.handleBackspace() else reset()
            syncedCursor = -1
            syncedAfterIsWord = false
        } else {
            reset()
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
            syncedAfterIsWord = false
            return
        }
        if (
            !syncedAfterIsWord &&
            deletedText != null &&
            deletedText.length == 1 &&
            engine.currentWord.isNotEmpty() &&
            deletedText[0] == engine.currentWord.last() &&
            syncedCursor == cursor.start + 1
        ) {
            val edit = engine.handleBackspaceWithEdit()
            if (edit != null && (edit.deleteCount > 0 || edit.insertText.isNotEmpty())) {
                val safeDelete = edit.deleteCount.coerceIn(0, cursor.start)
                ic.beginBatchEdit()
                if (safeDelete > 0) ic.deleteSurroundingText(safeDelete, 0)
                if (edit.insertText.isNotEmpty()) ic.commitText(edit.insertText, 1)
                ic.endBatchEdit()
                val newCursor = (cursor.start - safeDelete).coerceAtLeast(0) + edit.insertText.length
                cursor.movedBySelf(newCursor)
            }
            syncedCursor = if (engine.currentWord.isNotEmpty()) cursor.start else -1
            return
        }
        reset()
    }

    companion object {
        const val CONTEXT_LOOKBACK = 32

        internal fun sliceSurrounding(
            text: CharSequence,
            selectionStart: Int,
            selectionEnd: Int,
        ): SurroundingContext? {
            if (selectionStart !in 0..text.length || selectionEnd !in 0..text.length) return null
            val start = minOf(selectionStart, selectionEnd)
            val end = maxOf(selectionStart, selectionEnd)
            return SurroundingContext(
                before = text.subSequence(0, start),
                after = text.subSequence(end, text.length),
            )
        }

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
