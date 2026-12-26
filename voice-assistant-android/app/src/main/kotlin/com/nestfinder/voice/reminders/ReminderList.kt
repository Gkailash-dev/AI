package com.nestfinder.voice.reminders

import org.json.JSONArray
import org.json.JSONObject

data class Reminder(val id: Int, val text: String, val at: Long)

/** Pure list logic and storage format. */
object ReminderList {
    const val MAX = 50
    /** Later than this and the notification says it was missed (phone was off, or the app was force-stopped). */
    const val MISSED_AFTER_MS = 10 * 60_000L

    /** Higher than every id ever handed out, so a new notification never replaces an unread older one. */
    fun nextId(list: List<Reminder>, lastId: Int): Int = maxOf(lastId, list.maxOfOrNull { it.id } ?: 0) + 1

    /** Returns null when the list is full. */
    fun add(list: List<Reminder>, text: String, at: Long, id: Int): List<Reminder>? {
        if (list.size >= MAX) return null
        return (list + Reminder(id, text, at)).sortedBy { it.at }
    }

    fun encode(list: List<Reminder>): String =
        JSONArray().apply { list.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at)) } }.toString()

    /** Damaged storage yields an empty list rather than a crash. */
    fun decode(raw: String?): List<Reminder> = runCatching {
        val a = JSONArray(raw.orEmpty())
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Reminder(it.getInt("id"), it.getString("text"), it.getLong("at")) } }
    }.getOrDefault(emptyList())
}
