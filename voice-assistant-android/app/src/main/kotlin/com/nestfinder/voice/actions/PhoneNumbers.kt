package com.nestfinder.voice.actions

/** Phone-number validation, normalisation and emergency-number protection. */
object PhoneNumbers {

    private val tamilDigits = "௦௧௨௩௪௫௬௭௮௯"

    private val spokenDigits = mapOf(
        "zero" to '0', "oh" to '0', "o" to '0', "one" to '1', "two" to '2', "three" to '3',
        "four" to '4', "five" to '5', "six" to '6', "seven" to '7', "eight" to '8', "nine" to '9',
        "பூஜ்யம்" to '0', "பூஜ்ஜியம்" to '0', "ஒன்று" to '1', "ஒன்னு" to '1', "இரண்டு" to '2', "ரெண்டு" to '2',
        "மூன்று" to '3', "மூணு" to '3', "நான்கு" to '4', "நாலு" to '4', "ஐந்து" to '5', "அஞ்சு" to '5',
        "ஆறு" to '6', "ஏழு" to '7', "எட்டு" to '8', "ஒன்பது" to '9', "ஒம்பது" to '9',
    )

    /**
     * Numbers the assistant must never dial. Short service codes (<= 3 digits) are blocked wholesale
     * because no ordinary subscriber number is that short.
     */
    private val emergencyNumbers = setOf(
        "100", "101", "102", "108", "112", "181", "1091", "1098", // India
        "911", "999", "000", "110", "119", "122", "123", "190", "191", "192", "193", "199", // other regions
    )

    private val emergencyWords = setOf(
        "police", "ambulance", "emergency", "firefighter", "firefighters", "fire brigade", "fire department",
        "fire service", "காவல்", "காவல்துறை", "போலீஸ்", "ஆம்புலன்ஸ்", "அவசரம்", "அவசர", "தீயணைப்பு",
    )

    /** Converts spoken digits ("nine eight seven") and Tamil numerals to ASCII digits, leaving other text alone. */
    fun fromSpoken(raw: String): String {
        val mapped = raw.split(Regex("\\s+")).joinToString(" ") { token ->
            spokenDigits[token.lowercase().trim(',', '.')]?.toString() ?: token
        }
        return mapped.map { c ->
            val i = tamilDigits.indexOf(c)
            if (i >= 0) ('0' + i) else c
        }.joinToString("")
    }

    /**
     * Returns a dialable number (digits with an optional leading '+'), or null if [raw] is not a plain phone
     * number. Rejects USSD/MMI codes (* and #), letters, and implausible lengths.
     */
    fun sanitize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = fromSpoken(raw.trim()).removePrefix("tel:").trim()
        if (!text.matches(Regex("^\\+?[0-9\\s\\-().]+$"))) return null
        val digits = text.filter { it.isDigit() }
        if (digits.length !in 3..15) return null
        return if (text.startsWith("+")) "+$digits" else digits
    }

    /** True if dialing [number] could reach emergency services; fails safe on anything unparseable. */
    fun isEmergency(number: String): Boolean {
        val digits = number.filter { it.isDigit() }
        if (digits.isEmpty()) return true
        if (digits.length <= 3) return true
        if (digits in emergencyNumbers) return true
        // "0112", "00112": national / international access prefixes
        val stripped = digits.trimStart('0')
        if (stripped.isNotEmpty() && stripped != digits && stripped in emergencyNumbers) return true
        // "+91 112", "+1 911", "0091 100": country code followed by an emergency number
        if (number.trim().startsWith("+") || digits.startsWith("00")) {
            val noAccess = if (digits.startsWith("00")) digits.drop(2) else digits
            for (cc in 1..3) {
                val rest = noAccess.drop(cc)
                if (rest.isNotEmpty() && (rest in emergencyNumbers || rest.length <= 3)) return true
            }
        }
        return false
    }

    /** True if the spoken contact/name text asks for emergency services rather than a person. */
    fun isEmergencyName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val text = name.lowercase()
        val tokens = text.split(Regex("[^\\p{L}\\p{M}]+")).filter { it.isNotEmpty() }.toSet()
        return emergencyWords.any { w ->
            when {
                w.contains(' ') -> text.contains(w)
                // Tamil is agglutinative ("போலீசை"), so match inflected prefixes; Latin words match whole tokens.
                w.any { it.code > 0x0B00 } -> tokens.any { it.startsWith(w) }
                else -> w in tokens
            }
        }
    }

    /** "9 8 7 6 5 4 3 2 1 0" for text-to-speech so digits are read one by one. */
    fun speakable(number: String): String = number.filter { it.isDigit() || it == '+' }
        .map { if (it == '+') "plus" else it.toString() }.joinToString(" ")

    /** Masked form for storage/display of history: keeps only the last four digits. */
    fun mask(number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.length <= 4) "••••" else "••••" + digits.takeLast(4)
    }

    fun lastFour(number: String): String = number.filter { it.isDigit() }.takeLast(4)

    /** Compares two numbers ignoring formatting and country code (last 10 digits). */
    fun sameNumber(a: String, b: String): Boolean {
        val da = a.filter { it.isDigit() }.takeLast(10)
        val db = b.filter { it.isDigit() }.takeLast(10)
        return da.isNotEmpty() && da == db
    }
}
