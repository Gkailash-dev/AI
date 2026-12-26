package com.nestfinder.voice

import com.nestfinder.voice.actions.AssistantAction
import com.nestfinder.voice.actions.CallTarget
import com.nestfinder.voice.actions.MessageChannel
import com.nestfinder.voice.actions.OutgoingMessage
import com.nestfinder.voice.actions.ReplyParser
import com.nestfinder.voice.ai.ActionCatalog
import com.nestfinder.voice.ai.ActionParser
import com.nestfinder.voice.ai.ParseResult
import com.nestfinder.voice.ai.RawCall
import com.nestfinder.voice.util.AssistantLanguage
import com.nestfinder.voice.util.Replies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ActionParserTest {
    private fun parse(name: String, vararg args: Pair<String, Any?>) = ActionParser.parse(RawCall(name, mapOf(*args)))
    private fun validAction(r: ParseResult) = (r as ParseResult.Valid).action

    @Test fun flashlight_on_and_off() {
        assertEquals(AssistantAction.SetFlashlight(true), validAction(parse("set_flashlight", "state" to "on")))
        assertEquals(AssistantAction.SetFlashlight(false), validAction(parse("set_flashlight", "state" to "OFF")))
    }

    @Test fun flashlight_rejects_other_state() {
        assertTrue(parse("set_flashlight", "state" to "blink") is ParseResult.Invalid)
        assertTrue(parse("set_flashlight") is ParseResult.Invalid)
    }

    @Test fun alarm_valid_with_label_and_numeric_variants() {
        val a = validAction(parse("set_alarm", "hour" to 6, "minute" to 30.0, "label" to "  gym ")) as AssistantAction.SetAlarm
        assertEquals(6, a.hour); assertEquals(30, a.minute); assertEquals("gym", a.alarmLabel)
        val b = validAction(parse("set_alarm", "hour" to "7", "minute" to 0L)) as AssistantAction.SetAlarm
        assertEquals(7, b.hour)
    }

    @Test fun alarm_rejects_out_of_range_and_fractions() {
        assertTrue(parse("set_alarm", "hour" to 24, "minute" to 0) is ParseResult.Invalid)
        assertTrue(parse("set_alarm", "hour" to -1, "minute" to 0) is ParseResult.Invalid)
        assertTrue(parse("set_alarm", "hour" to 6, "minute" to 60) is ParseResult.Invalid)
        assertTrue(parse("set_alarm", "hour" to 6.5, "minute" to 0) is ParseResult.Invalid)
        assertTrue(parse("set_alarm", "hour" to 6) is ParseResult.Invalid)
    }

    @Test fun open_app_and_music_require_text() {
        assertEquals(AssistantAction.OpenApp("WhatsApp"), validAction(parse("open_app", "app_name" to "WhatsApp")))
        assertTrue(parse("open_app", "app_name" to "   ") is ParseResult.Invalid)
        assertEquals(AssistantAction.PlayMusic("Ilayaraja hits"), validAction(parse("play_music", "query" to "Ilayaraja hits")))
        assertTrue(parse("play_music", "query" to 42) is ParseResult.Invalid)
    }

    @Test fun text_is_stripped_of_control_characters_and_capped() {
        val a = validAction(parse("open_app", "app_name" to "What\u0000s\nApp" + "x".repeat(300))) as AssistantAction.OpenApp
        assertTrue(a.appName.none { it.isISOControl() })
        assertEquals(80, a.appName.length)
    }

    @Test fun calendar_valid_defaults_duration() {
        val a = validAction(parse("create_calendar_event", "title" to "Dentist", "start_time" to "2026-12-21T16:00")) as AssistantAction.CreateCalendarEvent
        assertEquals(LocalDateTime.of(2026, 12, 21, 16, 0), a.start)
        assertEquals(60, a.durationMinutes)
    }

    @Test fun calendar_accepts_seconds_and_rejects_bad_dates_and_durations() {
        assertTrue(parse("create_calendar_event", "title" to "x", "start_time" to "2026-12-21T16:00:00") is ParseResult.Valid)
        assertTrue(parse("create_calendar_event", "title" to "x", "start_time" to "tomorrow 4pm") is ParseResult.Invalid)
        assertTrue(parse("create_calendar_event", "title" to "x", "start_time" to "1970-01-01T00:00") is ParseResult.Invalid)
        assertTrue(parse("create_calendar_event", "title" to "x", "start_time" to "2026-12-21T16:00", "duration_minutes" to 0) is ParseResult.Invalid)
        assertTrue(parse("create_calendar_event", "start_time" to "2026-12-21T16:00") is ParseResult.Invalid)
    }

    @Test fun call_needs_a_target() {
        assertTrue(parse("make_call") is ParseResult.Invalid)
        val byName = validAction(parse("make_call", "contact_name" to "Ravi")) as AssistantAction.MakeCall
        assertEquals("Ravi", byName.contactName)
        val byNumber = validAction(parse("make_call", "phone_number" to "98765 43210")) as AssistantAction.MakeCall
        assertEquals("9876543210", byNumber.phoneNumber)
    }

    @Test fun call_rejects_ussd_and_garbage_numbers() {
        assertTrue(parse("make_call", "phone_number" to "*#06#") is ParseResult.Invalid)
        assertTrue(parse("make_call", "phone_number" to "**21*9876543210#") is ParseResult.Invalid)
        assertTrue(parse("make_call", "phone_number" to "call me maybe") is ParseResult.Invalid)
        assertTrue(parse("make_call", "phone_number" to "12") is ParseResult.Invalid)
    }

    @Test fun message_needs_channel_recipient_and_body() {
        val m = validAction(parse("send_message", "channel" to "WhatsApp", "message" to " Dinner\nat 8 ", "contact_name" to "Ravi")) as AssistantAction.SendMessage
        assertEquals(OutgoingMessage(MessageChannel.WHATSAPP, "Dinner at 8"), m.message)
        assertEquals("Ravi", m.contactName)
        assertTrue(parse("send_message", "channel" to "sms", "message" to "hi") is ParseResult.Invalid)
        assertTrue(parse("send_message", "channel" to "sms", "message" to "  ", "contact_name" to "Ravi") is ParseResult.Invalid)
        assertTrue(parse("send_message", "channel" to "email", "message" to "hi", "contact_name" to "Ravi") is ParseResult.Invalid)
        assertTrue(parse("send_message", "channel" to "sms", "message" to "hi", "phone_number" to "*121#") is ParseResult.Invalid)
    }

    @Test fun long_message_is_rejected_not_truncated() {
        assertTrue(parse("send_message", "channel" to "sms", "message" to "a".repeat(600), "contact_name" to "R") is ParseResult.Valid)
        assertTrue(parse("send_message", "channel" to "sms", "message" to "a".repeat(601), "contact_name" to "R") is ParseResult.Invalid)
    }

    @Test fun message_confirmation_reads_back_recipient_and_full_text() {
        val body = "Running late, start without me"
        for (l in AssistantLanguage.entries) {
            val p = Replies.confirmMessage(l, CallTarget("Priya", "9000000003", null), OutgoingMessage(MessageChannel.SMS, body))
            assertTrue(p.contains("Priya") && p.contains("0003") && p.contains(body))
        }
    }

    @Test fun web_search_needs_a_query() {
        assertEquals(AssistantAction.WebSearch("weather Chennai"), validAction(parse("web_search", "query" to "weather Chennai")))
        assertTrue(parse("web_search") is ParseResult.Invalid)
    }

    @Test fun ask_user_becomes_a_follow_up_not_an_action() {
        assertEquals(ParseResult.Ask("What should it say?"), parse("ask_user", "question" to "What should it say?"))
        assertTrue(parse("ask_user") is ParseResult.Invalid)
    }

    @Test fun only_a_whole_cancel_aborts_a_follow_up() {
        for (t in listOf("cancel", "Never mind.", "ரத்து")) assertTrue(t, ReplyParser.isCancel(t))
        for (t in listOf("don't wait for me", "cancel the meeting tomorrow", "no I won't come", "stop by at 8")) assertTrue(t, !ReplyParser.isCancel(t))
    }

    @Test fun go_home_takes_no_arguments_and_ignores_extras() {
        assertEquals(AssistantAction.GoHome, validAction(parse("go_home")))
        assertEquals(AssistantAction.GoHome, validAction(parse("go_home", "package" to "com.whatsapp")))
    }

    @Test fun unknown_functions_are_unsupported_never_executed() {
        for (name in listOf("run_shell", "send_sms", "delete_all_files", "set_flashlight; rm -rf", "")) {
            assertTrue("$name should be unsupported", parse(name, "command" to "ls") is ParseResult.Unsupported)
        }
    }

    @Test fun every_declared_function_is_known_to_the_parser() {
        for (name in ActionCatalog.names) assertTrue("$name is declared but not handled", parse(name) !is ParseResult.Unsupported)
        val declared = ActionCatalog.declarations()
        assertEquals(ActionCatalog.names, (0 until declared.length()).map { declared.getJSONObject(it).getString("name") }.toSet())
    }
}
