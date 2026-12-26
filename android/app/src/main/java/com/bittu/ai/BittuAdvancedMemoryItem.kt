package com.bittu.ai

data class BittuAdvancedMemoryItem(
    val id: String,
    val content: String,
    val memoryType: String,
    val projectTag: String,
    val importance: Double
)

typealias AdvancedMemoryLoadCallback = (List<BittuAdvancedMemoryItem>, String?) -> Unit
