"""Genera los archivos de audio cortos para los tests instrumentados de core-audio.

Uso (necesita `pip install soundfile numpy`, mejor en un venv fuera del repo):
    python tools/generate_test_audio.py core-audio/src/androidTest/assets

Cada archivo dura exactamente 1 segundo (salvo el corrupto) y lleva un tono de 440 Hz.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile as sf

DURATION_S = 1.0
FREQ_HZ = 440.0


def tone(rate: int, channels: int) -> np.ndarray:
    t = np.arange(int(rate * DURATION_S)) / rate
    mono = 0.5 * np.sin(2 * np.pi * FREQ_HZ * t)
    return mono if channels == 1 else np.column_stack([mono] * channels)


def main(out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    sf.write(out_dir / "tone_44100_mono.wav", tone(44100, 1), 44100, subtype="PCM_16")
    sf.write(out_dir / "tone_48000_stereo.wav", tone(48000, 2), 48000, subtype="PCM_16")
    sf.write(out_dir / "tone_96000_stereo_24bit.wav", tone(96000, 2), 96000, subtype="PCM_24")
    sf.write(out_dir / "tone_44100_stereo.flac", tone(44100, 2), 44100, subtype="PCM_16")
    sf.write(out_dir / "tone_48000_stereo_24bit.flac", tone(48000, 2), 48000, subtype="PCM_24")
    sf.write(out_dir / "tone_44100_stereo.mp3", tone(44100, 2), 44100, format="MP3", subtype="MPEG_LAYER_III")
    # Cabecera MP3 falsa seguida de basura: debe fallar con mensaje, sin cerrar la app.
    rng = np.random.default_rng(1234)
    (out_dir / "corrupt.mp3").write_bytes(b"ID3\x03\x00\x00\x00\x00\x00\x00" + rng.bytes(4096))
    for f in sorted(out_dir.iterdir()):
        print(f.name, f.stat().st_size)


if __name__ == "__main__":
    main(Path(sys.argv[1]))
