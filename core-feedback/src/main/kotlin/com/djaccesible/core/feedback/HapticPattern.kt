package com.djaccesible.core.feedback

import com.djaccesible.core.domain.FeedbackCue

/**
 * Patrones hápticos (tiempos en ms: pausa, vibración, pausa, vibración...; amplitudes 1..255).
 * Deben distinguirse al tacto sin mirar. Cambiar un patrón = probarlo en dispositivo.
 */
enum class HapticPattern(val timings: LongArray, val amplitudes: IntArray) {
    /** Un golpe firme. */
    PLAY(longArrayOf(0, 40), intArrayOf(0, 255)),
    /** Dos golpes suaves. */
    PAUSE(longArrayOf(0, 25, 60, 25), intArrayOf(0, 140, 0, 140)),
    /** Golpe corto y seco. */
    CUE(longArrayOf(0, 15), intArrayOf(0, 200)),
    /** Centro exacto del crossfader: golpe largo e intenso, inconfundible. */
    CENTER(longArrayOf(0, 70), intArrayOf(0, 255)),
    /** Tope (0% o 100%): tres golpes rápidos. */
    LIMIT(longArrayOf(0, 20, 40, 20, 40, 20), intArrayOf(0, 255, 0, 255, 0, 255)),
    /** Paso de 10%: tic muy breve y suave. */
    STEP(longArrayOf(0, 10), intArrayOf(0, 90)),
    /** Acción rechazada o error: zumbido largo y grave. */
    ERROR(longArrayOf(0, 250), intArrayOf(0, 120)),
    ;

    companion object {
        /** null = esa señal no vibra. */
        fun forCue(cue: FeedbackCue): HapticPattern? = when (cue) {
            is FeedbackCue.PlayStarted -> PLAY
            is FeedbackCue.Paused -> PAUSE
            is FeedbackCue.CuePointSet, is FeedbackCue.ReturnedToCue -> CUE
            is FeedbackCue.CuePreviewStarted -> null // ya vibró CuePointSet
            FeedbackCue.CrossfaderCentered -> CENTER
            is FeedbackCue.LimitReached -> LIMIT
            is FeedbackCue.VolumeStep -> STEP
            is FeedbackCue.ActionRejected, is FeedbackCue.TrackLoadFailed, is FeedbackCue.EngineProblem -> ERROR
            is FeedbackCue.TrackLoaded -> PLAY
            is FeedbackCue.TrackEndingSoon -> LIMIT
            is FeedbackCue.TrackEnded -> PAUSE
            is FeedbackCue.AnnounceRequested -> null
            FeedbackCue.OutputRestarted -> PAUSE
        }
    }
}
