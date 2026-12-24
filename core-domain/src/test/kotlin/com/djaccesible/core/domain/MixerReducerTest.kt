package com.djaccesible.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MixerReducerTest {

    private val track = Track(id = "1", title = "Pista", artist = "Artista", durationMs = 180_000L, uri = "content://x")

    private fun readyState(deck: DeckId = DeckId.A): MixerState {
        val loading = MixerReducer.reduce(MixerState(), DjAction.LoadTrack(deck, track)).state
        return MixerReducer.reduce(loading, EngineEvent.TrackLoaded(deck, track.durationMs)).state
    }

    @Test
    fun `play sin pista se rechaza`() {
        val t = MixerReducer.reduce(MixerState(), DjAction.TogglePlay(DeckId.A))
        assertFalse(t.state.deckA.isPlaying)
        assertEquals(listOf(FeedbackCue.ActionRejected(RejectReason.NO_TRACK_LOADED, DeckId.A)), t.feedback)
    }

    @Test
    fun `toggle play alterna y emite feedback`() {
        val playing = MixerReducer.reduce(readyState(), DjAction.TogglePlay(DeckId.A))
        assertTrue(playing.state.deckA.isPlaying)
        assertEquals(listOf(FeedbackCue.PlayStarted(DeckId.A)), playing.feedback)

        val paused = MixerReducer.reduce(playing.state, DjAction.TogglePlay(DeckId.A))
        assertFalse(paused.state.deckA.isPlaying)
        assertEquals(listOf(FeedbackCue.Paused(DeckId.A)), paused.feedback)
    }

    @Test
    fun `volumen se limita a 0 y 100 y avisa del tope`() {
        val state = MixerState().withDeck(DeckId.A) { it.copy(volumePercent = 95) }
        val t = MixerReducer.reduce(state, DjAction.AdjustVolume(DeckId.A, ControlSteps.COARSE))
        assertEquals(100, t.state.deckA.volumePercent)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.DECK_VOLUME, DeckId.A)), t.feedback)

        val again = MixerReducer.reduce(t.state, DjAction.AdjustVolume(DeckId.A, ControlSteps.FINE))
        assertEquals(100, again.state.deckA.volumePercent)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.DECK_VOLUME, DeckId.A)), again.feedback)
    }

    @Test
    fun `volumen emite paso solo al llegar o cruzar un multiplo de 10`() {
        val at79 = MixerState().withDeck(DeckId.A) { it.copy(volumePercent = 79) }
        assertEquals(
            listOf(FeedbackCue.VolumeStep(DeckId.A, 80)),
            MixerReducer.reduce(at79, DjAction.AdjustVolume(DeckId.A, 1)).feedback,
        )
        val at80 = at79.withDeck(DeckId.A) { it.copy(volumePercent = 80) }
        assertTrue(MixerReducer.reduce(at80, DjAction.AdjustVolume(DeckId.A, 1)).feedback.isEmpty())
        assertTrue(MixerReducer.reduce(at80, DjAction.AdjustVolume(DeckId.A, -1)).feedback.isEmpty())
        val at81 = at79.withDeck(DeckId.A) { it.copy(volumePercent = 81) }
        assertEquals(
            listOf(FeedbackCue.VolumeStep(DeckId.A, 80)),
            MixerReducer.reduce(at81, DjAction.AdjustVolume(DeckId.A, -1)).feedback,
        )
    }

    @Test
    fun `crossfader avisa al cruzar el centro exacto`() {
        val state = MixerState(crossfaderPercent = 45)
        val t = MixerReducer.reduce(state, DjAction.AdjustCrossfader(ControlSteps.COARSE))
        assertEquals(55, t.state.crossfaderPercent)
        assertEquals(listOf(FeedbackCue.CrossfaderCentered), t.feedback)

        val noCross = MixerReducer.reduce(MixerState(crossfaderPercent = 55), DjAction.AdjustCrossfader(1))
        assertTrue(noCross.feedback.isEmpty())
    }

    @Test
    fun `centrar crossfader deja 50 y no repite feedback si ya estaba centrado`() {
        val t = MixerReducer.reduce(MixerState(crossfaderPercent = 12), DjAction.CenterCrossfader)
        assertTrue(t.state.isCrossfaderCentered)
        assertEquals(listOf(FeedbackCue.CrossfaderCentered), t.feedback)
        assertTrue(MixerReducer.reduce(t.state, DjAction.CenterCrossfader).feedback.isEmpty())
    }

    @Test
    fun `flujo cue estilo CDJ`() {
        val paused = MixerReducer.reduce(readyState(), DjAction.SeekTo(DeckId.A, 12_000L)).state

        val pressed = MixerReducer.reduce(paused, DjAction.CuePressed(DeckId.A))
        assertEquals(12_000L, pressed.state.deckA.cuePointMs)
        assertTrue(pressed.state.deckA.isCuePreviewing)

        val moved = MixerReducer.reduce(pressed.state, EngineEvent.PositionChanged(DeckId.A, 14_000L)).state
        val released = MixerReducer.reduce(moved, DjAction.CueReleased(DeckId.A))
        assertFalse(released.state.deckA.isAudible)
        assertEquals(12_000L, released.state.deckA.positionMs)

        val playing = MixerReducer.reduce(released.state, DjAction.Play(DeckId.A)).state
        val atPlayPos = MixerReducer.reduce(playing, EngineEvent.PositionChanged(DeckId.A, 30_000L)).state
        val cueWhilePlaying = MixerReducer.reduce(atPlayPos, DjAction.CuePressed(DeckId.A))
        assertFalse(cueWhilePlaying.state.deckA.isPlaying)
        assertEquals(12_000L, cueWhilePlaying.state.deckA.positionMs)
    }

    @Test
    fun `play mientras se mantiene cue continua reproduciendo`() {
        val pressed = MixerReducer.reduce(readyState(), DjAction.CuePressed(DeckId.A)).state
        val played = MixerReducer.reduce(pressed, DjAction.Play(DeckId.A)).state
        assertTrue(played.deckA.isPlaying)
        assertFalse(played.deckA.isCuePreviewing)
        val released = MixerReducer.reduce(played, DjAction.CueReleased(DeckId.A))
        assertTrue(released.state.deckA.isPlaying)
        assertTrue(released.feedback.isEmpty())
    }

    @Test
    fun `seek no sale del rango de la pista`() {
        val t = MixerReducer.reduce(readyState(), DjAction.SeekBy(DeckId.A, -ControlSteps.SEEK_COARSE_MS))
        assertEquals(0L, t.state.deckA.positionMs)
        assertEquals(listOf(FeedbackCue.LimitReached(MixerControl.POSITION, DeckId.A)), t.feedback)

        val end = MixerReducer.reduce(readyState(), DjAction.SeekTo(DeckId.A, 999_999L))
        assertEquals(track.durationMs, end.state.deckA.positionMs)
    }

    @Test
    fun `aviso de quedan 30 segundos se emite una sola vez`() {
        val playing = MixerReducer.reduce(readyState(), DjAction.Play(DeckId.A)).state
        val first = MixerReducer.reduce(playing, EngineEvent.PositionChanged(DeckId.A, 150_100L))
        assertEquals(listOf(FeedbackCue.TrackEndingSoon(DeckId.A)), first.feedback)
        val second = MixerReducer.reduce(first.state, EngineEvent.PositionChanged(DeckId.A, 150_200L))
        assertTrue(second.feedback.isEmpty())
    }

    @Test
    fun `aviso de 30 segundos no se emite si el deck esta en pausa`() {
        val t = MixerReducer.reduce(readyState(), EngineEvent.PositionChanged(DeckId.A, 160_000L))
        assertTrue(t.feedback.isEmpty())
    }

    @Test
    fun `cargar pista conserva volumen y preescucha del deck`() {
        val state = MixerState().withDeck(DeckId.B) { it.copy(volumePercent = 40, pflEnabled = true) }
        val t = MixerReducer.reduce(state, DjAction.LoadTrack(DeckId.B, track))
        assertEquals(40, t.state.deckB.volumePercent)
        assertTrue(t.state.deckB.pflEnabled)
        assertEquals(LoadStatus.Loading, t.state.deckB.loadStatus)
    }

    @Test
    fun `dispatcher publica estado y notifica oyentes`() {
        val dispatcher = DjActionDispatcher()
        var received: List<FeedbackCue> = emptyList()
        dispatcher.addListener { _, _, _, feedback -> received = feedback }
        dispatcher.dispatch(DjAction.SetCrossfader(30))
        dispatcher.dispatch(DjAction.CenterCrossfader)
        assertEquals(50, dispatcher.state.value.crossfaderPercent)
        assertEquals(listOf(FeedbackCue.CrossfaderCentered), received)
    }
}
