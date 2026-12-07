package dev.kronberger.hexboard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditingShortcutsTest {

    @Test
    fun allSevenActionTokensParseCaseInsensitivelyAndMapToActions() {
        val expected = mapOf(
            "undo" to KeyAction.Undo,
            "REDO" to KeyAction.Redo,
            "Copy" to KeyAction.Copy,
            "paste" to KeyAction.Paste,
            "CUT" to KeyAction.Cut,
            "selectall" to KeyAction.SelectAll,
            "Clipboard" to KeyAction.Clipboard,
        )
        assertEquals(7, KeyActions.TOKENS.size)
        for ((token, action) in expected) {
            assertEquals(action, KeyActions.parse(token))
        }
        assertNull(KeyActions.parse("unknown"))
    }

    @Test
    fun actionTokensWorkOnHoldSwipesAndDirectFacesAndRoundTrip() {
        val custom = Presets.ENGLISH.text +
            "q hold=selectall up-left=clipboard\n" +
            "w up-right=undo down-left=redo\n" +
            "e down-right=cut\n"
        val parsed = Keymaps.parse(custom)
        val kb = Keyboard(parsed.letters, parsed.symbols)
        val q = parsed.letters.keys.single { it.face.label == "q" }
        val w = parsed.letters.keys.single { it.face.label == "w" }
        val e = parsed.letters.keys.single { it.face.label == "e" }

        assertEquals(KeyAction.SelectAll, kb.resolve(q, Gesture.Hold))
        assertEquals(KeyAction.Clipboard, kb.resolve(q, Gesture.Swipe(Direction.UP_LEFT)))
        assertEquals(KeyAction.Undo, kb.resolve(w, Gesture.Swipe(Direction.UP_RIGHT)))
        assertEquals(KeyAction.Redo, kb.resolve(w, Gesture.Swipe(Direction.DOWN_LEFT)))
        assertEquals(KeyAction.Cut, kb.resolve(e, Gesture.Swipe(Direction.DOWN_RIGHT)))

        val rewritten = Keymaps.parse(Keymaps.write(parsed))
        assertEquals(parsed.letters.keys, rewritten.letters.keys)
        assertEquals(parsed.symbols.keys, rewritten.symbols.keys)

        val faceLayout = Layout.parse(listOf("undo redo cut copy paste selectall clipboard"))
        assertEquals(
            listOf(
                KeyAction.Undo,
                KeyAction.Redo,
                KeyAction.Cut,
                KeyAction.Copy,
                KeyAction.Paste,
                KeyAction.SelectAll,
                KeyAction.Clipboard,
            ),
            faceLayout.keys.map { it.face.action },
        )
        assertEquals(listOf("↶", "↷", "Cut", "Copy", "Paste", "All", "Clip"), faceLayout.keys.map { kb.label(it.face) })
    }

    @Test
    fun editingActionsDoNotConsumeOneShotShiftAndEmitNoProvisionalPreview() {
        val layout = Layout.parse(
            listOf("a z o ⇧"),
            longPress = mapOf("a" to "selectall", "z" to "undo", "o" to "ö"),
        )
        val a = layout.keys[0]
        val z = layout.keys[1]
        val o = layout.keys[2]
        val shift = layout.keys[3]
        val kb = Keyboard(layout)

        kb.resolve(shift, Gesture.Tap)
        assertEquals(ShiftState.ONCE, kb.shift)

        // Never preview provisional tap text on action-shortcut keys (protects Undo/Redo stack).
        assertNull(kb.preview(z, Gesture.Tap))
        assertNull(kb.preview(z, Gesture.Hold))
        assertNull(kb.preview(z, Gesture.HoldUp))

        // Character long-presses still preview normally.
        assertEquals("O", kb.preview(o, Gesture.Tap))
        assertEquals("Ö", kb.preview(o, Gesture.Hold))

        // Performing undo keeps one-shot shift intact; performing HoldUp returns Undo without uppercasing.
        assertEquals(KeyAction.Undo, kb.resolve(z, Gesture.Hold))
        assertEquals(ShiftState.ONCE, kb.shift)
        assertEquals(KeyAction.Undo, kb.resolve(z, Gesture.HoldUp))
        assertEquals(ShiftState.ONCE, kb.shift)

        // Next character consumes the shift as expected.
        assertEquals(KeyAction.Text("A"), kb.resolve(a, Gesture.Tap))
        assertEquals(ShiftState.OFF, kb.shift)
    }

    @Test
    fun swipeUpAndHoldDoesNotTriggerHoldUpForActionLongPresses() {
        val layout = Layout.parse(
            listOf("z o"),
            longPress = mapOf("z" to "undo", "o" to "ö"),
        )
        val z = layout.keys[0]
        val o = layout.keys[1]
        val gain = DragGain(stepPx = 10f, slowPxPerS = 100f, fastPxPerS = 1100f, maxGain = 11f, smoothMs = 0f)
        val repeat = Ramp(startPerS = 10f, maxPerS = 110f, rampMs = 1000f)
        val edge = DragEdge(zonePx = 100f, startPerS = 10f, maxPerS = 110f, rampMs = 1000f)
        val t = Touches(50f, gain, flickMs = 0, flickPxPerS = 300f, edge = edge, holdMs = 300, repeat = repeat, holdUpMs = 200, previewMs = 120)

        // Swiping up on Z and resting past holdUpMs still finishes as a capital Z (Swipe UP), NOT HoldUp -> Undo.
        t.down(0, z, 0f, 0f, emptyMap(), timeMs = 0)
        assertEquals(emptyList<TouchEvent>(), t.move(0, 0f, -60f, timeMs = 50))
        assertEquals(emptyList<TouchEvent>(), t.tick(300))
        assertEquals(listOf(TouchEvent.Press(z, Gesture.Swipe(Direction.UP))), t.up(0, 0f, -60f, timeMs = 350))

        // Long-pressing Z directly still arms Hold -> Undo.
        t.down(1, z, 0f, 0f, emptyMap(), timeMs = 400)
        t.tick(550) // preview tick (Keyboard.preview returns null cleanly)
        val armedEvents = t.tick(720)
        assertTrue(armedEvents.contains(TouchEvent.Armed(z)))
        assertEquals(listOf(TouchEvent.Press(z, Gesture.Hold)), t.up(1, 0f, 0f, timeMs = 750))

        // Swipe up + rest on O (character longPress) still triggers HoldUp -> Ö as before.
        t.down(2, o, 0f, 0f, emptyMap(), timeMs = 800)
        t.move(2, 0f, -60f, timeMs = 850)
        assertEquals(listOf(TouchEvent.Armed(o), TouchEvent.Press(o, Gesture.HoldUp)), t.tick(1060))
    }

    @Test
    fun settingsHasEditingShortcutsToggleInSettingsAll() {
        assertEquals("editing_shortcuts", Settings.editingShortcuts.key)
        assertEquals("PC Editing Shortcuts (Hold A/Z/Y/X/C/V) & Clipboard", Settings.editingShortcuts.title)
        assertFalse(Settings.editingShortcuts.default)
        assertTrue(Settings.editingShortcuts in Settings.all)
    }

    @Test
    fun toggleAppliesDefaultShortcutsWhenEnabledAndRespectsOffState() {
        val enabled = Keymaps.load(null, editingShortcuts = true)
        val kbEnabled = Keyboard(enabled.letters, enabled.symbols)
        fun holdOn(label: String): KeyAction? {
            val key = enabled.letters.keys.single { it.face.label == label }
            return kbEnabled.resolve(key, Gesture.Hold)
        }
        assertEquals(KeyAction.SelectAll, holdOn("a"))
        assertEquals(KeyAction.Undo, holdOn("z"))
        assertEquals(KeyAction.Redo, holdOn("y"))
        assertEquals(KeyAction.Cut, holdOn("x"))
        assertEquals(KeyAction.Copy, holdOn("c"))
        assertEquals(KeyAction.Paste, holdOn("v"))
        assertEquals(KeyAction.Clipboard, holdOn("b"))
        // Remaining German umlauts and punctuation swipes stay intact.
        assertEquals(KeyAction.Text("ö"), holdOn("o"))
        assertEquals(KeyAction.Text("ü"), holdOn("u"))
        assertEquals(KeyAction.Text("ß"), holdOn("s"))

        val disabled = Keymaps.load(null, editingShortcuts = false)
        val kbDisabled = Keyboard(disabled.letters, disabled.symbols)
        assertEquals(KeyAction.Text("ä"), kbDisabled.resolve(disabled.letters.keys.single { it.face.label == "a" }, Gesture.Hold))
        assertEquals(KeyAction.Text("z"), kbDisabled.resolve(disabled.letters.keys.single { it.face.label == "z" }, Gesture.Hold))
        assertEquals(KeyAction.Text("c"), kbDisabled.resolve(disabled.letters.keys.single { it.face.label == "c" }, Gesture.Hold))
    }

    @Test
    fun explicitUserKeysRulesTakePriorityOverToggleDefaults() {
        val custom = Presets.ENGLISH.text +
            "a hold=ä\n" +
            "z hold=⚡ up-left=ź\n" +
            "c hold=ç\n" +
            "v up-left=clipboard\n"
        val loaded = Keymaps.load(custom, editingShortcuts = true)
        val kb = Keyboard(loaded.letters, loaded.symbols)
        fun key(label: String) = loaded.letters.keys.single { it.face.label == label }

        // Explicit user hold= rules win.
        assertEquals(KeyAction.Text("ä"), kb.resolve(key("a"), Gesture.Hold))
        assertEquals(KeyAction.Text("⚡"), kb.resolve(key("z"), Gesture.Hold))
        assertEquals(KeyAction.Text("ź"), kb.resolve(key("z"), Gesture.Swipe(Direction.UP_LEFT)))
        assertEquals(KeyAction.Text("ç"), kb.resolve(key("c"), Gesture.Hold))

        // Explicit swipe rule on `v` works AND unspecified `v hold=` still receives default Paste.
        assertEquals(KeyAction.Clipboard, kb.resolve(key("v"), Gesture.Swipe(Direction.UP_LEFT)))
        assertEquals(KeyAction.Paste, kb.resolve(key("v"), Gesture.Hold))

        // Unspecified keys still receive toggle defaults.
        assertEquals(KeyAction.Redo, kb.resolve(key("y"), Gesture.Hold))
        assertEquals(KeyAction.Cut, kb.resolve(key("x"), Gesture.Hold))
        assertEquals(KeyAction.Clipboard, kb.resolve(key("b"), Gesture.Hold))
    }

    @Test
    fun keymapHeaderCommentsAndPresetExamplesDocumentAllActionTokens() {
        for (token in KeyActions.TOKENS) {
            assertTrue("Presets.HELP missing '$token'", token in Presets.HELP)
        }
        val written = Keymaps.write(Keymaps.default)
        for (text in listOf(Presets.DEFAULT.text, Presets.GERMAN.text, Presets.ENGLISH.text, written)) {
            assertTrue("Missing # z hold=undo example", "# z hold=undo" in text)
            assertTrue("Missing # a hold=selectall example", "# a hold=selectall" in text)
            assertTrue("Missing # b hold=clipboard example", "# b hold=clipboard" in text)
        }

        // Uncommenting examples in DEFAULT parses cleanly and overrides a hold=ä.
        val uncommented = Presets.DEFAULT.text
            .replace("# a hold=selectall", "a hold=selectall")
            .replace("# z hold=undo", "z hold=undo")
            .replace("# b hold=clipboard", "b hold=clipboard")
        val parsed = Keymaps.parse(uncommented)
        assertEquals("selectall", parsed.letters.keys.single { it.face.label == "a" }.longPress)
        assertEquals("undo", parsed.letters.keys.single { it.face.label == "z" }.longPress)
        assertEquals("clipboard", parsed.letters.keys.single { it.face.label == "b" }.longPress)
    }
}
