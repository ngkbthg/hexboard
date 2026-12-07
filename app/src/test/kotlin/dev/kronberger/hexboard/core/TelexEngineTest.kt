package dev.kronberger.hexboard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelexEngineTest {

    private fun type(input: String, engine: TelexEngine = TelexEngine()): String {
        val editor = StringBuilder()
        for (ch in input) {
            val edit = engine.processChar(ch)
            if (edit.deleteCount > 0) {
                editor.delete(editor.length - edit.deleteCount, editor.length)
            }
            editor.append(edit.insertText)
        }
        return editor.toString()
    }

    private fun typeWithBackspace(steps: List<String>, engine: TelexEngine = TelexEngine()): String {
        val editor = StringBuilder()
        for (step in steps) {
            if (step == "<BS>") {
                if (editor.isNotEmpty()) {
                    editor.deleteCharAt(editor.length - 1)
                }
                engine.handleBackspace()
            } else {
                for (ch in step) {
                    val edit = engine.processChar(ch)
                    if (edit.deleteCount > 0) {
                        editor.delete(editor.length - edit.deleteCount, editor.length)
                    }
                    editor.append(edit.insertText)
                }
            }
        }
        return editor.toString()
    }

    // 1. Basic vowel modifiers
    @Test
    fun basicCircumflexVowels() {
        assertEquals("â", type("aa"))
        assertEquals("ê", type("ee"))
        assertEquals("ô", type("oo"))
        assertEquals("cân", type("caan"))
        assertEquals("tên", type("teen"))
        assertEquals("tôi", type("tooi"))
    }

    @Test
    fun basicBreveAndHornVowels() {
        assertEquals("ă", type("aw"))
        assertEquals("ơ", type("ow"))
        assertEquals("ư", type("uw"))
        assertEquals("ăn", type("awn"))
        assertEquals("cơm", type("cowm"))
        assertEquals("tư", type("tuw"))
    }

    // 2. dd -> đ and free-position d
    @Test
    fun ddTransformsToStrokeD() {
        assertEquals("đ", type("dd"))
        assertEquals("đi", type("ddi"))
        assertEquals("đang", type("ddang"))
    }

    @Test
    fun freePositionDdTransformsInitialD() {
        assertEquals("đang", type("dangd"))
        assertEquals("được", type("duocjdw"))
        assertEquals("được", type("duowcjd"))
    }

    @Test
    fun nonInitialDIsNotTransformed() {
        assertEquals("add", type("add"))
        assertEquals("bạn", type("banj"))
        assertEquals("đọ", type("ddoj"))
        assertEquals("độ", type("ddooj"))
    }

    // 3. Standalone w -> ư
    @Test
    fun standaloneWTurnsIntoUHorn() {
        assertEquals("ư", type("w"))
        assertEquals("Ư", type("W"))
        assertEquals("tư", type("tw"))
        assertEquals("Tư", type("Tw"))
        assertEquals("TƯ", type("TW"))
    }

    @Test
    fun standaloneWAfterGi() {
        assertEquals("giữ", type("giwx"))
        assertEquals("giữa", type("giwax"))
    }

    // 4. Compound ươ
    @Test
    fun compoundUoWProducesBothHorns() {
        assertEquals("nước", type("nuowcs"))
        assertEquals("tươi", type("tuowi"))
        assertEquals("tươi", type("tuwowi"))
        assertEquals("tươi", type("tuoiw"))
        assertEquals("được", type("dduocjw"))
        assertEquals("được", type("dduowcj"))
        assertEquals("trường", type("truowngf"))
        assertEquals("rượu", type("ruouwj"))
        assertEquals("hươu", type("huouw"))
    }

    @Test
    fun quBeforeOwDoesNotHornU() {
        assertEquals("quơ", type("quow"))
        assertEquals("quở", type("quowr"))
    }

    // 5. Special w vowel clusters
    @Test
    fun specialWVowelClusters() {
        assertEquals("hoặc", type("hoawcj"))
        assertEquals("xoắn", type("xoawns"))
        assertEquals("mưa", type("muaw"))
        assertEquals("cửa", type("cuawr"))
        assertEquals("lưu", type("luuw"))
        assertEquals("lưu", type("luwu"))
        assertEquals("cừu", type("cuuwf"))
        assertEquals("gửi", type("guiwr"))
        assertEquals("mới", type("moiws"))
    }

    @Test
    fun circumflexSwitchesToBreveOrHornWithW() {
        assertEquals("ă", type("aaw"))
        assertEquals("ơ", type("oow"))
        assertEquals("được", type("dduowcj"))
        assertEquals("dược", type("duoowcj"))
    }

    // 6. All 5 tone marks, replacement, and removal
    @Test
    fun allFiveToneMarks() {
        assertEquals("á", type("as"))
        assertEquals("à", type("af"))
        assertEquals("ả", type("ar"))
        assertEquals("ã", type("ax"))
        assertEquals("ạ", type("aj"))
    }

    @Test
    fun toneReplacementOverridesExistingTone() {
        assertEquals("cà", type("casf"))
        assertEquals("bán", type("banfs"))
        assertEquals("mẹ", type("mesj"))
    }

    @Test
    fun toneRemovalWithZ() {
        assertEquals("ca", type("casz"))
        assertEquals("viêt", type("vieetjz"))
        assertEquals("qu", type("qu"))
        assertEquals("quiz", type("quiz"))
    }

    @Test
    fun toneAfterZCanReapplyTone() {
        assertEquals("cà", type("caszf"))
    }

    // 7. Free tone placement
    @Test
    fun freeTonePlacementInSyllable() {
        assertEquals("toán", type("toans"))
        assertEquals("toán", type("toasn"))
        assertEquals("việt", type("vieetj"))
        assertEquals("việt", type("viejte"))
        assertEquals("việt", type("vietje"))
        assertEquals("tiếng", type("tieengs"))
        assertEquals("tiếng", type("tienges"))
        assertEquals("muốn", type("muoons"))
        assertEquals("muốn", type("muosno"))
        assertEquals("hoà", type("hofa"))
        assertEquals("già", type("gifa"))
    }

    // 8. Modern orthography (Kiểu mới) vs Traditional
    @Test
    fun modifiedVowelAlwaysReceivesTone() {
        assertEquals("tiếng", type("tieengs"))
        assertEquals("muốn", type("muoons"))
        assertEquals("nước", type("nuowcs"))
        assertEquals("tuyển", type("tuyeenr"))
        assertEquals("cửa", type("cuawr"))
        assertEquals("hoặc", type("hoawcj"))
        assertEquals("khuấy", type("khuaays"))
    }

    @Test
    fun quAndGiInitialsPlaceToneOnNucleus() {
        assertEquals("quà", type("quaf"))
        assertEquals("quý", type("quys"))
        assertEquals("quốc", type("quoocs"))
        assertEquals("quyển", type("quyeenr"))
        assertEquals("già", type("giaf"))
        assertEquals("giữa", type("giuwax"))
        assertEquals("gìn", type("gifn"))
        assertEquals("gì", type("gif"))
        assertEquals("giếng", type("gieengs"))
        assertEquals("giường", type("giuowngf"))
    }

    @Test
    fun modernOpenTwoVowelsOaOeUy() {
        assertEquals("hoà", type("hoaf"))
        assertEquals("khoẻ", type("khoer"))
        assertEquals("thuý", type("thuys"))
        assertEquals("tuỳ", type("tuyf"))
    }

    @Test
    fun openTwoVowelsIaUaUaHornAndOffGlides() {
        assertEquals("mía", type("mias"))
        assertEquals("mùa", type("muaf"))
        assertEquals("mưa", type("muaw"))
        assertEquals("bài", type("baif"))
        assertEquals("chào", type("chaof"))
        assertEquals("màu", type("mauf"))
        assertEquals("ngày", type("ngayf"))
        assertEquals("mèo", type("meof"))
        assertEquals("nói", type("nois"))
        assertEquals("mùi", type("muif"))
    }

    @Test
    fun closedTwoPlainVowelsPlaceToneOnSecond() {
        assertEquals("toán", type("toans"))
        assertEquals("hoàng", type("hoangf"))
        assertEquals("loét", type("loets"))
        assertEquals("huỳnh", type("huynhf"))
    }

    @Test
    fun threeVowelClustersPlaceToneOnMiddleVowel() {
        assertEquals("ngoài", type("ngoaif"))
        assertEquals("tuyển", type("tuyeenr"))
        assertEquals("rượu", type("ruouwj"))
        assertEquals("tiêu", type("tieeu"))
        assertEquals("yếu", type("yeeus"))
        assertEquals("khuya", type("khuya"))
        assertEquals("khuỷa", type("khuyar"))
        assertEquals("khuỷu", type("khuyur"))
        assertEquals("ngoèo", type("ngoeof"))
        assertEquals("xoáy", type("xoays"))
        assertEquals("nguyễn", type("nguyeenx"))
    }

    @Test
    fun traditionalToneStylePlacesOnFirstVowelForOaOeUy() {
        assertEquals("hòa", type("hoaf", TelexEngine(modernTone = false)))
        assertEquals("khỏe", type("khoer", TelexEngine(modernTone = false)))
        assertEquals("thúy", type("thuys", TelexEngine(modernTone = false)))
        assertEquals("HÒA", type("HOAF", TelexEngine(modernTone = false)))
    }

    // 9. Double-key revert & English-friendly typing
    @Test
    fun doubleKeyRevertsCircumflexAndConsonant() {
        assertEquals("aa", type("aaa"))
        assertEquals("ee", type("eee"))
        assertEquals("oo", type("ooo"))
        assertEquals("dd", type("ddd"))
        assertEquals("bên", type("been"))
        assertEquals("been", type("beeen"))
        assertEquals("beeen", type("beeeen"))
        assertEquals("good", type("goood"))
        assertEquals("xoong", type("xooong"))
    }

    @Test
    fun doubleKeyRevertsHornBreveAndTone() {
        assertEquals("aw", type("aww"))
        assertEquals("ow", type("oww"))
        assertEquals("uw", type("uww"))
        assertEquals("uow", type("uoww"))
        assertEquals("as", type("ass"))
        assertEquals("of", type("off"))
        assertEquals("off", type("offf"))
    }

    @Test
    fun doubleKeyRevertsStandaloneWAndEnglishWWords() {
        assertEquals("w", type("ww"))
        assertEquals("W", type("Ww"))
        assertEquals("tw", type("tww"))
        assertEquals("waw", type("waw"))
        assertEquals("window", type("wwindow"))
        assertEquals("Window", type("Wwindow"))
    }

    @Test
    fun englishWordsAutoRestoreWithoutManualRevert() {
        assertEquals("good", type("good"))
        assertEquals("Good", type("Good"))
        assertEquals("GOOD", type("GOOD"))
        assertEquals("add", type("add"))
        assertEquals("window", type("window"))
        assertEquals("Window", type("Window"))
        assertEquals("book", type("book"))
        assertEquals("world", type("world"))
        assertEquals("water", type("water"))
        assertEquals("left", type("left"))
        assertEquals("soft", type("soft"))
        assertEquals("text", type("text"))
        assertEquals("street", type("street"))
        assertEquals("telex", type("telex"))
        assertEquals("hello", type("hello"))
        assertEquals("floor", type("floor"))
        assertEquals("java", type("java"))
    }

    @Test
    fun revertedWordStopsTransformingUntilWordBoundary() {
        assertEquals("aas", type("aaas"))
        assertEquals("ofa", type("offa"))
        assertEquals("aa việt", type("aaa vieetj"))
    }

    // 10. Case preservation
    @Test
    fun uppercaseAndMixedCaseArePreserved() {
        assertEquals("Đ", type("DD"))
        assertEquals("Đ", type("Dd"))
        assertEquals("Â", type("AA"))
        assertEquals("Â", type("Aa"))
        assertEquals("VIỆT", type("VIEETJ"))
        assertEquals("Việt", type("Vieetj"))
        assertEquals("HOA", type("HOA"))
        assertEquals("HOÀ", type("HOAF"))
        assertEquals("ĐƯỢC", type("DDUOWCJ"))
        assertEquals("Được", type("Dduowcj"))
        assertEquals("TRƯỜNG", type("TRUOWNGF"))
    }

    @Test
    fun uppercaseDoubleKeyRevertPreservesCase() {
        assertEquals("Dd", type("Ddd"))
        assertEquals("DD", type("DDD"))
        assertEquals("AA", type("AAA"))
        assertEquals("Aa", type("Aaa"))
        assertEquals("AS", type("ASS"))
    }

    // 11. Backspace mid-word
    @Test
    fun backspaceMidWordUpdatesBufferCleanly() {
        assertEquals("viện", typeWithBackspace(listOf("vieetj", "<BS>", "n")))
        assertEquals("hoá", typeWithBackspace(listOf("hoaf", "<BS>", "as")))
        assertEquals("d", typeWithBackspace(listOf("dd", "<BS>", "d")))
        assertEquals("goof", typeWithBackspace(listOf("good", "<BS>", "f")))
        assertEquals("gard", typeWithBackspace(listOf("goo", "<BS>", "ard")))
    }

    @Test
    fun backspaceToEmptyReEnablesTelexAndEmptyBackspaceReturnsFalse() {
        val engine = TelexEngine()
        assertFalse(engine.handleBackspace())
        assertEquals("aa", type("aaa", engine))
        assertTrue(engine.handleBackspace())
        assertTrue(engine.handleBackspace())
        assertFalse(engine.handleBackspace())
        assertEquals("", engine.currentWord)
        assertEquals("việt", type("vieetj", engine))
    }

    @Test
    fun backspaceAfterToneRepositioningKeepsRawConsistent() {
        val engine = TelexEngine()
        // v-i-e-j-t -> viẹt (tone moved from i to e), BS deletes t, BS deletes ẹ -> vi
        assertEquals("vib", typeWithBackspace(listOf("viejt", "<BS>", "<BS>", "b"), engine))
    }

    // 12. Word boundaries, punctuation, sentences, and processText
    @Test
    fun sentencesAndPunctuationResetWordBuffer() {
        assertEquals("Xin chào thế giới!", type("Xin chaof thees giowis!"))
        assertEquals("Tôi là người Việt Nam.", type("Tooi laf nguowif Vieetj Nam."))
        assertEquals("100% đúng.", type("100% ddungs."))
        assertEquals("a\nđá", type("a\nddas"))
    }

    @Test
    fun nonAsciiAndMultiCharTokensResetBufferAndPassThrough() {
        val engine = TelexEngine()
        type("ca", engine)
        assertEquals(TelexEdit(0, "ä"), engine.processText("ä"))
        assertEquals("", engine.currentWord)
        assertEquals("đ", type("dd", engine))
        assertEquals(TelexEdit(0, "😊"), engine.processText("😊"))
        assertEquals("", engine.currentWord)
        assertEquals("á", type("as", engine))
    }

    @Test
    fun differentialEditsAreMinimal() {
        val engine = TelexEngine()
        assertEquals(TelexEdit(0, "t"), engine.processChar('t'))
        assertEquals(TelexEdit(0, "i"), engine.processChar('i'))
        assertEquals(TelexEdit(0, "e"), engine.processChar('e'))
        assertEquals(TelexEdit(1, "ê"), engine.processChar('e'))
        assertEquals(TelexEdit(0, "n"), engine.processChar('n'))
        assertEquals(TelexEdit(0, "g"), engine.processChar('g'))
        assertEquals(TelexEdit(3, "ếng"), engine.processChar('s'))
        assertEquals("tiếng", engine.currentWord)
    }

    @Test
    fun explicitResetClearsPendingDisabledState() {
        val engine = TelexEngine()
        assertEquals("good", type("good", engine))
        engine.reset()
        assertEquals("", engine.currentWord)
        assertEquals("đá", type("ddas", engine))
    }
}
