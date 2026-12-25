#pragma once

#include <cstdint>
#include <vector>

namespace dj {

/**
 * Conversor de frecuencia en streaming, estéreo, sinc con ventana Kaiser (32 coeficientes,
 * 2048 fases). Uso OFFLINE al cargar una pista (nunca en el hilo de audio): recibe float
 * estéreo a inRate y añade int16 estéreo a outRate al final de `out`.
 * Si inRate == outRate solo cuantiza a int16.
 */
class StereoResampler {
public:
    StereoResampler(int32_t inRate, int32_t outRate);

    void process(const float* in, int32_t frames, std::vector<int16_t>& out);
    /** Vacía la cola: completa exactamente round(totalIn * outRate / inRate) frames. */
    void flush(std::vector<int16_t>& out);

    int32_t inRate() const { return mInRate; }

private:
    static constexpr int kHalfTaps = 16;
    static constexpr int kTaps = kHalfTaps * 2;
    static constexpr int kPhases = 2048;

    void emitAvailable(std::vector<int16_t>& out, bool draining);
    static void pushSample(std::vector<int16_t>& out, float value);

    int32_t mInRate;
    int32_t mOutRate;
    bool mPassthrough;
    double mStep;                // frames de entrada por frame de salida
    double mTime;                // posición de la próxima salida dentro de mHistory (en frames)
    int64_t mTotalIn = 0;
    int64_t mTotalOut = 0;
    std::vector<float> mHistory; // estéreo intercalado
    std::vector<float> mTable;   // kPhases * kTaps
};

}  // namespace dj
