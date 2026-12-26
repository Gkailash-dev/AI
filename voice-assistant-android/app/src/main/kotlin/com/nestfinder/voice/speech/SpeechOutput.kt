package com.nestfinder.voice.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.nestfinder.voice.util.AssistantLanguage
import java.util.UUID

/** Wrapper over Android [TextToSpeech] with a ready-queue and a completion callback. Main thread only. */
class SpeechOutput(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var failed = false
    private val pending = ArrayDeque<() -> Unit>()
    private val callbacks = HashMap<String, () -> Unit>()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        main.post {
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                while (pending.isNotEmpty()) pending.removeFirst().invoke()
            } else {
                failed = true
                while (pending.isNotEmpty()) pending.removeFirst().invoke()
            }
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finish(utteranceId)
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = finish(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
        })
    }

    /**
     * Picks the most natural installed voice. Network voices are skipped on purpose: they would send what is
     * spoken (which can include notification and message text) off the phone.
     */
    private fun useBestVoice(language: AssistantLanguage) {
        val best = runCatching {
            tts.voices?.filter {
                it.locale.language == language.locale.language && it.locale.country == language.locale.country &&
                    !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
            }?.maxWithOrNull(compareBy<Voice> { it.quality }.thenByDescending { it.latency }.thenByDescending { it.name })
        }.getOrNull() ?: return
        tts.voice = best
    }

    private fun finish(id: String?) {
        main.post { id?.let { callbacks.remove(it) }?.invoke() }
    }

    /** True if a voice for [language] is installed and usable. Only meaningful once initialised. */
    fun isLanguageAvailable(language: AssistantLanguage): Boolean {
        if (!ready) return true // unknown yet; speak() reports failure through its callback anyway
        val r = tts.isLanguageAvailable(language.locale)
        return r >= TextToSpeech.LANG_AVAILABLE
    }

    /**
     * Speaks [text] and calls [onDone] when finished. If speech is unavailable (engine missing, voice not
     * installed) [onDone] is called immediately so the conversation flow never stalls.
     */
    fun speak(text: String, language: AssistantLanguage, onDone: () -> Unit = {}) {
        val action = {
            if (failed || !isLanguageAvailable(language)) {
                onDone()
            } else {
                tts.language = language.locale
                useBestVoice(language)
                val id = UUID.randomUUID().toString()
                callbacks[id] = onDone
                val rc = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
                if (rc != TextToSpeech.SUCCESS) { callbacks.remove(id); onDone() }
            }
        }
        if (ready || failed) action() else pending.addLast(action)
    }

    fun stop() {
        tts.stop()
        callbacks.clear()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }
}
