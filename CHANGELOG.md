# Changelog

Todos los cambios relevantes de este proyecto se documentan aquí.
Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/);
versionado según [SemVer](https://semver.org/lang/es/).

## [Sin publicar]

### Añadido (Hito 8)
- Vibraciones propias para Pista cargada y Alerta; patrones revisados y distinguibles.
- Ajustes Vibración y Voz de la app (se recuerdan) y botón "Probar siguiente vibración".
- Con lector, "Anunciar estado" lo dice el lector, sin voces solapadas.
- "Quedan 30 segundos" solo si el deck se oye por el Master, con el tiempo real restante.

### Cambiado (Hito 7, en curso)
- Con fuente grande, ningún botón parte palabras: barra superior flexible, Play y Cue a medio
  ancho, interruptor de Preescucha completo.
- Tests de accesibilidad de la UI en el PC (Robolectric + reglas de Accessibility Scanner).
- Probado con Jieshuo además de SandFly.

### Añadido (Hito 6)
- Suavizado de 20 ms en volúmenes, crossfader y envío a audífonos (sin escalones ni clics).
- Curva de volumen al cuadrado, tipo mezclador, en todos los mandos de volumen.
- Saturación suave en Master y Cue en lugar de corte en seco.
- Tests nativos en el PC del Mixer y el Deck (`tools/run_native_tests.sh`).

### Añadido (Hito 5)
- Rampas anticlics de 5 ms en Play, pausa, búsquedas y Cue.
- Play al final de la pista vuelve al punto cue o al inicio.
- La posición ya no salta hacia atrás tras una búsqueda; fin de pista también en preescucha.

### Añadido (Hito 4b)
- Navegador de carpetas en la Biblioteca (SAF): carpetas guardadas con permiso persistente,
  pistas al entrar en una carpeta, "Subir a" visible y gesto Atrás, artista y duración en
  segundo plano, quitar carpeta con acción del lector o botón visible.

### Añadido (Hito 4)
- Decodificación de MP3, WAV y FLAC con el MediaCodec del sistema a int16 estéreo 48 kHz
  (~11 MB por minuto), con remuestreo propio y conversión a float al vuelo en el deck.
- Load Lock: no se carga en un deck que suena; aviso "Deck A está sonando, páusalo primero".
- Las acciones rechazadas (sin pista, cargando, deck sonando) ahora se anuncian, no solo vibran.
- Cancelación de una carga en curso si se pide otra en el mismo deck; cambio de pista seguro.
- Tests instrumentados de decodificación (9 casos) y generador de audios de prueba.

### Añadido (Hito 3)
- Motor a 48000 Hz fijos (Oboe convierte si el dispositivo usa otra frecuencia).
- Tono de prueba de 440 Hz en el Bus Master (`DjAction.SetTestTone`) e información del motor
  (API, modo, Hz, latencia, búfer, cortes) en "Más opciones del mezclador".
- Reconexión automática de la salida (3 intentos, luego cada 5 s) con aviso
  "Salida de audio cambiada" (`EngineEvent.OutputRestarted`).
- Ajuste anticortes: el búfer crece una ráfaga cuando aumentan los underruns.
- Respaldo de la salida: si se desconecta al instante (p. ej. un lector fuerza el altavoz), el
  motor baja a AAudio compartido, modo normal y, por último, OpenSL ES; freno anti-bucle y aviso
  "Salida de audio cambiada" como mucho cada 5 s. Información del motor muestra los reinicios.

### Añadido (Hito 2)
- 21 tests nuevos del reducer y del dispatcher (37 en total) y Kover con regla de cobertura
  mínima del 90% de ramas en `core-domain` (actual: 96%).

### Cambiado
- Vista Normal simplificada: de ~41 a ~17 paradas de foco en la pantalla Mezcla. Pestañas
  Mezcla / Biblioteca y botón Modo Cabina en la barra superior. Volumen, posición y crossfader
  son un solo nodo ajustable; los botones finos pasan a "Más opciones". Preescucha siempre visible.
- El gesto de ajuste del lector mueve de 10 en 10 cayendo en múltiplos de 10 (el crossfader cae
  exacto en el centro). Nuevo `ControlSteps.snapToCoarse` con tests.
- Biblioteca: una parada por canción con diálogo "Cargar en Deck A / B / Cancelar".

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
