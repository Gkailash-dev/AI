package com.nestfinder.voice.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HistoryEntry(
    val id: Long,
    val timestamp: Long,
    val languageTag: String,
    val transcript: String,
    val response: String,
    val action: String,
    val success: Boolean,
)

/**
 * Conversation history in a private JSON file in the app's internal storage (not readable by other apps,
 * excluded from backups). Writes are atomic (temp file + rename) and the list is capped.
 */
class HistoryRepository(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "history.json")
    private val mutex = Mutex()
    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) { mutex.withLock { _entries.value = read() } }
    }

    fun add(entry: HistoryEntry) {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
                _entries.value = updated
                write(updated)
            }
        }
    }

    fun clear() {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                _entries.value = emptyList()
                file.delete()
            }
        }
    }

    private fun read(): List<HistoryEntry> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { o ->
                    HistoryEntry(
                        o.optLong("id"), o.optLong("ts"), o.optString("lang"), o.optString("said"),
                        o.optString("reply"), o.optString("action"), o.optBoolean("ok"),
                    )
                }
            }
        }
    } catch (_: Exception) {
        emptyList() // corrupt file: start fresh rather than crash
    }

    private fun write(list: List<HistoryEntry>) {
        try {
            val arr = JSONArray()
            list.forEach {
                arr.put(JSONObject().put("id", it.id).put("ts", it.timestamp).put("lang", it.languageTag)
                    .put("said", it.transcript).put("reply", it.response).put("action", it.action).put("ok", it.success))
            }
            val tmp = File(file.parentFile, "history.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        } catch (_: Exception) {
            // Persisting is best-effort; the in-memory list still works.
        }
    }

    companion object { const val MAX_ENTRIES = 200 }
}
