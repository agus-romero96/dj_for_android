package com.djaccesible.core.feedback

/**
 * Salida de voz abstracta.
 * Fase 1: [TtsSpeechOutput] (TextToSpeech del sistema, sale por el altavoz/audífonos normal).
 * Fase 3: implementación que sintetiza a PCM (synthesizeToFile) y lo inyecta en el Bus Cue.
 */
interface SpeechOutput {
    /** Interrumpe lo que se esté diciendo (QUEUE_FLUSH) y dice [text]. */
    fun speak(text: String)
    fun stop()
    fun shutdown()
}
