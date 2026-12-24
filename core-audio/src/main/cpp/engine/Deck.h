#pragma once

#include <atomic>
#include <cstdint>

#include "AudioTypes.h"
#include "PcmBuffer.h"

namespace dj {

/**
 * Un deck: lee su PcmBuffer y produce float estéreo.
 * Hilo de control: setters atómicos y publishBuffer().
 * Hilo de audio: render(). Sin locks ni asignaciones.
 */
class Deck {
public:
    Deck() = default;
    Deck(const Deck&) = delete;
    Deck& operator=(const Deck&) = delete;

    // --- Hilo de control ---
    /** Publica un buffer nuevo. Devuelve el anterior para liberarlo FUERA del hilo de audio. */
    PcmBuffer* publishBuffer(PcmBuffer* buffer);
    void setPlaying(bool playing) { mPlaying.store(playing, std::memory_order_relaxed); }
    void seekToFrame(int64_t frame) { mSeekRequest.store(frame, std::memory_order_release); }
    void setGain(float gain) { mGain.store(gain, std::memory_order_relaxed); }
    void setPfl(bool enabled) { mPfl.store(enabled, std::memory_order_relaxed); }

    int64_t positionFrames() const { return mPosition.load(std::memory_order_relaxed); }
    bool isPlaying() const { return mPlaying.load(std::memory_order_relaxed); }
    bool hasEnded() const { return mEnded.load(std::memory_order_relaxed); }
    float gain() const { return mGain.load(std::memory_order_relaxed); }
    bool pfl() const { return mPfl.load(std::memory_order_relaxed); }

    // --- Hilo de audio ---
    /** Escribe numFrames de audio (o silencio) en out (estéreo intercalado). */
    void render(float* out, int32_t numFrames);

private:
    static constexpr int64_t kNoSeek = -1;

    std::atomic<PcmBuffer*> mBuffer{nullptr};
    std::atomic<bool> mPlaying{false};
    std::atomic<bool> mEnded{false};
    std::atomic<bool> mPfl{false};
    std::atomic<float> mGain{0.8f};
    std::atomic<int64_t> mSeekRequest{kNoSeek};
    std::atomic<int64_t> mPosition{0};
};

}  // namespace dj
