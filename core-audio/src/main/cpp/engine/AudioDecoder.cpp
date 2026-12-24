#include "AudioDecoder.h"

namespace dj {

bool AudioDecoder::decode(int fd, int64_t offset, int64_t length, int32_t targetSampleRate,
                          PcmBuffer& out, std::string& error) {
    (void) fd;
    (void) offset;
    (void) length;
    (void) targetSampleRate;
    (void) out;
    // TODO(Hito 4): AMediaExtractor_setDataSourceFd -> AMediaCodec (PCM 16 bit o float)
    //   -> conversión a float estéreo -> oboe::resampler::MultiChannelResampler si hace falta.
    error = "Decodificador no implementado (Hito 4)";
    return false;
}

}  // namespace dj
