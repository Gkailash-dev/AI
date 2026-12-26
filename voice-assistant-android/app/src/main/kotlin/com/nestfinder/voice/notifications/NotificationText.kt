package com.nestfinder.voice.notifications

data class NotificationItem(val app: String, val title: String, val text: String, val postedAt: Long)

/** Pure rules for what gets read aloud. */
object NotificationText {
    const val MAX_READ = 5
    private const val MAX_TITLE = 60
    private const val MAX_TEXT = 200

    private val secretWords = Regex("(?i)\\b(otp|code|passcode|password|pin|cvv|verification)\\b|ஓடிபி|கடவுச்சொல்")
    private val secretDigits = Regex("(?<![\\d])\\d(?:[ -]?\\d){2,7}(?![\\d])")


    /** Newest first; [appName] narrows to apps whose label matches, ignoring case and spaces. */
    fun select(items: List<NotificationItem>, appName: String?): List<NotificationItem> {
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val wanted = appName?.let(::norm).orEmpty()
        return items
            .filter { it.title.isNotBlank() || it.text.isNotBlank() }
            .filter { wanted.isEmpty() || norm(it.app).let { app -> app.isNotEmpty() && (app.contains(wanted) || wanted.contains(app)) } }
            .distinctBy { Triple(it.app, it.title, it.text) }
            .sortedByDescending { it.postedAt }
    }

    fun line(item: NotificationItem): String {
        // Judge title and text together: "Your OTP" / "482913" must still be hidden.
        val secret = secretWords.containsMatchIn(item.title + " " + item.text)
        fun clean(s: String, max: Int): String {
            val flat = s.replace(Regex("\\s+"), " ").trim()
            val safe = if (secret) secretDigits.replace(flat, "(hidden code)") else flat
            return if (safe.length > max) safe.take(max).trimEnd() + "…" else safe
        }
        return listOf(item.app, clean(item.title, MAX_TITLE), clean(item.text, MAX_TEXT)).filter { it.isNotBlank() }.joinToString(". ")
    }
}
