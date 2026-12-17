package com.theveloper.pixelplay.data.search

import java.text.Normalizer

/**
 * How well a song, artist, album or playlist matches what was typed in the search bar.
 *
 * Pure Kotlin, no Android: accents and case are ignored ("perche" finds "Perché"), every word of
 * the query can be in any field ("queen bohemian" finds "Bohemian Rhapsody" by Queen), and small
 * typos are forgiven ("bohemain" still finds it). The score orders the results: the name equal to
 * the query first, then names that start with it, then the rest.
 */
object SearchRanker {

    /** The whole name is the query. */
    const val EXACT = 100
    /** The name starts with the query. */
    const val PREFIX = 90
    /** The query is whole words inside the name ("halo" in "Bright Halo"). */
    const val WORD = 80
    /** A secondary field (the artist of a song, say) is exactly the query. */
    const val SECONDARY_EXACT = 75
    /** A word of the name starts with the query ("queen" in "Queens"). */
    const val WORD_PREFIX = 70
    /** The query is somewhere inside the name. */
    const val CONTAINS = 60
    /** The best score that word-by-word matching can give. */
    const val WORDS_MAX = 54
    /** Below this, a result found only by the typo-tolerant scan is noise. */
    const val MIN_FUZZY = 24

    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")

    /** Lower case, without accents, every run of punctuation and spaces turned into one space. */
    fun fold(text: String): String {
        if (text.isEmpty()) return ""
        val lower = text.lowercase()
            .replace("ß", "ss")
            .replace("æ", "ae")
            .replace("œ", "oe")
            .replace("ø", "o")
            .replace("ł", "l")
            .replace('&', ' ')
        val stripped = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(COMBINING_MARKS, "")
        return stripped.replace(NON_ALPHANUMERIC, " ").trim()
    }

    fun words(folded: String): List<String> =
        if (folded.isEmpty()) emptyList() else folded.split(' ').filter { it.isNotEmpty() }

    /** A name folded once, to score it against many queries without folding it again. */
    class Field(raw: String) {
        val folded: String = fold(raw)
        val words: List<String> = words(folded)
    }

    /** A query folded once, to score it against many names. */
    class Query(raw: String) {
        val folded: String = fold(raw)
        val words: List<String> = words(folded)
        val isEmpty: Boolean get() = folded.isEmpty()
    }

    fun score(query: String, primary: String, vararg secondary: String): Int =
        score(Query(query), Field(primary), secondary.map(::Field))

    /**
     * 0 when the result does not match. [primary] is the name shown big (a title, an artist's
     * name); [secondary] are the fields under it (artist, album), worth less.
     */
    fun score(query: Query, primary: Field, secondary: List<Field> = emptyList()): Int {
        if (query.isEmpty) return 0
        val q = query.folded
        val p = primary.folded

        val phrase = when {
            p.isEmpty() -> 0
            p == q -> EXACT
            p.startsWith(q) -> PREFIX
            p.contains(" $q ") || p.endsWith(" $q") -> WORD
            p.contains(" $q") -> WORD_PREFIX
            q.length >= 2 && p.contains(q) -> CONTAINS
            else -> 0
        }
        if (phrase == EXACT || phrase == PREFIX) return phrase

        val secondaryExact = if (secondary.any { it.folded == q }) SECONDARY_EXACT else 0
        val byWords = wordsScore(query.words, primary, secondary)
        return maxOf(phrase, secondaryExact, byWords)
    }

    /**
     * Every word of the query must match a word of some field: the same word, its start, the
     * word with a typo or two, or (from three letters) a piece of it. Words found in the name
     * count more than words found in the artist or album.
     */
    private fun wordsScore(queryWords: List<String>, primary: Field, secondary: List<Field>): Int {
        if (queryWords.isEmpty()) return 0
        var total = 0.0
        var inPrimary = 0
        for (word in queryWords) {
            val inName = bestWordMatch(word, primary.words)
            val inOthers = secondary.maxOfOrNull { bestWordMatch(word, it.words) } ?: 0.0
            val best = maxOf(inName, inOthers * 0.75)
            if (best <= 0.0) return 0
            if (inName > 0.0) inPrimary++
            total += best
        }
        val average = total / queryWords.size
        // A query that is only about the artist (all words in secondary) still matches, lower.
        val nameShare = inPrimary.toDouble() / queryWords.size
        return (WORDS_MAX * average * (0.7 + 0.3 * nameShare)).toInt().coerceAtLeast(1)
    }

    private fun bestWordMatch(queryWord: String, candidates: List<String>): Double {
        var best = 0.0
        for (word in candidates) {
            val match = wordMatch(queryWord, word)
            if (match > best) {
                best = match
                if (best >= 1.0) return best
            }
        }
        return best
    }

    /** 1 = same word; 0.9 = start of the word; 0.7/0.6 = with a typo; 0.45 = inside the word. */
    fun wordMatch(queryWord: String, word: String): Double {
        if (queryWord == word) return 1.0
        if (word.startsWith(queryWord)) return 0.9
        val allowed = allowedTypos(queryWord.length)
        if (allowed > 0) {
            if (kotlin.math.abs(word.length - queryWord.length) <= allowed &&
                editDistance(queryWord, word, allowed) <= allowed
            ) return 0.7
            // The word is still being typed: compare with the start of the longer word.
            if (word.length > queryWord.length &&
                editDistance(queryWord, word.substring(0, queryWord.length), allowed) <= allowed
            ) return 0.6
        }
        if (queryWord.length >= 3 && word.contains(queryWord)) return 0.45
        return 0.0
    }

    /** One typo from four letters, two from eight: shorter words must be right. */
    fun allowedTypos(length: Int): Int = when {
        length >= 8 -> 2
        length >= 4 -> 1
        else -> 0
    }

    /**
     * Edits between [a] and [b] (insert, delete, replace, swap two neighbours), or [max] + 1 as
     * soon as it is clear there are more than [max].
     */
    fun editDistance(a: String, b: String, max: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous2 = IntArray(b.length + 1)
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    value = minOf(value, previous2[j - 2] + 1)
                }
                current[j] = value
                if (value < rowMin) rowMin = value
            }
            if (rowMin > max) return max + 1
            val recycled = previous2
            previous2 = previous
            previous = current
            current = recycled
        }
        return previous[b.length].coerceAtMost(max + 1)
    }
}
