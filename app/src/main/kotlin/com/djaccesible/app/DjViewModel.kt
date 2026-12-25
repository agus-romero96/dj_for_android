package com.djaccesible.app

import android.app.Application
import android.net.Uri
import com.djaccesible.app.data.FolderContents
import com.djaccesible.app.data.FolderRef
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
import com.djaccesible.core.feedback.HapticPattern
import kotlinx.coroutines.CancellationException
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

/** Dónde está la persona dentro de la Biblioteca. */
sealed interface BrowserLocation {
    data object Home : BrowserLocation
    data object AllTracks : BrowserLocation
    /** [path] empieza en la carpeta raíz elegida; el último elemento es la carpeta abierta. */
    data class Folder(val path: List<FolderRef>) : BrowserLocation
}

data class BrowserState(
    val location: BrowserLocation = BrowserLocation.Home,
    val roots: List<FolderRef> = emptyList(),
    /** Contenido de la carpeta abierta; null mientras se lista. */
    val contents: FolderContents? = null,
)

data class UiState(
    val screen: Screen = Screen.NORMAL,
    val tab: MainTab = MainTab.MIX,
    val library: LibraryState = LibraryState.NeedsPermission,
    val browser: BrowserState = BrowserState(),
    /** Último aviso importante. La Vista Normal lo muestra en una live region (lo dice el lector). */
    val alert: String? = null,
    val screenReaderActive: Boolean = false,
    val feedback: FeedbackSettings = FeedbackSettings(),
)

data class FeedbackSettings(val vibration: Boolean = true, val voice: Boolean = true)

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
        alertFor(after, feedback)?.let(::showAlert)
    }

    private var alertJob: Job? = null
    private val folders = container.folderRepository
    private var listJob: Job? = null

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
        _ui.update { it.copy(feedback = FeedbackSettings(container.vibrationEnabled, container.voiceEnabled)) }
        dispatcher.addListener(engine)
        dispatcher.addListener(feedbackListener)
        engine.start()
        viewModelScope.launch {
            val roots = folders.roots()
            _ui.update { it.copy(browser = it.browser.copy(roots = roots)) }
        }
    }

    // --- Navegador de carpetas (Hito 4b) ---


    private fun app() = getApplication<Application>()

    fun openAllTracks() {
        listJob?.cancel()
        _ui.update { it.copy(browser = it.browser.copy(location = BrowserLocation.AllTracks, contents = null)) }
        (_ui.value.library as? LibraryState.Loaded)?.let {
            showAlert(app().getString(R.string.browser_entered, app().getString(R.string.browser_all_tracks), tracksText(it.tracks.size)))
        }
    }

    fun openFolder(folder: FolderRef) {
        val path = when (val loc = _ui.value.browser.location) {
            is BrowserLocation.Folder -> loc.path + folder
            else -> listOf(folder)
        }
        showFolder(path)
    }

    /** Subir de carpeta (botón visible y gesto Atrás). */
    fun goUp() {
        when (val loc = _ui.value.browser.location) {
            is BrowserLocation.Folder -> if (loc.path.size > 1) showFolder(loc.path.dropLast(1)) else goHome()
            BrowserLocation.AllTracks -> goHome()
            BrowserLocation.Home -> Unit
        }
    }

    private fun goHome() {
        listJob?.cancel()
        _ui.update { it.copy(browser = it.browser.copy(location = BrowserLocation.Home, contents = null)) }
        showAlert(app().getString(R.string.browser_home))
    }

    private fun showFolder(path: List<FolderRef>) {
        listJob?.cancel()
        _ui.update { it.copy(browser = it.browser.copy(location = BrowserLocation.Folder(path), contents = null)) }
        listJob = viewModelScope.launch {
            val folder = path.last()
            val contents = try {
                folders.list(folder)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(browser = it.browser.copy(contents = FolderContents(emptyList(), emptyList()))) }
                showAlert(app().getString(R.string.browser_folder_error, folder.name))
                return@launch
            }
            _ui.update { it.copy(browser = it.browser.copy(contents = contents)) }
            showAlert(app().getString(R.string.browser_entered, folder.name, contentsText(contents)))
            fillTrackDetails(contents)
        }
    }

    /** Artista y duración se leen después, pista a pista, sin bloquear la navegación. */
    private suspend fun fillTrackDetails(contents: FolderContents) {
        for (track in contents.tracks) {
            if (track.durationMs > 0) continue
            val details = folders.details(track) ?: continue
            _ui.update { ui ->
                val current = ui.browser.contents ?: return@update ui
                val tracks = current.tracks.map {
                    if (it.uri == track.uri) it.copy(artist = details.artist, durationMs = details.durationMs) else it
                }
                ui.copy(browser = ui.browser.copy(contents = current.copy(tracks = tracks)))
            }
        }
    }

    fun addRootFolder(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            val root = folders.addRoot(treeUri)
            if (root == null) {
                showAlert(app().getString(R.string.browser_add_failed))
                return@launch
            }
            val roots = folders.roots()
            _ui.update { it.copy(browser = it.browser.copy(roots = roots)) }
            showFolder(listOf(root))
        }
    }

    fun removeRootFolder(root: FolderRef) {
        viewModelScope.launch {
            folders.removeRoot(root)
            val roots = folders.roots()
            listJob?.cancel()
            _ui.update { it.copy(browser = BrowserState(roots = roots)) }
            showAlert(app().getString(R.string.browser_removed, root.name))
        }
    }

    private fun tracksText(n: Int) = app().resources.getQuantityString(R.plurals.tracks_count, n, n)

    private fun contentsText(c: FolderContents): String {
        val res = app().resources
        return when {
            c.folders.isEmpty() && c.tracks.isEmpty() -> app().getString(R.string.browser_empty)
            c.folders.isEmpty() -> tracksText(c.tracks.size)
            c.tracks.isEmpty() -> res.getQuantityString(R.plurals.folders_count, c.folders.size, c.folders.size)
            else -> tracksText(c.tracks.size) + ", " +
                res.getQuantityString(R.plurals.folders_count, c.folders.size, c.folders.size)
        }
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

    fun setVibration(enabled: Boolean) {
        container.vibrationEnabled = enabled
        _ui.update { it.copy(feedback = it.feedback.copy(vibration = enabled)) }
    }

    fun setVoice(enabled: Boolean) {
        container.voiceEnabled = enabled
        _ui.update { it.copy(feedback = it.feedback.copy(voice = enabled)) }
    }

    private var vibrationDemoIndex = 0

    /** Un solo botón recorre todos los patrones: vibra y dice cuál es (para aprenderlos al tacto). */
    fun testNextVibration() {
        if (!container.vibrationEnabled) {
            showAlert(app().getString(R.string.vibration_disabled))
            return
        }
        val patterns = HapticPattern.entries
        val pattern = patterns[vibrationDemoIndex % patterns.size]
        vibrationDemoIndex++
        container.haptics.play(pattern)
        showAlert(app().getString(R.string.vibration_demo, pattern.ordinal + 1, patterns.size, app().getString(hapticName(pattern))))
    }

    private fun hapticName(p: HapticPattern): Int = when (p) {
        HapticPattern.PLAY -> R.string.haptic_play
        HapticPattern.PAUSE -> R.string.haptic_pause
        HapticPattern.CUE -> R.string.haptic_cue
        HapticPattern.CENTER -> R.string.haptic_center
        HapticPattern.LIMIT -> R.string.haptic_limit
        HapticPattern.STEP -> R.string.haptic_step
        HapticPattern.LOADED -> R.string.haptic_loaded
        HapticPattern.ALERT -> R.string.haptic_alert
        HapticPattern.ERROR -> R.string.haptic_error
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

    private fun alertFor(state: MixerState, feedback: List<FeedbackCue>): String? {
        val app = getApplication<Application>()
        return feedback.firstNotNullOfOrNull { cue ->
            when (cue) {
                is FeedbackCue.TrackLoaded -> app.getString(R.string.alert_track_loaded, cue.deck.name)
                is FeedbackCue.TrackLoadFailed -> app.getString(R.string.alert_load_failed, cue.deck.name, cue.reason)
                is FeedbackCue.TrackEndingSoon -> phrases.endingSoon(state, cue)
                // Con lector en Vista Normal, "Anunciar estado" lo dice el lector (no el TTS).
                is FeedbackCue.AnnounceRequested ->
                    phrases.status(state, cue).takeIf { container.voice.screenReaderHandlesAlerts }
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
