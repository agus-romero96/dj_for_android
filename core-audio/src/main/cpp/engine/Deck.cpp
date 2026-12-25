#include "Deck.h"

#include <algorithm>
#include <cstring>

namespace dj {

PcmBuffer* Deck::publishBuffer(PcmBuffer* buffer) {
    // El hilo de audio puede seguir leyendo el buffer viejo en el bloque en curso: quien llama
    // (AudioEngine::loadTrack) espera a que terminen dos callbacks antes de liberarlo.
    setPlaying(false);
    mEnded.store(false, std::memory_order_relaxed);
    mPosition.store(0, std::memory_order_relaxed);
    return mBuffer.exchange(buffer, std::memory_order_acq_rel);
}

void Deck::render(float* out, int32_t numFrames) {
    const size_t numSamples = static_cast<size_t>(numFrames) * kChannelCount;
    PcmBuffer* buffer = mBuffer.load(std::memory_order_acquire);

    const int64_t seek = mSeekRequest.exchange(kNoSeek, std::memory_order_acq_rel);
    if (seek != kNoSeek) {
        mPosition.store(seek, std::memory_order_relaxed);
        mEnded.store(false, std::memory_order_relaxed);
    }

    if (buffer == nullptr || !isPlaying()) {
        std::memset(out, 0, numSamples * sizeof(float));
        return;
    }

    // TODO(Hito 5): rampas de 5 ms en play/pausa/seek para evitar clics.
    const int64_t total = buffer->frameCount();
    const int64_t pos = std::min(mPosition.load(std::memory_order_relaxed), total);
    const int64_t available = total - pos;
    const int32_t framesToCopy = static_cast<int32_t>(std::min<int64_t>(available, numFrames));

    if (framesToCopy > 0) {
        // int16 -> float al vuelo: la mezcla y el DSP trabajan en float sin pérdida.
        constexpr float kScale = 1.0f / 32768.0f;
        const int16_t* src = buffer->samples.data() + pos * kChannelCount;
        const int32_t n = framesToCopy * kChannelCount;
        for (int32_t i = 0; i < n; ++i) out[i] = static_cast<float>(src[i]) * kScale;
    }
    if (framesToCopy < numFrames) {
        std::memset(out + static_cast<size_t>(framesToCopy) * kChannelCount, 0,
                    static_cast<size_t>(numFrames - framesToCopy) * kChannelCount * sizeof(float));
        mPlaying.store(false, std::memory_order_relaxed);
        mEnded.store(true, std::memory_order_relaxed);
    }
    mPosition.store(pos + framesToCopy, std::memory_order_relaxed);
}

}  // namespace dj
