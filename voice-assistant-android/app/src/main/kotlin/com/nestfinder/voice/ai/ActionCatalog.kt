package com.nestfinder.voice.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * The only functions Gemini is allowed to call. Declared explicitly; [ActionParser] validates every
 * call against this list and rejects anything else.
 */
object ActionCatalog {
    const val SET_FLASHLIGHT = "set_flashlight"
    const val SET_ALARM = "set_alarm"
    const val OPEN_APP = "open_app"
    const val PLAY_MUSIC = "play_music"
    const val CREATE_CALENDAR_EVENT = "create_calendar_event"
    const val MAKE_CALL = "make_call"
    const val GO_HOME = "go_home"
    const val SEND_MESSAGE = "send_message"
    const val WEB_SEARCH = "web_search"
    const val NAVIGATE = "navigate_to"
    const val SET_TIMER = "set_timer"
    const val SET_REMINDER = "set_reminder"
    const val READ_NOTIFICATIONS = "read_notifications"
    /** Not a phone action: how the model asks for a missing detail so the app knows to listen for the answer. */
    const val ASK_USER = "ask_user"

    val names: Set<String> = setOf(SET_FLASHLIGHT, SET_ALARM, OPEN_APP, PLAY_MUSIC, CREATE_CALENDAR_EVENT, MAKE_CALL, GO_HOME, SEND_MESSAGE, WEB_SEARCH, READ_NOTIFICATIONS, NAVIGATE, SET_TIMER, SET_REMINDER, ASK_USER)

    private fun str(desc: String, enum: List<String>? = null) = JSONObject().apply {
        put("type", "STRING")
        put("description", desc)
        if (enum != null) put("enum", JSONArray(enum))
    }

    private fun int(desc: String) = JSONObject().put("type", "INTEGER").put("description", desc)

    private fun fn(name: String, desc: String, props: Map<String, JSONObject>, required: List<String>) =
        JSONObject().apply {
            put("name", name)
            put("description", desc)
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().also { p -> props.forEach { (k, v) -> p.put(k, v) } })
                put("required", JSONArray(required))
            })
        }

    /** The `functionDeclarations` array sent with every Gemini request. */
    fun declarations(): JSONArray = JSONArray().apply {
        put(JSONObject().put("name", GO_HOME).put("description",
            "Go to the phone's home screen. Use when the user asks to close, exit, hide or leave the current app, or to go home. Android cannot force-close apps, so this hides the current app. Takes no arguments."))
        put(fn(SET_FLASHLIGHT, "Turn the phone's flashlight (torch) on or off.",
            mapOf("state" to str("Desired flashlight state.", listOf("on", "off"))), listOf("state")))
        put(fn(SET_ALARM, "Set an alarm by opening the Clock app with the requested time (24-hour clock).",
            mapOf(
                "hour" to int("Hour of day, 0-23. Convert 'evening 7' to 19."),
                "minute" to int("Minute, 0-59."),
                "label" to str("Optional short alarm label."),
            ), listOf("hour", "minute")))
        put(fn(OPEN_APP, "Open an installed app by name.",
            mapOf("app_name" to str("App name as shown on an Android launcher, in Latin script where possible (e.g. 'WhatsApp', 'Google Maps').")),
            listOf("app_name")))
        put(fn(PLAY_MUSIC, "Search for and play music (song, artist, album or playlist) in Spotify.",
            mapOf("query" to str("Search text, e.g. 'Ilayaraja hits' or 'Shape of You'.")), listOf("query")))
        put(fn(CREATE_CALENDAR_EVENT, "Create a calendar event by opening the Calendar app pre-filled with details.",
            mapOf(
                "title" to str("Event title."),
                "start_time" to str("Local start date-time in ISO format yyyy-MM-dd'T'HH:mm, resolved from the current date given in the system instruction."),
                "duration_minutes" to int("Event length in minutes (default 60)."),
                "location" to str("Optional location."),
                "description" to str("Optional notes."),
            ), listOf("title", "start_time")))
        put(fn(MAKE_CALL, "Call a person from the user's contacts or a spoken phone number. The app always asks the user to confirm before dialing. Never use for emergency numbers.",
            mapOf(
                "contact_name" to str("Name of the contact exactly as spoken."),
                "contact_name_latin" to str("The same name transliterated into English/Latin letters (useful when the user speaks Tamil)."),
                "phone_number" to str("Phone number digits if the user dictated a number instead of a contact."),
            ), emptyList()))
        put(fn(SEND_MESSAGE, "Send a text message to a contact or spoken phone number by SMS or WhatsApp. The app reads it back and asks the user to confirm first. Only call this when both the recipient and the message content were given.",
            mapOf(
                "channel" to str("'whatsapp' only if the user mentions WhatsApp, otherwise 'sms'.", listOf("sms", "whatsapp")),
                "message" to str("The message to send, in the user's own words and language. Do not add, translate or embellish anything."),
                "contact_name" to str("Name of the recipient exactly as spoken."),
                "contact_name_latin" to str("The same name transliterated into English/Latin letters (useful when the user speaks Tamil)."),
                "phone_number" to str("Phone number digits if the user dictated a number instead of a contact."),
            ), listOf("channel", "message")))
        put(fn(WEB_SEARCH, "Open a web search in the browser. Use when the user asks to search, or asks a question that needs live or recent information (weather, news, prices, scores, opening hours) or that you cannot answer reliably.",
            mapOf("query" to str("Concise search query.")), listOf("query")))
        put(fn(READ_NOTIFICATIONS, "Read the phone's current notifications aloud, including new messages shown as notifications. Use for 'read my notifications', 'any new messages?' or 'what did WhatsApp say'. The app reads them on the phone; you never see their contents.",
            mapOf("app_name" to str("Only if the user names an app, e.g. 'WhatsApp'. Otherwise omit.")), emptyList()))
        put(fn(NAVIGATE, "Start directions in a maps app. Use for 'take me to', 'navigate to' or 'how do I get to'.",
            mapOf("destination" to str("Place name or address, e.g. 'Chennai Central'.")), listOf("destination")))
        put(fn(SET_TIMER, "Start a countdown timer in the Clock app, for a duration such as 'timer for 5 minutes'.",
            mapOf("duration_seconds" to int("Total length in seconds, 1-86400."), "label" to str("Optional short label.")),
            listOf("duration_seconds")))
        put(fn(SET_REMINDER, "Remind the user about something at a date and time, using a notification. Use for 'remind me to ...'. Use set_alarm only when they ask for an alarm.",
            mapOf(
                "text" to str("What to remind them about, in their own words."),
                "time" to str("Local date-time yyyy-MM-dd'T'HH:mm in the future. For an hour without am/pm, pick the next time that hour occurs."),
            ), listOf("text", "time")))
        put(fn(ASK_USER, "Ask the user for a detail that is required before another function can be called (e.g. what a message should say, or what time an alarm is for). The app speaks the question and listens for the answer.",
            mapOf("question" to str("One short question in the user's language.")), listOf("question")))
    }
}
