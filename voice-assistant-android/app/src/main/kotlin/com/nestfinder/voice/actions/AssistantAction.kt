package com.nestfinder.voice.actions

import java.time.LocalDateTime

/**
 * The complete, closed set of things the assistant can do. Gemini can only select one of these
 * (through function calling); anything else is rejected before it reaches Android APIs.
 */
sealed interface AssistantAction {
    /** Short, human-readable name shown in history and the "action taken" chip. */
    val label: String

    data class SetFlashlight(val on: Boolean) : AssistantAction {
        override val label get() = if (on) "Flashlight on" else "Flashlight off"
    }

    data class SetAlarm(val hour: Int, val minute: Int, val alarmLabel: String?) : AssistantAction {
        override val label get() = "Set alarm"
    }

    /** Returns to the home screen (hides the current app). Android does not let apps force-close other apps. */
    data object GoHome : AssistantAction {
        override val label get() = "Go to home screen"
    }

    data class OpenApp(val appName: String) : AssistantAction {
        override val label get() = "Open app"
    }

    data class PlayMusic(val query: String) : AssistantAction {
        override val label get() = "Search music"
    }

    data class CreateCalendarEvent(
        val title: String,
        val start: LocalDateTime,
        val durationMinutes: Int,
        val location: String?,
        val description: String?,
    ) : AssistantAction {
        override val label get() = "Create calendar event"
    }

    /** At least one of [contactName]/[contactNameLatin]/[phoneNumber] is present. */
    data class MakeCall(
        val contactName: String?,
        val contactNameLatin: String?,
        val phoneNumber: String?,
    ) : AssistantAction {
        override val label get() = "Call"
    }

    /** At least one of the name/number fields is present. Nothing is sent until the user says yes. */
    data class SendMessage(
        val contactName: String?,
        val contactNameLatin: String?,
        val phoneNumber: String?,
        val message: OutgoingMessage,
    ) : AssistantAction {
        override val label get() = "Send ${message.channel.title} message"
    }

    /** Reads current notifications aloud, optionally only those of one app. Read on the phone, never uploaded. */
    data class ReadNotifications(val appName: String?) : AssistantAction {
        override val label get() = "Read notifications"
    }

    data class Navigate(val destination: String) : AssistantAction {
        override val label get() = "Navigate"
    }

    data class SetTimer(val seconds: Int, val timerLabel: String?) : AssistantAction {
        override val label get() = "Set timer"
    }

    /** A notification from this app at [at] (local time). */
    data class SetReminder(val text: String, val at: LocalDateTime) : AssistantAction {
        override val label get() = "Set reminder"
    }

    data class WebSearch(val query: String) : AssistantAction {
        override val label get() = "Web search"
    }
}

enum class MessageChannel(val title: String) { SMS("SMS"), WHATSAPP("WhatsApp") }

data class OutgoingMessage(val channel: MessageChannel, val body: String)

/** A concrete, already-resolved call recipient awaiting the user's yes/no. */
data class CallTarget(val displayName: String?, val number: String, val typeLabel: String?)
