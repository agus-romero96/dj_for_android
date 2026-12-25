#pragma once

#include <cstdint>

namespace dj {

constexpr int kNumDecks = 2;
constexpr int kChannelCount = 2;          // Interno: siempre float estéreo intercalado.
constexpr int32_t kMaxFramesPerCallback = 4096;
/** Frecuencia fija del motor. Oboe convierte si el dispositivo usa otra. */
constexpr int32_t kEngineSampleRate = 48000;

/** Índices del array que devuelve AudioEngine::getInfo (y nativeGetEngineInfo). */
enum EngineInfoIndex : int {
    kInfoAudioApi = 0,        // 0 = desconocida, 1 = OpenSL ES, 2 = AAudio
    kInfoSampleRate,
    kInfoFramesPerBurst,
    kInfoBufferSize,
    kInfoBufferCapacity,
    kInfoXRuns,
    kInfoLatencyMs,           // -1 si no se puede calcular
    kInfoExclusive,           // 1 = sharing exclusivo
    kInfoLowLatency,          // 1 = PerformanceMode::LowLatency concedido
    kInfoRestarts,            // reaperturas de la salida en esta sesión
    kInfoFallbackLevel,       // 0 = AAudio exclusivo, 1 = compartido, 2 = modo normal, 3 = OpenSL ES
    kInfoSize
};

enum class BusId : int { Master = 0, Cue = 1 };

/** Cómo se reparten los buses en la salida física. */
enum class OutputMode : int {
    MasterStereo = 0,  // Fase 1: solo Master.
    MonoSplit = 1,     // Fase 3: L = Master mono, R = Cue mono.
};

}  // namespace dj
