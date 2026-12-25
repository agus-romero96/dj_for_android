package com.djaccesible.core.domain

sealed interface LoadStatus {
    data object Empty : LoadStatus
    data object Loading : LoadStatus
    data object Ready : LoadStatus
    data class Failed(val reason: String) : LoadStatus
}

enum class EngineStatus { STOPPED, RUNNING, ERROR }

/** Estado inmutable de un deck. */
data class DeckState(
    val deckId: DeckId,
    val track: Track? = null,
    val loadStatus: LoadStatus = LoadStatus.Empty,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    /** Punto cue (estilo CDJ). */
    val cuePointMs: Long = 0L,
    /** true mientras se mantiene Cue en pausa (reproduce desde el punto cue). */
    val isCuePreviewing: Boolean = false,
    val volumePercent: Int = ControlSteps.DEFAULT_DECK_VOLUME,
    /** Envío al Bus Cue (preescucha en audífonos). */
    val pflEnabled: Boolean = false,
    /** Evita repetir la alerta de "quedan 30 s". */
    val endingSoonNotified: Boolean = false,
) {
    val isReady: Boolean get() = loadStatus == LoadStatus.Ready
    val remainingMs: Long get() = (durationMs - positionMs).coerceAtLeast(0L)
    /** Suena realmente (play normal o preescucha de cue). */
    val isAudible: Boolean get() = isPlaying || isCuePreviewing
}

/** Estado inmutable completo del mezclador. Única fuente de verdad para ambas vistas. */
data class MixerState(
    val deckA: DeckState = DeckState(DeckId.A),
    val deckB: DeckState = DeckState(DeckId.B),
    /** 0 = todo Deck A, 50 = centro, 100 = todo Deck B. */
    val crossfaderPercent: Int = ControlSteps.CENTER_PERCENT,
    val masterVolumePercent: Int = ControlSteps.MAX_PERCENT,
    val cueVolumePercent: Int = ControlSteps.DEFAULT_DECK_VOLUME,
    val engineStatus: EngineStatus = EngineStatus.STOPPED,
    /** Tono de 440 Hz en el Bus Master (prueba de sonido antes de un evento). */
    val testToneEnabled: Boolean = false,
) {
    fun deck(id: DeckId): DeckState = when (id) {
        DeckId.A -> deckA
        DeckId.B -> deckB
    }

    fun withDeck(id: DeckId, transform: (DeckState) -> DeckState): MixerState = when (id) {
        DeckId.A -> copy(deckA = transform(deckA))
        DeckId.B -> copy(deckB = transform(deckB))
    }

    val isCrossfaderCentered: Boolean get() = crossfaderPercent == ControlSteps.CENTER_PERCENT

    /**
     * El deck llega al público (Bus Master): suena, tiene volumen y el crossfader no lo silencia
     * (con la curva de potencia constante solo el extremo contrario lo deja en 0).
     */
    fun isOnMaster(id: DeckId): Boolean {
        val d = deck(id)
        val crossfaderSilences = when (id) {
            DeckId.A -> crossfaderPercent == ControlSteps.MAX_PERCENT
            DeckId.B -> crossfaderPercent == 0
        }
        return d.isPlaying && d.volumePercent > 0 && masterVolumePercent > 0 && !crossfaderSilences
    }
}
