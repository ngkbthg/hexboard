package dev.kronberger.hexboard.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {

    @Test
    fun everySettingHasItsOwnKey() {
        val keys = Settings.all.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun choicesDefaultToAnOption() {
        Settings.all.filterIsInstance<Choice>().forEach { assertEquals(true, it.default in it.options.indices) }
    }

    @Test
    fun allTogglesAreAccountedFor() {
        val toggles = Settings.all.filterIsInstance<Toggle>()
        assertEquals(
            listOf(
                "telex",
                "editing_shortcuts",
                "qwerty_keymap",
                "extra_math_keymap",
                "auto_caps",
                "double_space",
                "haptics",
                "word_delete",
                "word_move",
            ),
            toggles.map { it.key },
        )
    }
}
