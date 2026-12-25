package com.djaccesible.core.audio

enum class AudioApi { UNKNOWN, OPENSL_ES, AAUDIO }

/** Diagnóstico del stream de salida (soundcheck). Lo produce el sondeo del controlador. */
data class EngineInfo(
    val api: AudioApi,
    val sampleRate: Int,
    val framesPerBurst: Int,
    val bufferFrames: Int,
    val bufferCapacityFrames: Int,
    /** Cortes (underruns) desde que se abrió el stream; null si el dispositivo no lo informa. */
    val xRuns: Int?,
    /** Latencia de salida estimada; null si no se puede calcular. */
    val latencyMs: Double?,
    val exclusive: Boolean,
    val lowLatency: Boolean,
    /** Reaperturas de la salida en esta sesión (desconexiones, cambios de audífonos). */
    val restarts: Int,
    /** 0 = AAudio exclusivo, 1 = compartido, 2 = modo normal, 3 = OpenSL ES (respaldos). */
    val fallbackLevel: Int,
) {
    internal companion object {
        // Orden fijado por EngineInfoIndex en AudioTypes.h.
        fun fromNative(v: DoubleArray): EngineInfo = EngineInfo(
            api = when (v[0].toInt()) {
                2 -> AudioApi.AAUDIO
                1 -> AudioApi.OPENSL_ES
                else -> AudioApi.UNKNOWN
            },
            sampleRate = v[1].toInt(),
            framesPerBurst = v[2].toInt(),
            bufferFrames = v[3].toInt(),
            bufferCapacityFrames = v[4].toInt(),
            xRuns = v[5].toInt().takeIf { it >= 0 },
            latencyMs = v[6].takeIf { it >= 0.0 },
            exclusive = v[7] == 1.0,
            lowLatency = v[8] == 1.0,
            restarts = v[9].toInt(),
            fallbackLevel = v[10].toInt(),
        )
    }
}
