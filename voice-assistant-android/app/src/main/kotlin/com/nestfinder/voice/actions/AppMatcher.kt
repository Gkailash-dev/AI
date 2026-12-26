package com.nestfinder.voice.actions

import com.nestfinder.voice.util.TextMatch

data class InstalledApp(val label: String, val packageName: String)

/** Finds the installed launcher app that best matches a spoken app name. */
object AppMatcher {
    private const val MIN_SCORE = 40

    /** Spoken name -> alternative launcher labels commonly used on Android. */
    private val aliases: Map<String, List<String>> = mapOf(
        "maps" to listOf("google maps", "maps"),
        "map" to listOf("google maps", "maps"),
        "browser" to listOf("chrome", "firefox", "browser", "samsung internet"),
        "internet" to listOf("chrome", "samsung internet", "browser"),
        "web" to listOf("chrome", "browser"),
        "play store" to listOf("google play store", "play store"),
        "store" to listOf("google play store", "play store"),
        "photos" to listOf("google photos", "photos", "gallery"),
        "gallery" to listOf("gallery", "google photos", "photos"),
        "dialer" to listOf("phone", "dialer"),
        "phone" to listOf("phone", "dialer"),
        "sms" to listOf("messages", "messaging"),
        "texts" to listOf("messages", "messaging"),
        "message" to listOf("messages", "messaging"),
        "mail" to listOf("gmail", "email", "mail"),
        "email" to listOf("gmail", "email", "mail"),
        "music" to listOf("spotify", "youtube music", "music"),
        "video" to listOf("youtube"),
        "settings" to listOf("settings"),
        "camera" to listOf("camera"),
        "clock" to listOf("clock"),
        "calendar" to listOf("calendar", "google calendar"),
        "calculator" to listOf("calculator"),
        "whatsapp" to listOf("whatsapp"),
        "insta" to listOf("instagram"),
        "fb" to listOf("facebook"),
        "gpay" to listOf("google pay", "gpay"),
        "google pay" to listOf("google pay", "gpay"),
        "drive" to listOf("google drive", "drive"),
    )

    fun score(query: String, label: String): Int {
        val q = TextMatch.normalize(query)
        val l = TextMatch.normalize(label)
        if (q.isEmpty() || l.isEmpty()) return 0
        if (q == l) return 100
        // Recognisers often split or join words ("whats app" vs "WhatsApp"): compare with spaces removed.
        val qs = q.replace(" ", "")
        val ls = l.replace(" ", "")
        if (qs == ls) return 95
        if (l.startsWith("$q ") || q.startsWith("$l ")) return 85
        val qt = q.split(' ')
        val lt = l.split(' ')
        if (qt.all { it in lt }) return 75
        if (qt.all { qtok -> lt.any { it.startsWith(qtok) } }) return 65
        if (q.length >= 3 && l.contains(q)) return 55
        val fuzzy = qt.all { qtok ->
            lt.any { ltok -> TextMatch.distance(qtok, ltok) <= TextMatch.fuzzyBudget(minOf(qtok.length, ltok.length)) }
        }
        if (fuzzy) return 40
        return if (qs.length >= 4 && TextMatch.distance(qs, ls) <= TextMatch.fuzzyBudget(minOf(qs.length, ls.length))) 40 else 0
    }

    fun best(query: String, apps: List<InstalledApp>, excludePackage: String? = null): InstalledApp? {
        val key = TextMatch.normalize(query)
        if (key.isEmpty()) return null
        val queries = listOf(key) + (aliases[key] ?: emptyList())
        return apps.asSequence()
            .filter { it.packageName != excludePackage }
            .map { app ->
                val s = queries.mapIndexed { i, q -> score(q, app.label) - if (i == 0) 0 else 5 }.max()
                app to s
            }
            .filter { it.second >= MIN_SCORE }
            .sortedWith(compareByDescending<Pair<InstalledApp, Int>> { it.second }.thenBy { it.first.label.length })
            .firstOrNull()?.first
    }
}
