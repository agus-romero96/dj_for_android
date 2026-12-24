# feature-hardware (reservado para Fase 4)

Módulo Android library que traducirá hardware a `DjAction` (nunca llama al motor directamente):

- `MidiInputManager`: Android MIDI API (`MidiManager`), detección de controladores USB/Bluetooth.
- `MidiMapping`: mapeos por controlador + MIDI learn accesible (guiado por voz).
- `KeyboardShortcuts`: atajos de teclado físico (Bluetooth/USB) vía `onKeyEvent`.

Para activarlo: crear `build.gradle.kts` (plugin android-library, depende de `:core-domain`) y
descomentar `include(":feature-hardware")` en `settings.gradle.kts`.
