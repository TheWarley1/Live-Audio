package com.example.liveaudio.keywords

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.*

data class KeywordMatch(
    val keyword: String,
    val count: Int,
    val positions: List<Int> = emptyList()
)

data class KeywordStats(
    val totalWords: Int,
    val matches: Map<String, KeywordMatch>
)

class KeywordTracker(
    private val keywords: List<String> = emptyList(),
    private val caseSensitive: Boolean = false
) {

    private val _keywordStats = MutableStateFlow(KeywordStats(0, emptyMap()))
    val keywordStats: StateFlow<KeywordStats> = _keywordStats

    private val allText = StringBuilder()
    private val keywordCounts = mutableMapOf<String, MutableList<Int>>()

    init {
        keywords.forEach { keyword ->
            keywordCounts[keyword] = mutableListOf()
        }
    }

    fun processText(text: String) {
        val searchText = if (caseSensitive) text else text.lowercase(Locale.getDefault())
        val startPosition = allText.length
        allText.append(text).append(" ")

        keywords.forEach { keyword ->
            val searchKeyword = if (caseSensitive) keyword else keyword.lowercase(Locale.getDefault())
            findKeywordOccurrences(searchText, searchKeyword, startPosition)
        }

        updateStats()
    }

    private fun findKeywordOccurrences(text: String, keyword: String, offset: Int) {
        var index = 0
        while (index < text.length) {
            val position = text.indexOf(keyword, index)
            if (position == -1) break

            val isWholeWord = isWholeWordMatch(text, position, keyword.length)
            if (isWholeWord) {
                keywordCounts[keyword]?.add(offset + position)
            }

            index = position + 1
        }
    }

    private fun isWholeWordMatch(text: String, position: Int, length: Int): Boolean {
        val before = if (position > 0) text[position - 1] else ' '
        val after = if (position + length < text.length) text[position + length] else ' '

        return !before.isLetterOrDigit() && !after.isLetterOrDigit()
    }

    private fun updateStats() {
        val matches = keywordCounts.mapValues { (keyword, positions) ->
            KeywordMatch(
                keyword = keyword,
                count = positions.size,
                positions = positions
            )
        }

        val words = allText.toString().split(Regex("\\s+")).filter { it.isNotBlank() }

        _keywordStats.value = KeywordStats(
            totalWords = words.size,
            matches = matches
        )
    }

    fun getHighlightedText(): String {
        return allText.toString()
    }

    fun reset() {
        allText.clear()
        keywordCounts.forEach { (_, positions) -> positions.clear() }
        updateStats()
    }

    fun updateKeywords(newKeywords: List<String>) {
        keywordCounts.clear()
        newKeywords.forEach { keyword ->
            keywordCounts[keyword] = mutableListOf()
        }

        val fullText = allText.toString()
        reset()
        processText(fullText)
    }

    fun exportResults(): String {
        val stats = _keywordStats.value
        return buildString {
            appendLine("=== Keyword Analysis ===")
            appendLine("Total Words: ${stats.totalWords}")
            appendLine()
            appendLine("Keyword Occurrences:")
            stats.matches.forEach { (keyword, match) ->
                appendLine("- $keyword: ${match.count}")
            }
        }
    }
}