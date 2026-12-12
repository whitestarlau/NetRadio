#!/usr/bin/env bash
# Fetches the prebuilt sherpa-onnx desktop SDK used by live subtitles.
#
# Two artifacts are needed:
#   sherpa-onnx-jvm-<version>.jar                     API (200 KB, platform independent)
#   sherpa-onnx-native-lib-<os>-<arch>-<version>.jar  JNI + ONNX Runtime (~10 MB, one per host)
#
# Only the bundle for the machine doing the build is downloaded; a Linux CI machine, for
# example, cannot produce a macOS installer with this route. Run this once after cloning and
# again when bumping the version in composeApp/build.gradle.kts.
set -euo pipefail

VERSION="${1:-2.0.3}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST_DIR="${ROOT}/composeApp/libs"
BASE_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v${VERSION}"

os_name="$(uname -s)"
cpu="$(uname -m)"
case "${os_name}" in
  Darwin) os=osx ;;
  Linux) os=linux ;;
  MINGW*|MSYS*|CYGWIN*) os=win ;;
  *)
    echo "unsupported host OS: ${os_name}" >&2
    exit 1
    ;;
esac
case "${cpu}" in
  arm64|aarch64) arch=aarch64 ;;
  x86_64|amd64) arch=x64 ;;
  *)
    echo "unsupported host CPU: ${cpu}" >&2
    exit 1
    ;;
esac
# Windows has no 32-bit/ARM niche here; the release only publishes x64 and arm64.
if [[ "${os}" == "win" && "${arch}" == "aarch64" ]]; then arch=arm64; fi

PLATFORM="${os}-${arch}"
JVM_JAR="sherpa-onnx-jvm-${VERSION}.jar"
NATIVE_JAR="sherpa-onnx-native-lib-${PLATFORM}-${VERSION}.jar"

mkdir -p "${DEST_DIR}"
for jar in "${JVM_JAR}" "${NATIVE_JAR}"; do
  dest="${DEST_DIR}/${jar}"
  if [[ -f "${dest}" ]]; then
    echo "already present: ${dest}"
    continue
  fi
  echo "downloading ${jar} ..."
  curl -fL --retry 3 --retry-delay 2 -o "${dest}.part" "${BASE_URL}/${jar}"
  mv "${dest}.part" "${dest}"
  ls -lh "${dest}"
done
