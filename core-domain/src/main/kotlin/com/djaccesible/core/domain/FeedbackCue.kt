package com.djaccesible.core.domain

enum class MixerControl { DECK_VOLUME, MASTER_VOLUME, CUE_VOLUME, CROSSFADER, POSITION }

enum class RejectReason {
    NO_TRACK_LOADED,
    TRACK_LOADING,
    /** Load Lock: no se carga una pista en un deck que está sonando (evita cortar al público). */
    DECK_PLAYING,
}

/**
 * Eventos de feedback calculados por el reducer (puro y testeable).
 * `core-feedback` los traduce a vibración o voz; aquí no se decide CÓMO se comunican.
 */
sealed interface FeedbackCue {
    data class PlayStarted(val deck: DeckId) : FeedbackCue
    data class Paused(val deck: DeckId) : FeedbackCue
    data class CuePointSet(val deck: DeckId) : FeedbackCue
    data class CuePreviewStarted(val deck: DeckId) : FeedbackCue
    data class ReturnedToCue(val deck: DeckId) : FeedbackCue

    /** El crossfader llegó o cruzó el 50% exacto. */
    data object CrossfaderCentered : FeedbackCue
    /** Se intentó pasar de 0 o 100. */
    data class LimitReached(val control: MixerControl, val deck: DeckId? = null) : FeedbackCue
    /** El volumen cruzó o llegó a un múltiplo de 10. */
    data class VolumeStep(val deck: DeckId, val percent: Int) : FeedbackCue

    data class TrackLoaded(val deck: DeckId) : FeedbackCue
    data class TrackLoadFailed(val deck: DeckId, val reason: String) : FeedbackCue
    /** Alerta crítica: quedan 30 s o menos (solo si el deck se oye por el Master). */
    data class TrackEndingSoon(val deck: DeckId) : FeedbackCue
    data class TrackEnded(val deck: DeckId) : FeedbackCue

    data class ActionRejected(val reason: RejectReason, val deck: DeckId? = null) : FeedbackCue
    data class AnnounceRequested(val deck: DeckId?) : FeedbackCue
    data class EngineProblem(val reason: String) : FeedbackCue
    data object OutputRestarted : FeedbackCue
}

data class MixerTransition(
    val state: MixerState,
    val feedback: List<FeedbackCue> = emptyList(),
)
