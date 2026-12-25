#pragma once

#include <oboe/Oboe.h>

#include <array>
#include <atomic>
#include <chrono>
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

    /** Diagnóstico para la UI. Devuelve false si no hay stream abierto. Hilo de control. */
    bool getInfo(double out[kInfoSize]);
    /** Si hubo underruns nuevos, amplía el búfer una ráfaga. Devuelve true si lo cambió. */
    bool tuneBuffer();
    void setTestTone(bool enabled) { mTestTone.store(enabled, std::memory_order_relaxed); }

    /**
     * Bloqueante (decodifica). Llamar desde Dispatchers.IO. Una carga nueva en el mismo deck
     * cancela la anterior (que devuelve kLoadCancelled).
     */
    bool loadTrack(int deck, int fd, int64_t offset, int64_t length, std::string& error);
    void cancelLoad(int deck);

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
    void waitForAudioThreadToLeaveOldBuffers();

    std::array<std::unique_ptr<PcmBuffer>, kNumDecks> mOwnedBuffers;  // bajo mControlMutex
    std::array<std::atomic<int64_t>, kNumDecks> mDurationMs{};
    std::array<std::atomic<uint32_t>, kNumDecks> mLoadTokens{};
    /** Callbacks de audio completados: sirve para saber cuándo liberar un buffer viejo. */
    std::atomic<uint64_t> mCallbackCount{0};
    Mixer mMixer;

    std::atomic<float> mCrossfader{0.5f};
    std::atomic<float> mMasterGain{1.0f};
    std::atomic<float> mCueGain{0.8f};
    std::atomic<OutputMode> mOutputMode{OutputMode::MasterStereo};
    std::atomic<bool> mTestTone{false};
    float mTonePhase = 0.0f;      // Solo hilo de audio.
    int32_t mLastXRuns = 0;       // Solo hilo de control (bajo mControlMutex).

    /**
     * Respaldo de configuración. Si otra app fuerza la ruta (visto: SandFly llama a
     * setCommunicationDevice(altavoz) con audífonos de jack), el sistema mueve la salida y AAudio
     * lo trata como desconexión: el stream muere al instante, en bucle. Si un stream muere antes
     * de kQuickDeathMs, la siguiente apertura baja un nivel:
     * 0 AAudio baja latencia exclusiva, 1 compartida, 2 modo normal,
     * 3 OpenSL ES (sigue la ruta del sistema sin desconectarse).
     */
    static constexpr int kMaxFallbackLevel = 3;
    static constexpr int64_t kQuickDeathMs = 2000;
    int mFallbackLevel = 0;
    int32_t mRestarts = 0;
    std::chrono::steady_clock::time_point mOpenedAt{};

    // Buffers de trabajo preasignados (kMaxFramesPerCallback * estéreo).
    std::array<std::vector<float>, kNumDecks> mDeckScratch;
    std::vector<float> mMasterBus;
    std::vector<float> mCueBus;
};

}  // namespace dj
