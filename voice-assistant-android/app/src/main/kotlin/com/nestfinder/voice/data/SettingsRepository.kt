package com.nestfinder.voice.data

import android.content.Context
import com.nestfinder.voice.util.AssistantLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small preference store exposed as StateFlows so Compose and services see the same values. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _language = MutableStateFlow(AssistantLanguage.fromTag(prefs.getString(KEY_LANG, null)))
    val language: StateFlow<AssistantLanguage> = _language.asStateFlow()

    private val _userName = MutableStateFlow(prefs.getString(KEY_NAME, DEFAULT_NAME)?.ifBlank { DEFAULT_NAME } ?: DEFAULT_NAME)
    val userName: StateFlow<String> = _userName.asStateFlow()

    private val _floatingEnabled = MutableStateFlow(prefs.getBoolean(KEY_FLOAT, false))
    val floatingEnabled: StateFlow<Boolean> = _floatingEnabled.asStateFlow()

    fun setLanguage(l: AssistantLanguage) { prefs.edit().putString(KEY_LANG, l.tag).apply(); _language.value = l }
    fun setUserName(name: String) {
        val clean = name.trim().take(30).ifBlank { DEFAULT_NAME }
        prefs.edit().putString(KEY_NAME, clean).apply(); _userName.value = clean
    }
    fun setFloatingEnabled(on: Boolean) { prefs.edit().putBoolean(KEY_FLOAT, on).apply(); _floatingEnabled.value = on }

    private companion object {
        const val KEY_LANG = "language"
        const val KEY_NAME = "user_name"
        const val DEFAULT_NAME = "Kailash"
        const val KEY_FLOAT = "floating_enabled"
    }
}
