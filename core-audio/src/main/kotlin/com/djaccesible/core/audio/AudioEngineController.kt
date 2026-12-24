package com.djaccesible.core.audio

import com.djaccesible.core.domain.ControlSteps
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.DjActionDispatcher
import com.djaccesible.core.domain.EngineEvent
import com.djaccesible.core.domain.FeedbackCue
import com.djaccesible.core.domain.LoadStatus
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.TransitionListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Traduce transiciones del dominio a llamadas al motor nativo y devuelve [EngineEvent]s
 * (posición, fin de pista, cargas) al [DjActionDispatcher]. API pública de `core-audio`.
 */
class AudioEngineController(
    private val dispatcher: DjActionDispatcher,
    private val sourceOpener: TrackSourceOpener,
    private val scope: CoroutineScope,
) : TransitionListener {

    private var handle: Long = 0L
    private var pollJob: Job? = null

    fun start() {
        if (handle == 0L) handle = NativeAudioBridge.nativeCreate()
        if (NativeAudioBridge.nativeStart(handle)) {
            dispatcher.onEngineEvent(EngineEvent.EngineStarted)
            pushAllParameters(dispatcher.state.value)
            startPolling()
        } else {
            dispatcher.onEngineEvent(EngineEvent.EngineFailed("No se pudo abrir la salida de audio"))
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        if (handle != 0L) NativeAudioBridge.nativeStop(handle)
    }

    fun release() {
        stop()
        if (handle != 0L) {
            NativeAudioBridge.nativeDestroy(handle)
            handle = 0L
        }
    }

    override fun onTransition(before: MixerState, after: MixerState, cause: Any, feedback: List<FeedbackCue>) {
        if (handle == 0L) return
        if (cause is DjAction.LoadTrack) loadTrack(cause)
        // La posición solo se empuja cuando la decide el usuario, nunca por el sondeo.
        positionChangeTarget(cause)?.let { deck ->
            NativeAudioBridge.nativeSeekTo(handle, deck.index, after.deck(deck).positionMs)
        }
        for (deck in DeckId.entries) syncDeck(before, after, deck)
        if (before.crossfaderPercent != after.crossfaderPercent) {
            NativeAudioBridge.nativeSetCrossfader(handle, after.crossfaderPercent.toUnit())
        }
        if (before.masterVolumePercent != after.masterVolumePercent) {
            NativeAudioBridge.nativeSetMasterGain(handle, after.masterVolumePercent.toUnit())
        }
        if (before.cueVolumePercent != after.cueVolumePercent) {
            NativeAudioBridge.nativeSetCueGain(handle, after.cueVolumePercent.toUnit())
        }
    }

    private fun positionChangeTarget(cause: Any): DeckId? = when (cause) {
        is DjAction.SeekBy -> cause.deck
        is DjAction.SeekTo -> cause.deck
        is DjAction.CueReleased -> cause.deck
        is DjAction.ReturnToCue -> cause.deck
        is DjAction.CuePressed -> cause.deck
        else -> null
    }

    private fun syncDeck(before: MixerState, after: MixerState, deck: DeckId) {
        val b = before.deck(deck)
        val a = after.deck(deck)
        val i = deck.index
        if (a.isAudible != b.isAudible) NativeAudioBridge.nativeSetPlaying(handle, i, a.isAudible)
        if (a.volumePercent != b.volumePercent) NativeAudioBridge.nativeSetDeckGain(handle, i, a.volumePercent.toUnit())
        if (a.pflEnabled != b.pflEnabled) NativeAudioBridge.nativeSetPfl(handle, i, a.pflEnabled)
    }

    private fun loadTrack(action: DjAction.LoadTrack) {
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching {
                    sourceOpener.withSource(action.track.uri) { src ->
                        NativeAudioBridge.nativeLoadTrack(handle, action.deck.index, src.fd, src.offset, src.length)
                    }
                }.getOrElse { it.message ?: "Error al abrir el archivo" }
            }
            val event = if (error == null) {
                EngineEvent.TrackLoaded(action.deck, NativeAudioBridge.nativeGetDurationMs(handle, action.deck.index))
            } else {
                EngineEvent.TrackLoadFailed(action.deck, error)
            }
            dispatcher.onEngineEvent(event)
        }
    }

    /** Sondeo cada 100 ms: posición, fin de pista y reinicio tras perder la salida de audio. */
    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                if (NativeAudioBridge.nativeNeedsRestart(handle)) {
                    // TODO(Hito 3): reintentos con espera y aviso al usuario.
                    NativeAudioBridge.nativeStart(handle)
                }
                val state = dispatcher.state.value
                for (deck in DeckId.entries) {
                    val d = state.deck(deck)
                    if (d.loadStatus != LoadStatus.Ready || !d.isAudible) continue
                    if (NativeAudioBridge.nativeHasEnded(handle, deck.index) && d.isPlaying) {
                        dispatcher.onEngineEvent(EngineEvent.TrackEnded(deck))
                    } else {
                        val pos = NativeAudioBridge.nativeGetPositionMs(handle, deck.index)
                        dispatcher.onEngineEvent(EngineEvent.PositionChanged(deck, pos))
                    }
                }
            }
        }
    }

    private fun pushAllParameters(state: MixerState) {
        for (deck in DeckId.entries) {
            val d = state.deck(deck)
            NativeAudioBridge.nativeSetDeckGain(handle, deck.index, d.volumePercent.toUnit())
            NativeAudioBridge.nativeSetPfl(handle, deck.index, d.pflEnabled)
        }
        NativeAudioBridge.nativeSetCrossfader(handle, state.crossfaderPercent.toUnit())
        NativeAudioBridge.nativeSetMasterGain(handle, state.masterVolumePercent.toUnit())
        NativeAudioBridge.nativeSetCueGain(handle, state.cueVolumePercent.toUnit())
    }

    private fun Int.toUnit(): Float = this.toFloat() / ControlSteps.MAX_PERCENT

    private companion object {
        const val POLL_INTERVAL_MS = 100L
    }
}
