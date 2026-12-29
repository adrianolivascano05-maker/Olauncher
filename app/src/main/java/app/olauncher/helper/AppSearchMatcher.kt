package app.olauncher.helper

import java.text.Normalizer

private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
private val separatorsRegex = Regex("[-_+,.`'\\s\\p{Z}]")

/**
 * True if [appLabel] matches [query] for the app-drawer search: either a plain
 * case-insensitive substring match, or a match once both sides are normalised
 * (diacritics stripped, separator characters removed) — e.g. "cafe" matches
 * "Café", and "googlemaps" matches "Google Maps".
 */
fun appLabelMatches(appLabel: String, query: CharSequence): Boolean {
    if (appLabel.contains(query.trim(), true)) return true
    val normalizedQuery = query.normalizeForSearch()
    return normalizedQuery.isNotEmpty() && appLabel.normalizeForSearch().contains(normalizedQuery, true)
}

private fun CharSequence.normalizeForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(diacriticsRegex, "")
        .replace(separatorsRegex, "")

/**
 * An app's name made ready for the search once, so nothing is normalised again on every key
 * press: lower case, no accents, split into words. [otherName] is the app's real name when
 * the person renamed it, so it is still found by the name it has everywhere else.
 */
class SearchKey(label: String, otherName: String? = null) {
    private val name = Name(label)
    private val other = otherName?.takeIf { it.isNotBlank() && !it.equals(label, ignoreCase = true) }?.let { Name(it) }

    /**
     * How well this app answers [query]; 0 when it does not. Higher is better: a name that
     * starts with what was typed, then a later word that does (or the words' initials), then
     * a match anywhere. A match on the real name of a renamed app ranks just under the same
     * kind of match on the name shown.
     */
    fun score(query: SearchQuery): Int {
        val shown = name.score(query)
        val real = other?.score(query) ?: 0
        return maxOf(shown * 2, real * 2 - 1, 0)
    }

    private class Name(label: String) {
        private val raw = label.lowercase()
        private val words = Normalizer.normalize(label, Normalizer.Form.NFD)
            .replace(diacriticsRegex, "")
            .lowercase()
            .split(separatorsRegex)
            .filter { it.isNotEmpty() }
        private val compact = words.joinToString("")
        /** The name from its second word on, from its third, and so on. */
        private val tails = (1 until words.size).map { words.subList(it, words.size).joinToString("") }
        private val initials = if (words.size > 1) words.joinToString("") { it.take(1) } else ""

        fun score(query: SearchQuery): Int {
            val q = query.compact
            if (q.isEmpty()) return if (query.raw.isNotEmpty() && raw.contains(query.raw)) CONTAINS else 0
            return when {
                compact.startsWith(q) -> STARTS
                tails.any { it.startsWith(q) } -> WORD
                q.length > 1 && initials.startsWith(q) -> WORD
                compact.contains(q) || raw.contains(query.raw) -> CONTAINS
                else -> 0
            }
        }
    }

    private companion object {
        const val STARTS = 3
        const val WORD = 2
        const val CONTAINS = 1
    }
}

/** What was typed, made ready the same way as a [SearchKey]. */
class SearchQuery(text: CharSequence) {
    val raw: String = text.trim().toString().lowercase()
    val compact: String = text.normalizeForSearch().lowercase()
}
