package dev.kronberger.hexboard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class KeymapTest {

    private val default = Presets.DEFAULT.text

    private fun error(text: String): KeymapError =
        try {
            Keymaps.parse(text)
            fail("parsed")
            throw AssertionError()
        } catch (e: KeymapError) {
            e
        }

    private fun lineOf(text: String, needle: String) = text.lines().indexOfFirst { it.trim() == needle } + 1

    @Test
    fun defaultPresetIsTheBuiltInLayoutKeyForKey() {
        val parsed = Keymaps.parse(default)
        assertEquals(Golden.english.keys, parsed.letters.keys)
        assertEquals(Golden.symbols.keys, parsed.symbols.keys)
    }

    @Test
    fun writtenKeymapsReadBackToTheSameKeys() {
        for (preset in Presets.all) {
            val k = Keymaps.parse(preset.text)
            val again = Keymaps.parse(Keymaps.write(k))
            assertEquals(preset.name, k.letters.keys, again.letters.keys)
            assertEquals(preset.name, k.symbols.keys, again.symbols.keys)
        }
    }

    @Test
    fun addOnsGoToEveryKeyWithThatTextAndSurviveWriting() {
        val k = Keymaps.parse(default).withAddOns(",/.:fixed", "…", mapOf(Direction.UP_LEFT to "«"))
        for (layout in listOf(k.letters, k.symbols)) {
            val key = layout.keys.single { Keymaps.token(it) == ",/.:fixed" }
            assertEquals("…", key.longPress)
            assertEquals(mapOf(Direction.UP_LEFT to "«"), key.alternates)
        }
        assertEquals(k.letters.keys, Keymaps.parse(Keymaps.write(k)).letters.keys)
    }

    @Test
    fun swappingTradesTwoKeysAndKeepsTheEdgesBare() {
        val shift = Axial.fromRowCol(2, 0)
        val q = Axial.fromRowCol(1, 0)
        val k = Keymaps.parse(default).swapped(symbols = false, shift, q)
        assertEquals("q", k.letters[shift]?.face?.label)
        assertTrue(k.letters[shift]!!.bare)
        assertEquals(KeyAction.Shift, k.letters[q]?.face?.action)
        assertEquals(false, k.letters[q]!!.bare)
        // The symbols layer is untouched, and the result still writes and parses.
        assertEquals(Keymaps.parse(default).symbols.keys, k.symbols.keys)
        assertEquals(k.letters.keys, Keymaps.parse(Keymaps.write(k)).letters.keys)
    }

    @Test
    fun aRowStartingWithTheHashKeyStillWritesAndParses() {
        val dollar = Axial.fromRowCol(1, 0)
        val hash = Axial.fromRowCol(4, 4)
        val k = Keymaps.parse(default).swapped(symbols = true, dollar, hash)
        assertEquals("#", k.symbols[dollar]?.face?.label)
        assertEquals(k.symbols.keys, Keymaps.parse(Keymaps.write(k)).symbols.keys)
    }

    @Test
    fun theHashKeyIsWrittenAsAWordSinceHashStartsAComment() {
        val k = Keymaps.parse(default).withAddOns("#", "№", emptyMap())
        val text = Keymaps.write(k)
        assertTrue(text.lines().contains("hash hold=№"))
        assertEquals("№", Keymaps.parse(text).symbols.keys.single { it.face.label == "#" }.longPress)
    }

    @Test
    fun loadFallsBackToTheDefaultAndIsDefaultLooksAtKeysOnly() {
        assertTrue(Keymaps.isDefault(Keymaps.load(null)))
        assertTrue(Keymaps.isDefault(Keymaps.load("[letters]\nbroken")))
        assertTrue(Keymaps.isDefault(Keymaps.parse(Keymaps.write(Keymaps.default))))
        assertEquals(false, Keymaps.isDefault(Keymaps.parse(Presets.GERMAN.text)))
    }

    @Test
    fun everyPresetParsesInTheSameShape() {
        val cells = Layouts.letters.cells
        for (preset in Presets.all) {
            val k = Keymaps.parse(preset.text)
            assertEquals(preset.name, cells, k.letters.cells)
            assertEquals(preset.name, cells, k.symbols.cells)
        }
    }

    @Test
    fun germanSwapsYAndZ() {
        val letters = Keymaps.parse(Presets.GERMAN.text).letters
        fun at(row: Int, col: Int) = letters[Axial.fromRowCol(row, col)]?.face?.label
        assertEquals("z", at(0, 4))
        assertEquals("y", at(3, 0))
    }

    @Test
    fun wordsStandForKeysThisKeyboardCannotType() {
        val words = default
            .replace("⇧ ,/.:fixed ␣:move f h ␣ !/?:fixed ⌫", "shift ,/.:fixed space:move f h space !/?:fixed del")
            .replace("· x c v b 😊/123 ⏎:select", "empty x c v b emoji/sym enter:select")
        assertEquals(Keymaps.parse(default).letters.keys, Keymaps.parse(words).letters.keys)
    }

    @Test
    fun keysLinesMatchTheWholeTokenFirst() {
        val text = default + "space hold=x\nspace:move hold=y\n"
        val spaces = Keymaps.parse(text).letters.keys.filter { it.face.action == KeyAction.Space }.sortedBy { it.pos.q }
        assertEquals(listOf("y", "x"), spaces.map { it.longPress })
    }

    @Test
    fun keysLinesAddDiagonalsToLettersAndKeepTheirDrag() {
        val e = Keymaps.parse(default + "e up-left=é down-left=è\n").letters.keys.single { it.face.label == "e" }
        assertEquals(mapOf(Direction.UP_LEFT to "é", Direction.DOWN_LEFT to "è"), e.alternates)
        assertEquals(Sideways.EDIT, e.sideways)
    }

    @Test
    fun rowsMustKeepTheirLength() {
        val bad = default.replace("q a r g u l p", "q a r g u l")
        val e = error(bad)
        assertEquals(lineOf(bad, "q a r g u l"), e.line)
        assertTrue(e.reason, "needs 7" in e.reason)
    }

    @Test
    fun emptyCellsStayPut() {
        assertTrue(error(default.replace("· w e t y i o", "v w e t y i o")).reason.contains("stays empty"))
        assertTrue(error(default.replace("q a r g u l p", "q a · g u l p")).reason.contains("cannot be empty"))
    }

    @Test
    fun aLayerNeedsItsFunctionKeys() {
        val noDelete = default.replace("⇧ ,/.:fixed ␣:move f h ␣ !/?:fixed ⌫", "⇧ ,/.:fixed ␣:move f h ␣ !/?:fixed x")
        assertTrue(error(noDelete).reason.contains("no ⌫"))
        val noWayBack = default.replace("· & % @ # 😊/ABC ⏎:select", "· & % @ # 😊 ⏎:select")
        assertTrue(error(noWayBack).reason.contains("no abc"))
    }

    @Test
    fun keysLinesAreChecked() {
        assertTrue(error(default + "ü hold=x\n").reason.contains("no key ü"))
        assertTrue(error(default + "a sideways=x\n").reason.contains("unknown sideways="))
        assertTrue(error(default + "del hold=x\n").reason.contains("acts rather than types"))
        assertTrue(error(default + "enter:select hold=x\n").reason.contains("acts rather than types"))
        assertTrue(error(default + "emoji/sym hold=x\n").reason.contains("acts rather than types"))
        assertTrue(error(default + ",/. up=x\n").reason.contains("split"))
        assertTrue(error(default + "a hold\n").reason.contains("name=text"))
        val line = (default + "q nope\n").lines().size - 1
        assertEquals(line, error(default + "q nope\n").line)
    }

    @Test
    fun sectionsAreChecked() {
        assertTrue(error(default.replace("[symbols]", "[symbol]")).reason.contains("unknown section"))
        assertTrue(error(default.substringBefore("\n[symbols]")).reason.contains("no [symbols]"))
        assertNull(Keymaps.parse(default.replace("[keys]", "[keys]\n# nothing new")).letters.keys.single { it.face.label == "w" }.longPress)
    }

    @Test
    fun qwertyBottomSpacePresetParsesAllKeysAndToggleReplacesDefault() {
        assertEquals("qwerty_keymap", Settings.qwertyKeymap.key)
        assertEquals(false, Settings.qwertyKeymap.default)
        assertTrue(Settings.qwertyKeymap in Settings.all)
        assertTrue(Presets.QWERTY_BOTTOM_SPACE in Presets.all)

        val parsed = Keymaps.parse(Presets.QWERTY_BOTTOM_SPACE.text)
        val letterTexts = parsed.letters.keys
            .mapNotNull { (it.face.action as? KeyAction.Text)?.text }
            .filter { it.length == 1 && it[0] in 'a'..'z' }
            .sorted()
        assertEquals(('a'..'z').map { it.toString() }, letterTexts)

        // Check row 0..3 QWERTY letter layout and row 4 bottom space/punct layout.
        assertEquals("q", parsed.letters[Axial.fromRowCol(0, 1)]?.face?.label)
        assertEquals("a", parsed.letters[Axial.fromRowCol(1, 0)]?.face?.label)
        assertEquals("d", parsed.letters[Axial.fromRowCol(2, 1)]?.face?.label)
        assertEquals("z", parsed.letters[Axial.fromRowCol(3, 0)]?.face?.label)
        val leftSpace = parsed.letters[Axial.fromRowCol(4, 3)]!!
        val rightSpace = parsed.letters[Axial.fromRowCol(4, 4)]!!
        assertEquals(KeyAction.Space, leftSpace.face.action)
        assertEquals(Sideways.MOVE, leftSpace.sideways)
        assertEquals(KeyAction.Space, rightSpace.face.action)
        assertEquals(Sideways.EDIT, rightSpace.sideways)
        assertEquals(Sideways.SELECT, parsed.letters[Axial.fromRowCol(4, 6)]?.sideways)

        // Check symbols layer digits 0..9, €/$ -> ₫, |// -> \, "/', :/;, #.
        val digits = parsed.symbols.keys
            .mapNotNull { (it.face.action as? KeyAction.Text)?.text }
            .filter { it.length == 1 && it[0].isDigit() }
            .sorted()
        assertEquals(('0'..'9').map { it.toString() }, digits)
        assertEquals("#", parsed.symbols[Axial.fromRowCol(0, 6)]?.face?.label)
        val euroDollar = parsed.symbols[Axial.fromRowCol(1, 0)]!!
        assertEquals("€", euroDollar.face.label)
        assertEquals("$", euroDollar.lower?.label)
        assertEquals(null, euroDollar.sideways)
        assertEquals("₫", euroDollar.alternates[Direction.DOWN_RIGHT])
        assertEquals("\\", parsed.symbols[Axial.fromRowCol(3, 4)]?.alternates[Direction.DOWN_RIGHT])
        assertEquals("\"", parsed.symbols[Axial.fromRowCol(3, 5)]?.face?.label)
        assertEquals("'", parsed.symbols[Axial.fromRowCol(3, 5)]?.lower?.label)
        assertEquals(":", parsed.symbols[Axial.fromRowCol(3, 6)]?.face?.label)
        assertEquals(";", parsed.symbols[Axial.fromRowCol(3, 6)]?.lower?.label)

        // Round-trip via write -> parse preserves exact keys.
        val rewritten = Keymaps.parse(Keymaps.write(parsed))
        assertEquals(parsed.letters.keys, rewritten.letters.keys)
        assertEquals(parsed.symbols.keys, rewritten.symbols.keys)

        // Toggle ON vs OFF replaces default keymap and works cleanly with PC editing shortcuts.
        val qwertyNoShortcuts = Keymaps.load(null, editingShortcuts = false, qwertyDefault = true)
        assertEquals(parsed.letters.keys, qwertyNoShortcuts.letters.keys)
        assertEquals(parsed.symbols.keys, qwertyNoShortcuts.symbols.keys)
        assertTrue(Keymaps.isDefault(qwertyNoShortcuts, qwertyDefault = true))
        assertEquals(false, Keymaps.isDefault(qwertyNoShortcuts, qwertyDefault = false))

        val qwertyWithShortcuts = Keymaps.load(null, editingShortcuts = true, qwertyDefault = true)
        assertEquals("q", qwertyWithShortcuts.letters[Axial.fromRowCol(0, 1)]?.face?.label)
        assertEquals("selectall", qwertyWithShortcuts.letters.keys.single { it.face.label == "a" }.longPress)
        assertEquals("undo", qwertyWithShortcuts.letters.keys.single { it.face.label == "z" }.longPress)
        assertEquals("redo", qwertyWithShortcuts.letters.keys.single { it.face.label == "y" }.longPress)
        assertEquals("cut", qwertyWithShortcuts.letters.keys.single { it.face.label == "x" }.longPress)
        assertEquals("copy", qwertyWithShortcuts.letters.keys.single { it.face.label == "c" }.longPress)
        assertEquals("paste", qwertyWithShortcuts.letters.keys.single { it.face.label == "v" }.longPress)
        assertEquals("clipboard", qwertyWithShortcuts.letters.keys.single { it.face.label == "b" }.longPress)

        // Explicit custom keymap still overrides qwertyDefault.
        val customLoaded = Keymaps.load(Presets.GERMAN.text, editingShortcuts = true, qwertyDefault = true)
        assertEquals("z", customLoaded.letters[Axial.fromRowCol(0, 4)]?.face?.label)
    }

    @Test
    fun extraMathPresetParsesAllKeysAndToggleReplacesDefault() {
        assertEquals("extra_math_keymap", Settings.extraMathKeymap.key)
        assertEquals("ExtraMath Layout", Settings.extraMathKeymap.title)
        assertEquals(false, Settings.extraMathKeymap.default)
        assertTrue(Settings.extraMathKeymap in Settings.all)
        assertTrue(Presets.EXTRA_MATH in Presets.all)

        val parsed = Keymaps.parse(Presets.EXTRA_MATH.text)
        val letterTexts = parsed.letters.keys
            .mapNotNull { (it.face.action as? KeyAction.Text)?.text }
            .filter { it.length == 1 && it[0] in 'a'..'z' }
            .sorted()
        assertEquals(('a'..'z').map { it.toString() }, letterTexts)

        // Check punctuation and bracket math bindings.
        val colonSlash = parsed.symbols[Axial.fromRowCol(3, 6)]!!
        assertEquals(":", colonSlash.face.label)
        assertEquals(";", colonSlash.lower?.label)
        assertEquals("∴", colonSlash.longPress)
        assertEquals("∵", colonSlash.alternates[Direction.UP_LEFT])
        assertEquals("∈", colonSlash.alternates[Direction.DOWN_LEFT])
        assertEquals("∉", colonSlash.alternates[Direction.DOWN_RIGHT])

        val cmp = parsed.symbols[Axial.fromRowCol(3, 0)]!!
        assertEquals("≥", cmp.alternates[Direction.UP_LEFT])
        assertEquals("»", cmp.alternates[Direction.UP_RIGHT])
        assertEquals("≤", cmp.alternates[Direction.DOWN_LEFT])
        assertEquals("«", cmp.alternates[Direction.DOWN_RIGHT])

        val lBracket = parsed.symbols[Axial.fromRowCol(1, 5)]!!
        assertEquals("⌊", lBracket.alternates[Direction.UP_LEFT])
        assertEquals("⟨", lBracket.alternates[Direction.DOWN_LEFT])
        assertEquals("{", lBracket.alternates[Direction.DOWN_RIGHT])

        val rBracket = parsed.symbols[Axial.fromRowCol(1, 6)]!!
        assertEquals("⌋", rBracket.alternates[Direction.UP_LEFT])
        assertEquals("⟩", rBracket.alternates[Direction.DOWN_LEFT])
        assertEquals("}", rBracket.alternates[Direction.DOWN_RIGHT])

        val pipeSlash = parsed.symbols[Axial.fromRowCol(3, 4)]!!
        assertEquals("÷", pipeSlash.longPress)
        assertEquals("√", pipeSlash.alternates[Direction.UP_LEFT])
        assertEquals("∛", pipeSlash.alternates[Direction.DOWN_LEFT])
        assertEquals("\\", pipeSlash.alternates[Direction.DOWN_RIGHT])

        // Check arithmetic & operators (preserving exact Unicode minus, middle dot, etc.).
        val plus = parsed.symbols.keys.single { it.face.label == "+" }
        assertEquals("±", plus.longPress)
        assertEquals("∓", plus.alternates[Direction.UP_LEFT])
        assertEquals("⊕", plus.alternates[Direction.DOWN_LEFT])
        assertEquals("∑", plus.alternates[Direction.DOWN_RIGHT])

        val minus = parsed.symbols.keys.single { it.face.label == "_" && it.lower?.label == "-" }
        assertEquals("\u2212", minus.longPress)
        assertEquals("↔", minus.alternates[Direction.UP_LEFT])
        assertEquals("←", minus.alternates[Direction.DOWN_LEFT])
        assertEquals("→", minus.alternates[Direction.DOWN_RIGHT])

        val mul = parsed.symbols.keys.single { it.face.label == "`" && it.lower?.label == "*" }
        assertEquals("×", mul.longPress)
        assertEquals("\u00B7", mul.alternates[Direction.UP_LEFT])
        assertEquals("⊗", mul.alternates[Direction.DOWN_LEFT])
        assertEquals("∏", mul.alternates[Direction.DOWN_RIGHT])

        val eq = parsed.symbols.keys.single { it.face.label == "=" }
        assertEquals("≠", eq.longPress)
        assertEquals("≈", eq.alternates[Direction.UP_LEFT])
        assertEquals("≡", eq.alternates[Direction.DOWN_LEFT])
        assertEquals("⇒", eq.alternates[Direction.DOWN_RIGHT])

        val tilde = parsed.symbols.keys.single { it.face.label == "~" && it.lower?.label == "^" }
        assertEquals("≃", tilde.longPress)
        assertEquals("\u223C", tilde.alternates[Direction.UP_LEFT])
        assertEquals("≅", tilde.alternates[Direction.DOWN_LEFT])
        assertEquals("¬", tilde.alternates[Direction.DOWN_RIGHT])

        val pct = parsed.symbols.keys.single { it.face.label == "%" }
        assertEquals("‰", pct.longPress)
        assertEquals("‱", pct.alternates[Direction.UP_LEFT])
        assertEquals("°", pct.alternates[Direction.DOWN_LEFT])
        assertEquals("∠", pct.alternates[Direction.DOWN_RIGHT])

        // Check logic, sets, calculus & Greek constants.
        val amp = parsed.symbols.keys.single { it.face.label == "&" }
        assertEquals("∧", amp.longPress)
        assertEquals("∨", amp.alternates[Direction.UP_LEFT])
        assertEquals("∩", amp.alternates[Direction.DOWN_LEFT])
        assertEquals("∪", amp.alternates[Direction.DOWN_RIGHT])

        val hash = parsed.symbols.keys.single { it.face.label == "#" }
        assertEquals("∫", hash.longPress)
        assertEquals("∂", hash.alternates[Direction.UP_LEFT])
        assertEquals("∇", hash.alternates[Direction.DOWN_LEFT])
        assertEquals("\u2206", hash.alternates[Direction.DOWN_RIGHT])

        val at = parsed.symbols.keys.single { it.face.label == "@" }
        assertEquals("π", at.longPress)
        assertEquals("θ", at.alternates[Direction.UP_LEFT])
        assertEquals("λ", at.alternates[Direction.DOWN_LEFT])
        assertEquals("μ", at.alternates[Direction.DOWN_RIGHT])

        // Check digits 0..9 superscripts, subscripts, and extras.
        val superscripts = "⁰¹²³⁴⁵⁶⁷⁸⁹"
        val subscripts = "₀₁₂₃₄₅₆₇₈₉"
        for (d in 0..9) {
            val k = parsed.symbols.keys.single { it.face.label == d.toString() }
            assertEquals(superscripts[d].toString(), k.alternates[Direction.UP])
            assertEquals(subscripts[d].toString(), k.alternates[Direction.DOWN])
        }
        val k0 = parsed.symbols.keys.single { it.face.label == "0" }
        assertEquals("°", k0.longPress)
        assertEquals("∅", k0.alternates[Direction.DOWN_LEFT])
        val k1 = parsed.symbols.keys.single { it.face.label == "1" }
        assertEquals("½", k1.longPress)
        assertNull(k1.alternates[Direction.UP_LEFT])
        assertEquals("⅓", k1.alternates[Direction.DOWN_LEFT])
        assertEquals("¼", k1.alternates[Direction.DOWN_RIGHT])
        val k2 = parsed.symbols.keys.single { it.face.label == "2" }
        assertEquals("⅔", k2.longPress)
        assertEquals("√", k2.alternates[Direction.DOWN_LEFT])
        val k3 = parsed.symbols.keys.single { it.face.label == "3" }
        assertEquals("¾", k3.longPress)
        assertEquals("∛", k3.alternates[Direction.DOWN_LEFT])
        val k8 = parsed.symbols.keys.single { it.face.label == "8" }
        assertEquals("∞", k8.longPress)

        // Verify Keyboard.resolve works cleanly for digit alternates/holds and math holds/swipes.
        val kb = Keyboard(parsed.letters, parsed.symbols)
        assertEquals(KeyAction.Text("⁰"), kb.resolve(k0, Gesture.Swipe(Direction.UP)))
        assertEquals(KeyAction.Text("₀"), kb.resolve(k0, Gesture.Swipe(Direction.DOWN)))
        assertEquals(KeyAction.Text("°"), kb.resolve(k0, Gesture.Hold))
        assertEquals(KeyAction.Text("∅"), kb.resolve(k0, Gesture.Swipe(Direction.DOWN_LEFT)))
        assertEquals(KeyAction.Text("≠"), kb.resolve(eq, Gesture.Hold))
        assertEquals(KeyAction.Text("⇒"), kb.resolve(eq, Gesture.Swipe(Direction.DOWN_RIGHT)))
        assertEquals(KeyAction.Text("∫"), kb.resolve(hash, Gesture.Hold))
        assertEquals(KeyAction.Text("\u2206"), kb.resolve(hash, Gesture.Swipe(Direction.DOWN_RIGHT)))
        assertEquals(KeyAction.Text("π"), kb.resolve(at, Gesture.Hold))
        assertEquals(KeyAction.Text("Π"), kb.resolve(at, Gesture.HoldUp))
        assertEquals(KeyAction.Text("÷"), kb.resolve(pipeSlash, Gesture.Hold))
        assertEquals(KeyAction.Text("√"), kb.resolve(pipeSlash, Gesture.Swipe(Direction.UP_LEFT)))
        assertEquals(KeyAction.Text("\\"), kb.resolve(pipeSlash, Gesture.Swipe(Direction.DOWN_RIGHT)))

        // Round-trip via write -> parse preserves exact keys.
        val rewritten = Keymaps.parse(Keymaps.write(parsed))
        assertEquals(parsed.letters.keys, rewritten.letters.keys)
        assertEquals(parsed.symbols.keys, rewritten.symbols.keys)

        // Toggle ON replaces default, takes precedence over qwertyDefault if both set, and cooperates with editingShortcuts.
        val extraMathLoaded = Keymaps.load(null, editingShortcuts = false, extraMathDefault = true)
        assertEquals(parsed.letters.keys, extraMathLoaded.letters.keys)
        assertEquals(parsed.symbols.keys, extraMathLoaded.symbols.keys)
        assertTrue(Keymaps.isDefault(extraMathLoaded, extraMathDefault = true))
        assertTrue(Keymaps.isBuiltInDefault(extraMathLoaded))
        assertEquals(false, Keymaps.isDefault(extraMathLoaded, qwertyDefault = true))

        val precedence = Keymaps.load(null, editingShortcuts = false, qwertyDefault = true, extraMathDefault = true)
        assertEquals(parsed.symbols.keys, precedence.symbols.keys)

        val extraMathShortcuts = Keymaps.load(null, editingShortcuts = true, extraMathDefault = true)
        assertEquals("selectall", extraMathShortcuts.letters.keys.single { it.face.label == "a" }.longPress)
        assertEquals("clipboard", extraMathShortcuts.letters.keys.single { it.face.label == "b" }.longPress)
        assertEquals("∫", extraMathShortcuts.symbols.keys.single { it.face.label == "#" }.longPress)

        // Explicit custom keymap still overrides extraMathDefault.
        val customLoaded2 = Keymaps.load(Presets.GERMAN.text, editingShortcuts = true, extraMathDefault = true)
        assertEquals("z", customLoaded2.letters[Axial.fromRowCol(0, 4)]?.face?.label)
    }
}

/** The layers as they were defined in Kotlin before keymaps were text. */
private object Golden {
    /**
     * Diagonal extras on the split punctuation keys, in every layer. Only
     * diagonals: the top and bottom faces already own up and down.
     */
    private val punctuation = mapOf(
        ",/." to mapOf(
            Direction.UP_LEFT to "\"",
            Direction.UP_RIGHT to "'",
            Direction.DOWN_LEFT to ";",
            Direction.DOWN_RIGHT to ":",
        ),
        "!/?" to mapOf(
            Direction.UP_LEFT to "(",
            Direction.UP_RIGHT to ")",
            Direction.DOWN_LEFT to "-",
            Direction.DOWN_RIGHT to "@",
        ),
    )

    /**
     * Typewise's honeycomb, read off a screenshot of its German layout with
     * `y` and `z` swapped back to QWERTY places. The two space keys flank
     * `f h` in the middle row; shift and delete hang off the screen edges
     * beside them. Dragging the left space moves the cursor and dragging
     * enter selects; the right space scrubs and recalls like the letters.
     * A long press on `a o u s` gives the German umlauts and `ß`.
     */
    val english = Layout.parse(
        listOf(
            "· w e t y i o",
            "q a r g u l p",
            "⇧ ,/.:fixed ␣:move f h ␣ !/?:fixed ⌫",
            "z s d n m j k",
            "· x c v b 😊/123 ⏎:select",
        ),
        bare = setOf("⇧", "⌫"),
        alternates = punctuation,
        longPress = mapOf("a" to "ä", "o" to "ö", "u" to "ü", "s" to "ß"),
    )

    /**
     * Typewise's symbols layer, read off a screenshot of the app: digits
     * running 1 to 0 down the middle, paired symbols on split keys, on the
     * same honeycomb as the letters so the spaces, delete and enter stay put.
     * A tap on the bottom function key goes back to letters.
     */
    val symbols = Layout.parse(
        listOf(
            "· ~/^ 1 2 3 4 >/<:fixed",
            "$/€:fixed =/+ 5 6 7 [/(:fixed ]/):fixed",
            "⇧ ,/.:fixed ␣:move 8 9 ␣ !/?:fixed ⌫",
            "°/§ –/- _ 0 `/* |//:fixed ¡/¿",
            "· & % @ # 😊/ABC ⏎:select",
        ),
        bare = setOf("⇧", "⌫"),
        alternates = punctuation + mapOf(
            ">/<" to mapOf(Direction.UP_RIGHT to "»", Direction.DOWN_RIGHT to "«"),
            "$/€" to mapOf(Direction.DOWN_RIGHT to "£"),
            "[/(" to mapOf(Direction.DOWN_RIGHT to "{"),
            "]/)" to mapOf(Direction.DOWN_RIGHT to "}"),
            "|//" to mapOf(Direction.DOWN_RIGHT to "\\"),
        ),
    )
}
