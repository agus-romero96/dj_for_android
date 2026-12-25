#include "AudioDecoder.h"

#include <android/log.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaExtractor.h>
#include <media/NdkMediaFormat.h>

#include <cstring>
#include <memory>
#include <vector>

#include "Resampler.h"

#define LOG_TAG "DjAudioDecoder"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace dj {

namespace {

// Claves y valores definidos en API 28+; se usan como literales porque minSdk = 26.
constexpr const char* kKeyPcmEncoding = "pcm-encoding";
constexpr int32_t kEncodingPcm16 = 2;
constexpr int32_t kEncodingPcm8 = 3;
constexpr int32_t kEncodingFloat = 4;
constexpr int32_t kEncodingPcm24Packed = 21;
constexpr int32_t kEncodingPcm32 = 22;

constexpr int64_t kDequeueTimeoutUs = 5000;
constexpr int kMaxIdleIterations = 2000;  // ~10 s sin progreso = decodificador colgado

struct ExtractorDeleter { void operator()(AMediaExtractor* e) const { AMediaExtractor_delete(e); } };
struct CodecDeleter {
    void operator()(AMediaCodec* c) const {
        AMediaCodec_stop(c);
        AMediaCodec_delete(c);
    }
};
struct FormatDeleter { void operator()(AMediaFormat* f) const { AMediaFormat_delete(f); } };
using ExtractorPtr = std::unique_ptr<AMediaExtractor, ExtractorDeleter>;
using CodecPtr = std::unique_ptr<AMediaCodec, CodecDeleter>;
using FormatPtr = std::unique_ptr<AMediaFormat, FormatDeleter>;

struct PcmLayout {
    int32_t sampleRate = 0;
    int32_t channels = 0;
    int32_t encoding = kEncodingPcm16;

    int32_t bytesPerSample() const {
        switch (encoding) {
            case kEncodingPcm8: return 1;
            case kEncodingPcm24Packed: return 3;
            case kEncodingFloat:
            case kEncodingPcm32: return 4;
            default: return 2;
        }
    }
    bool supported() const {
        return channels > 0 && sampleRate > 0 &&
               (encoding == kEncodingPcm16 || encoding == kEncodingPcm8 || encoding == kEncodingFloat ||
                encoding == kEncodingPcm24Packed || encoding == kEncodingPcm32);
    }
};

void readLayout(AMediaFormat* format, PcmLayout& layout) {
    int32_t value = 0;
    if (AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_SAMPLE_RATE, &value)) layout.sampleRate = value;
    if (AMediaFormat_getInt32(format, AMEDIAFORMAT_KEY_CHANNEL_COUNT, &value)) layout.channels = value;
    if (AMediaFormat_getInt32(format, kKeyPcmEncoding, &value)) layout.encoding = value;
}

float sampleAt(const uint8_t* p, int32_t encoding) {
    switch (encoding) {
        case kEncodingPcm8: return (static_cast<float>(p[0]) - 128.0f) / 128.0f;
        case kEncodingFloat: {
            float f;
            std::memcpy(&f, p, sizeof f);
            return f;
        }
        case kEncodingPcm24Packed: {
            const int32_t v = static_cast<int32_t>(static_cast<uint32_t>(p[0]) << 8 |
                                                   static_cast<uint32_t>(p[1]) << 16 |
                                                   static_cast<uint32_t>(p[2]) << 24) >> 8;
            return static_cast<float>(v) / 8388608.0f;
        }
        case kEncodingPcm32: {
            int32_t v;
            std::memcpy(&v, p, sizeof v);
            return static_cast<float>(v) / 2147483648.0f;
        }
        default: {
            int16_t v;
            std::memcpy(&v, p, sizeof v);
            return static_cast<float>(v) / 32768.0f;
        }
    }
}

/** Bytes PCM del códec -> float estéreo (mono se duplica; >2 canales: los dos primeros). */
void toStereoFloat(const uint8_t* data, size_t bytes, const PcmLayout& layout, std::vector<float>& stereo) {
    const int32_t bps = layout.bytesPerSample();
    const size_t frameBytes = static_cast<size_t>(bps) * layout.channels;
    const size_t frames = bytes / frameBytes;
    stereo.resize(frames * 2);
    for (size_t f = 0; f < frames; ++f) {
        const uint8_t* frame = data + f * frameBytes;
        const float left = sampleAt(frame, layout.encoding);
        const float right = layout.channels > 1 ? sampleAt(frame + bps, layout.encoding) : left;
        stereo[f * 2] = left;
        stereo[f * 2 + 1] = right;
    }
}

}  // namespace

bool AudioDecoder::decode(int fd, int64_t offset, int64_t length,
                          const std::function<bool()>& isCancelled,
                          PcmBuffer& out, std::string& error) {
    ExtractorPtr extractor(AMediaExtractor_new());
    if (!extractor || AMediaExtractor_setDataSourceFd(extractor.get(), fd, offset, length) != AMEDIA_OK) {
        error = "No se pudo abrir el archivo o el formato no es compatible.";
        return false;
    }

    // Primera pista de audio del archivo.
    FormatPtr trackFormat;
    const char* mime = nullptr;
    const size_t trackCount = AMediaExtractor_getTrackCount(extractor.get());
    for (size_t i = 0; i < trackCount; ++i) {
        FormatPtr format(AMediaExtractor_getTrackFormat(extractor.get(), i));
        const char* m = nullptr;
        if (format && AMediaFormat_getString(format.get(), AMEDIAFORMAT_KEY_MIME, &m) &&
            std::strncmp(m, "audio/", 6) == 0) {
            AMediaExtractor_selectTrack(extractor.get(), i);
            trackFormat = std::move(format);
            mime = m;  // vive mientras viva trackFormat
            break;
        }
    }
    if (!trackFormat) {
        error = "El archivo no contiene audio.";
        return false;
    }

    int64_t durationUs = 0;
    AMediaFormat_getInt64(trackFormat.get(), AMEDIAFORMAT_KEY_DURATION, &durationUs);
    if (durationUs / 1000 > kMaxDurationMs) {
        error = "La pista dura más de 10 minutos; en esta versión el límite es 10 minutos.";
        return false;
    }

    CodecPtr codec(AMediaCodec_createDecoderByType(mime));
    if (!codec) {
        error = std::string("Formato de audio no compatible: ") + mime;
        return false;
    }
    if (AMediaCodec_configure(codec.get(), trackFormat.get(), nullptr, nullptr, 0) != AMEDIA_OK ||
        AMediaCodec_start(codec.get()) != AMEDIA_OK) {
        error = std::string("No se pudo iniciar el decodificador de ") + mime;
        return false;
    }

    PcmLayout layout;
    readLayout(trackFormat.get(), layout);
    layout.encoding = kEncodingPcm16;  // valor por defecto de los decodificadores de Android

    const int64_t maxFrames = kMaxDurationMs * kEngineSampleRate / 1000;
    if (durationUs > 0) {
        out.samples.reserve(static_cast<size_t>((durationUs * kEngineSampleRate / 1000000 + kEngineSampleRate) * 2));
    }

    std::unique_ptr<StereoResampler> resampler;
    std::vector<float> stereo;
    bool inputDone = false;
    int idle = 0;

    while (true) {
        if (isCancelled()) {
            error = kLoadCancelled;
            return false;
        }
        bool progress = false;

        if (!inputDone) {
            const ssize_t inIndex = AMediaCodec_dequeueInputBuffer(codec.get(), kDequeueTimeoutUs);
            if (inIndex >= 0) {
                size_t capacity = 0;
                uint8_t* buffer = AMediaCodec_getInputBuffer(codec.get(), static_cast<size_t>(inIndex), &capacity);
                const ssize_t size = AMediaExtractor_readSampleData(extractor.get(), buffer, capacity);
                if (size < 0) {
                    AMediaCodec_queueInputBuffer(codec.get(), static_cast<size_t>(inIndex), 0, 0, 0,
                                                 AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM);
                    inputDone = true;
                } else {
                    const int64_t timeUs = AMediaExtractor_getSampleTime(extractor.get());
                    AMediaCodec_queueInputBuffer(codec.get(), static_cast<size_t>(inIndex), 0,
                                                 static_cast<size_t>(size), static_cast<uint64_t>(timeUs), 0);
                    AMediaExtractor_advance(extractor.get());
                }
                progress = true;
            }
        }

        AMediaCodecBufferInfo info;
        const ssize_t outIndex = AMediaCodec_dequeueOutputBuffer(codec.get(), &info, kDequeueTimeoutUs);
        if (outIndex >= 0) {
            progress = true;
            if (info.size > 0) {
                if (!layout.supported()) {
                    error = "Formato de muestras no compatible.";
                    return false;
                }
                if (!resampler || resampler->inRate() != layout.sampleRate) {
                    if (resampler) resampler->flush(out.samples);
                    resampler = std::make_unique<StereoResampler>(layout.sampleRate, kEngineSampleRate);
                }
                size_t bufferSize = 0;
                const uint8_t* data = AMediaCodec_getOutputBuffer(codec.get(), static_cast<size_t>(outIndex), &bufferSize);
                if (data != nullptr) {
                    toStereoFloat(data + info.offset, static_cast<size_t>(info.size), layout, stereo);
                    resampler->process(stereo.data(), static_cast<int32_t>(stereo.size() / 2), out.samples);
                }
            }
            AMediaCodec_releaseOutputBuffer(codec.get(), static_cast<size_t>(outIndex), false);
            if (out.frameCount() > maxFrames) {
                error = "La pista dura más de 10 minutos; en esta versión el límite es 10 minutos.";
                return false;
            }
            if (info.flags & AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM) break;
        } else if (outIndex == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
            FormatPtr format(AMediaCodec_getOutputFormat(codec.get()));
            if (format) readLayout(format.get(), layout);
            progress = true;
        } else if (outIndex != AMEDIACODEC_INFO_TRY_AGAIN_LATER &&
                   outIndex != AMEDIACODEC_INFO_OUTPUT_BUFFERS_CHANGED) {
            error = "El archivo está dañado o no se pudo decodificar.";
            return false;
        }

        idle = progress ? 0 : idle + 1;
        if (idle > kMaxIdleIterations) {
            error = "El decodificador dejó de responder.";
            return false;
        }
    }

    if (resampler) resampler->flush(out.samples);
    if (out.frameCount() == 0) {
        error = "El archivo está dañado o no se pudo decodificar.";
        return false;
    }
    // Sin shrink_to_fit: copiaría el buffer y duplicaría la memoria un instante.
    LOGI("Decodificado %s: %d Hz, %d canales, codificación %d -> %lld ms", mime, layout.sampleRate,
         layout.channels, layout.encoding, static_cast<long long>(out.durationMs()));
    return true;
}

}  // namespace dj
