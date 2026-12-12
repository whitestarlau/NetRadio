#!/usr/bin/env bash
# Starts the NetRadio desktop app from source.
#
# Usage:
#   ./scripts/run-desktop.sh              # JDK 17 + desktop ASR SDK check, then Gradle run
#   ./scripts/run-desktop.sh --offline    # extra arguments are passed to Gradle
#
# The script is intentionally self-contained: this machine defaults to Java 11, while the
# project compiles with Java 17 and the desktop subtitles need the prebuilt sherpa-onnx JARs.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "${ROOT}"

java_major() {
    "$1" -version 2>&1 | awk -F'"' '/version/ { split($2, version, "."); print version[1]; exit }'
}

find_java17() {
    local candidates=()
    if [[ -n "${JAVA_HOME:-}" ]]; then
        candidates+=("${JAVA_HOME}")
    fi
    # Project-local toolchain used by this checkout.
    candidates+=(
        "${ROOT}/.toolchain/jdk17/Contents/Home"
        "${ROOT}/.toolchain/jdk17"
    )
    # macOS: ask the system for any installed JDK 17.
    if [[ -x /usr/libexec/java_home ]]; then
        local system_home
        system_home="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
        if [[ -n "${system_home}" ]]; then
            candidates+=("${system_home}")
        fi
    fi
    # Last resort: a `java` on PATH that is actually 17.
    local path_java
    path_java="$(command -v java || true)"
    if [[ -n "${path_java}" && "$(java_major "${path_java}")" == "17" ]]; then
        candidates+=("$(cd "$(dirname "${path_java}")/.." && pwd)")
    fi

    local candidate
    for candidate in "${candidates[@]}"; do
        [[ -x "${candidate}/bin/java" ]] || continue
        if [[ "$(java_major "${candidate}/bin/java")" == "17" ]]; then
            echo "${candidate}"
            return 0
        fi
    done
    return 1
}

if ! JAVA_HOME="$(find_java17)"; then
    echo "找不到 JDK 17。" >&2
    echo "请安装 JDK 17 后重试，或显式指定：" >&2
    echo "  JAVA_HOME=/path/to/jdk-17 ./scripts/run-desktop.sh" >&2
    exit 1
fi
export JAVA_HOME
echo "==> JDK: ${JAVA_HOME}"

# Reuse the checkout's Gradle cache when present, otherwise let Gradle use ~/.gradle.
if [[ -z "${GRADLE_USER_HOME:-}" && -d "${ROOT}/.toolchain/gradle-home" ]]; then
    GRADLE_USER_HOME="${ROOT}/.toolchain/gradle-home"
    export GRADLE_USER_HOME
fi

# Skiko (Compose's renderer) otherwise unpacks into ~/.skiko. A read-only/sandboxed home would
# kill the app before its window appears, so keep the cache inside the checkout.
SKIKO_DATA_DIR="${ROOT}/.toolchain/tmp/skiko"
mkdir -p "${SKIKO_DATA_DIR}"

# Idempotent: prints "already present" and needs no network when the JARs are there.
echo "==> 检查桌面字幕 SDK"
"${ROOT}/scripts/fetch-sherpa-onnx-desktop.sh"

echo "==> 启动 NetRadio 桌面版"
exec "${ROOT}/gradlew" :composeApp:run -Pnetradio.skikoDataPath="${SKIKO_DATA_DIR}" "$@"
