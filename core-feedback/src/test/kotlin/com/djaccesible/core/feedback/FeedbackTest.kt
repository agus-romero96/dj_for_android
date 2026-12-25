package com.djaccesible.core.feedback

import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.FeedbackCue
import com.djaccesible.core.domain.MixerControl
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.RejectReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hito 8: la voz nunca anuncia micro-movimientos y cede al lector; los patrones se distinguen. */
class FeedbackTest {

    private class FakeSpeech : SpeechOutput {
        val spoken = mutableListOf<String>()
        var stops = 0
        override fun speak(text: String) { spoken += text }
        override fun stop() { stops++ }
        override fun shutdown() = Unit
    }

    private object Phrases : FeedbackPhrases {
        override fun status(state: MixerState, cue: FeedbackCue.AnnounceRequested) = "estado"
        override fun endingSoon(state: MixerState, cue: FeedbackCue.TrackEndingSoon) = "quedan"
        override fun loadFailed(cue: FeedbackCue.TrackLoadFailed) = "fallo"
        override fun engineProblem(cue: FeedbackCue.EngineProblem) = "motor"
        override fun outputRestarted() = "salida"
    }

    private val state = MixerState()

    @Test
    fun `la voz nunca anuncia micro-movimientos`() {
        val speech = FakeSpeech()
        val voice = VoiceFeedbackManager(speech, Phrases)
        val microMoves = listOf(
            FeedbackCue.VolumeStep(DeckId.A, 70),
            FeedbackCue.CrossfaderCentered,
            FeedbackCue.LimitReached(MixerControl.CROSSFADER),
            FeedbackCue.PlayStarted(DeckId.A),
            FeedbackCue.Paused(DeckId.A),
            FeedbackCue.CuePointSet(DeckId.A),
            FeedbackCue.ActionRejected(RejectReason.NO_TRACK_LOADED, DeckId.A),
        )
        microMoves.forEach { voice.onFeedback(state, listOf(it)) }
        assertTrue(speech.spoken.isEmpty())
    }

    @Test
    fun `sin lector la voz dice el estado pedido y las alertas`() {
        val speech = FakeSpeech()
        val voice = VoiceFeedbackManager(speech, Phrases)
        voice.onFeedback(state, listOf(FeedbackCue.AnnounceRequested(null)))
        voice.onFeedback(state, listOf(FeedbackCue.TrackEndingSoon(DeckId.A)))
        assertEquals(listOf("estado", "quedan"), speech.spoken)
    }

    @Test
    fun `con lector en Vista Normal la voz calla y corta lo que estaba diciendo`() {
        val speech = FakeSpeech()
        val voice = VoiceFeedbackManager(speech, Phrases)
        voice.screenReaderHandlesAlerts = true
        assertEquals(1, speech.stops)
        voice.onFeedback(state, listOf(FeedbackCue.AnnounceRequested(DeckId.A)))
        voice.onFeedback(state, listOf(FeedbackCue.TrackEndingSoon(DeckId.A)))
        voice.onFeedback(state, listOf(FeedbackCue.OutputRestarted))
        assertTrue(speech.spoken.isEmpty())
    }

    @Test
    fun `voz desactivada no habla nunca`() {
        val speech = FakeSpeech()
        val voice = VoiceFeedbackManager(speech, Phrases).apply { enabled = false }
        voice.onFeedback(state, listOf(FeedbackCue.AnnounceRequested(null)))
        assertTrue(speech.spoken.isEmpty())
    }

    @Test
    fun `cada patron es distinto y bien formado`() {
        val shapes = HapticPattern.entries.map { it.timings.toList() to it.amplitudes.toList() }
        assertEquals("Dos patrones iguales no se distinguen al tacto", shapes.size, shapes.toSet().size)
        HapticPattern.entries.forEach { p ->
            assertEquals(p.name, p.timings.size, p.amplitudes.size)
            assertTrue("${p.name}: cada golpe dura al menos 15 ms", p.timings.filterIndexed { i, _ -> i % 2 == 1 }.all { it >= 15 })
        }
    }

    @Test
    fun `alertas y acciones clave tienen patron propio`() {
        assertEquals(HapticPattern.PLAY, HapticPattern.forCue(FeedbackCue.PlayStarted(DeckId.A)))
        assertEquals(HapticPattern.LOADED, HapticPattern.forCue(FeedbackCue.TrackLoaded(DeckId.A)))
        assertEquals(HapticPattern.ALERT, HapticPattern.forCue(FeedbackCue.TrackEndingSoon(DeckId.A)))
        assertEquals(HapticPattern.CENTER, HapticPattern.forCue(FeedbackCue.CrossfaderCentered))
        assertNotNull(HapticPattern.forCue(FeedbackCue.ActionRejected(RejectReason.DECK_PLAYING, DeckId.A)))
    }
}
