# DJ Accesible para Android

App nativa de Android (Kotlin + Compose + C++/Oboe) para mezclar música con 2 decks, accesible
desde el día 1 con TalkBack, Jieshuo y SandFly. La persona que desarrolla usa lector de pantalla:
responde en español, texto plano, listas cortas, sin tablas largas.

## Antes de tocar nada
- Carga y respeta la skill `.claude/skills/dj-accesible-android/SKILL.md` (arquitectura,
  accesibilidad, reglas del hilo de audio, convenciones y criterios de auditoría).
- Lee `plans.md` y trabaja solo en el hito activo. Marca los criterios cumplidos al terminar.

## Módulos
- `core-domain`: Kotlin puro. `DeckId`, `Track`, `MixerState`, `DjAction`, `EngineEvent`,
  `MixerReducer`, `DjActionDispatcher`, `FeedbackCue`.
- `core-audio`: motor C++ en `src/main/cpp` (`engine/`, `dsp/` reservado, `jni_bridge.cpp`) +
  `NativeAudioBridge.kt` (internal) y `AudioEngineController.kt`.
- `core-feedback`: `HapticFeedbackManager`, `VoiceFeedbackManager` (+ `SpeechOutput`).
- `app`: `MainActivity`, `DjApplication`/`AppContainer`, `DjViewModel`, `TrackRepository`,
  `ui/normal/`, `ui/booth/`.
- `feature-hardware/`: reservado para Fase 4 (no está en `settings.gradle.kts`).

## Comandos
- Tests de dominio (sin dispositivo): `./gradlew :core-domain:test`
- Cobertura del dominio (mínimo 90% de ramas): `./gradlew :core-domain:koverVerify`
- Tests de accesibilidad de la UI en el PC (Robolectric, capturas en `app/build/a11y/`):
  `./gradlew :app:testDebugUnitTest`
- Tests nativos del motor en el PC (Mixer, Deck): `tools/run_native_tests.sh` (g++ de MSYS2)
- Compilar todo: `./gradlew assembleDebug`
- Instalar en el teléfono: `./gradlew :app:installDebug`
- Lint: `./gradlew lint`
- Usar el JDK de Android Studio: `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`
- Usar siempre `./gradlew` (Gradle 8.14.3). El Gradle 9.9.4 de la caché NO carga AGP 8.x
  (API interna eliminada en Gradle 9.6). Subir AGP y Gradle juntos, nunca uno solo.

## Reglas rápidas
- Versiones solo en `gradle/libs.versions.toml`.
- Nada de `android.*` en `core-domain`.
- Nada de asignaciones, locks, logs ni JNI en el callback de audio.
- Toda acción personalizada de accesibilidad tiene un botón visible equivalente (puede estar en
  "Más opciones").
- Pocas paradas de foco: ~7 por deck y 2 en el mezclador en la pantalla Mezcla.
- El TTS interno nunca anuncia micro-movimientos.
