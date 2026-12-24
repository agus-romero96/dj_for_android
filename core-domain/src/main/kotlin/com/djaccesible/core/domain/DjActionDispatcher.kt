package com.djaccesible.core.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

/** Quien reacciona a cada transición: motor de audio, háptica, voz. */
fun interface TransitionListener {
    fun onTransition(before: MixerState, after: MixerState, cause: Any, feedback: List<FeedbackCue>)
}

/**
 * Único punto de entrada para cambiar el estado. Thread-safe: reduce + publica bajo un lock
 * (nunca se llama desde el hilo de audio). Los oyentes se invocan fuera del lock.
 */
class DjActionDispatcher(initialState: MixerState = MixerState()) {

    private val lock = Any()
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<MixerState> = _state.asStateFlow()

    private val listeners = CopyOnWriteArrayList<TransitionListener>()

    fun addListener(listener: TransitionListener) { listeners += listener }
    fun removeListener(listener: TransitionListener) { listeners -= listener }

    fun dispatch(action: DjAction) = transition(action) { MixerReducer.reduce(it, action) }

    fun onEngineEvent(event: EngineEvent) = transition(event) { MixerReducer.reduce(it, event) }

    private fun transition(cause: Any, reduce: (MixerState) -> MixerTransition): MixerTransition {
        val before: MixerState
        val transition: MixerTransition
        synchronized(lock) {
            before = _state.value
            transition = reduce(before)
            _state.value = transition.state
        }
        listeners.forEach { it.onTransition(before, transition.state, cause, transition.feedback) }
        return transition
    }
}
