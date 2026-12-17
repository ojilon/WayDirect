#!/usr/bin/env bash
# =============================================================================
# native/build-android.sh — Odin-based Android native build (Linux/macOS)
#
# Mirrors native/build-android.ps1 (Windows). Builds libwaydirect_engine.so for
# Android using Odin object generation + NDK clang for remaining C FFI sources.
#
# Usage (from repo root):
#   ./native/build-android.sh
#   ABI="arm64-v8a" ./native/build-android.sh
#
# Environment variables:
#   ABI               comma-separated ABIs (default: arm64-v8a)
#   MIN_API           Android API level (default: 29)
#   BUILD_DIR         intermediate output dir (default: native/build)
#   ODIN_BIN          path to odin executable (default: odin on PATH)
#   ODIN_ANDROID_NDK  Android NDK root (fallback: ANDROID_NDK_HOME/ANDROID_NDK_ROOT)
#   ANDROID_HOME      Android SDK root, used to auto-detect an NDK if unset
#
# Output per ABI:
#   native/build/<abi>/libwaydirect_engine.so
#   app/src/main/jniLibs/<abi>/libwaydirect_engine.so
# =============================================================================
set -euo pipefail

ABIS="${ABI:-arm64-v8a}"
MIN_API="${MIN_API:-29}"
BUILD_DIR="${BUILD_DIR:-native/build}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
NATIVE="$ROOT/native"

# --------------------------------------------------
# 1. Tools
# --------------------------------------------------

ODIN_BIN="${ODIN_BIN:-$(command -v odin || true)}"
if [[ -z "$ODIN_BIN" || ! -x "$ODIN_BIN" ]]; then
  echo "Odin compiler not found. Install Odin and add it to PATH (or set ODIN_BIN)." >&2
  exit 1
fi
ODIN_DIR="$(cd "$(dirname "$ODIN_BIN")" && pwd)"
ODIN_BIN="$ODIN_DIR/$(basename "$ODIN_BIN")"

NDK="${ODIN_ANDROID_NDK:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
if [[ -z "$NDK" ]]; then
  SDK="${ODIN_ANDROID_SDK:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}}"
  if [[ -n "$SDK" && -d "$SDK/ndk" ]]; then
    NDK="$(find "$SDK/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
  fi
fi
if [[ -z "$NDK" || ! -d "$NDK" ]]; then
  echo "Android NDK not found. Set ODIN_ANDROID_NDK or ANDROID_NDK_HOME." >&2
  exit 1
fi

case "$(uname -s)" in
  Linux*) HOST_TAG="linux-x86_64" ;;
  Darwin*) HOST_TAG="darwin-x86_64" ;;
  *)
    echo "Unsupported host OS: $(uname -s)" >&2
    exit 1
    ;;
esac

TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin"
CLANG="$TOOLCHAIN/clang"
CLANG_PP="$TOOLCHAIN/clang++"
SYSROOT="$NDK/toolchains/llvm/prebuilt/$HOST_TAG/sysroot"
if [[ ! -x "$CLANG" || ! -x "$CLANG_PP" ]]; then
  echo "Missing NDK compiler under: $TOOLCHAIN" >&2
  exit 1
fi

# Odin's -subtarget:android requires these environment variables.
export ODIN_ANDROID_NDK="$NDK"
if [[ -z "${ODIN_ANDROID_SDK:-}" ]]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [[ -n "$SDK" ]]; then
    export ODIN_ANDROID_SDK="$SDK"
  fi
fi

cd "$ROOT"

# --------------------------------------------------
# 2. Build each ABI
# --------------------------------------------------

ABI_LIST=()
IFS=',' read -r -a RAW_ABIS <<< "$ABIS"
for raw_abi in "${RAW_ABIS[@]}"; do
  abi="$(echo "$raw_abi" | tr -d '[:space:]')"
  if [[ -n "$abi" ]]; then
    ABI_LIST+=("$abi")
  fi
done
if [[ ${#ABI_LIST[@]} -eq 0 ]]; then
  echo "No ABIs specified." >&2
  exit 1
fi

C_SOURCES=(
  "storage/src/dir_walk_android.c"
  "storage/src/index_c.c"
  "storage/modules/search/src/collect_data.c"
  "documents/src/check_if_directory.c"
  "documents/src/doc_filter_helper.c"
  "transfer/src/transfer_shim.c"
  "file_system_bridge/src/android_fs.c"
)

INC_PATHS=(
  "-I$NATIVE/core/include"
  "-I$NATIVE/storage/include"
  "-I$NATIVE/documents/include"
  "-I$NATIVE/transfer/include"
  "-I$NATIVE/file_system_bridge/include"
)

for abi in "${ABI_LIST[@]}"; do
  case "$abi" in
    arm64-v8a)
      ODIN_TARGET="linux_arm64"
      CLANG_TARGET="aarch64-linux-android${MIN_API}"
      ;;
    armeabi-v7a)
      ODIN_TARGET="linux_arm32"
      CLANG_TARGET="arm-linux-androideabi${MIN_API}"
      ;;
    x86_64)
      ODIN_TARGET="linux_amd64"
      CLANG_TARGET="x86_64-linux-android${MIN_API}"
      ;;
    *)
      echo "Unsupported ABI: $abi" >&2
      exit 1
      ;;
  esac

  OBJ_DIR="$BUILD_DIR/obj_$abi"
  OUT_DIR="$BUILD_DIR/$abi"
  mkdir -p "$OBJ_DIR" "$OUT_DIR"
  OBJ_DIR="$(cd "$OBJ_DIR" && pwd)"
  OUT_DIR="$(cd "$OUT_DIR" && pwd)"
  OUTPUT="$OUT_DIR/libwaydirect_engine.so"

  rm -f "$OBJ_DIR"/*.o
  find "$OBJ_DIR" -name '*.o' -delete 2>/dev/null || true

  # ----------------------------------------------
  # 2a. Odin compilation
  # ----------------------------------------------

  echo ""
  echo "=== Building Odin for $abi ==="
  echo "[1/3] Building Odin..."

  (
    cd "$ODIN_DIR"
    "$ODIN_BIN" build "$NATIVE/jni" \
      -build-mode:obj \
      "-target:$ODIN_TARGET" \
      -subtarget:android \
      -reloc-mode:pic \
      -no-entry-point \
      "-out:$OBJ_DIR/waydirect_engine"
  )

  OBJECTS=()
  for obj in "$OBJ_DIR"/waydirect_engine*.o; do
    if [[ -f "$obj" ]]; then
      OBJECTS+=("$obj")
    fi
  done
  if [[ ${#OBJECTS[@]} -eq 0 ]]; then
    echo "Odin produced no object files for $abi." >&2
    exit 1
  fi

  # ----------------------------------------------
  # 2b. Remaining C FFI sources
  # ----------------------------------------------

  echo "[2/3] Building remaining C FFI..."

  C_FLAGS=(
    -target "$CLANG_TARGET"
    "--sysroot=$SYSROOT"
    -DANDROID
    -fPIC
    -O2
    -Wall
    -Wextra
    "-I$SYSROOT/usr/include"
  )
  C_FLAGS+=("${INC_PATHS[@]}")

  for source in "${C_SOURCES[@]}"; do
    input="$NATIVE/$source"
    if [[ ! -f "$input" ]]; then
      echo "  Skipping missing source: $source"
      continue
    fi
    rel_obj="${source%.c}.o"
    object="$OBJ_DIR/$rel_obj"
    mkdir -p "$(dirname "$object")"
    echo "  $source"
    "$CLANG" "${C_FLAGS[@]}" -c "$input" -o "$object"
    OBJECTS+=("$object")
  done

  # ----------------------------------------------
  # 2c. Link shared library
  # ----------------------------------------------

  echo "[3/3] Linking shared library for $abi..."
  "$CLANG_PP" -shared \
    -target "$CLANG_TARGET" \
    "--sysroot=$SYSROOT" \
    -o "$OUTPUT" \
    "${OBJECTS[@]}" \
    -static-libstdc++ \
    -llog \
    -landroid \
    -lEGL \
    -lGLESv2

  # ----------------------------------------------
  # 2d. Copy .so to Gradle jniLibs
  # ----------------------------------------------

  JNI_LIBS_DIR="$ROOT/app/src/main/jniLibs/$abi"
  mkdir -p "$JNI_LIBS_DIR"
  rm -f "$JNI_LIBS_DIR"/lib*engine.so
  cp "$OUTPUT" "$JNI_LIBS_DIR/libwaydirect_engine.so"
  echo "Copied .so to: $JNI_LIBS_DIR/libwaydirect_engine.so"
done

echo ""
echo "=================================="
echo "Build successful for all ABIs: $ABIS"
echo "=================================="
