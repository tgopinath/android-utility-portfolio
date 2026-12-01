package com.yourstudio.shared.core.tool

import java.text.Normalizer
import java.util.Locale

/**
 * Instant, offline tool search. Ranks title matches above keyword/alias matches and
 * prefix matches above substring matches. Every query word must match somewhere. The whole
 * query appearing as a phrase earns a bonus, so word order counts ("jpg to pdf" vs "pdf to jpg").
 */
object ToolSearch {

    fun search(tools: List<ToolDefinition>, query: String, category: ToolCategory? = null): List<ToolDefinition> {
        val pool = if (category == null) tools else tools.filter { it.category.id == category.id }
        val words = normalize(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return pool
        return pool
            .mapNotNull { tool -> score(tool, words)?.let { tool to it } }
            .sortedWith(compareByDescending<Pair<ToolDefinition, Int>> { it.second }.thenBy { it.first.title })
            .map { it.first }
    }

    private fun score(tool: ToolDefinition, words: List<String>): Int? {
        val titleWords = normalize(tool.title).split(' ')
        val title = normalize(tool.title)
        val extras = (tool.keywords + tool.category.label).map(::normalize)
        val description = normalize(tool.description)
        var total = 0
        for (w in words) {
            total += when {
                titleWords.any { it.startsWith(w) } -> 100
                title.contains(w) -> 60
                extras.any { k -> k.split(' ').any { it.startsWith(w) } } -> 50
                extras.any { it.contains(w) } -> 30
                description.contains(w) -> 10
                else -> return null
            }
        }
        val phrase = words.joinToString(" ")
        if (words.size > 1 && (title.contains(phrase) || extras.any { it.contains(phrase) })) total += 40
        return total
    }

    internal fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9₹%]+"), " ")
            .trim()
}
