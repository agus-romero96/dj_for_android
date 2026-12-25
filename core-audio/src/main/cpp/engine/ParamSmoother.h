#pragma once

#include <cstdint>

namespace dj {

/**
 * Rampa lineal hacia un valor objetivo, muestra a muestra. Evita el "zipper noise" cuando un
 * control salta de 10 en 10. Solo hilo de audio: sin atómicos, sin asignaciones.
 */
class ParamSmoother {
public:
    /** 20 ms a 48 kHz. */
    static constexpr int32_t kDefaultRampFrames = 960;

    void reset(float value) {
        mCurrent = value;
        mTarget = value;
        mStep = 0.0f;
        mRemaining = 0;
    }

    void setTarget(float target, int32_t rampFrames = kDefaultRampFrames) {
        if (target == mTarget) return;
        mTarget = target;
        if (rampFrames <= 0) {
            reset(target);
            return;
        }
        mRemaining = rampFrames;
        mStep = (mTarget - mCurrent) / static_cast<float>(rampFrames);
    }

    float next() {
        if (mRemaining > 0) {
            mCurrent += mStep;
            if (--mRemaining == 0) mCurrent = mTarget;
        }
        return mCurrent;
    }

    float current() const { return mCurrent; }
    float target() const { return mTarget; }
    bool isSmoothing() const { return mRemaining > 0; }

private:
    float mCurrent = 0.0f;
    float mTarget = 0.0f;
    float mStep = 0.0f;
    int32_t mRemaining = 0;
};

}  // namespace dj
