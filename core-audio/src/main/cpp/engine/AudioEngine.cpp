#include "AudioEngine.h"

#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <thread>

#define LOG_TAG "DjAudioEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace dj {

namespace {
inline bool validDeck(int deck) { return deck >= 0 && deck < kNumDecks; }

constexpr float kTwoPi = 6.28318530717958647692f;
constexpr float kToneHz = 440.0f;
constexpr float kToneGain = 0.25f;  // -12 dB: audible sin saturar.
}  // namespace

AudioEngine::AudioEngine() {
    const size_t size = static_cast<size_t>(kMaxFramesPerCallback) * kChannelCount;
    for (auto& scratch : mDeckScratch) scratch.assign(size, 0.0f);
    mMasterBus.assign(size, 0.0f);
    mCueBus.assign(size, 0.0f);
}

AudioEngine::~AudioEngine() { stop(); }

bool AudioEngine::openStreamLocked() {
    oboe::AudioStreamBuilder builder;
    builder.setAudioApi(mFallbackLevel >= 3 ? oboe::AudioApi::OpenSLES : oboe::AudioApi::Unspecified)
            ->setDirection(oboe::Direction::Output)
            ->setPerformanceMode(mFallbackLevel == 2 ? oboe::PerformanceMode::None
                                                     : oboe::PerformanceMode::LowLatency)
            ->setSharingMode(mFallbackLevel >= 1 ? oboe::SharingMode::Shared
                                                 : oboe::SharingMode::Exclusive)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setSampleRate(kEngineSampleRate)
            ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(this)
            ->setErrorCallback(this);

    const oboe::Result result = builder.openStream(mStream);
    if (result != oboe::Result::OK) {
        LOGE("No se pudo abrir el stream: %s", oboe::convertToText(result));
        mStream.reset();
        return false;
    }
    mStream->setBufferSizeInFrames(mStream->getFramesPerBurst() * 2);
    mSampleRate.store(mStream->getSampleRate(), std::memory_order_relaxed);
    mLastXRuns = 0;
    mOpenedAt = std::chrono::steady_clock::now();
    LOGI("Stream abierto (nivel %d): %d Hz, burst %d, sharing %s", mFallbackLevel,
         mStream->getSampleRate(), mStream->getFramesPerBurst(),
         oboe::convertToText(mStream->getSharingMode()));
    return true;
}

void AudioEngine::closeStreamLocked() {
    if (mStream) {
        mStream->stop();
        mStream->close();
        mStream.reset();
    }
}

bool AudioEngine::start() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    // Tras un error, el stream viejo ya está cerrado por Oboe: se descarta y se abre otro.
    if (mNeedsRestart.exchange(false)) {
        const auto livedMs = std::chrono::duration_cast<std::chrono::milliseconds>(
                std::chrono::steady_clock::now() - mOpenedAt).count();
        if (livedMs < kQuickDeathMs && mFallbackLevel < kMaxFallbackLevel) {
            ++mFallbackLevel;
            LOGI("El stream murió a los %lld ms: bajando a nivel %d", static_cast<long long>(livedMs),
                 mFallbackLevel);
        }
        ++mRestarts;
        closeStreamLocked();
    }
    if (!mStream && !openStreamLocked()) return false;
    return mStream->requestStart() == oboe::Result::OK;
}

void AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    closeStreamLocked();
}

bool AudioEngine::getInfo(double out[kInfoSize]) {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mStream) return false;
    const auto api = mStream->getAudioApi();
    out[kInfoAudioApi] = api == oboe::AudioApi::AAudio ? 2 : (api == oboe::AudioApi::OpenSLES ? 1 : 0);
    out[kInfoSampleRate] = mStream->getSampleRate();
    out[kInfoFramesPerBurst] = mStream->getFramesPerBurst();
    out[kInfoBufferSize] = mStream->getBufferSizeInFrames();
    out[kInfoBufferCapacity] = mStream->getBufferCapacityInFrames();
    const auto xruns = mStream->getXRunCount();
    out[kInfoXRuns] = xruns ? xruns.value() : -1;
    const auto latency = mStream->calculateLatencyMillis();
    out[kInfoLatencyMs] = latency ? latency.value() : -1.0;
    out[kInfoExclusive] = mStream->getSharingMode() == oboe::SharingMode::Exclusive ? 1 : 0;
    out[kInfoLowLatency] = mStream->getPerformanceMode() == oboe::PerformanceMode::LowLatency ? 1 : 0;
    out[kInfoRestarts] = mRestarts;
    out[kInfoFallbackLevel] = mFallbackLevel;
    return true;
}

bool AudioEngine::tuneBuffer() {
    std::lock_guard<std::mutex> lock(mControlMutex);
    if (!mStream) return false;
    const auto xruns = mStream->getXRunCount();
    if (!xruns || xruns.value() <= mLastXRuns) return false;
    mLastXRuns = xruns.value();
    const int32_t current = mStream->getBufferSizeInFrames();
    const int32_t target = std::min(current + mStream->getFramesPerBurst(), mStream->getBufferCapacityInFrames());
    if (target <= current) return false;
    const auto result = mStream->setBufferSizeInFrames(target);
    if (result) LOGI("Underruns: %d. Búfer %d -> %d frames", mLastXRuns, current, result.value());
    return static_cast<bool>(result);
}

bool AudioEngine::loadTrack(int deck, int fd, int64_t offset, int64_t length, std::string& error) {
    if (!validDeck(deck)) {
        error = "Deck no válido";
        return false;
    }
    const uint32_t token = mLoadTokens[deck].fetch_add(1) + 1;
    const auto cancelled = [this, deck, token] { return mLoadTokens[deck].load() != token; };

    auto buffer = std::make_unique<PcmBuffer>();
    if (!AudioDecoder::decode(fd, offset, length, cancelled, *buffer, error)) return false;

    std::unique_ptr<PcmBuffer> old;
    {
        std::lock_guard<std::mutex> lock(mControlMutex);
        if (cancelled()) {
            error = kLoadCancelled;
            return false;
        }
        mDecks[deck].publishBuffer(buffer.get());
        mDurationMs[deck].store(buffer->durationMs());
        old = std::move(mOwnedBuffers[deck]);
        mOwnedBuffers[deck] = std::move(buffer);
    }
    // El callback en curso puede seguir leyendo el buffer viejo: liberarlo solo después.
    if (old) waitForAudioThreadToLeaveOldBuffers();
    return true;  // `old` se destruye aquí, fuera del hilo de audio.
}

void AudioEngine::cancelLoad(int deck) {
    if (validDeck(deck)) mLoadTokens[deck].fetch_add(1);
}

void AudioEngine::waitForAudioThreadToLeaveOldBuffers() {
    // Dos callbacks completos después del cambio garantizan que ninguno usa el puntero viejo.
    // Si el stream está parado no hay callbacks ni lectores: se sale por tiempo (~100 ms).
    const uint64_t start = mCallbackCount.load(std::memory_order_acquire);
    for (int i = 0; i < 50; ++i) {
        if (mCallbackCount.load(std::memory_order_acquire) >= start + 2) return;
        std::this_thread::sleep_for(std::chrono::milliseconds(2));
    }
}

void AudioEngine::setPlaying(int deck, bool playing) {
    if (validDeck(deck)) mDecks[deck].setPlaying(playing);
}

void AudioEngine::seekToMs(int deck, int64_t positionMs) {
    if (!validDeck(deck)) return;
    // Los buffers están a kEngineSampleRate (Oboe convierte si la salida usa otra frecuencia).
    mDecks[deck].seekToFrame(std::max<int64_t>(0, positionMs) * kEngineSampleRate / 1000);
}

void AudioEngine::setDeckGain(int deck, float gain) {
    if (validDeck(deck)) mDecks[deck].setGain(std::clamp(gain, 0.0f, 1.0f));
}

void AudioEngine::setPfl(int deck, bool enabled) {
    if (validDeck(deck)) mDecks[deck].setPfl(enabled);
}

void AudioEngine::setCrossfader(float position) {
    mCrossfader.store(std::clamp(position, 0.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::setMasterGain(float gain) {
    mMasterGain.store(std::clamp(gain, 0.0f, 1.0f), std::memory_order_relaxed);
}

void AudioEngine::setCueGain(float gain) {
    mCueGain.store(std::clamp(gain, 0.0f, 1.0f), std::memory_order_relaxed);
}

int64_t AudioEngine::positionMs(int deck) const {
    if (!validDeck(deck)) return 0;
    return mDecks[deck].positionFrames() * 1000 / kEngineSampleRate;
}

int64_t AudioEngine::durationMs(int deck) const {
    return validDeck(deck) ? mDurationMs[deck].load() : 0;
}

bool AudioEngine::hasEnded(int deck) const {
    return validDeck(deck) && mDecks[deck].hasEnded();
}

// ------------------------------- Hilo de audio ---------------------------------------------
// Prohibido aquí y en todo lo que se llame desde aquí: asignar memoria, locks, logs, JNI, E/S.

oboe::DataCallbackResult AudioEngine::onAudioReady(oboe::AudioStream* stream, void* audioData,
                                                   int32_t numFrames) {
    auto* out = static_cast<float*>(audioData);
    const int32_t deviceChannels = stream->getChannelCount();

    MixParams params;
    for (int d = 0; d < kNumDecks; ++d) {
        params.deckGain[d] = mDecks[d].gain();
        params.deckPfl[d] = mDecks[d].pfl();
    }
    params.crossfader = mCrossfader.load(std::memory_order_relaxed);
    params.masterGain = mMasterGain.load(std::memory_order_relaxed);
    params.cueGain = mCueGain.load(std::memory_order_relaxed);
    const OutputMode mode = mOutputMode.load(std::memory_order_relaxed);

    // Procesar en bloques que caben en los buffers preasignados.
    int32_t done = 0;
    while (done < numFrames) {
        const int32_t chunk = std::min(numFrames - done, kMaxFramesPerCallback);
        const float* deckPtrs[kNumDecks];
        for (int d = 0; d < kNumDecks; ++d) {
            mDecks[d].render(mDeckScratch[d].data(), chunk);
            deckPtrs[d] = mDeckScratch[d].data();
        }
        mMixer.process(deckPtrs, chunk, params, mMasterBus.data(), mCueBus.data());
        if (mTestTone.load(std::memory_order_relaxed)) {
            // Tono de prueba solo en el Bus Master (lo que oye el público).
            const float increment = kTwoPi * kToneHz / static_cast<float>(stream->getSampleRate());
            float* master = mMasterBus.data();
            for (int32_t f = 0; f < chunk; ++f) {
                const float s = kToneGain * std::sin(mTonePhase);
                master[f * 2] = std::clamp(master[f * 2] + s, -1.0f, 1.0f);
                master[f * 2 + 1] = std::clamp(master[f * 2 + 1] + s, -1.0f, 1.0f);
                mTonePhase += increment;
                if (mTonePhase >= kTwoPi) mTonePhase -= kTwoPi;
            }
        }
        routeOutput(mode, mMasterBus.data(), mCueBus.data(),
                    out + static_cast<size_t>(done) * deviceChannels, chunk, deviceChannels);
        done += chunk;
    }
    mCallbackCount.fetch_add(1, std::memory_order_release);
    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*stream*/, oboe::Result error) {
    // Hilo de Oboe (no el de audio). Solo marcamos: el sondeo de Kotlin llama a start() de nuevo.
    LOGE("Stream cerrado por error: %s", oboe::convertToText(error));
    mNeedsRestart.store(true, std::memory_order_relaxed);
}

}  // namespace dj
