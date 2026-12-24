#pragma once

#include <cstdint>
#include <string>

#include "PcmBuffer.h"

namespace dj {

/**
 * Decodifica MP3 / WAV / FLAC completos a float estéreo con AMediaExtractor + AMediaCodec,
 * remuestreando a targetSampleRate. Operación lenta: NUNCA en el hilo de audio.
 */
class AudioDecoder {
public:
    /** Límite de Fase 1 (pista completa en RAM). */
    static constexpr int64_t kMaxDurationMs = 10LL * 60 * 1000;

    bool decode(int fd, int64_t offset, int64_t length, int32_t targetSampleRate,
                PcmBuffer& out, std::string& error);
};

}  // namespace dj
