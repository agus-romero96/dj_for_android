#pragma once

#include <oboe/Oboe.h>

#include <array>
#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "AudioDecoder.h"
#include "AudioTypes.h"
#include "Deck.h"
#include "Mixer.h"

namespace dj {

/**
 * Dueño del stream Oboe, los dos Decks y el Mixer (buses Master + Cue).
 * Métodos públicos: hilo de control (JNI). onAudioReady: hilo de audio.
 */
class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();
    /** true si el stream murió (p. ej. se desconectaron los audífonos) y hay que reiniciar. */
    bool needsRestart() const { return mNeedsRestart.load(std::memory_order_relaxed); }

    /** Bloqueante (decodifica). Llamar desde Dispatchers.IO. */
    bool loadTrack(int deck, int fd, int64_t offset, int64_t length, std::string& error);

    void setPlaying(int deck, bool playing);
    void seekToMs(int deck, int64_t positionMs);
    void setDeckGain(int deck, float gain);
    void setPfl(int deck, bool enabled);
    void setCrossfader(float position);
    void setMasterGain(float gain);
    void setCueGain(float gain);

    int64_t positionMs(int deck) const;
    int64_t durationMs(int deck) const;
    bool hasEnded(int deck) const;
    int32_t sampleRate() const { return mSampleRate.load(std::memory_order_relaxed); }

    // --- Oboe ---
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool openStreamLocked();
    void closeStreamLocked();

    std::mutex mControlMutex;  // Solo hilo de control. JAMÁS en onAudioReady.
    std::shared_ptr<oboe::AudioStream> mStream;
    std::atomic<int32_t> mSampleRate{48000};
    std::atomic<bool> mNeedsRestart{false};

    std::array<Deck, kNumDecks> mDecks;
    std::array<std::unique_ptr<PcmBuffer>, kNumDecks> mOwnedBuffers;
    Mixer mMixer;
    AudioDecoder mDecoder;

    std::atomic<float> mCrossfader{0.5f};
    std::atomic<float> mMasterGain{1.0f};
    std::atomic<float> mCueGain{0.8f};
    std::atomic<OutputMode> mOutputMode{OutputMode::MasterStereo};

    // Buffers de trabajo preasignados (kMaxFramesPerCallback * estéreo).
    std::array<std::vector<float>, kNumDecks> mDeckScratch;
    std::vector<float> mMasterBus;
    std::vector<float> mCueBus;
};

}  // namespace dj
