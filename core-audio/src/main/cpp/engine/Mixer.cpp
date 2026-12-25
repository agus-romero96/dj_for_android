#include "Mixer.h"

#include <algorithm>
#include <cmath>

namespace dj {

namespace {
constexpr float kHalfPi = 1.57079632679489661923f;
constexpr float kKnee = 0.9f;
constexpr float kHeadroom = 1.0f - kKnee;
}  // namespace

float Mixer::faderToGain(float position) {
    const float x = std::clamp(position, 0.0f, 1.0f);
    return x * x;
}

float Mixer::softClip(float x) {
    const float a = std::fabs(x);
    if (a <= kKnee) return x;
    // Tangente continua en la rodilla (pendiente 1) y asíntota en 1.0.
    const float y = kKnee + kHeadroom * std::tanh((a - kKnee) / kHeadroom);
    return x < 0.0f ? -y : y;
}

void Mixer::crossfaderGains(float position, float& gainA, float& gainB) {
    const float x = std::clamp(position, 0.0f, 1.0f);
    gainA = std::cos(x * kHalfPi);
    gainB = std::sin(x * kHalfPi);
}

void Mixer::process(const float* const deckBuffers[kNumDecks], int32_t numFrames,
                    const MixParams& params, float* masterOut, float* cueOut) {
    float xf[kNumDecks];
    crossfaderGains(params.crossfader, xf[0], xf[1]);
    const float master = faderToGain(params.masterGain);
    const float cue = faderToGain(params.cueGain);
    for (int d = 0; d < kNumDecks; ++d) {
        const float deck = faderToGain(params.deckGain[d]);
        mMasterSend[d].setTarget(deck * xf[d] * master);
        mCueSend[d].setTarget(params.deckPfl[d] ? deck * cue : 0.0f);
    }

    for (int32_t f = 0; f < numFrames; ++f) {
        float mL = 0.0f, mR = 0.0f, cL = 0.0f, cR = 0.0f;
        for (int d = 0; d < kNumDecks; ++d) {
            const float l = deckBuffers[d][f * 2];
            const float r = deckBuffers[d][f * 2 + 1];
            const float gm = mMasterSend[d].next();
            const float gc = mCueSend[d].next();
            mL += l * gm;
            mR += r * gm;
            cL += l * gc;
            cR += r * gc;
        }
        masterOut[f * 2] = softClip(mL);
        masterOut[f * 2 + 1] = softClip(mR);
        cueOut[f * 2] = softClip(cL);
        cueOut[f * 2 + 1] = softClip(cR);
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
