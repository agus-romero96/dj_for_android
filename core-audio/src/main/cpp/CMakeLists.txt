cmake_minimum_required(VERSION 3.22.1)
project(dj_audio LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Oboe vía Prefab (dependencia com.google.oboe:oboe + buildFeatures.prefab = true).
find_package(oboe REQUIRED CONFIG)

add_library(dj_audio SHARED
        jni_bridge.cpp
        engine/AudioEngine.cpp
        engine/Deck.cpp
        engine/Mixer.cpp
        engine/AudioDecoder.cpp
        engine/Resampler.cpp
        # Fase 2: añadir aquí los archivos de dsp/ (time-stretch, EQ, filtro, BPM).
)

target_include_directories(dj_audio PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${CMAKE_CURRENT_SOURCE_DIR}/engine
        ${CMAKE_CURRENT_SOURCE_DIR}/dsp
)

target_compile_options(dj_audio PRIVATE
        -Wall -Wextra
        -fno-exceptions
        $<$<CONFIG:Debug>:-Werror>
        $<$<CONFIG:Release>:-O3>
)

# Decodificar y remuestrear es trabajo pesado offline: optimizado también en Debug,
# si no, cargar una pista tardaría varias veces más mientras desarrollamos.
set_source_files_properties(engine/AudioDecoder.cpp engine/Resampler.cpp
        PROPERTIES COMPILE_OPTIONS "-O2")

target_link_libraries(dj_audio
        oboe::oboe
        mediandk   # AMediaExtractor / AMediaCodec para MP3, WAV y FLAC
        android
        log
)
