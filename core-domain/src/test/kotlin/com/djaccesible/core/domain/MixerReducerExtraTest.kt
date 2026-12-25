package com.djaccesible.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Acciones y eventos que no cubre MixerReducerTest (Hito 2: cobertura del reducer). */
class MixerReducerExtraTest {

    private val track = Track(id = "1", title = "Pista", artist = null, durationMs = 120_000L, uri = "content://x")

    private fun loading(deck: DeckId = DeckId.A) = MixerReducer.reduce(MixerState(), DjAction.LoadTrack(deck, track)).state
    private fun ready(deck: DeckId = DeckId.A) =
        MixerReducer.reduce(loading(deck), EngineEvent.TrackLoaded(deck, track.durationMs)).state
    private fun playing(deck: DeckId = DeckId.A) = MixerReducer.reduce(ready(deck), DjAction.Play(deck)).state

    @Test
    fun `play mientras la pista carga se rechaza con motivo propio`() {
        val t = MixerReducer.reduce(loading(), DjAction.Play(DeckId.A))
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.TRACK_LOADING, DeckId.A)), t.feedback)
    }

    @Test
    fun `play dos veces no repite feedback y pause en pausa no hace nada`() {
        assertTrue(MixerReducer.reduce(playing(), DjAction.Play(DeckId.A)).feedback.isEmpty())
        val t = MixerReducer.reduce(ready(), DjAction.Pause(DeckId.A))
        assertTrue(t.feedback.isEmpty())
        assertFalse(t.state.deckA.isPlaying)
    }

    @Test
    fun `pause detiene y avisa`() {
        val t = MixerReducer.reduce(playing(), DjAction.Pause(DeckId.A))
        assertFalse(t.state.deckA.isPlaying)
        assertEquals(listOf(FeedbackCue.Paused(DeckId.A)), t.feedback)
    }

    @Test
    fun `volver al cue sin pista se rechaza y con pista vuelve y pausa`() {
        val rejected = MixerReducer.reduce(MixerState(), DjAction.ReturnToCue(DeckId.A))
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.NO_TRACK_LOADED, DeckId.A)), rejected.feedback)

        val moved = MixerReducer.reduce(playing(), EngineEvent.PositionChanged(DeckId.A, 50_000L)).state
        val t = MixerReducer.reduce(moved, DjAction.ReturnToCue(DeckId.A))
        assertEquals(0L, t.state.deckA.positionMs)
        assertFalse(t.state.deckA.isPlaying)
        assertEquals(listOf(FeedbackCue.ReturnedToCue(DeckId.A)), t.feedback)
    }

    @Test
    fun `soltar cue sin preescucha no hace nada`() {
        val t = MixerReducer.reduce(ready(), DjAction.CueReleased(DeckId.A))
        assertTrue(t.feedback.isEmpty())
        assertEquals(ready(), t.state)
    }

    @Test
    fun `cue sin pista se rechaza`() {
        val t = MixerReducer.reduce(MixerState(), DjAction.CuePressed(DeckId.B))
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.NO_TRACK_LOADED, DeckId.B)), t.feedback)
    }

    @Test
    fun `seek sin pista se rechaza`() {
        val t = MixerReducer.reduce(MixerState(), DjAction.SeekBy(DeckId.A, 1_000L))
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.NO_TRACK_LOADED, DeckId.A)), t.feedback)
    }

    @Test
    fun `retroceder lejos del final rearma el aviso de 30 segundos`() {
        val warned = MixerReducer.reduce(playing(), EngineEvent.PositionChanged(DeckId.A, 100_000L)).state
        assertTrue(warned.deckA.endingSoonNotified)
        val back = MixerReducer.reduce(warned, DjAction.SeekTo(DeckId.A, 10_000L)).state
        assertFalse(back.deckA.endingSoonNotified)
        val nearEnd = MixerReducer.reduce(warned, DjAction.SeekBy(DeckId.A, 1_000L)).state
        assertTrue(nearEnd.deckA.endingSoonNotified)
    }

    @Test
    fun `set volume y preescucha cambian el deck correcto`() {
        val v = MixerReducer.reduce(MixerState(), DjAction.SetVolume(DeckId.B, 30)).state
        assertEquals(30, v.deckB.volumePercent)
        assertEquals(ControlSteps.DEFAULT_DECK_VOLUME, v.deckA.volumePercent)
        val pfl = MixerReducer.reduce(v, DjAction.SetPfl(DeckId.B, true)).state
        assertTrue(pfl.deckB.pflEnabled)
        assertFalse(pfl.deckA.pflEnabled)
    }

    @Test
    fun `bajar volumen a cero avisa del tope`() {
        val state = MixerState().withDeck(DeckId.A) { it.copy(volumePercent = 5) }
        val t = MixerReducer.reduce(state, DjAction.AdjustVolume(DeckId.A, -ControlSteps.COARSE))
        assertEquals(0, t.state.deckA.volumePercent)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.DECK_VOLUME, DeckId.A)), t.feedback)
    }

    @Test
    fun `volumen master y de cue se limitan y avisan del tope`() {
        val master = MixerReducer.reduce(MixerState(), DjAction.AdjustMasterVolume(5))
        assertEquals(100, master.state.masterVolumePercent)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.MASTER_VOLUME)), master.feedback)
        val masterDown = MixerReducer.reduce(master.state, DjAction.AdjustMasterVolume(-10))
        assertEquals(90, masterDown.state.masterVolumePercent)
        assertTrue(masterDown.feedback.isEmpty())

        val cue = MixerReducer.reduce(MixerState(), DjAction.AdjustCueVolume(-100))
        assertEquals(0, cue.state.cueVolumePercent)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.CUE_VOLUME)), cue.feedback)
        assertTrue(MixerReducer.reduce(MixerState(), DjAction.AdjustCueVolume(5)).feedback.isEmpty())
    }

    @Test
    fun `crossfader a los extremos avisa del tope y cruzar bajando avisa del centro`() {
        val full = MixerReducer.reduce(MixerState(), DjAction.SetCrossfader(150))
        assertEquals(100, full.state.crossfaderPercent)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.CROSSFADER)), full.feedback)

        val down = MixerReducer.reduce(MixerState(crossfaderPercent = 60), DjAction.AdjustCrossfader(-20))
        assertEquals(40, down.state.crossfaderPercent)
        assertEquals(listOf(FeedbackCue.CrossfaderCentered), down.feedback)
    }

    @Test
    fun `expulsar vacia el deck pero conserva volumen y preescucha`() {
        val state = playing().withDeck(DeckId.A) { it.copy(volumePercent = 55, pflEnabled = true) }
        val t = MixerReducer.reduce(state, DjAction.EjectTrack(DeckId.A))
        assertNull(t.state.deckA.track)
        assertEquals(LoadStatus.Empty, t.state.deckA.loadStatus)
        assertFalse(t.state.deckA.isPlaying)
        assertEquals(55, t.state.deckA.volumePercent)
        assertTrue(t.state.deckA.pflEnabled)
    }

    @Test
    fun `anunciar estado solo emite feedback`() {
        val t = MixerReducer.reduce(MixerState(), DjAction.AnnounceStatus(DeckId.B))
        assertEquals(MixerState(), t.state)
        assertEquals(listOf(FeedbackCue.AnnounceRequested(DeckId.B)), t.feedback)
    }

    @Test
    fun `eventos del motor cambian su estado`() {
        val started = MixerReducer.reduce(MixerState(), EngineEvent.EngineStarted)
        assertEquals(EngineStatus.RUNNING, started.state.engineStatus)

        val failed = MixerReducer.reduce(started.state, EngineEvent.EngineFailed("sin salida"))
        assertEquals(EngineStatus.ERROR, failed.state.engineStatus)
        assertEquals(listOf(FeedbackCue.EngineProblem("sin salida")), failed.feedback)
    }

    @Test
    fun `load lock rechaza cargar en un deck que esta sonando`() {
        val other = track.copy(id = "2", title = "Otra")
        val t = MixerReducer.reduce(playing(), DjAction.LoadTrack(DeckId.A, other))
        assertEquals(track, t.state.deckA.track)
        assertTrue(t.state.deckA.isPlaying)
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.DECK_PLAYING, DeckId.A)), t.feedback)
    }

    @Test
    fun `load lock tambien protege la preescucha de cue`() {
        val previewing = MixerReducer.reduce(ready(), DjAction.CuePressed(DeckId.A)).state
        val t = MixerReducer.reduce(previewing, DjAction.LoadTrack(DeckId.A, track.copy(id = "2")))
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.DECK_PLAYING, DeckId.A)), t.feedback)
    }

    @Test
    fun `se puede cargar en un deck en pausa, cargando o en el otro deck mientras suena`() {
        val other = track.copy(id = "2", title = "Otra")
        assertEquals(other, MixerReducer.reduce(ready(), DjAction.LoadTrack(DeckId.A, other)).state.deckA.track)
        assertEquals(other, MixerReducer.reduce(loading(), DjAction.LoadTrack(DeckId.A, other)).state.deckA.track)
        val bWhileAPlays = MixerReducer.reduce(playing(DeckId.A), DjAction.LoadTrack(DeckId.B, other))
        assertEquals(LoadStatus.Loading, bWhileAPlays.state.deckB.loadStatus)
        assertTrue(bWhileAPlays.feedback.isEmpty())
    }

    @Test
    fun `salida reiniciada vuelve a running y avisa`() {
        val failed = MixerReducer.reduce(MixerState(), EngineEvent.EngineFailed("x")).state
        val t = MixerReducer.reduce(failed, EngineEvent.OutputRestarted)
        assertEquals(EngineStatus.RUNNING, t.state.engineStatus)
        assertEquals(listOf(FeedbackCue.OutputRestarted), t.feedback)
    }

    @Test
    fun `tono de prueba se activa y desactiva sin feedback`() {
        val on = MixerReducer.reduce(MixerState(), DjAction.SetTestTone(true))
        assertTrue(on.state.testToneEnabled)
        assertTrue(on.feedback.isEmpty())
        assertFalse(MixerReducer.reduce(on.state, DjAction.SetTestTone(false)).state.testToneEnabled)
    }

    @Test
    fun `fallo de carga marca el deck y avisa`() {
        val t = MixerReducer.reduce(loading(), EngineEvent.TrackLoadFailed(DeckId.A, "formato"))
        assertEquals(LoadStatus.Failed("formato"), t.state.deckA.loadStatus)
        assertFalse(t.state.deckA.isReady)
        assertEquals(listOf(FeedbackCue.TrackLoadFailed(DeckId.A, "formato")), t.feedback)
    }

    @Test
    fun `fin de pista detiene el deck y deja la posicion al final`() {
        val t = MixerReducer.reduce(playing(), EngineEvent.TrackEnded(DeckId.A))
        assertFalse(t.state.deckA.isAudible)
        assertEquals(track.durationMs, t.state.deckA.positionMs)
        assertEquals(0L, t.state.deckA.remainingMs)
        assertEquals(listOf(FeedbackCue.TrackEnded(DeckId.A)), t.feedback)
    }

    @Test
    fun `pistas mas cortas que 30 segundos no emiten aviso de final`() {
        val short = track.copy(durationMs = 20_000L)
        val loaded = MixerReducer.reduce(
            MixerReducer.reduce(MixerState(), DjAction.LoadTrack(DeckId.A, short)).state,
            EngineEvent.TrackLoaded(DeckId.A, short.durationMs),
        ).state
        val p = MixerReducer.reduce(loaded, DjAction.Play(DeckId.A)).state
        assertTrue(MixerReducer.reduce(p, EngineEvent.PositionChanged(DeckId.A, 5_000L)).feedback.isEmpty())
    }

    @Test
    fun `deck id y estados derivados`() {
        assertEquals(DeckId.B, DeckId.A.other)
        assertEquals(DeckId.A, DeckId.B.other)
        assertEquals(DeckId.B, DeckId.fromIndex(1))
        assertTrue(MixerState().isCrossfaderCentered)
        assertFalse(MixerState(crossfaderPercent = 49).isCrossfaderCentered)
    }

    @Test
    fun `snap con direccion cero no cambia el valor`() {
        assertEquals(45, ControlSteps.snapToCoarse(45, 0))
    }

    @Test
    fun `dispatcher deja de notificar al oyente eliminado`() {
        val dispatcher = DjActionDispatcher()
        var calls = 0
        val listener = TransitionListener { _, _, _, _ -> calls++ }
        dispatcher.addListener(listener)
        dispatcher.onEngineEvent(EngineEvent.EngineStarted)
        dispatcher.removeListener(listener)
        dispatcher.dispatch(DjAction.CenterCrossfader)
        assertEquals(1, calls)
        assertEquals(EngineStatus.RUNNING, dispatcher.state.value.engineStatus)
    }

    private fun ended(cueMs: Long? = null): MixerState {
        var s = ready()
        if (cueMs != null) {
            s = MixerReducer.reduce(s, DjAction.SeekTo(DeckId.A, cueMs)).state
            s = MixerReducer.reduce(s, DjAction.CuePressed(DeckId.A)).state
            s = MixerReducer.reduce(s, DjAction.CueReleased(DeckId.A)).state
        }
        s = MixerReducer.reduce(s, DjAction.Play(DeckId.A)).state
        return MixerReducer.reduce(s, EngineEvent.TrackEnded(DeckId.A)).state
    }

    @Test
    fun `play al final de la pista vuelve al punto cue`() {
        val t = MixerReducer.reduce(ended(cueMs = 30_000L), DjAction.Play(DeckId.A))
        assertTrue(t.state.deckA.isPlaying)
        assertEquals(30_000L, t.state.deckA.positionMs)
        assertFalse(t.state.deckA.endingSoonNotified)
    }

    @Test
    fun `play al final con el cue al final vuelve al inicio`() {
        val s = ended().withDeck(DeckId.A) { it.copy(cuePointMs = track.durationMs) }
        val t = MixerReducer.reduce(s, DjAction.Play(DeckId.A))
        assertEquals(0L, t.state.deckA.positionMs)
    }

    @Test
    fun `play a mitad de pista no mueve la posicion`() {
        val s = MixerReducer.reduce(ready(), DjAction.SeekTo(DeckId.A, 45_000L)).state
        assertEquals(45_000L, MixerReducer.reduce(s, DjAction.Play(DeckId.A)).state.deckA.positionMs)
    }

    @Test
    fun `quedan 30 s solo avisa si el deck se oye por el Master`() {
        val nearEnd = track.durationMs - 20_000L
        // Crossfader todo a B: el Deck A no llega al público.
        val silenced = MixerReducer.reduce(playing(), DjAction.SetCrossfader(100)).state
        val t1 = MixerReducer.reduce(silenced, EngineEvent.PositionChanged(DeckId.A, nearEnd))
        assertTrue(t1.feedback.none { it is FeedbackCue.TrackEndingSoon })
        // Al subirlo dentro de los últimos 30 s, avisa en el siguiente sondeo.
        val raised = MixerReducer.reduce(t1.state, DjAction.SetCrossfader(50)).state
        val t2 = MixerReducer.reduce(raised, EngineEvent.PositionChanged(DeckId.A, nearEnd + 100))
        assertTrue(t2.feedback.contains(FeedbackCue.TrackEndingSoon(DeckId.A)))
    }

    @Test
    fun `isOnMaster exige play, volumen, master y crossfader`() {
        val s = playing(DeckId.B)
        assertTrue(s.isOnMaster(DeckId.B))
        assertFalse(s.isOnMaster(DeckId.A))
        assertFalse(s.copy(crossfaderPercent = 0).isOnMaster(DeckId.B))
        assertFalse(s.copy(masterVolumePercent = 0).isOnMaster(DeckId.B))
        assertFalse(s.withDeck(DeckId.B) { it.copy(volumePercent = 0) }.isOnMaster(DeckId.B))
        val a = playing(DeckId.A)
        assertTrue(a.copy(crossfaderPercent = 0).isOnMaster(DeckId.A))
        assertFalse(a.copy(crossfaderPercent = 100).isOnMaster(DeckId.A))
    }
}
