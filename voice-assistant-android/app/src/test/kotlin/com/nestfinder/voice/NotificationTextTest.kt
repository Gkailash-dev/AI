package com.nestfinder.voice

import com.nestfinder.voice.notifications.NotificationItem
import com.nestfinder.voice.notifications.NotificationText
import com.nestfinder.voice.util.AssistantLanguage
import com.nestfinder.voice.util.Replies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTextTest {
    private fun n(app: String, title: String, text: String, at: Long = 0) = NotificationItem(app, title, text, at)

    @Test fun newest_first_filtered_by_app_without_blanks_or_duplicates() {
        val items = listOf(n("WhatsApp", "Ravi", "hi", 1), n("Gmail", "Bank", "statement", 3), n("WhatsApp", "Priya", "yo", 2), n("WhatsApp", "Priya", "yo", 2), n("X", "", " ", 9))
        assertEquals(listOf("Gmail", "WhatsApp", "WhatsApp"), NotificationText.select(items, null).map { it.app })
        assertEquals(listOf("Priya", "Ravi"), NotificationText.select(items, "whats app").map { it.title })
        assertTrue(NotificationText.select(items, "Instagram").isEmpty())
    }

    @Test fun one_time_codes_are_hidden_even_when_split_across_title_and_text() {
        for ((title, text) in listOf("Bank" to "482913 is your OTP", "Your verification code" to "4829 13", "SBI" to "PIN: 4821")) {
            val line = NotificationText.line(n("Messages", title, text))
            assertTrue(line, line.contains("(hidden code)")); assertFalse(line, line.contains("482"))
        }
        assertTrue(NotificationText.line(n("Messages", "Ravi", "Meet at 1830 near gate 4")).contains("1830"))
    }

    @Test fun reads_at_most_five_and_says_how_many_more() {
        val items = (1..8).map { n("App", "title$it", "x".repeat(500), it.toLong()) }
        val said = Replies.notifications(AssistantLanguage.ENGLISH_INDIA, items)
        assertTrue(said.contains("8 notifications")); assertTrue(said.contains("3 more"))
        assertFalse(said.contains("title6")); assertTrue(said.length < 4000)
    }
}
