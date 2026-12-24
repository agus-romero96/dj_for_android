package com.djaccesible.core.feedback

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.Locale

/** [SpeechOutput] sobre el TextToSpeech del sistema. Siempre QUEUE_FLUSH. */
class TtsSpeechOutput(context: Context, private val locale: Locale = Locale.forLanguageTag("es")) : SpeechOutput {

    @Volatile
    private var ready = false
    private var pending: String? = null

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            configure()
            pending?.let { speak(it) }
            pending = null
        }
    }

    private fun configure() {
        tts.setLanguage(locale)
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
    }

    override fun speak(text: String) {
        if (!ready) {
            pending = text
            return
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    override fun stop() {
        if (ready) tts.stop()
    }

    override fun shutdown() {
        tts.shutdown()
    }

    private companion object {
        const val UTTERANCE_ID = "dj_feedback"
    }
}
