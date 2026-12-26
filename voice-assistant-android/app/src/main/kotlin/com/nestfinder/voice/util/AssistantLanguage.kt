package com.nestfinder.voice.util

import java.util.Locale

/** The two languages the assistant understands and speaks. */
enum class AssistantLanguage(val tag: String, val displayName: String, val nativeName: String) {
    ENGLISH_INDIA("en-IN", "English (India)", "English (India)"),
    TAMIL("ta-IN", "Tamil", "தமிழ்");

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        fun fromTag(tag: String?): AssistantLanguage =
            entries.firstOrNull { it.tag == tag } ?: ENGLISH_INDIA
    }
}

/** Picks the English or Tamil variant of a message. */
fun AssistantLanguage.pick(en: String, ta: String): String =
    if (this == AssistantLanguage.TAMIL) ta else en
