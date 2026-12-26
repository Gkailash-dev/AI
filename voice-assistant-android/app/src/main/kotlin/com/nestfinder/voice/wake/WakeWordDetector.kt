package com.nestfinder.voice.wake

import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * On-device wake-phrase spotter. Runs the offline Vosk model restricted to the grammar
 * ["light up", "[unk]"], so it can only ever report that phrase (or "unknown"); audio is never sent anywhere.
 */
class WakeWordDetector(private val store: WakeModelStore) {

    interface Callback {
        fun onWake()
        fun onError(message: String)
    }

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    @Volatile private var triggered = false

    val isRunning: Boolean get() = service != null

    fun start(callback: Callback): Boolean {
        stop()
        triggered = false
        return try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            val m = model ?: Model(store.modelPath()).also { model = it }
            val rec = Recognizer(m, SAMPLE_RATE, GRAMMAR)
            recognizer = rec
            val svc = SpeechService(rec, SAMPLE_RATE)
            val ok = svc.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) = check(hypothesis, "partial", callback)
                override fun onResult(hypothesis: String?) = check(hypothesis, "text", callback)
                override fun onFinalResult(hypothesis: String?) = check(hypothesis, "text", callback)
                override fun onError(exception: Exception?) {
                    callback.onError(exception?.message ?: "Microphone error")
                }
                override fun onTimeout() {}
            })
            if (!ok) {
                svc.shutdown(); closeRecognizer()
                callback.onError("The microphone is busy. Another app may be using it.")
                false
            } else {
                service = svc
                true
            }
        } catch (e: Exception) {
            closeRecognizer()
            callback.onError(e.message ?: "Could not start the wake-word model")
            false
        } catch (e: UnsatisfiedLinkError) {
            callback.onError("The wake-word engine isn't supported on this device")
            false
        }
    }

    private fun check(json: String?, key: String, callback: Callback) {
        if (json == null || triggered) return
        val text = try { JSONObject(json).optString(key) } catch (_: Exception) { "" }
        if (PHRASE in text.lowercase().replace(Regex("\\s+"), " ")) {
            triggered = true
            callback.onWake()
        }
    }

    fun stop() {
        service?.let { it.stop(); it.shutdown() }
        service = null
        closeRecognizer()
    }

    fun release() {
        stop()
        model?.close()
        model = null
    }

    private fun closeRecognizer() {
        try { recognizer?.close() } catch (_: Exception) {}
        recognizer = null
    }

    companion object {
        const val PHRASE = "light up"
        private const val SAMPLE_RATE = 16000.0f
        private const val GRAMMAR = "[\"light up\", \"[unk]\"]"
    }
}
