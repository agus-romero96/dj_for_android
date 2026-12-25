package com.djaccesible.core.feedback

import com.djaccesible.core.domain.FeedbackCue
import com.djaccesible.core.domain.MixerState

/** Construye frases localizadas. La implementa `app` con recursos de strings. */
interface FeedbackPhrases {
    fun status(state: MixerState, cue: FeedbackCue.AnnounceRequested): String
    fun endingSoon(state: MixerState, cue: FeedbackCue.TrackEndingSoon): String
    fun loadFailed(cue: FeedbackCue.TrackLoadFailed): String
    fun engineProblem(cue: FeedbackCue.EngineProblem): String
    fun outputRestarted(): String
}

/**
 * TTS interno: habla SOLO bajo demanda (anunciar estado) o en alertas críticas.
 * Nunca anuncia micro-movimientos (pasos de volumen/crossfader, topes, centro: eso es háptico).
 */
class VoiceFeedbackManager(
    private val output: SpeechOutput,
    private val phrases: FeedbackPhrases,
) {
    @Volatile
    var enabled: Boolean = true

    /**
     * Si el lector de pantalla está activo y la vista ya expone el cambio por semántica/live region,
     * las alertas críticas las dice el lector y no el TTS interno (evita voces solapadas).
     */
    @Volatile
    var screenReaderHandlesAlerts: Boolean = false
        set(value) {
            field = value
            if (value) output.stop()
        }

    fun onFeedback(state: MixerState, cues: List<FeedbackCue>) {
        if (!enabled) return
        val text = cues.firstNotNullOfOrNull { phraseFor(state, it) } ?: return
        output.speak(text)
    }

    private fun phraseFor(state: MixerState, cue: FeedbackCue): String? = when (cue) {
        // Bajo demanda. Con lector en Vista Normal lo dice el lector (live region), con su voz y
        // velocidad, en vez de solaparse dos voces.
        is FeedbackCue.AnnounceRequested -> phrases.status(state, cue).takeUnless { screenReaderHandlesAlerts }
        is FeedbackCue.TrackEndingSoon -> phrases.endingSoon(state, cue).takeUnless { screenReaderHandlesAlerts }
        is FeedbackCue.TrackLoadFailed -> phrases.loadFailed(cue).takeUnless { screenReaderHandlesAlerts }
        is FeedbackCue.EngineProblem -> phrases.engineProblem(cue).takeUnless { screenReaderHandlesAlerts }
        FeedbackCue.OutputRestarted -> phrases.outputRestarted().takeUnless { screenReaderHandlesAlerts }
        else -> null
    }

    fun stop() = output.stop()
    fun shutdown() = output.shutdown()
}
