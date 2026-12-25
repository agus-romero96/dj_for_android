package com.djaccesible.core.feedback

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.djaccesible.core.domain.FeedbackCue

/** Traduce [FeedbackCue] a vibración. Se puede desactivar desde Ajustes. */
class HapticFeedbackManager(context: Context) {

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    private val supportsAmplitude: Boolean = vibrator?.hasAmplitudeControl() == true

    @Volatile
    var enabled: Boolean = true

    fun onFeedback(cues: List<FeedbackCue>) {
        // Si llegan varias señales juntas, gana la más importante (la primera con patrón por prioridad).
        val pattern = cues.mapNotNull { HapticPattern.forCue(it) }.minByOrNull { PRIORITY.indexOf(it) } ?: return
        play(pattern)
    }

    fun play(pattern: HapticPattern) {
        val v = vibrator ?: return
        if (!enabled || !v.hasVibrator()) return
        val effect = if (supportsAmplitude) {
            VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, NO_REPEAT)
        } else {
            VibrationEffect.createWaveform(pattern.timings, NO_REPEAT)
        }
        v.vibrate(effect)
    }

    private companion object {
        const val NO_REPEAT = -1
        val PRIORITY = listOf(
            HapticPattern.ERROR,
            HapticPattern.ALERT,
            HapticPattern.LIMIT,
            HapticPattern.CENTER,
            HapticPattern.PLAY,
            HapticPattern.PAUSE,
            HapticPattern.CUE,
            HapticPattern.LOADED,
            HapticPattern.STEP,
        )
    }
}
