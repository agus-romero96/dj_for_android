package com.djaccesible.core.audio

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Hito 4: decodificación real en el dispositivo (MediaCodec del sistema + remuestreo a 48 kHz).
 * Los audios se generan con tools/generate_test_audio.py y duran 1 s exacto.
 */
@RunWith(AndroidJUnit4::class)
class TrackDecodingTest {

    /** Evita que el gestor de energía del fabricante congele el proceso de test. */
    @get:Rule
    val foreground = ActivityScenarioRule(HoldForegroundActivity::class.java)

    private val assets = InstrumentationRegistry.getInstrumentation().context.assets
    private var handle = 0L

    @Before
    fun setUp() {
        handle = NativeAudioBridge.nativeCreate()
    }

    @After
    fun tearDown() {
        NativeAudioBridge.nativeDestroy(handle)
    }

    /** Carga el asset en el deck indicado; devuelve el error (null = éxito). */
    private fun load(name: String, deck: Int = 0): String? = assets.openFd(name).use { afd ->
        NativeAudioBridge.nativeLoadTrack(handle, deck, afd.parcelFileDescriptor.fd, afd.startOffset, afd.length)
    }

    private fun assertLoadsOneSecond(name: String, toleranceMs: Long = 5) {
        assertNull("Error al cargar $name", load(name))
        val duration = NativeAudioBridge.nativeGetDurationMs(handle, 0)
        assertTrue("$name dura $duration ms", kotlin.math.abs(duration - 1000) <= toleranceMs)
    }

    @Test fun wav44100MonoSeRemuestreaA48k() = assertLoadsOneSecond("tone_44100_mono.wav")
    @Test fun wav48000Estereo() = assertLoadsOneSecond("tone_48000_stereo.wav")
    @Test fun wav96000De24BitsSeRemuestrea() = assertLoadsOneSecond("tone_96000_stereo_24bit.wav")
    @Test fun flac44100() = assertLoadsOneSecond("tone_44100_stereo.flac")
    @Test fun flac48000De24Bits() = assertLoadsOneSecond("tone_48000_stereo_24bit.flac")

    /** MP3 añade relleno del codificador al inicio y al final: tolerancia mayor. */
    @Test fun mp3() = assertLoadsOneSecond("tone_44100_stereo.mp3", toleranceMs = 80)

    @Test
    fun archivoCorruptoDevuelveMensajeYNoRompeElMotor() {
        val error = load("corrupt.mp3")
        assertNotNull(error)
        assertTrue("Mensaje vacío o técnico: $error", error!!.isNotBlank() && error != NativeAudioBridge.LOAD_CANCELLED)
        assertEquals(0L, NativeAudioBridge.nativeGetDurationMs(handle, 0))
        // El motor sigue sirviendo después del error.
        assertLoadsOneSecond("tone_48000_stereo.wav")
    }

    @Test
    fun recargarUnDeckReemplazaLaPistaYElOtroDeckNoCambia() {
        assertNull(load("tone_48000_stereo.wav", deck = 1))
        assertNull(load("tone_44100_mono.wav", deck = 0))
        assertNull(load("tone_44100_stereo.flac", deck = 0))
        assertTrue(kotlin.math.abs(NativeAudioBridge.nativeGetDurationMs(handle, 0) - 1000) <= 5)
        assertTrue(kotlin.math.abs(NativeAudioBridge.nativeGetDurationMs(handle, 1) - 1000) <= 5)
    }

    @Test
    fun deckInvalidoDevuelveError() {
        assertNotNull(load("tone_48000_stereo.wav", deck = 7))
    }
}
