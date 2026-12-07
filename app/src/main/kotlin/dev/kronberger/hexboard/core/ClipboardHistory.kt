package dev.kronberger.hexboard.core

/** One entry in [ClipboardHistory]. */
data class ClipItem(val text: String, val pinned: Boolean = false)

/**
 * In-memory clipboard history, kept out of disk storage for privacy.
 * Pinned entries sit first, then unpinned entries, most recent first in each group.
 */
class ClipboardHistory(private val max: Int = DEFAULT_MAX, initial: List<ClipItem> = emptyList()) {

    var items: List<ClipItem> = normalize(initial)
        private set

    fun add(rawText: String) {
        if (rawText.isBlank()) return
        val text = if (rawText.length > MAX_CLIP_LENGTH) rawText.take(MAX_CLIP_LENGTH) else rawText
        val existing = items.firstOrNull { it.text == text }
        val rest = items.filter { it.text != text }
        val next = ClipItem(text, pinned = existing?.pinned == true)
        items = trim(
            if (next.pinned) {
                val pinnedRest = rest.filter { it.pinned }
                val unpinnedRest = rest.filterNot { it.pinned }
                listOf(next) + pinnedRest + unpinnedRest
            } else {
                val pinned = rest.filter { it.pinned }
                val unpinned = rest.filterNot { it.pinned }
                pinned + listOf(next) + unpinned
            },
        )
    }

    fun togglePin(text: String) {
        val target = items.firstOrNull { it.text == text } ?: return
        val toggled = target.copy(pinned = !target.pinned)
        val without = items.filter { it.text != text }
        val pinned = without.filter { it.pinned }
        val unpinned = without.filterNot { it.pinned }
        items = if (toggled.pinned) {
            listOf(toggled) + pinned + unpinned
        } else {
            pinned + listOf(toggled) + unpinned
        }
    }

    fun remove(text: String) {
        items = items.filter { it.text != text }
    }

    fun clearUnpinned() {
        val pinned = items.filter { it.pinned }
        if (pinned.size < items.size) {
            items = pinned
        }
    }

    fun clearAll() {
        items = emptyList()
    }

    /** Lossless length-prefixed encoding: `P:<len>:<exact>\n` / `U:<len>:<exact>\n`. */
    fun serialize(): String = buildString {
        for (item in items) {
            append(if (item.pinned) 'P' else 'U')
            append(':')
            append(item.text.length)
            append(':')
            append(item.text)
            append('\n')
        }
    }

    private fun normalize(source: List<ClipItem>): List<ClipItem> {
        val seen = linkedSetOf<String>()
        val deduped = mutableListOf<ClipItem>()
        for (item in source) {
            if (item.text.isBlank()) continue
            val clipped = if (item.text.length > MAX_CLIP_LENGTH) item.text.take(MAX_CLIP_LENGTH) else item.text
            if (seen.add(clipped)) {
                deduped += item.copy(text = clipped)
            }
        }
        val pinned = deduped.filter { it.pinned }
        val unpinned = deduped.filterNot { it.pinned }
        return trim(pinned + unpinned)
    }

    private fun trim(ordered: List<ClipItem>): List<ClipItem> {
        if (ordered.size <= max) return ordered
        val pinned = ordered.filter { it.pinned }
        if (pinned.size >= max) return pinned.take(max)
        val unpinned = ordered.filterNot { it.pinned }.take(max - pinned.size)
        return pinned + unpinned
    }

    companion object {
        const val DEFAULT_MAX = 20
        const val MAX_CLIP_LENGTH = 4096

        fun parse(stored: String?, max: Int = DEFAULT_MAX): ClipboardHistory {
            if (stored.isNullOrEmpty()) return ClipboardHistory(max)
            val parsed = mutableListOf<ClipItem>()
            var pos = 0
            while (pos < stored.length) {
                val tag = stored[pos]
                if ((tag != 'P' && tag != 'U') || pos + 1 >= stored.length || stored[pos + 1] != ':') {
                    val nl = stored.indexOf('\n', pos)
                    if (nl < 0) break
                    pos = nl + 1
                    continue
                }
                val lenStart = pos + 2
                val lenEnd = stored.indexOf(':', lenStart)
                if (lenEnd < 0) break
                val len = stored.substring(lenStart, lenEnd).toIntOrNull()
                if (len == null || len < 0) {
                    val nl = stored.indexOf('\n', lenEnd)
                    if (nl < 0) break
                    pos = nl + 1
                    continue
                }
                val bodyStart = lenEnd + 1
                val bodyEnd = bodyStart + len
                if (bodyEnd > stored.length) break
                val body = stored.substring(bodyStart, bodyEnd)
                parsed += ClipItem(body, pinned = tag == 'P')
                pos = if (bodyEnd < stored.length && stored[bodyEnd] == '\n') bodyEnd + 1 else bodyEnd
            }
            return ClipboardHistory(max, parsed)
        }
    }
}
