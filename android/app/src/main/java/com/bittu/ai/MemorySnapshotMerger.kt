package com.bittu.ai

import java.util.LinkedHashMap
import java.util.Locale

/**
 * Combines on-device notes with the authenticated cloud snapshot.
 * Cloud history is loaded first; local notes take priority when the item cap is reached.
 */
internal object MemorySnapshotMerger {
    fun merge(
        localNotes: List<String>,
        cloudContent: String,
        maxItems: Int = 80,
        maxCharsPerItem: Int = 240
    ): List<String> {
        val itemLimit = maxCharsPerItem.coerceAtLeast(1)
        val merged = LinkedHashMap<String, String>()

        fun add(raw: String) {
            val clean = raw.trim().take(itemLimit)
            if (clean.isNotBlank()) {
                val key = clean.lowercase(Locale.ROOT)
                if (!merged.containsKey(key)) merged[key] = clean
            }
        }

        // Load cloud history first; recent on-device notes take priority at the cap.
        cloudContent.lineSequence().forEach(::add)
        localNotes.forEach(::add)
        return merged.values.toList().takeLast(maxItems.coerceAtLeast(0))
    }
}
