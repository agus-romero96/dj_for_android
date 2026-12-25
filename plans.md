# Plan del proyecto: DJ Accesible para Android

Estado: Fase 1, Hito 1 completado; Vista Normal simplificada y probada con SandFly. Hitos 1 a 6, 4b y 8 completados; Hito 7 pendiente solo de la prueba con TalkBack. Siguiente: Hito 9 (Modo Cabina).

Leyenda: [ ] pendiente, [x] hecho, [~] en curso.

---

## Visión general por fases

### Fase 1: MVP (objetivo actual)
Estructura multimódulo, motor C++ con Oboe reproduciendo 2 pistas locales (MP3/WAV/FLAC) en
Deck A y B con mezcla en tiempo real; Play/Pausa, Cue, avance/retroceso, volumen por deck,
crossfader accesible, buses Master + Cue, Vista Normal accesible, Modo Cabina básico, feedback
háptico y TTS interno.

### Fase 2: DSP musical
- Pitch/Tempo con time-stretching (SoundTouch, licencia LGPL; o Rubber Band, GPL/comercial:
  decidir licencia antes de integrar) en `core-audio/src/main/cpp/dsp/`.
- EQ de 3 bandas por deck (biquads), filtro LPF/HPF de un solo mando.
- Detección de BPM (offline, al cargar la pista) y anuncio de BPM bajo demanda.
- Streaming de decodificación (en vez de pista completa en RAM) para pistas largas.
- Accesibilidad: cada nuevo mando usa `AccessibleStepControl`; "centrar EQ" con vibración.

### Fase 3: Audio para eventos
- `OutputRouter` con Modo Mono Split (izquierda = Master mono, derecha = Cue mono) para cable
  divisor en el jack.
- Interfaces USB-C multicanal (4 canales: 1-2 Master, 3-4 Cue) con selección de dispositivo.
- Grabación de sesión (Bus Master a WAV/FLAC en hilo aparte, cola lock-free).
- Ruteo del TTS interno al Bus Cue: `SpeechOutput` que sintetiza a PCM
  (`TextToSpeech.synthesizeToFile`) y lo inyecta en el Cue, para que el público no lo oiga.
- Cue mix (mezcla Cue/Master en audífonos) y volumen de audífonos.

### Fase 4: Hardware y biblioteca avanzada
- `feature-hardware`: Android MIDI API (`MidiManager`), mapeos de controladores, MIDI learn
  accesible por voz.
- Atajos de teclado físico Bluetooth/USB (`onKeyEvent`) que emiten `DjAction`.
- Hot Cues (8 por deck), Loops (auto-loop 1/2/4/8 tiempos), sync de tempo.
- Biblioteca: búsqueda, playlists, historial, ordenar por BPM/tonalidad, análisis por lotes.

### Ideas para después (pedidas por la persona usuaria)
- Actualizador automático: comprobar al abrir si hay una versión nueva (releases de GitHub),
  avisar de forma accesible y descargar e instalar el APK (permiso REQUEST_INSTALL_PACKAGES y
  APK firmado siempre con la misma clave de release). Requiere publicar releases firmadas.

---

## Fase 1: desglose técnico

Decisiones de diseño de la Fase 1:
- Decodificación de la pista **completa a RAM** como **int16** estéreo a 48 kHz (decidido
  2026-12-24): ~11 MB por minuto, ~115 MB por deck para el límite de 10 min. Se convierte a
  `float` al vuelo en `Deck::render`, así la mezcla y el DSP de Fase 2 trabajan en float.
  Si la pista excede el límite se rechaza con mensaje claro. Streaming llega en Fase 2.
- **Frecuencia fija del motor: 48000 Hz.** Oboe convierte si el dispositivo usa otra; así las
  pistas ya decodificadas siguen valiendo tras reconectar a otra salida (p. ej. Bluetooth).
- **Load Lock** (decidido 2026-12-24): cargar en un deck que está sonando se rechaza con el aviso
  "Deck A está sonando, páusalo primero". Evita cortar al público por error en vivo.
- **Información del motor y tono de 440 Hz** siempre visibles en "Más opciones del mezclador"
  (soundcheck antes de un evento).
- Decodificador: NDK `AMediaExtractor` + `AMediaCodec` (MP3/WAV/FLAC sin librerías extra) y
  remuestreo propio (`engine/Resampler`, sinc con ventana Kaiser, 32 coeficientes): el Prefab de
  Oboe no expone su resampler.
- Comunicación Kotlin → C++: parámetros por `std::atomic`; comandos (play, seek, cargar) por cola
  SPSC lock-free. C++ → Kotlin: sondeo de posición cada 100 ms desde una corrutina (no callbacks
  JNI desde el hilo de audio).
- Botón **Cue** (estilo CDJ): en pausa, pulsar fija el punto cue en la posición actual y mantener
  reproduce desde ahí; soltar vuelve al punto cue. Reproduciendo, pulsar vuelve al cue y pausa.
  Pulsar Play mientras se mantiene Cue sigue reproduciendo.
- **PFL** (envío al Bus Cue) es otro control distinto ("Preescucha"). En Fase 1 el Bus Cue se
  calcula y se mide en tests nativos, pero la salida física es solo Master (no hay segunda salida
  hasta Fase 3).
- Controles en porcentaje entero: fino = 1, grueso = 10. Búsqueda: fina = 1 s, gruesa = 10 s.

### Hito 0: Estructura del proyecto [x]
- [x] Skill del proyecto, `CLAUDE.md`, `plans.md`.
- [x] Módulos `app`, `core-domain`, `core-audio`, `core-feedback`; `feature-hardware` reservado.
- [x] Catálogo `libs.versions.toml`, `CMakeLists.txt` con Oboe vía Prefab.
- [x] Esqueletos de clases y primer test de dominio.

### Hito 1: El proyecto compila y los tests de dominio pasan [x]
Tareas:
- [x] Generar Gradle Wrapper (`gradle-wrapper.jar`) y fijar JDK de Android Studio.
- [x] Instalar plataforma Android 36 (o ajustar `compileSdk` y AGP al SDK instalado).
- [x] `./gradlew :core-domain:test` (13/13) y `./gradlew assembleDebug` en verde.
- [x] `libdj_audio.so` en las 3 ABI y enlazada con `liboboe.so` (verificado con llvm-readelf).
- [x] Instalar en el teléfono: abre la Vista Normal (aún sin audio). Probado con SandFly en
  JDY-LX3 (Android 14): etiquetas en español, biblioteca visible, avisos de error anunciados.
Criterios de aceptación:
- `assembleDebug` genera el APK con `libdj_audio.so` para arm64-v8a, armeabi-v7a y x86_64
  (comprobar con el APK Analyzer o `unzip -l`).
- `libdj_audio.so` enlaza con `liboboe.so` (Prefab funcionando).
- Tests de `MixerReducerTest` pasan en PC sin emulador.
- Con TalkBack activo se puede recorrer la pantalla inicial y cada elemento tiene etiqueta en español.

### Hito 2: Dominio completo y testeado [x]
Tareas:
- [x] Completar `MixerReducer` para todas las `DjAction` y `EngineEvent` de Fase 1.
- [x] Cálculo de `FeedbackCue`: centro del crossfader (llegar a 50 o cruzarlo), topes 0/100,
  pasos de 10% de volumen, quedan 30 s, acción rechazada (Play sin pista).
- [x] `DjActionDispatcher` thread-safe con `StateFlow` y oyentes.
Criterios de aceptación:
- Tests JUnit (mínimo): play/pausa sin pista se rechaza; volumen se limita a 0..100 y emite
  `LimitReached`; crossfader de 45 a 55 emite `CrossfaderCentered`; `CenterCrossfader` deja 50;
  flujo Cue completo (pulsar en pausa, soltar, pulsar reproduciendo); `TrackEndingSoon` se emite
  una sola vez al cruzar 30 s restantes; `SeekBy` no sale de `0..duración`.
- Cobertura del reducer ≥ 90% de ramas. Resultado: 37 tests, 96% de ramas en el dominio
  (`./gradlew :core-domain:koverVerify` falla si baja de 90%).

### Hito 3: Motor Oboe emitiendo sonido de prueba [x]
Tareas:
- [x] `AudioEngine::start/stop` abre stream Oboe de baja latencia (float, estéreo, 48 kHz fijos).
- [x] Tono de prueba de 440 Hz (`DjAction.SetTestTone`), interruptor en "Más opciones del mezclador".
- [x] Recuperación al desconectar audífonos: reinicio automático (3 intentos) y aviso
  "Salida de audio cambiada"; si falla, reintento cada 5 s.
- [x] Ajuste anticortes: si suben los underruns, ampliar el búfer una ráfaga (fuera del callback).
- [x] Respaldo de configuración ante desconexiones inmediatas (AAudio exclusivo → compartido →
  normal → OpenSL ES) y freno anti-bucle. Causa real encontrada: SandFly fuerza el altavoz con
  `setCommunicationDevice` y AAudio se desconectaba en bucle con audífonos de jack.
- [x] Información del motor (API, modo, Hz, latencia, búfer, cortes) visible en la UI.
- [x] Puente JNI y `AudioEngineController.start()/stop()` ligados al ciclo de vida.
Criterios de aceptación:
- En dispositivo físico se oye el tono; la UI muestra latencia estimada, sample rate y búfer.
- Desconectar/conectar audífonos con cable o Bluetooth no deja la app muda.
- Revisión: `onAudioReady` sin asignaciones, locks ni logs.
- Resultado (2026-12-24, JDY-LX3 + SandFly): tono audible; UI muestra AAudio, 48000 Hz,
  latencia 22 ms en altavoz, búfer 512 de 2048. Con jack y SandFly forzando altavoz: estable vía
  respaldo OpenSL ES; con esa opción de SandFly desactivada: AAudio estable por el jack.
  Pendiente de probar con Bluetooth.

### Hito 4: Decodificación y carga de pistas [x]
Tareas:
- [x] `TrackRepository`: listar audio de MediaStore (permiso `READ_MEDIA_AUDIO` /
  `READ_EXTERNAL_STORAGE` ≤ API 32). El selector SAF pasa al Hito 4b como navegador de carpetas.
- [x] `AudioDecoder` (NDK MediaCodec) a `PcmBuffer` int16 estéreo 48 kHz + remuestreo.
- [x] Load Lock en el reducer (rechazo + aviso) con tests.
- [x] Cancelar una carga en curso si se pide otra en el mismo deck.
- [x] Tests instrumentados (`TrackDecodingTest`, 9 casos) con audios de `tools/generate_test_audio.py`.
  Nota: los tests usan `HoldForegroundActivity` porque el fabricante congela procesos sin pantalla.
- [x] Carga en hilo aparte; intercambio atómico del buffer en el `Deck`; liberación fuera del
  hilo de audio (espera a 2 callbacks completos).
- [x] `EngineEvent.TrackLoaded/TrackLoadFailed` hacia el dispatcher.
Criterios de aceptación:
- Cargar un MP3, un WAV y un FLAC (44.1 y 48 kHz) en ambos decks sin bloquear la UI.
- Archivo corrupto o demasiado largo: mensaje de error en live region, sin cierre de la app.
- Cargar una pista nueva en un deck que suena no produce clics en el otro deck.
- Resultado (2026-12-24, JDY-LX3 + SandFly): carga y reproducción de pistas reales en ambos
  decks; la primera carga tarda algo más; Load Lock y aviso de deck vacío anunciados.

### Hito 4b: Navegador de carpetas (petición de la persona usuaria) [x]
Tareas:
- [x] Elegir una o varias carpetas raíz con SAF (`ACTION_OPEN_DOCUMENT_TREE`) y guardar el
  permiso persistente.
- [x] Navegar carpetas como en Virtual DJ: al entrar en una carpeta se listan sus pistas al
  instante (sin pasos extra), con "Subir de carpeta" visible.
- [x] Una parada de foco por carpeta y por pista; anunciar número de pistas al entrar.
Criterios de aceptación:
- Con SandFly/TalkBack se entra en una carpeta, se oyen sus pistas y se carga una en un deck.
- Resultado (2026-12-24, JDY-LX3 + SandFly): selector, navegación, Subir/Atrás y carga funcionan.

### Hito 5: Reproducción y transporte [x]
Tareas:
- [x] `Deck::render`: Play/Pausa, posición, fin de pista.
- [x] Botón Cue (lógica CDJ descrita arriba) con rampas cortas (5 ms) para evitar clics.
- [x] Búsqueda fina/gruesa (`SeekBy`) y `SeekTo`.
- [x] Sondeo de posición cada 100 ms → `EngineEvent.PositionChanged`.
Criterios de aceptación:
- Play/Pausa responde en < 50 ms percibidos; sin clics al pausar, buscar ni soltar Cue.
- Fin de pista: el deck pasa a pausa y emite `TrackEnded`.
- Posición mostrada coincide con la audible (±100 ms).
- Notas: rampa de 5 ms (240 cuadros) en el `Deck` para Play, pausa y saltos (bajar, saltar,
  subir); la posición sondeada devuelve el destino de un salto pendiente; Play al final de la
  pista vuelve al punto cue (o al inicio).
- Resultado (2026-12-24, JDY-LX3 + SandFly): sin clics en Play/Pausa, saltos y Cue; fin de pista
  y rebobinado correctos.

### Hito 6: Mezclador, volumen, crossfader y buses Master/Cue [x]
Tareas:
- [x] `Mixer::process` con curva de potencia constante y `ParamSmoother`.
- [x] Volumen por deck, master volume, PFL por deck hacia Bus Cue.
- [x] `OutputRouter` (Fase 1: Master estéreo).
- [x] Tests nativos del `Mixer` (GoogleTest en host o test instrumentado): crossfader 0 → solo A;
  100 → solo B; 50 → ambos a −3 dB; PFL no depende del crossfader.
Criterios de aceptación:
- Mover crossfader de lado a lado con dos pistas sonando: sin saltos de volumen ni clics.
- El Bus Cue contiene solo los decks con PFL (verificado en test).
- Notas: `ParamSmoother` lineal de 20 ms sobre la ganancia final de cada envío (Master y Cue
  por deck); curva de volumen al cuadrado en todos los mandos de volumen; saturación suave
  (lineal hasta 0.9). Tests nativos en el PC: `tools/run_native_tests.sh` (14 casos de Mixer y
  Deck, g++ de MSYS2), sin GoogleTest.
- Resultado (2026-12-24, JDY-LX3 + SandFly): crossfader y volúmenes suaves, sin clics ni
  distorsión.

### Hito 7: Vista Normal accesible completa
Diseño acordado (2026-12-24, tras probar con SandFly): pocas paradas de foco.
Tareas:
- [x] Barra superior con "Modo Cabina" y pestañas Mezcla / Biblioteca.
- [x] Mezcla, por deck: encabezado con info, Play/Pausa, Cue (pulsar y mantener; con lector,
  doble toque = fijar cue), Volumen ajustable, Posición ajustable, Preescucha (siempre visible),
  "Más opciones" (preescuchar desde cue, volver al cue, búsqueda fina/gruesa, ajuste fino).
- [x] Mezclador: Crossfader ajustable como encabezado (gesto de 10 en 10 cayendo en 50) con
  acciones Centrar / Todo a A / Todo a B; "Más opciones" con Anunciar estado y botones.
- [x] Biblioteca: una parada por canción, diálogo Cargar en A / B / Cancelar, vuelve a Mezcla.
- [x] Probado con SandFly (JDY-LX3, Android 14): navegación, crossfader cae en 50, carga desde
  Biblioteca vuelve a Mezcla y anuncia el aviso.
- [x] Probado con Jieshuo (2026-12-25, JDY-LX3): tan manejable como con SandFly.
- [ ] Probar con TalkBack: flujo completo y teclas de volumen sobre un mando (criterios abajo).
- [x] Tests de UI en el PC (Robolectric, `AccessibilityScreensTest`): Mezcla y Biblioteca en claro
  y oscuro, fuente al 100 % y 200 %; reglas ATF (las de Accessibility Scanner), nombre y 48 dp en
  cada parada pulsable, y ninguna palabra partida. Capturas en `app/build/a11y/`.
- [x] Arreglado con fuente al 200 %: "Modo Cabina" y "Cue" se partían a mitad de palabra
  (barra superior en FlowRow; Play y Cue a mitad de ancho) e interruptor de Preescucha recortado.
- Nota: las teclas de volumen sobre un mando enfocado las gestiona el lector (TalkBack lo hace
  con controles que exponen `setProgress`, como los nuestros); no se interceptan en la app.
Criterios de aceptación (en dispositivo físico):
- Con **TalkBack**: cargar 2 pistas, reproducir ambas, mezclar de A a B con el crossfader y
  pausar, sin desactivar TalkBack y sin gestos de arrastre.
- Lo mismo con **Jieshuo** o **SandFly** (al menos uno de los dos).
- Teclas de volumen del teléfono sobre un control enfocado ajustan el valor (vía `setProgress`).
- Fuente del sistema al 200% y modo oscuro: nada se corta ni se solapa.
- Accessibility Scanner sin errores de etiqueta, contraste ni tamaño táctil.

### Hito 8: Feedback háptico y TTS interno [x]
Tareas:
- [x] `HapticFeedbackManager`: patrones Play, Pausa, Cue, centro del crossfader, tope, paso 10%,
  rechazo; ajuste para desactivar.
- [x] `VoiceFeedbackManager`: `QUEUE_FLUSH`, motor y voz en español, `SpeechOutput` intercambiable.
- [x] Frases de estado ("Deck A, reproduciendo, Nombre de la pista, quedan 1 minuto 20,
  volumen 80") construidas con recursos de texto.
- [x] Alerta "Deck A: quedan 30 segundos" (solo si el deck está sonando por Master).
Criterios de aceptación:
- Con los ojos cerrados se distinguen al tacto: Play, Pausa, centro y tope.
- El TTS nunca habla al mover volumen o crossfader paso a paso.
- En Vista Normal con lector activo, el TTS interno no se solapa con el lector salvo petición
  explícita.
- Notas: 9 patrones distintos (nuevos: Pista cargada y Alerta); en "Más opciones del mezclador":
  interruptores Vibración y Voz de la app (guardados) y "Probar siguiente vibración". Con lector
  en Vista Normal, "Anunciar estado" va a la live region (lo dice el lector, no el TTS). "Quedan
  30 s" solo si el deck se oye por el Master (`MixerState.isOnMaster`) y con el tiempo real.
  Tests: `FeedbackTest` (core-feedback) y nuevos casos del reducer.
- Resultado (2026-12-25, JDY-LX3): patrones distinguibles, anuncio por el lector, ajustes guardados.

### Hito 9: Modo Cabina básico
Tareas:
- [ ] `BoothGestureInterpreter` (Kotlin puro, con tests JVM) para todos los gestos de la skill.
- [ ] `BoothScreen`: 3 zonas, horizontal, pantalla encendida, restaurar orientación al salir.
- [ ] Salidas seguras: 3 dedos 2 s, triple toque con 2 dedos, botón grande "Salir" visible si
  `isTouchExplorationEnabled`.
- [ ] Aviso al entrar si el lector está activo ("Pausa tu lector para usar gestos directos;
  puedes salir con el botón Salir").
Criterios de aceptación:
- Tests del intérprete: toque vs mantener (umbral 300 ms), deslizar vertical da +/-1% cada
  N px, cruce del 50% en franja inferior, doble toque centra, 3 dedos 2 s sale.
- En dispositivo: con el lector pausado se mezcla una transición completa A→B solo con gestos.
- Con el lector **activo** se puede salir siempre (botón enfocable y doble toque).
- Volumen: vibración cada 10% y en topes; crossfader: vibración marcada en 50%.

### Hito 10: Robustez y cierre de Fase 1
Tareas:
- [ ] Servicio en primer plano (`mediaPlayback`) para que el audio siga con pantalla apagada o
  cortina de pantalla del lector.
- [ ] Manejo de foco de audio (llamada entrante → pausar o atenuar, configurable).
- [ ] Persistencia mínima de ajustes (háptica, TTS, sensibilidad de gestos) con DataStore.
- [ ] Prueba de sesión de 30 minutos en dispositivo de gama media.
Criterios de aceptación:
- 30 min mezclando sin underruns audibles ni cierres (revisar `getXRunCount`).
- Apagar pantalla con 2 decks sonando no corta el audio.
- Checklist de auditoría de la skill completo para todos los módulos.

---

## Matriz de pruebas en dispositivo (Fase 1)
- Dispositivo físico Android 10+ (gama media) y uno Android 14+.
- Lectores: TalkBack (obligatorio), Jieshuo, SandFly.
- Salidas: altavoz, audífonos con cable, Bluetooth (latencia alta: avisar), USB-C.
- Formatos: MP3 CBR/VBR, WAV 16/24 bit, FLAC 16/24 bit; 44.1 y 48 kHz.
