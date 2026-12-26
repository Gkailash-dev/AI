package com.nestfinder.voice.actions

import com.nestfinder.voice.util.TextMatch

/** One phone number row from the contacts database. */
data class ContactEntry(val contactId: Long, val displayName: String, val number: String, val typeLabel: String?)

/** A concrete (contact, number) the user could mean. */
data class ContactCandidate(val contactId: Long, val name: String, val number: String, val typeLabel: String?) {
    fun toTarget() = CallTarget(name, number, typeLabel)
}

sealed interface ContactResolution {
    data object NotFound : ContactResolution
    data class Single(val candidate: ContactCandidate) : ContactResolution
    data class Multiple(val candidates: List<ContactCandidate>) : ContactResolution
}

/**
 * Matches a spoken name against the user's contacts. Deliberately conservative: when more than one
 * contact (or more than one number) is plausible it reports [ContactResolution.Multiple] so the user
 * is asked, rather than guessing who to call.
 */
object ContactMatcher {
    const val MIN_SCORE = 40
    const val MAX_CANDIDATES = 5
    private const val EXACT_TIER = 90
    private const val CLOSE_BAND = 10

    /** 0 = no match, 100 = exact. */
    fun score(query: String, name: String): Int {
        val q = TextMatch.normalize(query)
        val n = TextMatch.normalize(name)
        if (q.isEmpty() || n.isEmpty()) return 0
        if (q == n) return 100
        val qt = q.split(' ')
        val nt = n.split(' ')
        if (qt.toSet() == nt.toSet()) return 95 // same words, different order
        if (n.startsWith("$q ")) return 80
        if (qt.all { it in nt }) return 70
        if (qt.all { qtok -> nt.any { it.startsWith(qtok) } } && q.length >= 2) return 60
        if (q.length >= 3 && n.contains(q)) return 50
        val fuzzy = qt.all { qtok ->
            nt.any { ntok -> TextMatch.distance(qtok, ntok) <= TextMatch.fuzzyBudget(minOf(qtok.length, ntok.length)) }
        }
        return if (fuzzy) 40 else 0
    }

    fun resolve(queries: List<String>, entries: List<ContactEntry>): ContactResolution {
        val usable = queries.filter { it.isNotBlank() }
        if (usable.isEmpty()) return ContactResolution.NotFound

        val scored = entries.mapNotNull { e ->
            val s = usable.maxOf { score(it, e.displayName) }
            if (s >= MIN_SCORE) e to s else null
        }
        if (scored.isEmpty()) return ContactResolution.NotFound

        val best = scored.maxOf { it.second }
        val cutoff = if (best >= EXACT_TIER) best else best - CLOSE_BAND
        val finalists = scored.filter { it.second >= cutoff }

        // Distinct (contact, number) pairs: the same number saved twice is not ambiguous.
        val candidates = mutableListOf<ContactCandidate>()
        finalists.sortedWith(compareByDescending<Pair<ContactEntry, Int>> { it.second }.thenBy { it.first.displayName })
            .forEach { (e, _) ->
                val duplicate = candidates.any { it.contactId == e.contactId && PhoneNumbers.sameNumber(it.number, e.number) }
                if (!duplicate) candidates += ContactCandidate(e.contactId, e.displayName, e.number, e.typeLabel)
            }

        return when {
            candidates.isEmpty() -> ContactResolution.NotFound
            candidates.size == 1 -> ContactResolution.Single(candidates.first())
            // Two different contact rows sharing one number (e.g. "Ravi" and "Ravi Kumar") is not ambiguous.
            candidates.map { it.number.filter(Char::isDigit).takeLast(10) }.distinct().size == 1 ->
                ContactResolution.Single(candidates.first())
            else -> ContactResolution.Multiple(candidates.take(MAX_CANDIDATES))
        }
    }
}
