#pragma once

#include <cstdint>
#include <vector>

#include "AudioTypes.h"

namespace dj {

/**
 * Pista decodificada completa: int16 estéreo intercalado a kEngineSampleRate (48 kHz).
 * int16 = la mitad de memoria que float (~11 MB por minuto). Deck::render la pasa a float.
 * Se crea y destruye SIEMPRE fuera del hilo de audio; el Deck solo la lee.
 */
struct PcmBuffer {
    std::vector<int16_t> samples;  // tamaño = frames * kChannelCount

    int64_t frameCount() const { return static_cast<int64_t>(samples.size() / kChannelCount); }
    int64_t durationMs() const { return frameCount() * 1000 / kEngineSampleRate; }
};

}  // namespace dj
