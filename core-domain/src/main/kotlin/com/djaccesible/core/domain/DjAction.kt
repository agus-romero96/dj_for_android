package com.djaccesible.core.domain

/**
 * Toda intención del usuario (Vista Normal, Modo Cabina y, en Fase 4, MIDI/teclado).
 * Las vistas NUNCA modifican el estado de otra forma.
 */
sealed interface DjAction {
    // --- Transporte ---
    data class TogglePlay(val deck: DeckId) : DjAction
    data class Play(val deck: DeckId) : DjAction
    data class Pause(val deck: DeckId) : DjAction

    // --- Cue (estilo CDJ) ---
    data class CuePressed(val deck: DeckId) : DjAction
    data class CueReleased(val deck: DeckId) : DjAction
    /** Volver al punto cue y pausar (alternativa sin "mantener" para lectores de pantalla). */
    data class ReturnToCue(val deck: DeckId) : DjAction

    // --- Búsqueda ---
    data class SeekBy(val deck: DeckId, val deltaMs: Long) : DjAction
    data class SeekTo(val deck: DeckId, val positionMs: Long) : DjAction

    // --- Volumen y preescucha ---
    data class AdjustVolume(val deck: DeckId, val deltaPercent: Int) : DjAction
    data class SetVolume(val deck: DeckId, val percent: Int) : DjAction
    data class SetPfl(val deck: DeckId, val enabled: Boolean) : DjAction
    data class AdjustMasterVolume(val deltaPercent: Int) : DjAction
    data class AdjustCueVolume(val deltaPercent: Int) : DjAction

    // --- Crossfader ---
    data class AdjustCrossfader(val deltaPercent: Int) : DjAction
    data class SetCrossfader(val percent: Int) : DjAction
    data object CenterCrossfader : DjAction

    // --- Pistas ---
    data class LoadTrack(val deck: DeckId, val track: Track) : DjAction
    data class EjectTrack(val deck: DeckId) : DjAction

    // --- Diagnóstico / prueba de sonido ---
    data class SetTestTone(val enabled: Boolean) : DjAction

    // --- Feedback bajo demanda ---
    /** deck == null: resumen de ambos decks y crossfader. */
    data class AnnounceStatus(val deck: DeckId? = null) : DjAction
}

/** Notificaciones que llegan desde el motor de audio. */
sealed interface EngineEvent {
    data object EngineStarted : EngineEvent
    data class EngineFailed(val reason: String) : EngineEvent
    /** La salida se perdió (p. ej. audífonos desconectados) y el motor la reabrió solo. */
    data object OutputRestarted : EngineEvent
    data class TrackLoaded(val deck: DeckId, val durationMs: Long) : EngineEvent
    data class TrackLoadFailed(val deck: DeckId, val reason: String) : EngineEvent
    data class PositionChanged(val deck: DeckId, val positionMs: Long) : EngineEvent
    data class TrackEnded(val deck: DeckId) : EngineEvent
}
