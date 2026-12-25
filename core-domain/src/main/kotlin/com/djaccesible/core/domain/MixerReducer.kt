package com.djaccesible.core.domain

import com.djaccesible.core.domain.ControlSteps.CENTER_PERCENT
import com.djaccesible.core.domain.ControlSteps.ENDING_SOON_MS
import com.djaccesible.core.domain.ControlSteps.MAX_PERCENT
import com.djaccesible.core.domain.ControlSteps.MIN_PERCENT

/** Función pura: (estado, entrada) -> (estado nuevo, feedback). Sin E/S ni reloj. */
object MixerReducer {

    fun reduce(state: MixerState, action: DjAction): MixerTransition = when (action) {
        is DjAction.TogglePlay ->
            if (state.deck(action.deck).isPlaying) pause(state, action.deck) else play(state, action.deck)
        is DjAction.Play -> play(state, action.deck)
        is DjAction.Pause -> pause(state, action.deck)

        is DjAction.CuePressed -> cuePressed(state, action.deck)
        is DjAction.CueReleased -> cueReleased(state, action.deck)
        is DjAction.ReturnToCue -> returnToCue(state, action.deck)

        is DjAction.SeekBy -> seekTo(state, action.deck, state.deck(action.deck).positionMs + action.deltaMs)
        is DjAction.SeekTo -> seekTo(state, action.deck, action.positionMs)

        is DjAction.AdjustVolume ->
            setVolume(state, action.deck, state.deck(action.deck).volumePercent + action.deltaPercent)
        is DjAction.SetVolume -> setVolume(state, action.deck, action.percent)
        is DjAction.SetPfl -> MixerTransition(state.withDeck(action.deck) { it.copy(pflEnabled = action.enabled) })
        is DjAction.AdjustMasterVolume -> {
            val (value, limit) = clampPercent(state.masterVolumePercent, state.masterVolumePercent + action.deltaPercent)
            MixerTransition(
                state.copy(masterVolumePercent = value),
                listOfNotNull(FeedbackCue.LimitReached(MixerControl.MASTER_VOLUME).takeIf { limit }),
            )
        }
        is DjAction.AdjustCueVolume -> {
            val (value, limit) = clampPercent(state.cueVolumePercent, state.cueVolumePercent + action.deltaPercent)
            MixerTransition(
                state.copy(cueVolumePercent = value),
                listOfNotNull(FeedbackCue.LimitReached(MixerControl.CUE_VOLUME).takeIf { limit }),
            )
        }

        is DjAction.AdjustCrossfader -> setCrossfader(state, state.crossfaderPercent + action.deltaPercent)
        is DjAction.SetCrossfader -> setCrossfader(state, action.percent)
        DjAction.CenterCrossfader -> setCrossfader(state, CENTER_PERCENT)

        is DjAction.LoadTrack -> if (state.deck(action.deck).isAudible) {
            MixerTransition(state, listOf(FeedbackCue.ActionRejected(RejectReason.DECK_PLAYING, action.deck)))
        } else MixerTransition(
            state.withDeck(action.deck) {
                DeckState(
                    deckId = it.deckId,
                    track = action.track,
                    loadStatus = LoadStatus.Loading,
                    durationMs = action.track.durationMs,
                    volumePercent = it.volumePercent,
                    pflEnabled = it.pflEnabled,
                )
            },
        )
        is DjAction.EjectTrack -> MixerTransition(
            state.withDeck(action.deck) {
                DeckState(deckId = it.deckId, volumePercent = it.volumePercent, pflEnabled = it.pflEnabled)
            },
        )

        is DjAction.SetTestTone -> MixerTransition(state.copy(testToneEnabled = action.enabled))

        is DjAction.AnnounceStatus -> MixerTransition(state, listOf(FeedbackCue.AnnounceRequested(action.deck)))
    }

    fun reduce(state: MixerState, event: EngineEvent): MixerTransition = when (event) {
        EngineEvent.EngineStarted -> MixerTransition(state.copy(engineStatus = EngineStatus.RUNNING))
        EngineEvent.OutputRestarted -> MixerTransition(
            state.copy(engineStatus = EngineStatus.RUNNING),
            listOf(FeedbackCue.OutputRestarted),
        )
        is EngineEvent.EngineFailed -> MixerTransition(
            state.copy(engineStatus = EngineStatus.ERROR),
            listOf(FeedbackCue.EngineProblem(event.reason)),
        )
        is EngineEvent.TrackLoaded -> MixerTransition(
            state.withDeck(event.deck) {
                it.copy(loadStatus = LoadStatus.Ready, durationMs = event.durationMs, positionMs = 0L)
            },
            listOf(FeedbackCue.TrackLoaded(event.deck)),
        )
        is EngineEvent.TrackLoadFailed -> MixerTransition(
            state.withDeck(event.deck) { it.copy(loadStatus = LoadStatus.Failed(event.reason), isPlaying = false) },
            listOf(FeedbackCue.TrackLoadFailed(event.deck, event.reason)),
        )
        is EngineEvent.PositionChanged -> positionChanged(state, event.deck, event.positionMs)
        is EngineEvent.TrackEnded -> MixerTransition(
            state.withDeck(event.deck) {
                it.copy(isPlaying = false, isCuePreviewing = false, positionMs = it.durationMs)
            },
            listOf(FeedbackCue.TrackEnded(event.deck)),
        )
    }

    // ---------------------------------------------------------------------------------------

    private fun rejectIfNotReady(state: MixerState, deck: DeckId): MixerTransition? {
        val d = state.deck(deck)
        return when (d.loadStatus) {
            LoadStatus.Ready -> null
            LoadStatus.Loading -> MixerTransition(state, listOf(FeedbackCue.ActionRejected(RejectReason.TRACK_LOADING, deck)))
            else -> MixerTransition(state, listOf(FeedbackCue.ActionRejected(RejectReason.NO_TRACK_LOADED, deck)))
        }
    }

    private fun play(state: MixerState, deck: DeckId): MixerTransition {
        rejectIfNotReady(state, deck)?.let { return it }
        val d = state.deck(deck)
        if (d.isPlaying) return MixerTransition(state)
        // Al final de la pista, Play vuelve al punto cue (o al inicio si el cue también está al final).
        val atEnd = d.durationMs > 0 && d.positionMs >= d.durationMs
        val start = when {
            !atEnd -> d.positionMs
            d.cuePointMs < d.durationMs -> d.cuePointMs
            else -> 0L
        }
        // Play mientras se mantiene Cue: sigue sonando y deja de ser preescucha.
        return MixerTransition(
            state.withDeck(deck) {
                it.copy(
                    isPlaying = true,
                    isCuePreviewing = false,
                    positionMs = start,
                    endingSoonNotified = if (atEnd) false else it.endingSoonNotified,
                )
            },
            listOf(FeedbackCue.PlayStarted(deck)),
        )
    }

    private fun pause(state: MixerState, deck: DeckId): MixerTransition {
        val d = state.deck(deck)
        if (!d.isPlaying) return MixerTransition(state)
        return MixerTransition(state.withDeck(deck) { it.copy(isPlaying = false) }, listOf(FeedbackCue.Paused(deck)))
    }

    /**
     * CDJ: reproduciendo -> vuelve al cue y pausa.
     * En pausa -> fija el cue en la posición actual e inicia la preescucha mientras se mantenga.
     */
    private fun cuePressed(state: MixerState, deck: DeckId): MixerTransition {
        rejectIfNotReady(state, deck)?.let { return it }
        val d = state.deck(deck)
        return if (d.isPlaying) {
            returnToCue(state, deck)
        } else {
            MixerTransition(
                state.withDeck(deck) { it.copy(cuePointMs = it.positionMs, isCuePreviewing = true) },
                listOf(FeedbackCue.CuePointSet(deck), FeedbackCue.CuePreviewStarted(deck)),
            )
        }
    }

    private fun cueReleased(state: MixerState, deck: DeckId): MixerTransition {
        val d = state.deck(deck)
        if (!d.isCuePreviewing) return MixerTransition(state)
        return MixerTransition(
            state.withDeck(deck) { it.copy(isCuePreviewing = false, positionMs = it.cuePointMs) },
            listOf(FeedbackCue.ReturnedToCue(deck)),
        )
    }

    private fun returnToCue(state: MixerState, deck: DeckId): MixerTransition {
        rejectIfNotReady(state, deck)?.let { return it }
        return MixerTransition(
            state.withDeck(deck) {
                it.copy(isPlaying = false, isCuePreviewing = false, positionMs = it.cuePointMs, endingSoonNotified = false)
            },
            listOf(FeedbackCue.ReturnedToCue(deck)),
        )
    }

    private fun seekTo(state: MixerState, deck: DeckId, requestedMs: Long): MixerTransition {
        rejectIfNotReady(state, deck)?.let { return it }
        val d = state.deck(deck)
        val clamped = requestedMs.coerceIn(0L, d.durationMs)
        val feedback = listOfNotNull(
            FeedbackCue.LimitReached(MixerControl.POSITION, deck).takeIf { clamped != requestedMs },
        )
        val rearm = d.durationMs - clamped > ENDING_SOON_MS
        return MixerTransition(
            state.withDeck(deck) {
                it.copy(positionMs = clamped, endingSoonNotified = if (rearm) false else it.endingSoonNotified)
            },
            feedback,
        )
    }

    private fun setVolume(state: MixerState, deck: DeckId, requested: Int): MixerTransition {
        val old = state.deck(deck).volumePercent
        val (value, limit) = clampPercent(old, requested)
        val feedback = buildList {
            if (limit) add(FeedbackCue.LimitReached(MixerControl.DECK_VOLUME, deck))
            else if (crossedMultipleOfTen(old, value)) add(FeedbackCue.VolumeStep(deck, value))
        }
        return MixerTransition(state.withDeck(deck) { it.copy(volumePercent = value) }, feedback)
    }

    private fun setCrossfader(state: MixerState, requested: Int): MixerTransition {
        val old = state.crossfaderPercent
        val (value, limit) = clampPercent(old, requested)
        val feedback = buildList {
            if (limit) add(FeedbackCue.LimitReached(MixerControl.CROSSFADER))
            if (reachedOrCrossed(old, value, CENTER_PERCENT)) add(FeedbackCue.CrossfaderCentered)
        }
        return MixerTransition(state.copy(crossfaderPercent = value), feedback)
    }

    private fun positionChanged(state: MixerState, deck: DeckId, positionMs: Long): MixerTransition {
        val d = state.deck(deck)
        val remaining = (d.durationMs - positionMs).coerceAtLeast(0L)
        // Solo si lo oye el público: un deck en preescucha o silenciado por el crossfader no avisa.
        // Si se sube después dentro de los últimos 30 s, avisa entonces (con el tiempo real).
        val shouldWarn = state.isOnMaster(deck) && !d.endingSoonNotified && d.durationMs > ENDING_SOON_MS &&
            remaining <= ENDING_SOON_MS
        return MixerTransition(
            state.withDeck(deck) {
                it.copy(positionMs = positionMs, endingSoonNotified = it.endingSoonNotified || shouldWarn)
            },
            listOfNotNull(FeedbackCue.TrackEndingSoon(deck).takeIf { shouldWarn }),
        )
    }

    /**
     * Devuelve (valor limitado, tope). "Tope" = el resultado es 0 o 100 y, o bien se acaba de
     * llegar, o bien se intentó pasar de él.
     */
    private fun clampPercent(old: Int, requested: Int): Pair<Int, Boolean> {
        val clamped = requested.coerceIn(MIN_PERCENT, MAX_PERCENT)
        val atLimit = clamped == MIN_PERCENT || clamped == MAX_PERCENT
        return clamped to (atLimit && (clamped != requested || clamped != old))
    }

    /** Llegar a [target] desde otro valor, o cruzarlo en cualquier sentido. */
    private fun reachedOrCrossed(old: Int, new: Int, target: Int): Boolean =
        old != new && ((old < target && new >= target) || (old > target && new <= target))

    /** Subiendo: se llegó o se saltó un múltiplo de 10 en (old, new]. Bajando: en [new, old). */
    private fun crossedMultipleOfTen(old: Int, new: Int): Boolean = when {
        new > old -> new / 10 > old / 10
        new < old -> (old + 9) / 10 > (new + 9) / 10
        else -> false
    }
}
