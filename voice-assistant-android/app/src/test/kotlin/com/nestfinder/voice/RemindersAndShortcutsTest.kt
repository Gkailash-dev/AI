package com.nestfinder.voice

import com.nestfinder.voice.actions.AssistantAction
import com.nestfinder.voice.ai.ActionParser
import com.nestfinder.voice.ai.ParseResult
import com.nestfinder.voice.ai.RawCall
import com.nestfinder.voice.reminders.ReminderList
import com.nestfinder.voice.speech.micLevel
import com.nestfinder.voice.util.Replies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RemindersAndShortcutsTest {
    private fun parse(name: String, vararg args: Pair<String, Any?>) = ActionParser.parse(RawCall(name, mapOf(*args)))

    @Test fun navigate_timer_and_reminder_are_validated() {
        assertEquals(ParseResult.Valid(AssistantAction.Navigate("Chennai Central")), parse("navigate_to", "destination" to "Chennai Central"))
        assertEquals(ParseResult.Valid(AssistantAction.SetTimer(300, null)), parse("set_timer", "duration_seconds" to 300))
        assertEquals(
            ParseResult.Valid(AssistantAction.SetReminder("take medicine", LocalDateTime.of(2026, 12, 27, 9, 0))),
            parse("set_reminder", "text" to "take medicine", "time" to "2026-12-27T09:00"),
        )
        for (bad in listOf(parse("navigate_to"), parse("set_timer", "duration_seconds" to 0), parse("set_timer", "duration_seconds" to 86401),
            parse("set_reminder", "text" to "x", "time" to "9 o'clock"), parse("set_reminder", "time" to "2026-12-27T09:00"))) {
            assertTrue(bad is ParseResult.Invalid)
        }
    }

    @Test fun reminder_list_keeps_order_unique_ids_and_a_limit() {
        var list = ReminderList.add(emptyList(), "later", 200, 1)!!
        list = ReminderList.add(list, "sooner", 100, ReminderList.nextId(list, 1))!!
        assertEquals(listOf("sooner", "later"), list.map { it.text })
        assertEquals(2, list.map { it.id }.distinct().size)
        assertEquals(list, ReminderList.decode(ReminderList.encode(list)))
        assertTrue(ReminderList.decode("garbage").isEmpty()); assertTrue(ReminderList.decode(null).isEmpty())
        repeat(ReminderList.MAX - 2) { list = ReminderList.add(list, "r", 300, ReminderList.nextId(list, 0))!! }
        assertNull(ReminderList.add(list, "one too many", 1, 999))
    }

    @Test fun reminder_ids_are_not_reused_after_the_list_empties() {
        assertEquals(1, ReminderList.nextId(emptyList(), 0))
        assertEquals(8, ReminderList.nextId(emptyList(), 7))
    }

    @Test fun durations_and_voice_level() {
        assertEquals("1 hour 5 minutes", Replies.duration(3900))
        assertEquals("45 seconds", Replies.duration(45))
        assertEquals(0f, micLevel(-10f), 0f); assertEquals(1f, micLevel(20f), 0f); assertEquals(0f, micLevel(Float.NaN), 0f)
        assertEquals(0.5f, micLevel(4f), 0.001f)
    }
}
