package com.bittu.ai

data class BittuKnowledgeDocument(
    val id: String,
    val title: String,
    val sourceType: String,
    val status: String,
    val createdAt: String
)

data class BittuKnowledgeSearchResult(
    val documentTitle: String,
    val projectTag: String,
    val chunkIndex: Int,
    val content: String
)

typealias KnowledgeDocumentsLoadCallback = (List<BittuKnowledgeDocument>, String?) -> Unit
typealias KnowledgeSearchCallback = (List<BittuKnowledgeSearchResult>, String?) -> Unit
