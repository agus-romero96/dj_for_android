# Changelog

Todos los cambios relevantes de este proyecto se documentan aquí.
Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/);
versionado según [SemVer](https://semver.org/lang/es/).

## [Sin publicar]

### Corregido
- Los avisos (pista cargada, error de carga, quedan 30 s) no se anunciaban si la live region
  había salido de la pantalla: ahora está fija sobre la lista y se re-anuncia aunque se repita.
  El aviso de error indica qué deck falló.

### Añadido (Fase 1, Hito 0: estructura base)
- Proyecto multimódulo: `app`, `core-domain`, `core-audio`, `core-feedback`
  (`feature-hardware` reservado para Fase 4).
- Catálogo de versiones `gradle/libs.versions.toml` (AGP 8.11.1, Kotlin 2.2.0, Compose BOM
  2025.06.01, Oboe 1.9.3, NDK 27.3, CMake 3.22.1) y Gradle Wrapper 8.14.3.
- `core-domain`: `MixerState` inmutable, `DjAction`, `EngineEvent`, `FeedbackCue`,
  `MixerReducer` puro (transporte, Cue estilo CDJ, búsqueda, volumen, crossfader, avisos de
  centro, topes, pasos de 10% y "quedan 30 segundos") y `DjActionDispatcher`. 13 tests JUnit.
- `core-audio`: motor C++17 con Oboe vía Prefab; `AudioEngine`, `Deck`, `Mixer` con buses
  Master y Cue y crossfader de potencia constante; puente JNI y `AudioEngineController`.
  `AudioDecoder` como esqueleto (Hito 4).
- `core-feedback`: `HapticFeedbackManager` (7 patrones) y `VoiceFeedbackManager` con
  `SpeechOutput` intercambiable (TTS con `QUEUE_FLUSH`).
- `app`: Vista Normal accesible (encabezados, `AccessibleStepControl` con acciones
  personalizadas y botones visibles, live region para avisos), Modo Cabina (3 zonas,
  horizontal, pantalla encendida, botón Salir con lector activo), `TrackRepository` (MediaStore).
- Documentación: skill del proyecto, `CLAUDE.md` y `plans.md` con las 4 fases.
