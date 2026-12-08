package dev.kronberger.hexboard

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import dev.kronberger.hexboard.core.Cursor
import dev.kronberger.hexboard.core.KeyAction

/**
 * Executes PC editing actions (`selectall`, `undo`, `redo`, `cut`, `copy`, `paste`)
 * against Android's [InputConnection] via `performContextMenuAction`. `Ctrl+<key>`
 * and direct-clipboard fallbacks run only when the editor returns `false`
 * (typically [android.view.inputmethod.BaseInputConnection] editors like terminals;
 * standard `TextView` connections return `true` for all context-menu IDs).
 */
object EditingActionHandler {

    fun perform(
        action: KeyAction,
        ic: InputConnection,
        cursor: Cursor,
        telex: TelexInputController,
        clearRecall: () -> Unit,
        readClipboard: () -> String?,
        writeClipboard: (String) -> Unit,
        sendCtrlKey: (keyCode: Int, shift: Boolean) -> Unit,
    ): Boolean {
        clearRecall()
        if (action != KeyAction.Copy) {
            telex.reset()
        }
        return when (action) {
            KeyAction.SelectAll -> {
                ic.performContextMenuAction(android.R.id.selectAll) ||
                    run {
                        sendCtrlKey(KeyEvent.KEYCODE_A, false)
                        true
                    }
            }
            KeyAction.Copy -> {
                val selected = ic.getSelectedText(0)?.toString()
                if (!ic.performContextMenuAction(android.R.id.copy)) {
                    if (!selected.isNullOrEmpty()) {
                        writeClipboard(selected)
                    } else {
                        sendCtrlKey(KeyEvent.KEYCODE_C, false)
                    }
                }
                true
            }
            KeyAction.Cut -> {
                if (!ic.performContextMenuAction(android.R.id.cut)) {
                    sendCtrlKey(KeyEvent.KEYCODE_X, false)
                }
                true
            }
            KeyAction.Paste -> {
                if (!ic.performContextMenuAction(android.R.id.paste)) {
                    val clip = readClipboard()
                    if (!clip.isNullOrEmpty()) {
                        pastePlainText(clip, ic, cursor, telex, clearRecall)
                    } else {
                        sendCtrlKey(KeyEvent.KEYCODE_V, false)
                    }
                }
                true
            }
            KeyAction.Undo -> {
                if (!ic.performContextMenuAction(android.R.id.undo)) {
                    sendCtrlKey(KeyEvent.KEYCODE_Z, false)
                }
                true
            }
            KeyAction.Redo -> {
                if (!ic.performContextMenuAction(android.R.id.redo)) {
                    sendCtrlKey(KeyEvent.KEYCODE_Z, true)
                }
                true
            }
            else -> false
        }
    }

    /** Commit clipboard text literally without Telex vowel/tone transforms. */
    fun pastePlainText(
        text: String,
        ic: InputConnection,
        cursor: Cursor,
        telex: TelexInputController,
        clearRecall: () -> Unit,
    ) {
        if (text.isEmpty()) return
        clearRecall()
        telex.reset()
        val insertAt = if (cursor.known) minOf(cursor.start, cursor.end) else -1
        ic.commitText(text, 1)
        if (cursor.known && insertAt >= 0) {
            cursor.movedBySelf(insertAt + text.length)
        }
    }
}
