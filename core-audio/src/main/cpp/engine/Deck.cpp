#include "Deck.h"

#include <algorithm>
#include <cstring>

namespace dj {

PcmBuffer* Deck::publishBuffer(PcmBuffer* buffer) {
    // TODO(Hito 4): el hilo de audio puede estar leyendo el buffer viejo en este bloque.
    // Implementar handoff seguro (contador de generación / "retire list") antes de liberar.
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
        std::memcpy(out, buffer->samples.data() + pos * kChannelCount,
                    static_cast<size_t>(framesToCopy) * kChannelCount * sizeof(float));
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
