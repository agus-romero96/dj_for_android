package com.djaccesible.app.feedback

import android.content.Context
import com.djaccesible.app.R
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DeckState
import com.djaccesible.core.domain.FeedbackCue
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.feedback.FeedbackPhrases

/** Frases en español a partir de recursos. También las usa la UI para estados legibles. */
class AndroidFeedbackPhrases(private val context: Context) : FeedbackPhrases {

    override fun status(state: MixerState, cue: FeedbackCue.AnnounceRequested): String {
        val decks = cue.deck?.let { listOf(it) } ?: DeckId.entries
        val parts = decks.map { deckStatus(state.deck(it)) }.toMutableList()
        if (cue.deck == null) parts += context.getString(R.string.tts_crossfader, crossfaderText(state.crossfaderPercent))
        return parts.joinToString(". ")
    }

    /** Con el tiempo real: si el deck se subió tarde puede quedar menos de 30 s. */
    override fun endingSoon(state: MixerState, cue: FeedbackCue.TrackEndingSoon): String =
        context.getString(R.string.tts_ending_soon, cue.deck.name, spokenDuration(state.deck(cue.deck).remainingMs))

    override fun loadFailed(cue: FeedbackCue.TrackLoadFailed): String =
        context.getString(R.string.tts_load_failed, cue.deck.name)

    override fun engineProblem(cue: FeedbackCue.EngineProblem): String =
        context.getString(R.string.engine_error, cue.reason)

    override fun outputRestarted(): String = context.getString(R.string.output_restarted)

    fun deckStatus(deck: DeckState): String {
        val track = deck.track ?: return context.getString(R.string.tts_deck_empty, deck.deckId.name)
        return context.getString(
            R.string.tts_deck_status,
            deck.deckId.name,
            playStateText(deck),
            track.title,
            spokenDuration(deck.remainingMs),
            deck.volumePercent,
        )
    }

    fun playStateText(deck: DeckState): String = context.getString(
        when {
            deck.isCuePreviewing -> R.string.state_cue_preview
            deck.isPlaying -> R.string.state_playing
            else -> R.string.state_paused
        },
    )

    fun crossfaderText(percent: Int): String = when {
        percent == 50 -> context.getString(R.string.crossfader_center)
        percent == 0 -> context.getString(R.string.crossfader_full_a)
        percent == 100 -> context.getString(R.string.crossfader_full_b)
        percent < 50 -> context.getString(R.string.crossfader_toward_a, percent)
        else -> context.getString(R.string.crossfader_toward_b, percent)
    }

    /** "2 minutos 5 segundos" (para voz y lectores; nunca "2:05", que se lee mal). */
    fun spokenDuration(ms: Long): String {
        val totalSeconds = (ms / 1000).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val res = context.resources
        val sec = res.getQuantityString(R.plurals.seconds, seconds, seconds)
        return if (minutes > 0) res.getQuantityString(R.plurals.minutes, minutes, minutes) + " " + sec else sec
    }
}
