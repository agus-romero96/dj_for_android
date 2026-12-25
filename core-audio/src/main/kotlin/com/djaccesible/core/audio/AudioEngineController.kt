package com.djaccesible.core.audio

import com.djaccesible.core.domain.ControlSteps
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.DjActionDispatcher
import com.djaccesible.core.domain.EngineEvent
import com.djaccesible.core.domain.EngineStatus
import com.djaccesible.core.domain.FeedbackCue
import com.djaccesible.core.domain.LoadStatus
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.TransitionListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    /** Para no repetir "Salida de audio cambiada" si la salida se reabre varias veces seguidas. */
    private var lastRestartNoticeMs = 0L
    private var lastRestartMs = 0L
    private val loadJobs = mutableMapOf<DeckId, Job>()

    private val _engineInfo = MutableStateFlow<EngineInfo?>(null)
    /** Diagnóstico del motor (se refresca cada segundo). null = sin salida de audio. */
    val engineInfo: StateFlow<EngineInfo?> = _engineInfo.asStateFlow()

    fun start() {
        if (handle == 0L) handle = NativeAudioBridge.nativeCreate()
        pushAllParameters(dispatcher.state.value)
        if (NativeAudioBridge.nativeStart(handle)) {
            dispatcher.onEngineEvent(EngineEvent.EngineStarted)
        } else {
            dispatcher.onEngineEvent(EngineEvent.EngineFailed(OPEN_FAILED))
        }
        refreshInfo()
        // El sondeo corre siempre: también reintenta abrir la salida si falló.
        startPolling()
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
        // Solo si el reducer aceptó la carga (Load Lock puede rechazarla).
        if (cause is DjAction.LoadTrack && after.deck(cause.deck).let { it.loadStatus == LoadStatus.Loading && it.track == cause.track }) {
            loadTrack(cause)
        }
        // La posición solo se empuja cuando la decide el usuario, nunca por el sondeo.
        positionChangeTarget(before, after, cause)?.let { deck ->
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
        if (before.testToneEnabled != after.testToneEnabled) {
            NativeAudioBridge.nativeSetTestTone(handle, after.testToneEnabled)
        }
    }

    private fun positionChangeTarget(before: MixerState, after: MixerState, cause: Any): DeckId? = when (cause) {
        // Play al final de la pista rebobina (lo decide el reducer): hay que saltar antes de sonar.
        is DjAction.Play -> cause.deck.takeIf { before.deck(it).positionMs != after.deck(it).positionMs }
        is DjAction.TogglePlay -> cause.deck.takeIf { before.deck(it).positionMs != after.deck(it).positionMs }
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
        // Una carga nueva en el mismo deck cancela la anterior (la nativa aborta por su token).
        loadJobs.remove(action.deck)?.cancel()
        NativeAudioBridge.nativeCancelLoad(handle, action.deck.index)
        loadJobs[action.deck] = scope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching {
                    sourceOpener.withSource(action.track.uri) { src ->
                        NativeAudioBridge.nativeLoadTrack(handle, action.deck.index, src.fd, src.offset, src.length)
                    }
                }.getOrElse { it.message ?: "No se pudo abrir el archivo." }
            }
            if (error == NativeAudioBridge.LOAD_CANCELLED) return@launch
            // Si mientras tanto se pidió otra pista para este deck, este resultado ya no vale.
            if (dispatcher.state.value.deck(action.deck).track != action.track) return@launch
            loadJobs.remove(action.deck)
            val event = if (error == null) {
                EngineEvent.TrackLoaded(action.deck, NativeAudioBridge.nativeGetDurationMs(handle, action.deck.index))
            } else {
                EngineEvent.TrackLoadFailed(action.deck, error)
            }
            dispatcher.onEngineEvent(event)
        }
    }

    /**
     * Sondeo cada 100 ms: posición y fin de pista. Cada segundo: ajuste anticortes e información
     * del motor. Si la salida se pierde, la reabre (3 intentos) y, si falla, reintenta cada 5 s.
     */
    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            var tick = 0L
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                tick++
                if (NativeAudioBridge.nativeNeedsRestart(handle)) {
                    // Freno anti-bucle: si la salida se cae muy seguido, esperar antes de reabrir.
                    val now = System.currentTimeMillis()
                    if (now - lastRestartMs < RAPID_RESTART_MS) delay(RAPID_RESTART_BACKOFF_MS)
                    lastRestartMs = System.currentTimeMillis()
                    restartOutput()
                } else if (dispatcher.state.value.engineStatus == EngineStatus.ERROR && tick % RETRY_EVERY_TICKS == 0L) {
                    if (startOnIo()) dispatcher.onEngineEvent(EngineEvent.OutputRestarted)
                }
                if (tick % INFO_EVERY_TICKS == 0L) {
                    NativeAudioBridge.nativeTuneBuffer(handle)
                    refreshInfo()
                }
                val state = dispatcher.state.value
                for (deck in DeckId.entries) {
                    val d = state.deck(deck)
                    if (d.loadStatus != LoadStatus.Ready || !d.isAudible) continue
                    if (NativeAudioBridge.nativeHasEnded(handle, deck.index)) {
                        dispatcher.onEngineEvent(EngineEvent.TrackEnded(deck))
                    } else {
                        val pos = NativeAudioBridge.nativeGetPositionMs(handle, deck.index)
                        dispatcher.onEngineEvent(EngineEvent.PositionChanged(deck, pos))
                    }
                }
            }
        }
    }

    private suspend fun restartOutput() {
        repeat(RESTART_ATTEMPTS) {
            if (startOnIo()) {
                val now = System.currentTimeMillis()
                if (now - lastRestartNoticeMs > RESTART_NOTICE_GAP_MS) {
                    dispatcher.onEngineEvent(EngineEvent.OutputRestarted)
                }
                lastRestartNoticeMs = now
                refreshInfo()
                return
            }
            delay(RESTART_DELAY_MS)
        }
        _engineInfo.value = null
        dispatcher.onEngineEvent(EngineEvent.EngineFailed(RESTART_FAILED))
    }

    /** Abrir un stream puede tardar cientos de ms: fuera del hilo principal. */
    private suspend fun startOnIo(): Boolean = withContext(Dispatchers.IO) { NativeAudioBridge.nativeStart(handle) }

    private fun refreshInfo() {
        _engineInfo.value = NativeAudioBridge.nativeGetEngineInfo(handle)?.let(EngineInfo::fromNative)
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
        NativeAudioBridge.nativeSetTestTone(handle, state.testToneEnabled)
    }

    private fun Int.toUnit(): Float = this.toFloat() / ControlSteps.MAX_PERCENT

    private companion object {
        const val POLL_INTERVAL_MS = 100L
        const val INFO_EVERY_TICKS = 10L        // 1 s
        const val RETRY_EVERY_TICKS = 50L       // 5 s
        const val RESTART_ATTEMPTS = 3
        const val RESTART_DELAY_MS = 300L
        const val RESTART_NOTICE_GAP_MS = 5_000L
        const val RAPID_RESTART_MS = 1_000L
        const val RAPID_RESTART_BACKOFF_MS = 500L
        const val OPEN_FAILED = "No se pudo abrir la salida de audio"
        const val RESTART_FAILED = "No se pudo recuperar la salida de audio"
    }
}
