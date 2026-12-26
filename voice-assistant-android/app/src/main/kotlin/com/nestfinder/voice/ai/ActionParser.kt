package com.nestfinder.voice.ai

import com.nestfinder.voice.actions.AssistantAction
import com.nestfinder.voice.actions.MessageChannel
import com.nestfinder.voice.actions.OutgoingMessage
import com.nestfinder.voice.actions.PhoneNumbers
import java.time.LocalDateTime
import java.time.format.DateTimeParseException

/** A function call exactly as Gemini returned it (untrusted). */
data class RawCall(val name: String, val args: Map<String, Any?>)

sealed interface ParseResult {
    data class Valid(val action: AssistantAction) : ParseResult
    /** Known function but bad/missing arguments. [problem] is for logs; the user gets a generic message. */
    data class Invalid(val function: String, val problem: String) : ParseResult
    /** The model needs one more detail from the user before it can act. */
    data class Ask(val question: String) : ParseResult
    /** Function name that is not in [ActionCatalog] at all. */
    data class Unsupported(val function: String) : ParseResult
}

/** Validates untrusted model output and turns it into a typed [AssistantAction]. */
object ActionParser {
    private const val MAX_NAME = 80
    private const val MAX_QUERY = 120
    private const val MAX_TITLE = 100
    private const val MAX_LABEL = 60
    private const val MAX_LOCATION = 120
    private const val MAX_DESCRIPTION = 500
    private const val MAX_MESSAGE = 600
    private const val MAX_QUESTION = 200
    private const val MAX_DESTINATION = 150
    private const val MAX_TIMER_SECONDS = 24 * 60 * 60
    private const val MAX_DURATION_MIN = 24 * 60
    private const val DEFAULT_DURATION_MIN = 60

    fun parse(call: RawCall): ParseResult {
        val a = call.args
        return when (call.name) {
            ActionCatalog.SET_FLASHLIGHT -> {
                when (text(a["state"], 10)?.lowercase()) {
                    "on", "true" -> valid(AssistantAction.SetFlashlight(true))
                    "off", "false" -> valid(AssistantAction.SetFlashlight(false))
                    else -> invalid(call, "state must be on/off")
                }
            }

            ActionCatalog.SET_ALARM -> {
                val hour = int(a["hour"]); val minute = int(a["minute"])
                when {
                    hour == null || hour !in 0..23 -> invalid(call, "hour out of range")
                    minute == null || minute !in 0..59 -> invalid(call, "minute out of range")
                    else -> valid(AssistantAction.SetAlarm(hour, minute, text(a["label"], MAX_LABEL)))
                }
            }

            ActionCatalog.GO_HOME -> valid(AssistantAction.GoHome)

            ActionCatalog.OPEN_APP -> text(a["app_name"], MAX_NAME)
                ?.let { valid(AssistantAction.OpenApp(it)) } ?: invalid(call, "app_name missing")

            ActionCatalog.PLAY_MUSIC -> text(a["query"], MAX_QUERY)
                ?.let { valid(AssistantAction.PlayMusic(it)) } ?: invalid(call, "query missing")

            ActionCatalog.CREATE_CALENDAR_EVENT -> {
                val title = text(a["title"], MAX_TITLE)
                val start = dateTime(text(a["start_time"], 40))
                val duration = int(a["duration_minutes"]) ?: DEFAULT_DURATION_MIN
                when {
                    title == null -> invalid(call, "title missing")
                    start == null -> invalid(call, "start_time must be yyyy-MM-ddTHH:mm")
                    duration !in 1..MAX_DURATION_MIN -> invalid(call, "duration out of range")
                    else -> valid(
                        AssistantAction.CreateCalendarEvent(
                            title, start, duration,
                            text(a["location"], MAX_LOCATION), text(a["description"], MAX_DESCRIPTION),
                        )
                    )
                }
            }

            ActionCatalog.MAKE_CALL -> {
                val name = text(a["contact_name"], MAX_NAME)
                val latin = text(a["contact_name_latin"], MAX_NAME)
                val rawNumber = text(a["phone_number"], 40)
                val number = rawNumber?.let { PhoneNumbers.sanitize(it) }
                when {
                    rawNumber != null && number == null -> invalid(call, "phone_number is not a plain phone number")
                    name == null && latin == null && number == null -> invalid(call, "need contact_name or phone_number")
                    else -> valid(AssistantAction.MakeCall(name, latin, number))
                }
            }

            ActionCatalog.SEND_MESSAGE -> {
                val name = text(a["contact_name"], MAX_NAME)
                val latin = text(a["contact_name_latin"], MAX_NAME)
                val rawNumber = text(a["phone_number"], 40)
                val number = rawNumber?.let { PhoneNumbers.sanitize(it) }
                val channel = when (text(a["channel"], 10)?.lowercase()) {
                    "sms" -> MessageChannel.SMS
                    "whatsapp" -> MessageChannel.WHATSAPP
                    else -> null
                }
                // Reject rather than truncate: a silently shortened message could change its meaning.
                val body = text((a["message"] as? String)?.replace(Regex("\\s+"), " "), Int.MAX_VALUE)
                when {
                    channel == null -> invalid(call, "channel must be sms/whatsapp")
                    body == null -> invalid(call, "message missing")
                    body.length > MAX_MESSAGE -> invalid(call, "message too long")
                    rawNumber != null && number == null -> invalid(call, "phone_number is not a plain phone number")
                    name == null && latin == null && number == null -> invalid(call, "need contact_name or phone_number")
                    else -> valid(AssistantAction.SendMessage(name, latin, number, OutgoingMessage(channel, body)))
                }
            }

            ActionCatalog.WEB_SEARCH -> text(a["query"], MAX_QUERY)
                ?.let { valid(AssistantAction.WebSearch(it)) } ?: invalid(call, "query missing")

            ActionCatalog.READ_NOTIFICATIONS -> valid(AssistantAction.ReadNotifications(text(a["app_name"], MAX_NAME)))

            ActionCatalog.NAVIGATE -> text(a["destination"], MAX_DESTINATION)
                ?.let { valid(AssistantAction.Navigate(it)) } ?: invalid(call, "destination missing")

            ActionCatalog.SET_TIMER -> {
                val seconds = int(a["duration_seconds"])
                if (seconds == null || seconds !in 1..MAX_TIMER_SECONDS) invalid(call, "duration out of range")
                else valid(AssistantAction.SetTimer(seconds, text(a["label"], MAX_LABEL)))
            }

            ActionCatalog.SET_REMINDER -> {
                val what = text(a["text"], MAX_TITLE)
                val at = dateTime(text(a["time"], 40))
                when {
                    what == null -> invalid(call, "text missing")
                    at == null -> invalid(call, "time must be yyyy-MM-ddTHH:mm")
                    else -> valid(AssistantAction.SetReminder(what, at))
                }
            }

            ActionCatalog.ASK_USER -> text(a["question"], MAX_QUESTION)
                ?.let { ParseResult.Ask(it) } ?: invalid(call, "question missing")

            else -> ParseResult.Unsupported(call.name)
        }
    }

    private fun valid(a: AssistantAction) = ParseResult.Valid(a)
    private fun invalid(c: RawCall, why: String) = ParseResult.Invalid(c.name, why)

    /** Trims, strips control characters, caps length. Returns null for blank/non-string input. */
    internal fun text(v: Any?, max: Int): String? {
        val s = (v as? String) ?: return null
        val cleaned = s.filter { !it.isISOControl() || it == ' ' }.trim()
        if (cleaned.isEmpty()) return null
        return cleaned.take(max)
    }

    /** Accepts Int/Long/Double (whole) and numeric strings; rejects fractions and junk. */
    internal fun int(v: Any?): Int? = when (v) {
        is Int -> v
        is Long -> v.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        is Double -> v.takeIf { it == Math.rint(it) && it in -1e9..1e9 }?.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }

    internal fun dateTime(s: String?): LocalDateTime? {
        if (s == null) return null
        return try {
            LocalDateTime.parse(s.trim().removeSuffix("Z").take(19).let { if (it.length == 16) "$it:00" else it })
        } catch (_: DateTimeParseException) {
            null
        }?.takeIf { it.year in 2000..2100 }
    }
}
