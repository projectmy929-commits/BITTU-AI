package com.bittu.ai

internal data class BittuAdvancedMemoryItem(
    val id: String,
    val content: String,
    val memoryType: String,
    val projectTag: String,
    val importance: Double
)

internal typealias AdvancedMemoryLoadCallback = (List<BittuAdvancedMemoryItem>, String?) -> Unit
