#!/usr/bin/env bash
# Tests nativos en el PC (Mixer, Deck, ParamSmoother) con el g++ de MSYS2 (o el del PATH).
# Uso: tools/run_native_tests.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CXX="${CXX:-}"
if [ -z "$CXX" ]; then
    if command -v g++ >/dev/null 2>&1; then CXX=g++
    elif [ -x /c/msys64/mingw64/bin/g++.exe ]; then CXX=/c/msys64/mingw64/bin/g++.exe; export PATH="/c/msys64/mingw64/bin:$PATH"
    else echo "No hay g++: instala MSYS2 (mingw-w64-x86_64-gcc) o define CXX" >&2; exit 2; fi
fi
SRC="$ROOT/core-audio/src/main/cpp"
TESTS="$ROOT/core-audio/src/test/cpp"
OUT="$ROOT/core-audio/build/native-host-tests"
mkdir -p "$OUT"
"$CXX" -std=c++17 -O2 -Wall -Wextra -Werror -I"$SRC" -I"$TESTS" \
    "$TESTS"/*.cpp "$SRC/engine/Mixer.cpp" "$SRC/engine/Deck.cpp" \
    -o "$OUT/native_tests.exe"
"$OUT/native_tests.exe"
