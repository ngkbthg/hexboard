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
                val edit = engine.handleBackspaceWithEdit()
                if (edit != null) {
                    if (edit.deleteCount > 0) {
                        editor.delete(editor.length - edit.deleteCount, editor.length)
                    }
                    editor.append(edit.insertText)
                }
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

    @Test
    fun freePositionWModifiesAOUWithCoda() {
        assertEquals("ăn", type("anw"))
        assertEquals("ơn", type("onw"))
        assertEquals("ưn", type("unw"))
        assertEquals("tắm", type("tamsw"))
        assertEquals("lớn", type("lonsw"))
        assertEquals("đừng", type("ddungwf"))
    }

    // 2. Strict vowel-modifier w (NO standalone w -> ư)
    @Test
    fun standaloneWStaysLiteralW() {
        assertEquals("w", type("w"))
        assertEquals("W", type("W"))
        assertEquals("tw", type("tw"))
        assertEquals("Tw", type("Tw"))
        assertEquals("TW", type("TW"))
        assertEquals("giw", type("giw"))
    }

    @Test
    fun englishWordsWithWAreNeverConvertedToUHorn() {
        assertEquals("web", type("web"))
        assertEquals("win", type("win"))
        assertEquals("word", type("word"))
        assertEquals("www", type("www"))
        assertEquals("window", type("window"))
        assertEquals("Window", type("Window"))
        assertEquals("water", type("water"))
        assertEquals("new", type("new"))
        assertEquals("view", type("view"))
        assertEquals("wow", type("wow"))
    }

    // 3. dd -> đ and free-position d
    @Test
    fun ddTransformsToStrokeD() {
        assertEquals("đ", type("dd"))
        assertEquals("đi", type("ddi"))
        assertEquals("đang", type("ddang"))
    }

    @Test
    fun freePositionDdTransformsInitialD() {
        assertEquals("đang", type("dangd"))
        assertEquals("đi", type("did"))
        assertEquals("did", type("didd"))
        assertEquals("đa", type("dad"))
        assertEquals("dad", type("dadd"))
        assertEquals("được", type("dduocjw"))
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

    // 4. Compound ươ and tone re-anchoring
    @Test
    fun compoundUoWProducesBothHorns() {
        assertEquals("nước", type("nuowcs"))
        assertEquals("nươc", type("nuocw"))
        assertEquals("nước", type("nuocws"))
        assertEquals("tươi", type("tuowi"))
        assertEquals("tươi", type("tuwowi"))
        assertEquals("tươi", type("tuoiw"))
        assertEquals("được", type("dduocjw"))
        assertEquals("dược", type("duocjw"))
        assertEquals("được", type("dduowcj"))
        assertEquals("trường", type("truowngf"))
        assertEquals("rượu", type("ruouwj"))
        assertEquals("hươu", type("huouw"))
    }

    @Test
    fun toneReanchorsAutomaticallyWhenWOrCodaFollows() {
        assertEquals("nước", type("nuocsw"))
        assertEquals("nước", type("nuoswc"))
        assertEquals("tưới", type("tuosiw"))
        assertEquals("được", type("dduocjw"))
        assertEquals("hoà", type("hofa"))
        assertEquals("già", type("gifa"))
    }

    @Test
    fun quBeforeOwDoesNotHornU() {
        assertEquals("quơ", type("quow"))
        assertEquals("quở", type("quowr"))
    }

    @Test
    fun openUoWStaysUoHornAndPromotesOnGlideOrCoda() {
        assertEquals("huơ", type("huow"))
        assertEquals("huơ ", type("huow "))
        assertEquals("khuơ", type("khuow"))
        assertEquals("thuở", type("thuowr"))
        assertEquals("thuở ", type("thuowr "))
        assertEquals("thuở", type("thuorw"))
        assertEquals("Thuở", type("Thuowr"))
        assertEquals("THUỞ", type("THUOWR"))
        assertEquals("quờ", type("quowf"))
        assertEquals("quờ", type("quofw"))
        assertEquals("thưởng", type("thuowngr"))
        assertEquals("thước", type("thuowcs"))
        assertEquals("hươu", type("huouw"))
        assertEquals("tươi", type("tuowi"))
        assertEquals("nước", type("nuowcs"))
        assertEquals("huow", type("huoww"))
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

    // 6. Tone marks, replacement, removal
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
        assertEquals("toàn", type("toansf"))
        assertEquals("cà", type("casf"))
        assertEquals("bán", type("banfs"))
        assertEquals("mẹ", type("mesj"))
    }

    @Test
    fun toneRemovalWithZ() {
        assertEquals("toan", type("toansz"))
        assertEquals("ca", type("casz"))
        assertEquals("viêt", type("vieetjz"))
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
        assertEquals("giữa", type("giuaxw"))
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
        assertEquals("test", type("tesst"))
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
        assertEquals("ass", type("asss"))
        assertEquals("of", type("off"))
        assertEquals("off", type("offf"))
    }

    @Test
    fun englishWordsAutoRestoreWithoutManualRevert() {
        assertEquals("good", type("good"))
        assertEquals("Good", type("Good"))
        assertEquals("GOOD", type("GOOD"))
        assertEquals("add", type("add"))
        assertEquals("class", type("class"))
        assertEquals("book", type("book"))
        assertEquals("world", type("world"))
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
    fun nonVietnameseTechTermsAndUrlsStayUntouched() {
        assertEquals("script", type("script"))
        assertEquals("linux", type("linux"))
        assertEquals("android", type("android"))
        assertEquals("hexboard", type("hexboard"))
        assertEquals("http://example.com", type("http://example.com"))
        assertEquals("user@email.com", type("user@email.com"))
        assertEquals("use ", type("use "))
    }

    @Test
    fun incompleteVowelRestoreDoesNotMangleValidVietnameseWords() {
        assertEquals("việt ", type("vieetj "))
        assertEquals("học ", type("hocj "))
        assertEquals("tươi ", type("tuoiw "))
        assertEquals("viet ", type("viet "))
        assertEquals("tuoi ", type("tuoi "))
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

    // 11. Hydration (context-sync)
    @Test
    fun hydrateAllowsToneOrModifierAfterReEntry() {
        val engine = TelexEngine()
        engine.hydrate("an")
        assertEquals("án", "an".dropLast(2) + applyOnly(engine, "s", "an"))

        engine.hydrate("viet")
        assertEquals("việt", applyOnly(engine, "ej", "viet"))

        engine.hydrate("VIET")
        assertEquals("VIỆT", applyOnly(engine, "ej", "VIET"))

        engine.hydrate("Viet")
        assertEquals("Viêt", applyOnly(engine, "e", "Viet"))

        engine.hydrate("tuoi")
        assertEquals("tươi", applyOnly(engine, "w", "tuoi"))
    }

    @Test
    fun hydrateSupportsToneReplacementAndRemoval() {
        val engine = TelexEngine()
        engine.hydrate("toán")
        assertEquals("toàn", applyOnly(engine, "f", "toán"))

        engine.hydrate("toán")
        assertEquals("toan", applyOnly(engine, "z", "toán"))

        engine.hydrate("họ")
        assertEquals("hoj", applyOnly(engine, "j", "họ"))

        engine.hydrate("tiến")
        assertEquals("tiếng", applyOnly(engine, "g", "tiến"))
    }

    @Test
    fun hydrateKeepsEnglishAndRevertedWordsDisabled() {
        val engine = TelexEngine()
        engine.hydrate("good")
        assertEquals("goods", applyOnly(engine, "s", "good"))

        engine.hydrate("aa")
        assertEquals("aas", applyOnly(engine, "s", "aa"))

        engine.hydrate("off")
        assertEquals("offf", applyOnly(engine, "f", "off"))

        engine.hydrate("tw")
        assertEquals("tws", applyOnly(engine, "s", "tw"))
    }

    @Test
    fun hydrateCompoundUoHornRevertsCleanlyOnDoubleW() {
        val engine = TelexEngine()
        engine.hydrate("tươi")
        assertEquals("tuoiw", applyOnly(engine, "w", "tươi"))
    }

    // 12. Backspace mid-word
    @Test
    fun backspaceMidWordUpdatesBufferCleanly() {
        assertEquals("viện", typeWithBackspace(listOf("vieetj", "<BS>", "n")))
        assertEquals("tiếng", typeWithBackspace(listOf("tieengs", "<BS>", "g")))
        assertEquals("tiế", typeWithBackspace(listOf("tieengs", "<BS>", "<BS>")))
        assertEquals("hoá", typeWithBackspace(listOf("hoaf", "<BS>", "as")))
        assertEquals("d", typeWithBackspace(listOf("dd", "<BS>", "d")))
        assertEquals("goof", typeWithBackspace(listOf("good", "<BS>", "f")))
        assertEquals("gard", typeWithBackspace(listOf("goo", "<BS>", "ard")))
    }

    @Test
    fun backspaceRepositionsToneForTraditionalAndModern() {
        assertEquals("hòa", typeWithBackspace(listOf("hoanf", "<BS>"), TelexEngine(modernTone = false)))
        assertEquals("hoàn", typeWithBackspace(listOf("hoanf", "<BS>", "n"), TelexEngine(modernTone = false)))
        assertEquals("tóa", typeWithBackspace(listOf("toans", "<BS>"), TelexEngine(modernTone = false)))
        assertEquals("lóe", typeWithBackspace(listOf("loets", "<BS>"), TelexEngine(modernTone = false)))
        assertEquals("hùy", typeWithBackspace(listOf("huynhf", "<BS>", "<BS>"), TelexEngine(modernTone = false)))
        assertEquals("hoà", typeWithBackspace(listOf("hoanf", "<BS>"), TelexEngine(modernTone = true)))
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
        // v-i-e-s-e-t -> viết (tone moved from i to ê); BS deletes t -> viế, BS deletes ế -> vi (raw drops 's')
        assertEquals("vib", typeWithBackspace(listOf("vieset", "<BS>", "<BS>", "b"), TelexEngine()))
        // v-i-e-j-t -> viẹt (tone moved from i to e); BS deletes t so tone returns to i (vịe), BS deletes e -> vị
        assertEquals("vijb", typeWithBackspace(listOf("viejt", "<BS>", "<BS>", "b"), TelexEngine()))
    }

    // 13. Word boundaries, punctuation, processText, diffs, isWordChar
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

    @Test
    fun isWordCharRecognizesLatinAndVietnameseLettersOnly() {
        assertTrue(TelexEngine.isWordChar('a'))
        assertTrue(TelexEngine.isWordChar('Z'))
        assertTrue(TelexEngine.isWordChar('đ'))
        assertTrue(TelexEngine.isWordChar('Đ'))
        assertTrue(TelexEngine.isWordChar('ệ'))
        assertTrue(TelexEngine.isWordChar('Ư'))
        assertFalse(TelexEngine.isWordChar(' '))
        assertFalse(TelexEngine.isWordChar('\n'))
        assertFalse(TelexEngine.isWordChar('.'))
        assertFalse(TelexEngine.isWordChar('@'))
        assertFalse(TelexEngine.isWordChar('0'))
        assertFalse(TelexEngine.isWordChar('ä'))
    }

    @Test
    fun capitalizationWithMixedToneAndHornPlacement() {
        assertEquals("TƯƠI", type("TUOWI"))
        assertEquals("Tươi", type("Tuowi"))
        assertEquals("NƯỚC", type("NUOWCS"))
        assertEquals("Nước", type("Nuowcs"))
        assertEquals("NƯỚC", type("NUOCSW"))
    }

    @Test
    fun uppercaseHydrationPreservesCaps() {
        val engine = TelexEngine()
        engine.hydrate("HỌC")
        assertEquals("HỌ", applyOnly(engine, "", "HỌC").also {
            assertTrue(engine.handleBackspace())
        }.dropLast(1))

        engine.hydrate("HỌC")
        assertEquals("HÓC", applyOnly(engine, "s", "HỌC"))

        engine.hydrate("HỌC")
        assertEquals("HOC", applyOnly(engine, "z", "HỌC"))
    }

    @Test
    fun repeatedBackspaceAcrossTransformedSyllableWalksDownCleanly() {
        val engine = TelexEngine()
        assertEquals("tiếng", type("tieengs", engine))
        assertTrue(engine.handleBackspace())
        assertEquals("tiến", engine.currentWord)
        assertTrue(engine.handleBackspace())
        assertEquals("tiế", engine.currentWord)
        assertTrue(engine.handleBackspace())
        assertEquals("ti", engine.currentWord)
        assertTrue(engine.handleBackspace())
        assertEquals("t", engine.currentWord)
        assertTrue(engine.handleBackspace())
        assertEquals("", engine.currentWord)
        assertFalse(engine.handleBackspace())
    }

    @Test
    fun giInitialWithAndWithoutFollowingVowel() {
        assertEquals("gì", type("gif"))
        assertEquals("già", type("gifa"))
        assertEquals("giữa", type("giuwax"))
        assertEquals("giếng", type("giengse"))
    }

    @Test
    fun quInitialPreventsCircumflexOnU() {
        assertEquals("quô", type("quoo"))
        assertEquals("quơ", type("quow"))
        assertEquals("quý", type("quys"))
    }

    @Test
    fun doubleKeyRevertInSentenceDoesNotAffectNextWord() {
        assertEquals("good việt of toán", type("good vieetj off toans"))
        assertEquals("off ánh", type("offf anhs"))
    }

    @Test
    fun emptyHydrationResetsEngine() {
        val engine = TelexEngine()
        type("vieetj", engine)
        engine.hydrate("")
        assertEquals("", engine.currentWord)
        assertEquals("an", type("an", engine))
    }

    @Test
    fun backspacingFromInvalidWordToValidPrefixResumesTelex() {
        // calfdv -> backspace 4x -> ca -> s == cá
        val e1 = TelexEngine()
        assertEquals("calfdv", applyOnly(e1, "calfdv", ""))
        repeat(4) { assertTrue(e1.handleBackspace()) }
        assertEquals("ca", e1.currentWord)
        assertEquals("cá", applyOnly(e1, "s", "ca"))

        // calfdv -> backspace 3x -> cal (invalid coda l still bypassed) -> s == cals
        val e2 = TelexEngine()
        assertEquals("calfdv", applyOnly(e2, "calfdv", ""))
        repeat(3) { assertTrue(e2.handleBackspace()) }
        assertEquals("cal", e2.currentWord)
        assertEquals("cals", applyOnly(e2, "s", "cal"))

        // Auto-restored word (caslfdv -> BS 5x -> ca -> s == cá, then l -> casl)
        val e3 = TelexEngine()
        assertEquals("caslfdv", applyOnly(e3, "caslfdv", ""))
        repeat(5) { assertTrue(e3.handleBackspace()) }
        assertEquals("ca", e3.currentWord)
        var word = applyOnly(e3, "s", "ca")
        assertEquals("cá", word)
        word = applyOnly(e3, "l", word)
        assertEquals("casl", word)

        // android -> backspace 5x -> an -> s == án
        val e4 = TelexEngine()
        assertEquals("android", applyOnly(e4, "android", ""))
        repeat(5) { assertTrue(e4.handleBackspace()) }
        assertEquals("an", e4.currentWord)
        assertEquals("án", applyOnly(e4, "s", "an"))

        // Double-key revert aaa -> aa -> backspace 1x -> a -> s == á
        val e5 = TelexEngine()
        assertEquals("aa", applyOnly(e5, "aaa", ""))
        assertTrue(e5.handleBackspace())
        assertEquals("a", e5.currentWord)
        assertEquals("á", applyOnly(e5, "s", "a"))
    }

    @Test
    fun doubleWOnTwoWCompoundAndInvalidQuuWords() {
        assertEquals("nưow", type("nuwoww"))
        assertEquals("quu", type("quu"))
        assertEquals("quuw", type("quuw"))
        assertEquals("quà quý quốc quơ quăn", type("quaf quys quoocs quow quanw"))
    }

    private fun applyOnly(engine: TelexEngine, suffix: String, initialWord: String): String {
        val editor = StringBuilder(initialWord)
        for (ch in suffix) {
            val edit = engine.processChar(ch)
            if (edit.deleteCount > 0) {
                editor.delete(editor.length - edit.deleteCount, editor.length)
            }
            editor.append(edit.insertText)
        }
        return editor.toString()
    }
}
