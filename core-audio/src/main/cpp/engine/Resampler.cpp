#include "Resampler.h"

#include <algorithm>
#include <cmath>

namespace dj {

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kKaiserBeta = 8.0;

/** Función de Bessel modificada de orden 0 (serie), para la ventana Kaiser. */
double besselI0(double x) {
    double sum = 1.0;
    double term = 1.0;
    const double q = x * x / 4.0;
    for (int k = 1; k < 50; ++k) {
        term *= q / (static_cast<double>(k) * k);
        sum += term;
        if (term < sum * 1e-12) break;
    }
    return sum;
}

}  // namespace

StereoResampler::StereoResampler(int32_t inRate, int32_t outRate)
    : mInRate(inRate), mOutRate(outRate), mPassthrough(inRate == outRate),
      mStep(static_cast<double>(inRate) / outRate), mTime(kHalfTaps - 1) {
    if (mPassthrough) return;
    // Corte en la Nyquist más baja de las dos, con un 5% de margen.
    const double cutoff = 0.95 * std::min(1.0, static_cast<double>(outRate) / inRate);
    const double i0Beta = besselI0(kKaiserBeta);
    mTable.resize(static_cast<size_t>(kPhases) * kTaps);
    for (int p = 0; p < kPhases; ++p) {
        const double frac = static_cast<double>(p) / kPhases;
        double sum = 0.0;
        float* row = &mTable[static_cast<size_t>(p) * kTaps];
        for (int k = 0; k < kTaps; ++k) {
            const double x = (k - (kHalfTaps - 1)) - frac;  // distancia en muestras de entrada
            const double arg = cutoff * x;
            const double sinc = std::abs(arg) < 1e-9 ? 1.0 : std::sin(kPi * arg) / (kPi * arg);
            const double r = x / kHalfTaps;
            const double window = std::abs(r) >= 1.0 ? 0.0 : besselI0(kKaiserBeta * std::sqrt(1.0 - r * r)) / i0Beta;
            const double h = cutoff * sinc * window;
            row[k] = static_cast<float>(h);
            sum += h;
        }
        for (int k = 0; k < kTaps; ++k) row[k] = static_cast<float>(row[k] / sum);  // ganancia DC = 1
    }
    // Historia inicial en silencio para que la primera salida quede alineada con la entrada 0.
    mHistory.assign(static_cast<size_t>(kHalfTaps - 1) * 2, 0.0f);
}

void StereoResampler::pushSample(std::vector<int16_t>& out, float value) {
    const float scaled = std::clamp(value, -1.0f, 1.0f) * 32767.0f;
    out.push_back(static_cast<int16_t>(std::lrint(scaled)));
}

void StereoResampler::process(const float* in, int32_t frames, std::vector<int16_t>& out) {
    if (frames <= 0) return;
    mTotalIn += frames;
    if (mPassthrough) {
        for (int32_t i = 0; i < frames * 2; ++i) pushSample(out, in[i]);
        mTotalOut += frames;
        return;
    }
    mHistory.insert(mHistory.end(), in, in + static_cast<size_t>(frames) * 2);
    emitAvailable(out, false);
}

void StereoResampler::flush(std::vector<int16_t>& out) {
    if (mPassthrough) return;
    // Silencio al final para poder calcular las últimas salidas.
    mHistory.insert(mHistory.end(), static_cast<size_t>(kHalfTaps) * 2, 0.0f);
    emitAvailable(out, true);
}

void StereoResampler::emitAvailable(std::vector<int16_t>& out, bool draining) {
    const int64_t expectedTotal = static_cast<int64_t>(
            std::llround(static_cast<double>(mTotalIn) * mOutRate / mInRate));
    const int64_t historyFrames = static_cast<int64_t>(mHistory.size() / 2);
    while (true) {
        if (draining && mTotalOut >= expectedTotal) break;
        const int64_t base = static_cast<int64_t>(std::floor(mTime));
        const int64_t first = base - (kHalfTaps - 1);
        if (base + kHalfTaps >= historyFrames) break;  // faltan muestras a la derecha
        const double frac = mTime - static_cast<double>(base);
        const int phase = std::min(kPhases - 1, static_cast<int>(frac * kPhases + 0.5));
        const float* coeffs = &mTable[static_cast<size_t>(phase) * kTaps];
        const float* src = &mHistory[static_cast<size_t>(first) * 2];
        float left = 0.0f;
        float right = 0.0f;
        for (int k = 0; k < kTaps; ++k) {
            left += src[k * 2] * coeffs[k];
            right += src[k * 2 + 1] * coeffs[k];
        }
        pushSample(out, left);
        pushSample(out, right);
        ++mTotalOut;
        mTime += mStep;
    }
    // Descartar la historia que ya no hace falta.
    const int64_t keepFrom = std::max<int64_t>(0, static_cast<int64_t>(std::floor(mTime)) - (kHalfTaps - 1));
    if (keepFrom > 0) {
        mHistory.erase(mHistory.begin(), mHistory.begin() + keepFrom * 2);
        mTime -= static_cast<double>(keepFrom);
    }
}

}  // namespace dj
