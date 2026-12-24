#include "Mixer.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace dj {

namespace {
constexpr float kHalfPi = 1.57079632679489661923f;

inline float softClip(float x) { return std::clamp(x, -1.0f, 1.0f); }  // Fase 1: clamp simple.
}  // namespace

void Mixer::crossfaderGains(float position, float& gainA, float& gainB) {
    const float x = std::clamp(position, 0.0f, 1.0f);
    gainA = std::cos(x * kHalfPi);
    gainB = std::sin(x * kHalfPi);
}

void Mixer::process(const float* const deckBuffers[kNumDecks], int32_t numFrames,
                    const MixParams& params, float* masterOut, float* cueOut) {
    float xf[kNumDecks];
    crossfaderGains(params.crossfader, xf[0], xf[1]);

    const int32_t numSamples = numFrames * kChannelCount;
    std::memset(masterOut, 0, static_cast<size_t>(numSamples) * sizeof(float));
    std::memset(cueOut, 0, static_cast<size_t>(numSamples) * sizeof(float));

    for (int d = 0; d < kNumDecks; ++d) {
        const float* in = deckBuffers[d];
        const float masterGain = params.deckGain[d] * xf[d] * params.masterGain;
        const float cueGain = params.deckPfl[d] ? params.deckGain[d] * params.cueGain : 0.0f;
        for (int32_t i = 0; i < numSamples; ++i) {
            masterOut[i] += in[i] * masterGain;
            cueOut[i] += in[i] * cueGain;
        }
    }
    for (int32_t i = 0; i < numSamples; ++i) {
        masterOut[i] = softClip(masterOut[i]);
        cueOut[i] = softClip(cueOut[i]);
    }
}

void routeOutput(OutputMode mode, const float* master, const float* cue, float* deviceOut,
                 int32_t numFrames, int32_t deviceChannels) {
    for (int32_t f = 0; f < numFrames; ++f) {
        const float mL = master[f * 2];
        const float mR = master[f * 2 + 1];
        float* frame = deviceOut + static_cast<size_t>(f) * deviceChannels;
        switch (mode) {
            case OutputMode::MonoSplit:  // Fase 3
                frame[0] = 0.5f * (mL + mR);
                frame[1] = 0.5f * (cue[f * 2] + cue[f * 2 + 1]);
                break;
            case OutputMode::MasterStereo:
            default:
                frame[0] = mL;
                frame[1] = mR;
                break;
        }
        for (int32_t c = 2; c < deviceChannels; ++c) frame[c] = 0.0f;  // Fase 3: multicanal.
    }
}

}  // namespace dj
