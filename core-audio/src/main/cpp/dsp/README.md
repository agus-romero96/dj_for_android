# dsp/ (reservado para Fase 2)

Aquí irán los procesadores que se insertan en la cadena de cada `Deck` antes del `Mixer`:

- `TimeStretcher` (SoundTouch o Rubber Band: decidir licencia antes de integrar).
- `ThreeBandEq` (biquads low-shelf / peaking / high-shelf).
- `DjFilter` (LPF/HPF de un solo mando, centro = sin filtro).
- `BpmDetector` (offline, al cargar la pista; nunca en el hilo de audio).

Reglas: todo procesador expone `prepare(sampleRate, maxFrames)` (reserva memoria) y
`process(float* stereo, int32_t frames)` (sin asignaciones, locks ni logs).
