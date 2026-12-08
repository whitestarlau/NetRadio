#!/usr/bin/env bash
# Fetches the prebuilt sherpa-onnx Android SDK (Kotlin API + JNI + ONNX Runtime, 4 ABIs).
#
# It is a 50 MB binary, so it is not committed: run this once after cloning, and again when
# bumping the version in composeApp/build.gradle.kts.
set -euo pipefail

VERSION="${1:-2.0.3}"
DEST_DIR="$(cd "$(dirname "$0")/.." && pwd)/composeApp/libs"
DEST="${DEST_DIR}/sherpa-onnx-${VERSION}.aar"
URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v${VERSION}/sherpa-onnx-${VERSION}.aar"

mkdir -p "${DEST_DIR}"
if [[ -f "${DEST}" ]]; then
  echo "already present: ${DEST}"
  exit 0
fi

echo "downloading sherpa-onnx ${VERSION} (~50 MB) ..."
curl -fL --retry 3 --retry-delay 2 -o "${DEST}.part" "${URL}"
mv "${DEST}.part" "${DEST}"
ls -lh "${DEST}"
