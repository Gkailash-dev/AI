package com.nestfinder.voice

import android.app.Application
import com.nestfinder.voice.actions.ActionExecutor
import com.nestfinder.voice.actions.ActivityLauncher
import com.nestfinder.voice.ai.GeminiClient
import com.nestfinder.voice.ai.GeminiConfig
import com.nestfinder.voice.data.HistoryRepository
import com.nestfinder.voice.data.SettingsRepository
import com.nestfinder.voice.reminders.Reminders
import com.nestfinder.voice.wake.WakeModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Application-wide wiring (a tiny hand-rolled service locator; the app is small enough not to need DI). */
class VoiceApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: SettingsRepository; private set
    lateinit var history: HistoryRepository; private set
    lateinit var wakeModelStore: WakeModelStore; private set
    lateinit var engine: AssistantEngine; private set

    /** Set by the widget / quick-settings tile: start listening as soon as the main screen is up. In-process only. */
    var talkRequested = false

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(this)
        Reminders(this).rescheduleAll() // a force-stop silently drops alarms
        history = HistoryRepository(this, appScope)
        wakeModelStore = WakeModelStore(this, appScope)

        val launcher = ActivityLauncher(this)
        val gemini = GeminiClient(GeminiConfig(BuildConfig.GEMINI_API_KEY, BuildConfig.GEMINI_MODEL, BuildConfig.GEMINI_PROXY_URL))
        engine = AssistantEngine(this, settings, history, gemini, ActionExecutor(this, launcher), launcher)
    }
}
