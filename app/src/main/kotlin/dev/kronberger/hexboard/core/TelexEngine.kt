package dev.kronberger.hexboard.core

/**
 * Result of processing a single keystroke or text token through [TelexEngine].
 *
 * [deleteCount] UTF-16 code units immediately before the cursor should be
 * deleted and replaced by [insertText].
 */
data class TelexEdit(
    val deleteCount: Int,
    val insertText: String,
)

/**
 * Pure-Kotlin Vietnamese Telex input engine with zero Android dependencies.
 *
 * Supports:
 * - Vowel & consonant modifiers (`aa->â`, `aw->ă`, `ee->ê`, `oo->ô`, `ow->ơ`, `uw->ư`, `dd->đ`)
 * - Strict vowel-modifier `w` (`a+w->ă`, `o+w->ơ`, `u+w->ư`, `uo+w->ươ`) — standalone `w` stays `w`
 * - Free tone placement (`s/f/r/x/j/z`) anywhere in the syllable with dynamic tone re-anchoring
 * - Modern orthography (`modernTone = true`, e.g., `hoà`, `khoẻ`, `thuý`) and traditional (`false`)
 * - Double-key undo/revert (`aaa->aa`, `ass->as`, `aww->aw`, `uoww->uow`) and English auto-restore
 * - Context hydration ([hydrate]) for backspace-re-entry and cursor repositioning
 * - Full per-character case preservation and mid-word backspace synchronization
 */
class TelexEngine(var modernTone: Boolean = true) {

    private enum class VowelShape { NONE, CIRCUMFLEX, BREVE, HORN }

    private enum class Tone { NONE, ACUTE, GRAVE, HOOK, TILDE, DOT }

    private data class VowelInfo(
        val base: Char,
        val shape: VowelShape,
        val tone: Tone,
        val upper: Boolean,
    )

    private val buffer = mutableListOf<Char>()
    private val raw = mutableListOf<Pair<Char, Int>>()
    private var disabled = false
    private var transformed = false
    private var hydrated = false
    private var compoundUoHorn = false

    /** Current uncommitted word buffer as a Unicode NFC string. */
    val currentWord: String
        get() = buildString(buffer.size) { buffer.forEach(::append) }

    /** Reset all word state at a word boundary, cursor jump, or field switch. */
    fun reset() {
        buffer.clear()
        raw.clear()
        disabled = false
        transformed = false
        hydrated = false
        compoundUoHorn = false
    }

    /**
     * Hydrate the engine from an existing committed [word] immediately before the cursor
     * (e.g., after backspacing over a space or moving the cursor back to the end of a word).
     */
    fun hydrate(word: String) {
        reset()
        if (word.isEmpty()) return
        for (ch in word) {
            buffer.add(ch)
        }
        syncRawToBuffer()
        hydrated = true
        transformed = hasDiacritic()
        val (vStart, vEnd) = splitSyllable()
        compoundUoHorn = vEnd - vStart >= 2 &&
            vowelInfo(buffer[vStart])?.let { it.base == 'u' && it.shape == VowelShape.HORN } == true &&
            vowelInfo(buffer[vStart + 1])?.let { it.base == 'o' && it.shape == VowelShape.HORN } == true
        disabled = !isValidVietnamesePrefix()
    }

    /**
     * Re-evaluate whether the current buffer should stay in raw/bypass mode.
     * Should be called after deletions or cursor re-sync so valid Vietnamese prefixes
     * resume normal Telex processing when backspacing out of an invalid word.
     */
    fun reevaluateBypass() {
        if (buffer.isEmpty()) {
            reset()
            return
        }
        transformed = hasDiacritic()
        disabled = !isValidVietnamesePrefix()
    }

    /**
     * Synchronize internal buffer with a single-character backspace and return any
     * differential edit needed if removing the trailing character repositioned an
     * existing tone mark (e.g., traditional `hoàn` + backspace -> `hòa`).
     * Returns `null` if the buffer was already empty.
     */
    fun handleBackspaceWithEdit(): TelexEdit? {
        if (buffer.isEmpty()) return null
        val removedIdx = buffer.lastIndex
        buffer.removeAt(removedIdx)
        raw.removeAll { it.second >= removedIdx }
        if (buffer.isEmpty()) {
            reset()
            return TelexEdit(0, "")
        }
        val afterDelete = currentWord
        val (vStart, vEnd) = splitSyllable()
        if (
            vEnd - vStart < 2 ||
            vowelInfo(buffer[vStart])?.shape != VowelShape.HORN ||
            vowelInfo(buffer[vStart + 1])?.shape != VowelShape.HORN
        ) {
            compoundUoHorn = false
        }
        reevaluateBypass()
        if (!disabled) {
            repositionTone()
        }
        return diffEdit(afterDelete, currentWord)
    }

    /**
     * Synchronize internal buffer with a single-character backspace.
     * Returns `true` if a character was removed from [currentWord], or `false` if already empty.
     */
    fun handleBackspace(): Boolean = handleBackspaceWithEdit() != null

    private fun hasDiacritic(): Boolean = buffer.any {
        it == 'đ' || it == 'Đ' ||
            (vowelInfo(it)?.let { v -> v.shape != VowelShape.NONE || v.tone != Tone.NONE } == true)
    }

    private fun syncRawToBuffer() {
        raw.clear()
        for (i in buffer.indices) {
            raw.add(buffer[i] to i)
        }
    }

    /** Process an arbitrary committed string (single ASCII/non-ASCII char or multi-char paste/symbol). */
    fun processText(text: String): TelexEdit {
        if (text.length == 1) return processChar(text[0])
        reset()
        return TelexEdit(0, text)
    }

    /** Process a single typed character and return the minimal differential edit. */
    fun processChar(ch: Char): TelexEdit {
        if (ch !in 'a'..'z' && ch !in 'A'..'Z') {
            if (!disabled && !hydrated && transformed && buffer.isNotEmpty()) {
                val (vStart, vEnd) = splitSyllable()
                if (vEnd > vStart && vowelCluster(vStart, vEnd) in INCOMPLETE_VOWELS) {
                    val oldText = currentWord
                    val restored = buildString(raw.size + 1) {
                        raw.forEach { append(it.first) }
                        append(ch)
                    }
                    reset()
                    return diffEdit(oldText, restored)
                }
            }
            reset()
            return TelexEdit(0, ch.toString())
        }

        val oldText = currentWord
        if (disabled) {
            buffer.add(ch)
            raw.add(ch to buffer.lastIndex)
            return diffEdit(oldText, currentWord)
        }

        val c = ch.lowercaseChar()

        // 1. Consonant modifier: dd -> đ (anywhere in word as long as word starts with d/D/đ/Đ).
        if (c == 'd' && buffer.isNotEmpty() && buffer[0] in D_CHARS) {
            val first = buffer[0]
            if (first == 'đ' || first == 'Đ') {
                // Double-key revert: đ + d -> d... + d
                buffer[0] = if (first == 'Đ') 'D' else 'd'
                buffer.add(ch)
                syncRawToBuffer()
                transformed = hasDiacritic()
                disabled = true
                return diffEdit(oldText, currentWord)
            } else {
                buffer[0] = if (first == 'D') 'Đ' else 'đ'
                raw.add(ch to 0)
                transformed = true
                return diffEdit(oldText, currentWord)
            }
        }

        val (vStart, vEnd) = splitSyllable()

        // 2. Circumflex modifiers: a->â, e->ê, o->ô.
        if (c == 'a' || c == 'e' || c == 'o') {
            val existingCirc = (vStart until vEnd).firstOrNull { i ->
                val info = vowelInfo(buffer[i])
                info != null && info.base == c && info.shape == VowelShape.CIRCUMFLEX
            }
            if (existingCirc != null) {
                val info = vowelInfo(buffer[existingCirc])!!
                buffer[existingCirc] = encodeVowel(info.base, VowelShape.NONE, info.tone, info.upper)
                buffer.add(ch)
                syncRawToBuffer()
                transformed = hasDiacritic()
                disabled = true
                return diffEdit(oldText, currentWord)
            }
            val candidate = (vStart until vEnd).firstOrNull { i ->
                val info = vowelInfo(buffer[i])
                info != null && info.base == c && info.shape == VowelShape.NONE
            } ?: (vStart until vEnd).firstOrNull { i ->
                val info = vowelInfo(buffer[i])
                info != null && info.base == c && info.shape != VowelShape.CIRCUMFLEX
            }
            if (candidate != null) {
                val info = vowelInfo(buffer[candidate])!!
                val newCluster = buildClusterWith(vStart, vEnd, candidate, VowelShape.CIRCUMFLEX)
                if (newCluster in VALID_CIRCUMFLEX_CLUSTERS) {
                    buffer[candidate] = encodeVowel(info.base, VowelShape.CIRCUMFLEX, info.tone, info.upper)
                    raw.add(ch to candidate)
                    transformed = true
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
            }
        }

        // 3. Strict vowel-modifier w: a->ă, o->ơ, u->ư, open uo->uơ (promoting to ươ with glide/coda).
        if (c == 'w' && vEnd > vStart) {
            val cluster = vowelCluster(vStart, vEnd)
            // 3a. Transform existing vowel(s).
            when (cluster) {
                "uo", "uô" -> {
                    val hasCoda = vEnd < buffer.size
                    if (hasCoda) {
                        applyShape(vStart, VowelShape.HORN)
                        applyShape(vStart + 1, VowelShape.HORN)
                        compoundUoHorn = true
                    } else {
                        applyShape(vStart + 1, VowelShape.HORN)
                        compoundUoHorn = false
                    }
                    transformed = true
                    raw.add(ch to vStart + 1)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "uoi", "uôi", "uou" -> {
                    applyShape(vStart, VowelShape.HORN)
                    applyShape(vStart + 1, VowelShape.HORN)
                    compoundUoHorn = true
                    transformed = true
                    raw.add(ch to vStart + 1)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "ưo", "ưoi", "ưou" -> {
                    applyShape(vStart + 1, VowelShape.HORN)
                    compoundUoHorn = false
                    transformed = true
                    raw.add(ch to vStart + 1)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "oa", "oâ" -> {
                    applyShape(vStart + 1, VowelShape.BREVE)
                    transformed = true
                    raw.add(ch to vStart + 1)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "ua", "uu", "ui" -> {
                    applyShape(vStart, VowelShape.HORN)
                    transformed = true
                    raw.add(ch to vStart)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "oi", "ôi" -> {
                    applyShape(vStart, VowelShape.HORN)
                    transformed = true
                    raw.add(ch to vStart)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "a", "â" -> {
                    applyShape(vStart, VowelShape.BREVE)
                    transformed = true
                    raw.add(ch to vStart)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "o", "ô" -> {
                    applyShape(vStart, VowelShape.HORN)
                    transformed = true
                    raw.add(ch to vStart)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
                "u" -> {
                    applyShape(vStart, VowelShape.HORN)
                    transformed = true
                    raw.add(ch to vStart)
                    repositionTone()
                    return diffEdit(oldText, currentWord)
                }
            }

            // 3b. Revert existing compound ươ or horn/breve on double w.
            if (
                compoundUoHorn &&
                vEnd - vStart >= 2 &&
                vowelInfo(buffer[vStart])?.shape == VowelShape.HORN &&
                vowelInfo(buffer[vStart + 1])?.shape == VowelShape.HORN
            ) {
                applyShape(vStart, VowelShape.NONE)
                applyShape(vStart + 1, VowelShape.NONE)
                buffer.add(ch)
                syncRawToBuffer()
                transformed = hasDiacritic()
                compoundUoHorn = false
                disabled = true
                return diffEdit(oldText, currentWord)
            }
            val existingHornOrBreve = (vStart until vEnd).lastOrNull { i ->
                val shape = vowelInfo(buffer[i])?.shape
                shape == VowelShape.BREVE || shape == VowelShape.HORN
            }
            if (existingHornOrBreve != null) {
                applyShape(existingHornOrBreve, VowelShape.NONE)
                buffer.add(ch)
                syncRawToBuffer()
                transformed = hasDiacritic()
                disabled = true
                return diffEdit(oldText, currentWord)
            }
        }

        // 4. Tone marks: s, f, r, x, j, z.
        if (c in TONE_KEYS && vEnd > vStart) {
            val tonedIdx = (0 until buffer.size).firstOrNull { vowelInfo(buffer[it])?.tone?.let { t -> t != Tone.NONE } == true } ?: -1
            val currentTone = if (tonedIdx >= 0) vowelInfo(buffer[tonedIdx])!!.tone else Tone.NONE
            if (c == 'z') {
                if (currentTone != Tone.NONE) {
                    applyTone(tonedIdx, Tone.NONE)
                    raw.add(ch to tonedIdx)
                    transformed = true
                    return diffEdit(oldText, currentWord)
                }
            } else {
                val newTone = toneFor(c)
                if (currentTone == newTone) {
                    // Double tone key reverts tone and disables Telex for this word.
                    applyTone(tonedIdx, Tone.NONE)
                    buffer.add(ch)
                    syncRawToBuffer()
                    transformed = hasDiacritic()
                    disabled = true
                    return diffEdit(oldText, currentWord)
                }
                val codaLower = lowercaseSlice(vEnd, buffer.size)
                val stopCodaConflict = codaLower in STOP_CODAS && newTone != Tone.ACUTE && newTone != Tone.DOT
                if (!stopCodaConflict) {
                    if (tonedIdx >= 0) applyTone(tonedIdx, Tone.NONE)
                    val target = findToneTarget(vStart, vEnd)
                    if (target >= 0) {
                        applyTone(target, newTone)
                        raw.add(ch to target)
                        transformed = true
                        return diffEdit(oldText, currentWord)
                    }
                }
            }
        }

        // 5. Literal append + Vietnamese syllable prefix validation / auto-restore.
        buffer.add(ch)
        raw.add(ch to buffer.lastIndex)
        promoteOpenUoHornIfClosed()
        repositionTone()

        if (!isValidVietnamesePrefix()) {
            if (transformed && !hydrated) {
                val restored = raw.map { it.first }
                buffer.clear()
                buffer.addAll(restored)
                syncRawToBuffer()
                transformed = false
                compoundUoHorn = false
            }
            disabled = true
        }

        return diffEdit(oldText, currentWord)
    }

    /**
     * Promote open `uơ` to compound `ươ` once a valid glide (`i`/`u`) or Vietnamese
     * coda follows (e.g., `nuơ + c -> nươc`, `tuơ + i -> tươi`), while keeping open
     * `uơ` intact for words like `huơ`, `khuơ`, and `thuở`.
     */
    private fun promoteOpenUoHornIfClosed() {
        val (vStart, vEnd) = splitSyllable()
        if (vEnd - vStart < 2) return
        val cluster = vowelCluster(vStart, vEnd)
        val coda = lowercaseSlice(vEnd, buffer.size)
        val shouldPromote = when {
            cluster == "uơ" && coda.isNotEmpty() -> coda in VALID_CODAS
            (cluster == "uơi" || cluster == "uơu") && coda.isEmpty() -> true
            else -> false
        }
        if (shouldPromote) {
            applyShape(vStart, VowelShape.HORN)
            compoundUoHorn = true
        }
    }

    /**
     * Split [buffer] into leading initial consonant, vowel nucleus [vStart..vEnd), and coda.
     * Handles `qu-` and `gi-` initial clusters per Vietnamese orthography.
     */
    private fun splitSyllable(): Pair<Int, Int> {
        var vStart = 0
        while (vStart < buffer.size && !isVowel(buffer[vStart])) {
            vStart++
        }
        if (vStart == 1 && buffer[0].lowercaseChar() == 'q' && vStart < buffer.size) {
            val info = vowelInfo(buffer[vStart])
            if (info != null && info.base == 'u' && info.shape == VowelShape.NONE) {
                vStart = 2
            }
        } else if (vStart == 1 && buffer[0].lowercaseChar() == 'g' && vStart < buffer.size) {
            val info = vowelInfo(buffer[vStart])
            if (info != null && info.base == 'i' && vStart + 1 < buffer.size && isVowel(buffer[vStart + 1])) {
                vStart = 2
            }
        }
        var vEnd = vStart
        while (vEnd < buffer.size && isVowel(buffer[vEnd])) {
            vEnd++
        }
        return vStart to vEnd
    }

    /** Determine which vowel index in [vStart..vEnd) carries the tone mark. */
    private fun findToneTarget(vStart: Int, vEnd: Int): Int {
        val vLen = vEnd - vStart
        if (vLen <= 0) return -1
        if (vLen == 1) return vStart

        val modified = (vStart until vEnd).filter { vowelInfo(buffer[it])?.shape != VowelShape.NONE }
        if (modified.size == 1) return modified[0]
        if (modified.size >= 2) return modified[1]

        // All vowels in the nucleus are plain.
        if (vLen == 2) {
            val hasCoda = vEnd < buffer.size
            if (hasCoda) return vStart + 1
            val pair = "${vowelInfo(buffer[vStart])!!.base}${vowelInfo(buffer[vStart + 1])!!.base}"
            return if (modernTone && pair in MODERN_SECOND_VOWEL_PAIRS) vStart + 1 else vStart
        }

        // 3-vowel plain cluster (e.g., oai, oay, oeo, uai, uay, uya, uyu): middle vowel.
        return vStart + 1
    }

    /** Re-place any existing tone mark after the vowel cluster or coda grows. */
    private fun repositionTone() {
        val tonedIdx = (0 until buffer.size).firstOrNull {
            val t = vowelInfo(buffer[it])?.tone
            t != null && t != Tone.NONE
        } ?: return
        val tone = vowelInfo(buffer[tonedIdx])!!.tone
        val (vStart, vEnd) = splitSyllable()
        if (vEnd <= vStart) return
        val target = findToneTarget(vStart, vEnd)
        if (target >= 0 && target != tonedIdx) {
            applyTone(tonedIdx, Tone.NONE)
            applyTone(target, tone)
            for (k in raw.indices) {
                val (rawCh, rawIdx) = raw[k]
                if (rawIdx == tonedIdx && rawCh.lowercaseChar() in TONE_KEYS) {
                    raw[k] = rawCh to target
                }
            }
        }
    }

    /** Check whether [buffer] can still be a valid Vietnamese syllable or prefix thereof. */
    private fun isValidVietnamesePrefix(): Boolean {
        val (vStart, vEnd) = splitSyllable()
        val initial = lowercaseSlice(0, vStart)
        if (vStart == vEnd) {
            return vEnd == buffer.size && initial in VALID_INITIAL_PREFIXES
        }
        if (initial.isNotEmpty() && initial !in VALID_INITIALS) return false

        val vLen = vEnd - vStart
        if (vLen > 3) return false
        val cluster = vowelCluster(vStart, vEnd)
        if (initial == "qu" && (cluster.startsWith('u') || cluster.startsWith('ư'))) return false
        val coda = lowercaseSlice(vEnd, buffer.size)

        if (coda.isEmpty()) {
            return cluster in ALL_VALID_VOWELS
        }

        if (cluster !in CLOSED_ALLOWED_VOWELS) return false
        if (coda !in VALID_CODAS) return false

        if (coda in STOP_CODAS) {
            val tone = (vStart until vEnd).firstNotNullOfOrNull {
                vowelInfo(buffer[it])?.tone?.takeIf { t -> t != Tone.NONE }
            } ?: Tone.NONE
            if (tone != Tone.NONE && tone != Tone.ACUTE && tone != Tone.DOT) return false
        }
        return true
    }

    private fun applyShape(idx: Int, shape: VowelShape) {
        val info = vowelInfo(buffer[idx]) ?: return
        buffer[idx] = encodeVowel(info.base, shape, info.tone, info.upper)
    }

    private fun applyTone(idx: Int, tone: Tone) {
        val info = vowelInfo(buffer[idx]) ?: return
        buffer[idx] = encodeVowel(info.base, info.shape, tone, info.upper)
    }

    private fun vowelCluster(vStart: Int, vEnd: Int): String = buildString(vEnd - vStart) {
        for (i in vStart until vEnd) {
            val info = vowelInfo(buffer[i]) ?: continue
            append(encodeVowel(info.base, info.shape, Tone.NONE, upper = false))
        }
    }

    private fun buildClusterWith(vStart: Int, vEnd: Int, overrideIdx: Int, overrideShape: VowelShape): String =
        buildString(vEnd - vStart) {
            for (i in vStart until vEnd) {
                val info = vowelInfo(buffer[i]) ?: continue
                val shape = if (i == overrideIdx) overrideShape else info.shape
                append(encodeVowel(info.base, shape, Tone.NONE, upper = false))
            }
        }

    private fun lowercaseSlice(start: Int, end: Int): String = buildString(end - start) {
        for (i in start until end) append(buffer[i].lowercaseChar())
    }

    private fun diffEdit(oldText: String, newText: String): TelexEdit {
        val limit = minOf(oldText.length, newText.length)
        var common = 0
        while (common < limit && oldText[common] == newText[common]) {
            common++
        }
        return TelexEdit(
            deleteCount = oldText.length - common,
            insertText = newText.substring(common),
        )
    }

    companion object {
        private val D_CHARS = setOf('d', 'D', 'đ', 'Đ')
        private val TONE_KEYS = setOf('s', 'f', 'r', 'x', 'j', 'z')
        private val MODERN_SECOND_VOWEL_PAIRS = setOf("oa", "oe", "uy")

        private val VALID_INITIALS = setOf(
            "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh", "l", "m",
            "n", "ng", "ngh", "nh", "p", "ph", "qu", "r", "s", "t", "th", "tr", "v", "x",
        )
        private val VALID_INITIAL_PREFIXES = VALID_INITIALS + "q"

        private val VALID_CODAS = setOf("c", "ch", "m", "n", "ng", "nh", "p", "t")
        private val STOP_CODAS = setOf("c", "ch", "p", "t")

        private val VALID_CIRCUMFLEX_CLUSTERS = setOf(
            "â", "uâ", "âu", "ây", "uây",
            "ê", "êu", "iê", "iêu", "yê", "yêu", "uê", "uyê",
            "ô", "ôi", "uô", "uôi",
        )

        private val CLOSED_ALLOWED_VOWELS = setOf(
            "a", "â", "ă", "e", "ê", "i", "o", "ô", "ơ", "u", "ư", "y",
            "oa", "oe", "uy", "oă", "uâ", "ua",
            "ie", "iê", "ye", "yê", "ue", "uê", "uo", "uô", "ươ", "ưo", "uye", "uyê",
        )

        private val OPEN_ONLY_VOWELS = setOf(
            "ai", "ao", "au", "ay", "âu", "ây",
            "eo", "eu", "êu",
            "ia", "iu",
            "oi", "ôi", "ơi",
            "ui", "uơ", "ưa", "ưi", "ưu", "uu",
            "oai", "oay", "oeo",
            "uai", "uay", "uây",
            "ieu", "iêu", "yeu", "yêu",
            "uoi", "uôi", "ươi", "uou", "ươu", "ưoi", "ưou",
            "uya", "uyu",
        )

        private val INCOMPLETE_VOWELS = setOf(
            "ue", "ie", "ye", "uo", "ưo", "uye", "eu", "uu",
            "ieu", "yeu", "uoi", "uou", "ưoi", "ưou",
        )

        private val ALL_VALID_VOWELS = CLOSED_ALLOWED_VOWELS + OPEN_ONLY_VOWELS

        private val CHAR_TO_INFO: Map<Char, VowelInfo>
        private val KEY_TO_CHAR: Map<Int, Char>

        init {
            val rows = listOf(
                Triple('a', VowelShape.NONE, "aáàảãạ" to "AÁÀẢÃẠ"),
                Triple('a', VowelShape.CIRCUMFLEX, "âấầẩẫậ" to "ÂẤẦẨẪẬ"),
                Triple('a', VowelShape.BREVE, "ăắằẳẵặ" to "ĂẮẰẲẴẶ"),
                Triple('e', VowelShape.NONE, "eéèẻẽẹ" to "EÉÈẺẼẸ"),
                Triple('e', VowelShape.CIRCUMFLEX, "êếềểễệ" to "ÊẾỀỂỄỆ"),
                Triple('i', VowelShape.NONE, "iíìỉĩị" to "IÍÌỈĨỊ"),
                Triple('o', VowelShape.NONE, "oóòỏõọ" to "OÓÒỎÕỌ"),
                Triple('o', VowelShape.CIRCUMFLEX, "ôốồổỗộ" to "ÔỐỒỔỖỘ"),
                Triple('o', VowelShape.HORN, "ơớờởỡợ" to "ƠỚỜỞỠỢ"),
                Triple('u', VowelShape.NONE, "uúùủũụ" to "UÚÙỦŨỤ"),
                Triple('u', VowelShape.HORN, "ưứừửữự" to "ƯỨỪỬỮỰ"),
                Triple('y', VowelShape.NONE, "yýỳỷỹỵ" to "YÝỲỶỸỴ"),
            )
            val tones = Tone.entries
            val charToInfo = HashMap<Char, VowelInfo>(144)
            val keyToChar = HashMap<Int, Char>(144)
            for ((base, shape, forms) in rows) {
                val (lower, upper) = forms
                for (tIdx in tones.indices) {
                    val tone = tones[tIdx]
                    val lc = lower[tIdx]
                    val uc = upper[tIdx]
                    charToInfo[lc] = VowelInfo(base, shape, tone, upper = false)
                    charToInfo[uc] = VowelInfo(base, shape, tone, upper = true)
                    keyToChar[packKey(base, shape, tone, upper = false)] = lc
                    keyToChar[packKey(base, shape, tone, upper = true)] = uc
                }
            }
            CHAR_TO_INFO = charToInfo
            KEY_TO_CHAR = keyToChar
        }

        /** Whether [ch] is a Latin or Vietnamese word letter tracked by Telex context-sync. */
        fun isWordChar(ch: Char): Boolean =
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in D_CHARS || ch in CHAR_TO_INFO

        private fun packKey(base: Char, shape: VowelShape, tone: Tone, upper: Boolean): Int =
            (base.code shl 8) or (shape.ordinal shl 4) or (tone.ordinal shl 1) or (if (upper) 1 else 0)

        private fun vowelInfo(ch: Char): VowelInfo? = CHAR_TO_INFO[ch]

        private fun isVowel(ch: Char): Boolean = ch in CHAR_TO_INFO

        private fun encodeVowel(base: Char, shape: VowelShape, tone: Tone, upper: Boolean): Char =
            KEY_TO_CHAR[packKey(base, shape, tone, upper)]
                ?: KEY_TO_CHAR[packKey(base, VowelShape.NONE, tone, upper)]
                ?: if (upper) base.uppercaseChar() else base

        private fun toneFor(c: Char): Tone = when (c) {
            's' -> Tone.ACUTE
            'f' -> Tone.GRAVE
            'r' -> Tone.HOOK
            'x' -> Tone.TILDE
            'j' -> Tone.DOT
            else -> Tone.NONE
        }
    }
}
