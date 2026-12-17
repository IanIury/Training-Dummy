package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.model.EntityMimicryProfile
import java.text.Normalizer

data class MimicrySearchEntry(
    val entityId: String,
    val modId: String,
    val localizedName: String,
    val englishName: String,
    val category: String = "custom",
    val isLiving: Boolean = true
)

data class ModSuggestion(
    val modId: String,
    val entityCount: Int
)

data class ModAutocompleteApplyResult(
    val newQuery: String,
    val newCursorPos: Int
)

/**
 * Pure bilingual + @modid entity search & autocomplete engine for Mimicry.
 * Supports accent-insensitive matching across localized names, en_us names, and registry IDs.
 */
object MimicrySearchEngine {

    private val DIACRITICS = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalizeForSearch(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim().lowercase(), Normalizer.Form.NFD)
        return DIACRITICS.replace(decomposed, "")
    }

    /**
     * If the token immediately touching [cursorPos] starts with '@', returns the prefix
     * after '@' (empty string for bare '@'). Returns null if not currently editing a '@mod' token.
     */
    fun extractActiveModPrefix(query: String, cursorPos: Int = query.length): String? {
        if (query.isEmpty()) return null
        val safeCursor = cursorPos.coerceIn(0, query.length)
        var tokenStart = safeCursor
        while (tokenStart > 0 && !query[tokenStart - 1].isWhitespace()) {
            tokenStart--
        }
        var tokenEnd = safeCursor
        while (tokenEnd < query.length && !query[tokenEnd].isWhitespace()) {
            tokenEnd++
        }
        val token = query.substring(tokenStart, tokenEnd)
        return if (token.startsWith("@")) token.substring(1).lowercase() else null
    }

    fun applyModAutocomplete(query: String, cursorPos: Int, modId: String): ModAutocompleteApplyResult {
        val safeCursor = cursorPos.coerceIn(0, query.length)
        var tokenStart = safeCursor
        while (tokenStart > 0 && !query[tokenStart - 1].isWhitespace()) {
            tokenStart--
        }
        var tokenEnd = safeCursor
        while (tokenEnd < query.length && !query[tokenEnd].isWhitespace()) {
            tokenEnd++
        }
        val replacement = "@$modId "
        val before = query.substring(0, tokenStart)
        val after = query.substring(tokenEnd).trimStart()
        val combined = if (after.isEmpty()) before + replacement else "$before$replacement$after"
        return ModAutocompleteApplyResult(
            newQuery = combined,
            newCursorPos = (before + replacement).length
        )
    }

    fun suggestMods(
        entries: List<MimicrySearchEntry>,
        prefix: String,
        onlyLiving: Boolean = true,
        limit: Int = 8
    ): List<ModSuggestion> {
        val cleanPrefix = prefix.trim().lowercase()
        val counts = linkedMapOf<String, Int>()
        for (entry in entries) {
            if (entry.entityId == EntityMimicryProfile.DEFAULT_ID) continue
            if (onlyLiving && !entry.isLiving) continue
            if (cleanPrefix.isNotEmpty() && !entry.modId.lowercase().contains(cleanPrefix)) continue
            counts[entry.modId] = (counts[entry.modId] ?: 0) + 1
        }
        return counts.entries
            .map { ModSuggestion(it.key, it.value) }
            .sortedWith(
                compareByDescending<ModSuggestion> {
                    cleanPrefix.isNotEmpty() && it.modId.lowercase() == cleanPrefix
                }.thenByDescending {
                    cleanPrefix.isNotEmpty() && it.modId.lowercase().startsWith(cleanPrefix)
                }.thenByDescending {
                    it.modId == "minecraft"
                }.thenByDescending {
                    it.entityCount
                }.thenBy {
                    it.modId
                }
            )
            .take(limit.coerceAtLeast(1))
    }

    fun filter(
        entries: List<MimicrySearchEntry>,
        query: String,
        onlyLiving: Boolean = true,
        limit: Int = 60
    ): List<MimicrySearchEntry> {
        val rawTokens = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val modFilters = rawTokens.filter { it.startsWith("@") }
            .map { it.substring(1).lowercase() }
            .filter { it.isNotBlank() }
        val textTerms = rawTokens.filter { !it.startsWith("@") }
            .map { normalizeForSearch(it) }
            .filter { it.isNotBlank() }

        return entries.asSequence()
            .filter { entry ->
                if (onlyLiving && !entry.isLiving && entry.entityId != EntityMimicryProfile.DEFAULT_ID) {
                    return@filter false
                }
                if (modFilters.isNotEmpty()) {
                    val modLower = entry.modId.lowercase()
                    if (!modFilters.all { modLower.contains(it) }) return@filter false
                }
                if (textTerms.isEmpty()) return@filter true

                val locNorm = normalizeForSearch(entry.localizedName)
                val enNorm = normalizeForSearch(entry.englishName)
                val idNorm = normalizeForSearch(entry.entityId)
                val catNorm = normalizeForSearch(entry.category)

                textTerms.all { term ->
                    term in locNorm || term in enNorm || term in idNorm || term in catNorm
                }
            }
            .sortedWith(
                compareByDescending<MimicrySearchEntry> {
                    it.entityId == EntityMimicryProfile.DEFAULT_ID && modFilters.isEmpty() && textTerms.isEmpty()
                }.thenByDescending { entry ->
                    if (textTerms.isEmpty()) 0 else scoreMatch(entry, textTerms)
                }.thenByDescending {
                    it.modId == "minecraft"
                }.thenBy {
                    it.localizedName.lowercase()
                }
            )
            .take(limit.coerceAtLeast(1))
            .toList()
    }

    private fun scoreMatch(entry: MimicrySearchEntry, terms: List<String>): Int {
        val locNorm = normalizeForSearch(entry.localizedName)
        val enNorm = normalizeForSearch(entry.englishName)
        val pathNorm = normalizeForSearch(entry.entityId.substringAfter(':'))
        var score = 0
        for (term in terms) {
            if (locNorm == term || enNorm == term || pathNorm == term) score += 100
            else if (locNorm.startsWith(term) || enNorm.startsWith(term) || pathNorm.startsWith(term)) score += 40
            else if (term in locNorm || term in enNorm) score += 15
            else score += 5
        }
        return score
    }
}
