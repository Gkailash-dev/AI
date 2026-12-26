package com.nestfinder.voice.speech

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

/** A short buzz meaning "I'm listening". Silently does nothing on devices without a vibrator. */
class Haptics(context: Context) {
    @Suppress("DEPRECATION")
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    fun listening() {
        runCatching { vibrator?.takeIf { it.hasVibrator() }?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }
}
