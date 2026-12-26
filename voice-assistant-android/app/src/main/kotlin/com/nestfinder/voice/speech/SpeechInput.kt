package com.nestfinder.voice.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.nestfinder.voice.util.AssistantLanguage

/** Maps the recogniser's roughly -2..10 dB loudness to 0..1. */
internal fun micLevel(rmsDb: Float): Float = if (rmsDb.isNaN()) 0f else ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)

/** Thin wrapper over [SpeechRecognizer]. Must be used from the main thread. */
class SpeechInput(private val context: Context) {

    interface Listener {
        fun onReady() {}
        fun onPartial(text: String) {}
        /** Loudness while listening, 0 (quiet) to 1. */
        fun onLevel(level: Float) {}
        fun onResult(text: String)
        fun onError(code: Int)
    }

    private var recognizer: SpeechRecognizer? = null

    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(language: AssistantLanguage, listener: Listener) {
        cancel()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        var delivered = false // a recogniser can fire both onResults and onError; honour only the first
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onReady()
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) = listener.onLevel(micLevel(rmsdB))
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(listener::onPartial)
            }
            override fun onResults(results: Bundle?) {
                if (delivered) return
                delivered = true
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isBlank()) listener.onError(SpeechRecognizer.ERROR_NO_MATCH) else listener.onResult(text)
            }
            override fun onError(error: Int) {
                if (delivered) return
                delivered = true
                listener.onError(error)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Short answers like "yes": don't give up too early on silence.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        r.startListening(intent)
    }

    /** Ends capture early but still delivers what was heard. */
    fun stop() { recognizer?.stopListening() }

    /** Aborts without delivering results. */
    fun cancel() {
        recognizer?.apply { setRecognitionListener(null); cancel(); destroy() }
        recognizer = null
    }
}
