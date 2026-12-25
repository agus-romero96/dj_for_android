package com.djaccesible.core.audio

/**
 * Puente JNI crudo. Solo `external fun`; sin lógica. Únicamente lo usa [AudioEngineController].
 * Las firmas deben coincidir con `jni_bridge.cpp`.
 */
internal object NativeAudioBridge {
    init {
        System.loadLibrary("dj_audio")
    }

    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeStart(handle: Long): Boolean
    external fun nativeStop(handle: Long)
    external fun nativeNeedsRestart(handle: Long): Boolean
    external fun nativeTuneBuffer(handle: Long): Boolean
    external fun nativeSetTestTone(handle: Long, enabled: Boolean)

    /** Ver EngineInfoIndex en AudioTypes.h; null si no hay stream abierto. */
    external fun nativeGetEngineInfo(handle: Long): DoubleArray?

    /** Valor de error que devuelve [nativeLoadTrack] si otra carga más nueva la canceló. */
    const val LOAD_CANCELLED = "__cancelled__"

    /** null = éxito; si no, mensaje de error en español (o [LOAD_CANCELLED]). No cierra [fd]. */
    external fun nativeLoadTrack(handle: Long, deck: Int, fd: Int, offset: Long, length: Long): String?
    external fun nativeCancelLoad(handle: Long, deck: Int)

    external fun nativeSetPlaying(handle: Long, deck: Int, playing: Boolean)
    external fun nativeSeekTo(handle: Long, deck: Int, positionMs: Long)
    external fun nativeSetDeckGain(handle: Long, deck: Int, gain: Float)
    external fun nativeSetPfl(handle: Long, deck: Int, enabled: Boolean)
    external fun nativeSetCrossfader(handle: Long, position: Float)
    external fun nativeSetMasterGain(handle: Long, gain: Float)
    external fun nativeSetCueGain(handle: Long, gain: Float)

    external fun nativeGetPositionMs(handle: Long, deck: Int): Long
    external fun nativeGetDurationMs(handle: Long, deck: Int): Long
    external fun nativeHasEnded(handle: Long, deck: Int): Boolean
}
