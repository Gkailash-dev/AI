package com.nestfinder.voice.util

/** Small text helpers shared by the contact and app matchers. Safe for Latin and Tamil script. */
object TextMatch {
    private val nonWord = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    fun normalize(s: String): String = s.lowercase().replace(nonWord, " ").trim()

    fun tokens(s: String): List<String> = normalize(s).split(' ').filter { it.isNotEmpty() }

    /** Classic Levenshtein edit distance. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Edits tolerated for a token of this length when speech recognition mangles a name. */
    fun fuzzyBudget(len: Int): Int = when {
        len >= 7 -> 2
        len >= 4 -> 1
        else -> 0
    }
}
