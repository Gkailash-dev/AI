package com.nestfinder.voice.actions

import com.nestfinder.voice.util.TextMatch

enum class YesNo { YES, NO, UNKNOWN }

/** Interprets short spoken follow-up answers (yes/no, "the second one") in English and Tamil. */
object ReplyParser {
    private val no = setOf(
        "no", "nope", "nah", "cancel", "stop", "don't", "dont", "never", "negative", "wrong", "abort", "not",
        "இல்லை", "இல்ல", "வேண்டாம்", "வேணாம்", "ரத்து", "நிறுத்து", "வேண்டா",
    )
    private val yes = setOf(
        "yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "confirmed", "proceed", "correct", "right",
        "affirmative", "ஆம்", "ஆமா", "ஆமாம்", "சரி", "உறுதி", "செய்", "சரிங்க", "ஓகே",
    )

    /** Negatives win over positives: "no, don't call, okay?" must never be read as yes. */
    fun yesNo(text: String): YesNo {
        val toks = TextMatch.tokens(text.replace("'", ""))
        if (toks.isEmpty()) return YesNo.UNKNOWN
        val joined = toks.joinToString(" ")
        if (toks.any { it in no } || "never mind" in joined) return YesNo.NO
        if (toks.any { it in yes } || "go ahead" in joined || "do it" in joined) return YesNo.YES
        return YesNo.UNKNOWN
    }

    private val abort = setOf("cancel", "cancel it", "cancel that", "never mind", "nevermind", "forget it", "stop", "ரத்து", "ரத்து செய்", "வேண்டாம்")

    /** For open-ended answers: only a whole-utterance cancel counts, so "don't wait for me" stays a message. */
    fun isCancel(text: String) = TextMatch.tokens(text).joinToString(" ") in abort

    private val ordinals: Map<String, Int> = mapOf(
        "1" to 1, "one" to 1, "first" to 1, "1st" to 1, "ஒன்று" to 1, "முதல்" to 1, "முதலாவது" to 1,
        "2" to 2, "two" to 2, "second" to 2, "2nd" to 2, "இரண்டு" to 2, "இரண்டாவது" to 2,
        "3" to 3, "three" to 3, "third" to 3, "3rd" to 3, "மூன்று" to 3, "மூன்றாவது" to 3,
        "4" to 4, "four" to 4, "fourth" to 4, "4th" to 4, "நான்கு" to 4, "நான்காவது" to 4,
        "5" to 5, "five" to 5, "fifth" to 5, "5th" to 5, "ஐந்து" to 5, "ஐந்தாவது" to 5,
    )

    /**
     * Returns the 0-based index of the candidate the user picked, or null if unclear. Accepts an ordinal
     * ("second", "2") or words that uniquely identify one candidate ("Ravi mobile").
     */
    fun choiceIndex(text: String, candidates: List<ContactCandidate>): Int? {
        val toks = TextMatch.tokens(text)
        if (toks.isEmpty() || candidates.isEmpty()) return null

        toks.firstNotNullOfOrNull { ordinals[it] }?.let { n -> if (n in 1..candidates.size) return n - 1 }

        val stop = setOf("the", "one", "call", "please", "number", "with", "ok", "okay", "yes")
        val words = toks.filter { it !in stop }.toSet()
        if (words.isEmpty()) return null
        val hits = candidates.mapIndexed { i, c ->
            val cw = TextMatch.tokens(c.name + " " + (c.typeLabel ?: "")).toSet()
            i to words.count { it in cw }
        }.filter { it.second > 0 }
        if (hits.isEmpty()) return null
        val top = hits.maxOf { it.second }
        val winners = hits.filter { it.second == top }
        return if (winners.size == 1) winners.first().first else null
    }
}
