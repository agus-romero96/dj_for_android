package com.djaccesible.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.core.audio.AudioEngineController
import com.djaccesible.core.audio.EngineInfo
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.FeedbackCue
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.RejectReason
import com.djaccesible.core.domain.Track
import com.djaccesible.core.domain.TransitionListener
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { NORMAL, BOOTH }

/** Pestañas de la Vista Normal. */
enum class MainTab { MIX, LIBRARY }

sealed interface LibraryState {
    data object NeedsPermission : LibraryState
    data object Loading : LibraryState
    data class Loaded(val tracks: List<Track>) : LibraryState
}

data class UiState(
    val screen: Screen = Screen.NORMAL,
    val tab: MainTab = MainTab.MIX,
    val library: LibraryState = LibraryState.NeedsPermission,
    /** Último aviso importante. La Vista Normal lo muestra en una live region (lo dice el lector). */
    val alert: String? = null,
    val screenReaderActive: Boolean = false,
)

class DjViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as DjApplication).container
    private val dispatcher = container.dispatcher
    val phrases: AndroidFeedbackPhrases = container.phrases

    val mixerState: StateFlow<MixerState> = dispatcher.state

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val engine = AudioEngineController(dispatcher, container.trackSourceOpener, viewModelScope)

    /** Diagnóstico del motor para "Más opciones del mezclador" (soundcheck). */
    val engineInfo: StateFlow<EngineInfo?> = engine.engineInfo

    private val feedbackListener = TransitionListener { _, after, _, feedback ->
        if (feedback.isEmpty()) return@TransitionListener
        container.haptics.onFeedback(feedback)
        container.voice.onFeedback(after, feedback)
        alertFor(feedback)?.let(::showAlert)
    }

    private var alertJob: Job? = null

    /**
     * Las live regions solo se anuncian si el texto CAMBIA. Para que un aviso repetido
     * (p. ej. el mismo error dos veces) se vuelva a decir, primero se vacía y luego se publica.
     */
    private fun showAlert(message: String) {
        alertJob?.cancel()
        alertJob = viewModelScope.launch {
            _ui.update { it.copy(alert = null) }
            delay(ALERT_RESET_MS)
            _ui.update { it.copy(alert = message) }
        }
    }

    init {
        dispatcher.addListener(engine)
        dispatcher.addListener(feedbackListener)
        engine.start()
    }

    /** Punto único de entrada de ambas vistas. */
    fun onAction(action: DjAction) = dispatcher.dispatch(action)

    fun onPermissionResult(granted: Boolean) {
        if (!granted) {
            _ui.update { it.copy(library = LibraryState.NeedsPermission) }
            return
        }
        _ui.update { it.copy(library = LibraryState.Loading) }
        viewModelScope.launch {
            val tracks = container.trackRepository.loadLocalTracks()
            _ui.update { it.copy(library = LibraryState.Loaded(tracks)) }
        }
    }

    fun setScreen(screen: Screen) {
        _ui.update { it.copy(screen = screen) }
        updateVoicePolicy()
    }

    fun setTab(tab: MainTab) = _ui.update { it.copy(tab = tab) }

    /** Desde la Biblioteca: carga y vuelve a Mezcla (el aviso "pista cargada" lo dirá el lector). */
    fun loadTrack(deck: DeckId, track: Track) {
        onAction(DjAction.LoadTrack(deck, track))
        setTab(MainTab.MIX)
    }

    fun setScreenReaderActive(active: Boolean) {
        _ui.update { it.copy(screenReaderActive = active) }
        updateVoicePolicy()
    }

    /** En Vista Normal con lector activo, las alertas las dice el lector (live region), no el TTS. */
    private fun updateVoicePolicy() {
        val s = _ui.value
        container.voice.screenReaderHandlesAlerts = s.screenReaderActive && s.screen == Screen.NORMAL
    }

    private fun alertFor(feedback: List<FeedbackCue>): String? {
        val app = getApplication<Application>()
        return feedback.firstNotNullOfOrNull { cue ->
            when (cue) {
                is FeedbackCue.TrackLoaded -> app.getString(R.string.alert_track_loaded, cue.deck.name)
                is FeedbackCue.TrackLoadFailed -> app.getString(R.string.alert_load_failed, cue.deck.name, cue.reason)
                is FeedbackCue.TrackEndingSoon -> app.getString(R.string.tts_ending_soon, cue.deck.name)
                is FeedbackCue.EngineProblem -> app.getString(R.string.engine_error, cue.reason)
                FeedbackCue.OutputRestarted -> app.getString(R.string.output_restarted)
                // Antes solo vibraban y no se sabía por qué no pasaba nada.
                is FeedbackCue.ActionRejected -> cue.deck?.let { deck ->
                    val res = when (cue.reason) {
                        RejectReason.DECK_PLAYING -> R.string.alert_deck_playing
                        RejectReason.NO_TRACK_LOADED -> R.string.alert_no_track
                        RejectReason.TRACK_LOADING -> R.string.alert_track_loading
                    }
                    app.getString(res, deck.name)
                }
                else -> null
            }
        }
    }

    private companion object {
        const val ALERT_RESET_MS = 150L
    }

    override fun onCleared() {
        dispatcher.removeListener(feedbackListener)
        dispatcher.removeListener(engine)
        engine.release()
        container.voice.stop()
    }
}
