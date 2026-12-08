package dev.kronberger.hexboard.core

/** One entry in [ClipboardHistory]. */
data class ClipItem(val text: String, val pinned: Boolean = false, val truncated: Boolean = false)

/**
 * In-memory clipboard history, kept out of disk storage for privacy.
 * Pinned entries sit first, then unpinned entries, most recent first in each group.
 */
class ClipboardHistory(private val max: Int = DEFAULT_MAX, initial: List<ClipItem> = emptyList()) {

    var items: List<ClipItem> = normalize(initial)
        private set

    fun add(rawText: String) {
        if (rawText.isBlank()) return
        val (text, wasTruncated) = clipText(rawText)
        val existing = items.firstOrNull { it.text == text }
        val rest = items.filter { it.text != text }
        val next = ClipItem(
            text = text,
            pinned = existing?.pinned == true,
            truncated = wasTruncated || existing?.truncated == true,
        )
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

    private fun clipText(rawText: String): Pair<String, Boolean> {
        if (rawText.length <= MAX_CLIP_LENGTH) return rawText to false
        var cut = MAX_CLIP_LENGTH
        if (cut > 0 && Character.isHighSurrogate(rawText[cut - 1])) {
            cut--
        }
        return rawText.substring(0, cut) to true
    }

    private fun normalize(source: List<ClipItem>): List<ClipItem> {
        val seen = linkedSetOf<String>()
        val deduped = mutableListOf<ClipItem>()
        for (item in source) {
            if (item.text.isBlank()) continue
            val (clipped, wasTruncated) = clipText(item.text)
            if (seen.add(clipped)) {
                deduped += item.copy(text = clipped, truncated = item.truncated || wasTruncated)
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
        const val MAX_CLIP_LENGTH = 65_536
    }
}

/**
 * Gates in-memory [ClipboardHistory] recording behind the user's setting:
 * registers the system clipboard listener only while enabled, never reads or
 * saves clips while disabled, and clears history immediately when switched off.
 */
class ClipboardCapture(
    val history: ClipboardHistory = ClipboardHistory(),
    private val registerListener: () -> Unit,
    private val unregisterListener: () -> Unit,
) {
    var listening: Boolean = false
        private set

    fun sync(enabled: Boolean, active: Boolean = enabled) {
        val shouldListen = enabled && active
        if (shouldListen) {
            if (!listening) {
                registerListener()
                listening = true
            }
        } else if (listening) {
            unregisterListener()
            listening = false
        }
        if (!enabled) {
            history.clearAll()
        }
    }

    fun capture(enabled: Boolean, readText: () -> String?) {
        if (!enabled) {
            sync(enabled = false, active = false)
            return
        }
        val text = readText() ?: return
        if (text.isNotBlank()) history.add(text)
    }

    fun record(enabled: Boolean, text: String) {
        if (!enabled) {
            sync(enabled = false, active = false)
            return
        }
        if (text.isNotBlank()) history.add(text)
    }

    fun shutdown() {
        if (listening) {
            unregisterListener()
            listening = false
        }
        history.clearAll()
    }
}
