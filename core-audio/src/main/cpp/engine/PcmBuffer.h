#pragma once

#include <cstdint>
#include <vector>

#include "AudioTypes.h"

namespace dj {

/**
 * Pista decodificada completa: float estéreo intercalado a la frecuencia del stream.
 * Se crea y destruye SIEMPRE fuera del hilo de audio; el Deck solo la lee.
 */
struct PcmBuffer {
    std::vector<float> samples;  // tamaño = frames * kChannelCount
    int32_t sampleRate = 0;

    int64_t frameCount() const { return static_cast<int64_t>(samples.size() / kChannelCount); }
    int64_t durationMs() const {
        return sampleRate > 0 ? frameCount() * 1000 / sampleRate : 0;
    }
};

}  // namespace dj
