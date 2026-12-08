#!/usr/bin/env bash
# Fetches the ASR model archive that the `bundled` flavour ships inside the APK.
#
# The `online` flavour does not need it: it downloads the same archive on first use.
# The file is 128 MB and is not committed.
set -euo pipefail

NAME="sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST_DIR="${ROOT}/composeApp/models-asset/asr"
DEST="${DEST_DIR}/${NAME}"
URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/${NAME}"

mkdir -p "${DEST_DIR}"
if [[ -f "${DEST}" ]]; then
  echo "already present: ${DEST}"
  exit 0
fi

echo "downloading model archive (~128 MB) ..."
curl -fL --retry 3 --retry-delay 2 -o "${DEST}.part" "${URL}"
mv "${DEST}.part" "${DEST}"
ls -lh "${DEST}"
