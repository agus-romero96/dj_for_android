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
    PcmBuffer* buffer = mBuffer.load(std::memory_order_acquire);
    if (buffer != mLastBuffer) {
        // Pista nueva: empieza en silencio y desde el principio.
        mLastBuffer = buffer;
        mRamp = 0.0f;
        mPendingSeek = kNoSeek;
        mPosition.store(0, std::memory_order_relaxed);
    }

    // Un salto pendiente se aplica cuando la rampa llega a 0: bajar 5 ms, saltar, subir 5 ms.
    const int64_t seek = mSeekRequest.load(std::memory_order_acquire);
    if (seek != kNoSeek) mPendingSeek = seek;

    const bool wantPlay = buffer != nullptr && isPlaying();
    if (buffer == nullptr || (!wantPlay && mRamp <= 0.0f && mPendingSeek == kNoSeek)) {
        std::memset(out, 0, static_cast<size_t>(numFrames) * kChannelCount * sizeof(float));
        return;
    }

    constexpr float kScale = 1.0f / 32768.0f;  // int16 -> float al vuelo
    const int64_t total = buffer->frameCount();
    const int16_t* samples = buffer->samples.data();
    int64_t pos = std::min(mPosition.load(std::memory_order_relaxed), total);

    for (int32_t i = 0; i < numFrames; ++i) {
        if (mRamp <= 0.0f && mPendingSeek != kNoSeek) {
            pos = std::clamp<int64_t>(mPendingSeek, 0, total);
            mPendingSeek = kNoSeek;
            mEnded.store(false, std::memory_order_relaxed);
        }
        const float target = (wantPlay && mPendingSeek == kNoSeek) ? 1.0f : 0.0f;
        if (mRamp < target) {
            mRamp = std::min(target, mRamp + kRampStep);
        } else if (mRamp > target) {
            mRamp = std::max(target, mRamp - kRampStep);
        }

        float* frame = out + static_cast<size_t>(i) * kChannelCount;
        if (mRamp > 0.0f && pos < total) {
            const int16_t* src = samples + pos * kChannelCount;
            const float g = mRamp * kScale;
            frame[0] = static_cast<float>(src[0]) * g;
            frame[1] = static_cast<float>(src[1]) * g;
            ++pos;
        } else {
            frame[0] = 0.0f;
            frame[1] = 0.0f;
        }
    }

    mPosition.store(pos, std::memory_order_relaxed);
    // Solo se consume la petición si ya se aplicó (o se reemplazó por otra igual).
    if (mPendingSeek == kNoSeek) {
        int64_t expected = seek;
        mSeekRequest.compare_exchange_strong(expected, kNoSeek, std::memory_order_acq_rel);
    }
    if (wantPlay && pos >= total) {
        mPlaying.store(false, std::memory_order_relaxed);
        mEnded.store(true, std::memory_order_relaxed);
        mRamp = 0.0f;
    }
}

}  // namespace dj
