package com.djaccesible.core.feedback

import com.djaccesible.core.domain.FeedbackCue

/**
 * Patrones hápticos (tiempos en ms: pausa, vibración, pausa, vibración...; amplitudes 1..255).
 * Deben distinguirse al tacto sin mirar. Cambiar un patrón = probarlo en dispositivo.
 */
enum class HapticPattern(val timings: LongArray, val amplitudes: IntArray) {
    /** Play: un golpe firme. */
    PLAY(longArrayOf(0, 50), intArrayOf(0, 255)),
    /** Pausa (y fin de pista): dos golpes suaves. */
    PAUSE(longArrayOf(0, 30, 80, 30), intArrayOf(0, 140, 0, 140)),
    /** Cue: golpe corto y seco, más breve que Play. */
    CUE(longArrayOf(0, 20), intArrayOf(0, 220)),
    /** Centro exacto del crossfader: golpe largo e intenso, inconfundible. */
    CENTER(longArrayOf(0, 90), intArrayOf(0, 255)),
    /** Tope (0 % o 100 %): tres golpes rápidos. */
    LIMIT(longArrayOf(0, 20, 40, 20, 40, 20), intArrayOf(0, 255, 0, 255, 0, 255)),
    /** Paso de 10 %: tic breve y suave (15 ms: con 10 ms algunos motores no se notan). */
    STEP(longArrayOf(0, 15), intArrayOf(0, 100)),
    /** Pista cargada: corto y largo ("ta-taa"). */
    LOADED(longArrayOf(0, 20, 70, 60), intArrayOf(0, 180, 0, 255)),
    /** Alerta (quedan 30 s, salida de audio cambiada): largo, corto, largo. */
    ALERT(longArrayOf(0, 120, 80, 30, 80, 120), intArrayOf(0, 255, 0, 200, 0, 255)),
    /** Acción rechazada o error: zumbido largo y grave. */
    ERROR(longArrayOf(0, 300), intArrayOf(0, 120)),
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
            is FeedbackCue.TrackLoaded -> LOADED
            is FeedbackCue.TrackEndingSoon -> ALERT
            is FeedbackCue.TrackEnded -> PAUSE
            is FeedbackCue.AnnounceRequested -> null
            FeedbackCue.OutputRestarted -> ALERT
        }
    }
}
