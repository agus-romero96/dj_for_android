---
name: dj-accesible-android
description: Reglas de arquitectura, accesibilidad (TalkBack, Jieshuo, SandFly), audio en tiempo real (C++/Oboe), convenciones de Kotlin/Compose/C++ y criterios de auditoría de la app DJ Accesible para Android. Úsala SIEMPRE que se cree, modifique, revise o planifique cualquier código, recurso, módulo Gradle o documento de este repositorio (mezclador, decks, crossfader, Modo Cabina, Vista Normal, motor de audio, feedback háptico/TTS, MIDI).
---

# DJ Accesible para Android: reglas del proyecto

Aplicación nativa de Android para mezclar música (2 decks) diseñada para personas que usan
lector de pantalla. La accesibilidad es un requisito funcional, no una capa final.
Si una regla de este documento choca con una petición, avisa a la persona antes de romperla.

## 1. Arquitectura (no negociable)

```
app ──► core-domain   (Kotlin puro)
 │  ──► core-audio    (C++/Oboe + JNI) ──► core-domain
 │  ──► core-feedback (háptica + TTS)  ──► core-domain
 └─(Fase 4)► feature-hardware (MIDI / teclado) ──► core-domain
```

- **`core-domain`**: Kotlin/JVM puro. PROHIBIDO importar `android.*`, `androidx.*` o cualquier
  cosa del SDK. Solo `kotlin-stdlib` y `kotlinx-coroutines-core`. Todo se prueba con JUnit en PC.
  - `MixerState` es **inmutable** (`data class` con `val`). Se cambia solo vía `MixerReducer`.
  - Toda intención del usuario es un `DjAction` (sealed interface). Toda notificación del motor
    es un `EngineEvent`. Nada cambia el estado por otra vía.
  - El reducer es una **función pura**: `(MixerState, entrada) -> MixerTransition(estado, feedback)`.
    Sin E/S, sin reloj, sin aleatoriedad.
  - Los valores de control son **enteros en porcentaje** (`0..100`), nunca `Float` acumulados,
    para que el centro exacto (50) y los topes (0/100) sean deterministas y testeables.
  - Los eventos de feedback (`FeedbackCue`: centro del crossfader, topes, pasos de 10%, quedan
    30 s, acción rechazada) se **calculan en el dominio**, no en la UI.
- **`core-audio`**: motor en C++17 con Oboe (Prefab). Kotlin solo expone
  `AudioEngineController` (público) y `NativeAudioBridge` (`internal`, solo `external fun`).
  - **Dos buses desde el día 1**: Bus Master (público) y Bus Cue (audífonos/PFL). El `Mixer`
    siempre calcula ambos; el `OutputRouter` decide qué sale por cada canal físico
    (Fase 1: solo Master estéreo; Fase 3: Mono Split y USB multicanal).
  - `cpp/dsp/` queda reservado para Fase 2 (time-stretch, EQ, filtro, BPM). No poner DSP suelto
    en `engine/`.
- **`core-feedback`**: `HapticFeedbackManager` y `VoiceFeedbackManager`. Traducen `FeedbackCue`
  a vibración o voz. La voz pasa por la interfaz `SpeechOutput` para que en Fase 3 se pueda
  sintetizar a PCM e inyectar en el Bus Cue sin tocar a quien la usa.
- **`app`**: `MainActivity`, `DjViewModel`, `TrackRepository`, y **dos vistas hermanas**:
  `ui/normal/` (Vista Normal) y `ui/booth/` (Modo Cabina). Ambas consumen el **mismo**
  `StateFlow<MixerState>` y envían los **mismos** `DjAction`. Ninguna vista tiene lógica de mezcla
  propia; si una vista necesita una regla nueva, va al reducer.
- **`feature-hardware`** (Fase 4): MIDI/teclado traducen eventos de hardware a `DjAction`. Nunca
  llaman al motor directamente.
- Inyección de dependencias manual (`AppContainer` en `DjApplication`). No añadir Hilt/Koin sin
  pedirlo.

## 2. Reglas de accesibilidad (Diseño Híbrido)

### Principios
1. **Nunca obligar a desactivar el lector de pantalla.** Biblioteca, carga de pistas, mezcla
   básica, ajustes y salida del Modo Cabina deben funcionar con TalkBack, Jieshuo o SandFly activo.
2. **Solo semántica estándar de Android** (`AccessibilityNodeInfo` vía Compose `semantics`).
   Jieshuo y SandFly no leen APIs privadas de TalkBack: si funciona solo en TalkBack, está mal.
3. **Cada acción personalizada de accesibilidad tiene también un botón visible equivalente**,
   pero puede vivir dentro de "Más opciones" (desplegable). Algunos lectores exponen mal los
   menús de acciones; el botón es la red de seguridad. (Verificado: SandFly ejecuta bien el
   gesto de ajuste y el menú de acciones.)
4. **Sin sliders de arrastre como único control.** Volumen, crossfader y posición son UN nodo
   ajustable (`AdjustableControl` / `AccessibleStepControl`): `progressBarRangeInfo` +
   `setProgress` + `customActions`. El gesto de ajuste del lector (y las teclas de volumen) mueve
   **de 10 en 10 cayendo en múltiplos de 10** (`ControlSteps.snapToCoarse`: crossfader 45 → 50);
   ±1 va en acciones. Posición: gesto = ±10 s; ±1 s e "Ir al inicio" en acciones.
5. **Pocas paradas de foco.** Cada flick a la derecha cuesta. Pantalla Mezcla: ~7 paradas por
   deck (encabezado con info, Play, Cue, Volumen, Posición, Preescucha, Más opciones) y 2 en el
   mezclador (Crossfader como encabezado, Más opciones). Antes de añadir un control visible
   fuera de "Más opciones", justificar que se usa al mezclar en vivo. Preescucha siempre fuera.
6. **Navegación**: barra superior con "Modo Cabina" + pestañas `Mezcla` / `Biblioteca`.
   En Biblioteca cada canción es una parada; doble toque abre diálogo Cargar en A / B / Cancelar,
   y al cargar se vuelve a Mezcla. Atajo: acciones "Cargar en Deck A/B" sobre la canción.

### Checklist por componente Compose
- `contentDescription` o texto visible **en español**, corto, sin la palabra "botón" (el lector ya
  dice el rol). Ej.: "Play Deck A", no "Botón para reproducir el deck A".
- `role` correcto (`Role.Button`, `Role.Switch`, …) y `stateDescription` para estados
  ("Reproduciendo", "En pausa", "Preescucha activada").
- Valores: `stateDescription = "Volumen 80 por ciento"`; nunca solo un número suelto.
- Agrupar con `Modifier.semantics(mergeDescendants = true)` los bloques que se leen juntos
  (cabecera de deck: título + artista + tiempo restante).
- `heading()` en el título de cada sección (Deck A, Deck B, Mezclador, Biblioteca) para navegar
  por encabezados.
- Cambios asíncronos importantes (pista cargada, error) en un nodo con
  `liveRegion = LiveRegionMode.Polite`. **No usar `announceForAccessibility`** (obsoleto en API 36).
  La posición de reproducción **no** va en live region (hablaría cada segundo).
- **La live region nunca dentro de un `LazyColumn`**: si sale de pantalla deja de existir y no se
  anuncia (fallo real visto con SandFly). Además, para re-anunciar un aviso repetido, vaciar el
  texto y volver a ponerlo (`DjViewModel.showAlert`).
- Objetivo táctil mínimo 48×48 dp; contraste AA (4.5:1); funcionar con fuente al 200%.
- Orden de foco lógico: Deck A → Mezclador → Deck B → Biblioteca. Usar `traversalIndex` solo si
  el orden visual no basta.
- Nada de información solo por color ni por posición.
- Tiempos para lectores en formato hablado ("3 minutos 25 segundos"), nunca "3:25".

### Feedback
- **Háptica** (`HapticFeedbackManager`): patrones distintos y reconocibles para Play, Pausa,
  Cue, centro exacto del crossfader, topes (0/100) y pasos de 10%. Respetar el ajuste del usuario
  para desactivarla.
- **TTS interno** (`VoiceFeedbackManager`): siempre `QUEUE_FLUSH`; habla **solo bajo demanda**
  (gesto/botón "anunciar estado") o en **alertas críticas** (quedan 30 s, error de carga, salida
  de audio perdida). Jamás anunciar micro-movimientos (cada paso de volumen o crossfader).
- En Vista Normal, con lector activo, preferir que hable el lector (semántica/live region) y
  usar el TTS interno solo cuando el usuario lo pide explícitamente.

### Modo Cabina (`ui/booth/`)
- Opcional, horizontal, pantalla siempre encendida (`keepScreenOn`), restaurar orientación al salir.
- Zonas: superior izquierda = Deck A, superior derecha = Deck B, franja inferior 25% = Crossfader.
- Gestos de deck: toque = Play/Pausa; mantener = Cue temporal; deslizar vertical = volumen
  relativo (vibración cada 10% y en topes); deslizar horizontal = búsqueda/nudge;
  doble toque con 2 dedos = anunciar estado por TTS.
- Gestos de crossfader: deslizar horizontal = crossfader relativo (vibración marcada al cruzar 50%);
  doble toque = centrar.
- **Salida segura obligatoria**: mantener 3 dedos 2 s, o triple toque con 2 dedos, **y** botón
  grande "Salir del Modo Cabina" visible y enfocable cuando `isTouchExplorationEnabled` es true.
  Esa salida nunca se puede desactivar.
- La interpretación de gestos vive en una clase Kotlin sin Compose (`BoothGestureInterpreter`)
  que recibe eventos simples (puntero, x, y, tiempo) y emite `DjAction`: testeable en JVM.

## 3. Audio en tiempo real (C++ / Oboe)

### Reglas del callback de audio (`onAudioReady`), sin excepciones
- **Prohibido**: `new`/`malloc`/`std::vector::push_back`/`resize`, `std::mutex`/`lock`,
  E/S de archivos, `__android_log_print`, llamadas JNI, `std::string`, excepciones, esperar algo.
- Permitido: leer `std::atomic` (`memory_order_relaxed`/`acquire`), cola SPSC lock-free
  preasignada, aritmética sobre buffers ya reservados.
- Los parámetros (ganancia, crossfader) se suavizan (`ParamSmoother`, rampa por bloque) para
  evitar clics ("zipper noise").
- Cambiar el buffer PCM de un deck: el hilo de control publica un puntero atómico; el hilo de
  audio lo adopta al inicio del bloque; el buffer viejo se libera **fuera** del hilo de audio.
- Formato interno: `float` estéreo intercalado a la frecuencia del stream. Decodificar y remuestrear
  **fuera** del hilo de audio (`AudioDecoder` con `AMediaExtractor`/`AMediaCodec`).

### Oboe
- `AudioStreamBuilder`: `PerformanceMode::LowLatency`, `SharingMode::Exclusive` (cae a Shared si no
  hay), `Format::Float`, `ChannelCount::Stereo`, `Usage::Media`, `ContentType::Music`.
  Usar callbacks (`setDataCallback`, `setErrorCallback`), no escrituras bloqueantes.
- Ajustar `setBufferSizeInFrames` a 2× `getFramesPerBurst()` y subir si hay underruns
  (`getXRunCount`).
- Recuperación: en `onErrorAfterClose` (p. ej. se desconectan audífonos USB) reabrir el stream en
  un hilo aparte y emitir `EngineEvent` para avisar al usuario.
- **Los lectores de pantalla pueden forzar la ruta de audio.** Visto en dispositivo: SandFly llama a
  `setCommunicationDevice(altavoz)` con audífonos de jack; el sistema mueve la salida principal al
  altavoz y AAudio lo trata como desconexión (bucle de reaperturas cada ~100 ms). Por eso el motor
  tiene niveles de respaldo (AAudio exclusivo → compartido → modo normal → OpenSL ES, que sigue la
  ruta sin desconectarse) y un freno anti-bucle. Nunca quitar esos respaldos; en Fase 3 (Cue por
  audífonos) tener en cuenta que el lector puede quedarse con la ruta.
- Oboe se integra **solo vía Prefab** (`com.google.oboe:oboe`, `buildFeatures.prefab = true`,
  `find_package(oboe REQUIRED CONFIG)`, `-DANDROID_STL=c++_shared`).

### Crossfader y buses
- Curva de potencia constante: `gA = cos(x·π/2)`, `gB = sin(x·π/2)` con `x ∈ [0,1]`; en 50% ambos
  ≈ 0.707. La curva vive en `Mixer`, el dominio solo maneja porcentajes.
- Bus Master = Σ(deck · volumen · crossfader) · masterVolume, con limitador suave (Fase 1: clamp).
- Bus Cue = Σ(deck · volumen si PFL activo) · cueVolume (independiente del crossfader).

## 4. Convenciones de código

### Kotlin
- Paquete raíz `com.djaccesible`; módulos `com.djaccesible.{app,core.domain,core.audio,core.feedback}`.
- Kotlin 2.x, JVM 17, `explicitApi()` no obligatorio, pero `internal` por defecto para lo que no
  cruza módulos.
- Estado UI: `StateFlow` + `collectAsStateWithLifecycle()`. Sin `LiveData`.
- Nada de lógica en `@Composable`: solo leen estado y llaman `onAction(DjAction)`.
- Textos de UI en `res/values/strings.xml` (español por defecto). Nunca strings hardcodeados en UI.
- Corrutinas: E/S en `Dispatchers.IO`; nunca bloquear el hilo principal cargando pistas.

### C++
- C++17, `namespace dj`, clases `PascalCase`, métodos `camelCase`, miembros `mNombre`,
  constantes `kNombre`. Un `.h` + `.cpp` por clase en `engine/`.
- Sin excepciones en código del motor; errores por `bool`/`enum class` + mensaje fuera del callback.
- JNI: solo en `jni_bridge.cpp`. El handle del motor viaja como `jlong`. Validar índices de deck
  (0 = A, 1 = B) en el puente antes de tocar el motor.
- Compilar con `-Wall -Wextra -Werror` en debug.

### Gradle
- Todas las versiones en `gradle/libs.versions.toml`. Nada de versiones en los `build.gradle.kts`.
- `core-domain` usa `kotlin("jvm")`, nunca el plugin Android.

## 5. Criterios de auditoría (revisa esto antes de dar algo por terminado)

1. **Dominio puro**: `core-domain` no importa nada de Android; `./gradlew :core-domain:test` pasa.
2. **Una sola fuente de verdad**: ninguna vista modifica estado sin `DjAction`; Vista Normal y
   Modo Cabina producen las mismas acciones para la misma intención.
3. **Hilo de audio limpio**: ni asignaciones, ni locks, ni logs, ni JNI en `onAudioReady` y lo que
   llama. Revisar cada función nueva alcanzable desde el callback.
4. **Dos buses**: cualquier cambio de mezcla mantiene Master y Cue calculados.
5. **Accesibilidad**: cada control nuevo tiene etiqueta en español, rol, estado, botón visible para
   cada acción personalizada, y se probó (o se dejó anotado que falta probar) con TalkBack **y**
   Jieshuo o SandFly en dispositivo físico.
6. **Feedback sobrio**: ningún cambio hace hablar al TTS por micro-movimientos; los patrones
   hápticos nuevos son distinguibles de los existentes.
7. **Salida segura del Modo Cabina** intacta (gesto + botón visible).
8. **Tests**: lógica nueva del reducer o del intérprete de gestos con test JUnit.
9. **Plan al día**: marcar en `plans.md` el hito o criterio completado.

## 6. Flujo de trabajo
- Leer `plans.md` al empezar; trabajar un hito a la vez y cumplir sus criterios de aceptación.
- Explicar en español y en texto plano (la persona usa lector de pantalla): sin tablas largas
  ni arte ASCII en respuestas; listas cortas.
- Antes de implementar algo pesado en C++, resumir el diseño y esperar visto bueno.
- Tests instrumentados en el teléfono de pruebas: el fabricante congela procesos sin pantalla
  visible; todo test debe mantener `HoldForegroundActivity` abierta (`ActivityScenarioRule`).
  Los audios de prueba se generan con `tools/generate_test_audio.py`.
