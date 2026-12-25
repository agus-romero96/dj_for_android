#pragma once

#include <cstdint>
#include <functional>
#include <string>

#include "PcmBuffer.h"

namespace dj {

/** Mensaje de error reservado para una carga cancelada por otra más nueva (Kotlin lo ignora). */
constexpr const char* kLoadCancelled = "__cancelled__";

/**
 * Decodifica MP3 / WAV / FLAC completos con AMediaExtractor + AMediaCodec del sistema,
 * a int16 estéreo a kEngineSampleRate (remuestreando si hace falta).
 * Operación lenta: NUNCA en el hilo de audio. Los errores se devuelven en español.
 */
class AudioDecoder {
public:
    /** Límite de Fase 1 (pista completa en RAM). */
    static constexpr int64_t kMaxDurationMs = 10LL * 60 * 1000;

    static bool decode(int fd, int64_t offset, int64_t length,
                       const std::function<bool()>& isCancelled,
                       PcmBuffer& out, std::string& error);
};

}  // namespace dj
