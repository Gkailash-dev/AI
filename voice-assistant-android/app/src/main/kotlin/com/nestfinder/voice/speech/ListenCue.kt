package com.nestfinder.voice.speech

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper

/** A short beep meaning "the microphone is open now, speak". Best-effort: silently does nothing if unavailable. */
class ListenCue {
    private val main = Handler(Looper.getMainLooper())

    fun play() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, TONE_MS)
            main.postDelayed({ runCatching { tone.release() } }, TONE_MS + 100L)
        } catch (_: RuntimeException) {
            // No audio output available: the UI still shows the listening state.
        }
    }

    companion object {
        const val TONE_MS = 120
    }
}
