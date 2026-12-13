#!/usr/bin/env bash
# Builds the NetRadio Android APKs in one shot: pick JDK 17, check the prebuilt native SDKs
# and (for `bundled`) the model archive, run Gradle, then verify signatures and copy the
# APKs into dist/ with the release naming used by this repo.
#
# Usage:
#   ./scripts/build-apk.sh                          # release, online + bundled, 3 ABIs -> 6 APKs
#   ./scripts/build-apk.sh online                   # one flavour only
#   ./scripts/build-apk.sh bundled --abi arm64-v8a  # one flavour, one ABI
#   ./scripts/build-apk.sh --debug --install        # debug build, then adb install -r
#   ./scripts/build-apk.sh --clean --fetch          # clean build, fetch missing SDKs first
#
# Options:
#   --flavor <online|bundled|both>   同位置参数，默认 both
#   --abi <a,b,c>                    只收集这些 ABI（arm64-v8a / armeabi-v7a / x86_64）
#   --debug | --release              构建类型，默认 release
#   --install                        构建后 adb install -r 每个产物
#   --clean                          先跑 :composeApp:clean
#   --fetch                          缺 sherpa-onnx AAR / 模型包时自动下载
#   --offline                        给 Gradle 加 --offline
#   --no-dist                        不复制到 dist/
#   --no-verify                      跳过 apksigner / aapt 校验
#   --dist-dir <dir>                 复制目标，默认 dist/
#   -- <gradle args...>              追加给 Gradle 的参数
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "${ROOT}"

ALL_ABIS=(arm64-v8a armeabi-v7a x86_64)
FLAVOR_LIST="both"
ABI_ARG=""
BUILD_TYPE="release"
DO_INSTALL=0
DO_CLEAN=0
DO_DIST=1
DO_VERIFY=1
DO_FETCH=0
OFFLINE=0
DIST_DIR="${ROOT}/dist"
GRADLE_EXTRA=()

info() { echo "==> $*"; }
warn() { echo "警告: $*" >&2; }
die() {
    echo "错误: $*" >&2
    exit 1
}

usage() {
    cat <<'EOF'
用法: ./scripts/build-apk.sh [flavor|both] [选项] [-- gradle 参数...]

  flavor: online | bundled | both（默认 both）

选项:
  --flavor <online|bundled|both>   等价于位置参数
  --abi <a,b,c>                    只收集这些 ABI（arm64-v8a / armeabi-v7a / x86_64）
  --debug | --release              构建类型，默认 release
  --install                        构建后 adb install -r 每个产物
  --clean                          先跑 :composeApp:clean
  --fetch                          缺 sherpa-onnx AAR / 模型包时自动下载
  --offline                        给 Gradle 加 --offline
  --no-dist                        不复制到 dist/
  --no-verify                      跳过 apksigner / aapt 校验
  --dist-dir <dir>                 复制目标，默认 dist/
  -h, --help                       显示本帮助
EOF
}

# ---------------------------------------------------------------- arguments
while [[ $# -gt 0 ]]; do
    case "$1" in
        -h|--help)
            usage
            exit 0
            ;;
        --flavor)
            [[ $# -ge 2 ]] || die "--flavor 需要一个值"
            FLAVOR_LIST="$2"
            shift 2
            ;;
        --abi)
            [[ $# -ge 2 ]] || die "--abi 需要一个值，例如 arm64-v8a"
            ABI_ARG="$2"
            shift 2
            ;;
        --debug|--release)
            BUILD_TYPE="${1#--}"
            shift
            ;;
        --install) DO_INSTALL=1; shift ;;
        --clean) DO_CLEAN=1; shift ;;
        --fetch) DO_FETCH=1; shift ;;
        --offline) OFFLINE=1; shift ;;
        --no-dist) DO_DIST=0; shift ;;
        --no-verify) DO_VERIFY=0; shift ;;
        --dist-dir)
            [[ $# -ge 2 ]] || die "--dist-dir 需要一个目录"
            DIST_DIR="$2"
            shift 2
            ;;
        --)
            shift
            GRADLE_EXTRA=("$@")
            break
            ;;
        -*)
            die "未知选项: $1（用 --help 看用法）"
            ;;
        *)
            FLAVOR_LIST="$1"
            shift
            ;;
    esac
done

case "${FLAVOR_LIST}" in
    both|all) FLAVORS=(online bundled) ;;
    online) FLAVORS=(online) ;;
    bundled) FLAVORS=(bundled) ;;
    *) die "flavor 只能是 online / bundled / both，收到: ${FLAVOR_LIST}" ;;
esac

if [[ -n "${ABI_ARG}" ]]; then
    IFS=',' read -r -a ABIS <<< "${ABI_ARG}"
else
    ABIS=("${ALL_ABIS[@]}")
fi
for abi in "${ABIS[@]}"; do
    case "${abi}" in
        arm64-v8a|armeabi-v7a|x86_64) ;;
        *) die "不支持的 ABI: ${abi}（可选 arm64-v8a / armeabi-v7a / x86_64）" ;;
    esac
done

# ---------------------------------------------------------------- toolchain
java_major() {
    "$1" -version 2>&1 | awk -F'"' '/version/ { split($2, v, "."); print v[1]; exit }'
}

find_java17() {
    local candidates=()
    if [[ -n "${JAVA_HOME:-}" ]]; then
        candidates+=("${JAVA_HOME}")
    fi
    candidates+=(
        "${ROOT}/.toolchain/jdk17/Contents/Home"
        "${ROOT}/.toolchain/jdk17"
    )
    if [[ -x /usr/libexec/java_home ]]; then
        local system_home
        system_home="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
        if [[ -n "${system_home}" ]]; then
            candidates+=("${system_home}")
        fi
    fi
    local path_java
    path_java="$(command -v java || true)"
    if [[ -n "${path_java}" ]] && [[ "$(java_major "${path_java}")" == "17" ]]; then
        candidates+=("$(cd "$(dirname "${path_java}")/.." && pwd)")
    fi

    local candidate
    for candidate in "${candidates[@]}"; do
        if [[ -n "${candidate}" ]] && [[ -x "${candidate}/bin/java" ]] \
            && [[ "$(java_major "${candidate}/bin/java")" == "17" ]]; then
            echo "${candidate}"
            return 0
        fi
    done
    return 1
}

if ! JAVA_HOME="$(find_java17)"; then
    die "找不到 JDK 17。安装后重试，或显式指定：JAVA_HOME=/path/to/jdk-17 $0"
fi
export JAVA_HOME
info "JDK: ${JAVA_HOME}"

# Reuse the checkout's Gradle cache when present, otherwise let Gradle use ~/.gradle.
if [[ -z "${GRADLE_USER_HOME:-}" ]] && [[ -d "${ROOT}/.toolchain/gradle-home" ]]; then
    GRADLE_USER_HOME="${ROOT}/.toolchain/gradle-home"
    export GRADLE_USER_HOME
fi

SDK_DIR=""
if [[ -f "${ROOT}/local.properties" ]]; then
    SDK_DIR="$(sed -n 's/^sdk\.dir=//p' "${ROOT}/local.properties" | head -1)"
fi
if [[ -z "${SDK_DIR}" ]]; then
    SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
fi

BUILD_TOOLS_DIR=""
if [[ -n "${SDK_DIR}" ]] && [[ -d "${SDK_DIR}/build-tools" ]]; then
    BUILD_TOOLS_DIR="${SDK_DIR}/build-tools/$(ls -1 "${SDK_DIR}/build-tools" | sort -V | tail -1)"
fi
APKSIGNER="${BUILD_TOOLS_DIR}/apksigner"
AAPT="${BUILD_TOOLS_DIR}/aapt"

# ---------------------------------------------------------------- prerequisites
AAR_PRESENT=0
if compgen -G "${ROOT}/composeApp/libs/sherpa-onnx-*.aar" > /dev/null; then
    AAR_PRESENT=1
fi
if [[ "${AAR_PRESENT}" == 0 ]]; then
    if [[ "${DO_FETCH}" == 1 ]]; then
        "${ROOT}/scripts/fetch-sherpa-onnx.sh"
    else
        die "缺少 composeApp/libs/sherpa-onnx-*.aar，先跑 ./scripts/fetch-sherpa-onnx.sh（或加 --fetch）"
    fi
fi

NEED_MODEL=0
for flavor in "${FLAVORS[@]}"; do
    if [[ "${flavor}" == "bundled" ]]; then
        NEED_MODEL=1
    fi
done
if [[ "${NEED_MODEL}" == 1 ]]; then
    if ! compgen -G "${ROOT}/composeApp/models-asset/asr/*.tar.bz2" > /dev/null; then
        if [[ "${DO_FETCH}" == 1 ]]; then
            "${ROOT}/scripts/fetch-model.sh"
        else
            die "bundled flavour 需要 composeApp/models-asset/asr/*.tar.bz2，先跑 ./scripts/fetch-model.sh（或加 --fetch）"
        fi
    fi
fi

if [[ "${BUILD_TYPE}" == "release" ]] && [[ ! -f "${ROOT}/keystore.properties" ]]; then
    warn "没有 keystore.properties：release 包不会挂签名，无法覆盖安装已发布的版本"
fi

# ---------------------------------------------------------------- gradle
TASKS=()
if [[ "${DO_CLEAN}" == 1 ]]; then
    TASKS+=(":composeApp:clean")
fi
for flavor in "${FLAVORS[@]}"; do
    case "${flavor}:${BUILD_TYPE}" in
        online:release) TASKS+=(":composeApp:assembleOnlineRelease") ;;
        online:debug) TASKS+=(":composeApp:assembleOnlineDebug") ;;
        bundled:release) TASKS+=(":composeApp:assembleBundledRelease") ;;
        bundled:debug) TASKS+=(":composeApp:assembleBundledDebug") ;;
    esac
done

GRADLE_ARGS=(--console=plain)
if [[ "${OFFLINE}" == 1 ]]; then
    GRADLE_ARGS+=(--offline)
fi

# Hint AGP to package only the requested ABIs (older AGP ignores it; the file selection
# below is still authoritative).
if [[ -n "${ABI_ARG}" ]]; then
    ABI_JOINED="$(printf '%s,' "${ABIS[@]}")"
    GRADLE_ARGS+=("-Pandroid.injected.build.abi=${ABI_JOINED%,}")
fi

info "任务: ${TASKS[*]}"
info "Gradle: ${GRADLE_ARGS[*]} ${GRADLE_EXTRA[*]:-}"

if [[ ${#GRADLE_EXTRA[@]} -gt 0 ]]; then
    "${ROOT}/gradlew" "${GRADLE_ARGS[@]}" "${GRADLE_EXTRA[@]}" "${TASKS[@]}"
else
    "${ROOT}/gradlew" "${GRADLE_ARGS[@]}" "${TASKS[@]}"
fi

# ---------------------------------------------------------------- collect
APK_ROOT="${ROOT}/composeApp/build/outputs/apk"
PRODUCED=()

for flavor in "${FLAVORS[@]}"; do
    dir="${APK_ROOT}/${flavor}/${BUILD_TYPE}"
    if [[ ! -d "${dir}" ]]; then
        warn "${flavor}/${BUILD_TYPE}: 没有输出目录 ${dir}"
        continue
    fi
    for abi in "${ABIS[@]}"; do
        apk="${dir}/composeApp-${flavor}-${abi}-${BUILD_TYPE}.apk"
        if [[ ! -f "${apk}" ]]; then
            apk=""
            for cand in "${dir}"/composeApp-*"${abi}"*"${BUILD_TYPE}".apk; do
                if [[ -f "${cand}" ]]; then
                    apk="${cand}"
                fi
            done
        fi
        if [[ -z "${apk}" ]]; then
            warn "${flavor}/${abi}: 没有产出 APK"
            continue
        fi
        PRODUCED+=("${apk}")
    done
done

if [[ ${#PRODUCED[@]} -eq 0 ]]; then
    die "没有找到任何 APK，检查上面的 Gradle 输出"
fi

human_size() {
    awk -v b="$(wc -c < "$1" | tr -d ' ')" 'BEGIN {
        split("B KB MB GB", unit, " ")
        i = 1
        while (b >= 1024 && i < 4) { b /= 1024; i++ }
        if (i == 1) printf "%d %s", b, unit[i]
        else printf "%.1f %s", b, unit[i]
    }'
}

# ---------------------------------------------------------------- verify + copy
VERSION="$(sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' \
    "${ROOT}/composeApp/build.gradle.kts" | head -1)"
if [[ -z "${VERSION}" ]]; then
    VERSION="0.0.0"
fi

if [[ "${DO_DIST}" == 1 ]]; then
    mkdir -p "${DIST_DIR}"
fi
COPIED=()

printf '\n%-8s %-12s %9s  %-8s %s\n' "FLAVOR" "ABI" "SIZE" "SIGNED" "APK"
printf '%-8s %-12s %9s  %-8s %s\n' "------" "---" "----" "------" "---"

for apk in "${PRODUCED[@]}"; do
    name="$(basename "${apk}")"
    flavor="${name#composeApp-}"
    flavor="${flavor%%-*}"
    rest="${name#composeApp-${flavor}-}"
    abi="${rest%-${BUILD_TYPE}.apk}"

    signed="跳过"
    signer=""
    if [[ "${DO_VERIFY}" == 1 ]]; then
        if [[ -x "${APKSIGNER}" ]]; then
            if out="$("${APKSIGNER}" verify --print-certs "${apk}" 2>&1)"; then
                signed="是"
                signer="$(echo "${out}" | sed -n 's/^Signer #1 certificate DN: //p' | head -1)"
            else
                signed="否"
            fi
        else
            warn "找不到 apksigner（${APKSIGNER}），跳过校验"
        fi
    fi

    printf '%-8s %-12s %9s  %-8s %s\n' \
        "${flavor}" "${abi}" "$(human_size "${apk}")" "${signed}" "${apk#"${ROOT}/"}"

    if [[ "${DO_VERIFY}" == 1 ]] && [[ -x "${AAPT}" ]] && [[ "${signed}" == "是" ]]; then
        badging="$("${AAPT}" dump badging "${apk}" 2>/dev/null | head -1)"
        badging="${badging%%platformBuildVersionName*}"
        if [[ -n "${badging}" ]]; then
            echo "    ${badging}"
        fi
        if [[ -n "${signer}" ]]; then
            echo "    签名: ${signer}"
        fi
    fi

    if [[ "${DO_DIST}" == 1 ]]; then
        case "${flavor}" in
            online) dist_name="NetRadio-${VERSION}-${abi}.apk" ;;
            *) dist_name="NetRadio-${VERSION}-${flavor}-${abi}.apk" ;;
        esac
        if [[ "${BUILD_TYPE}" == "debug" ]]; then
            dist_name="NetRadio-${VERSION}-${flavor}-${abi}-debug.apk"
        fi
        cp -f "${apk}" "${DIST_DIR}/${dist_name}"
        COPIED+=("${DIST_DIR}/${dist_name}")
        echo "    → ${DIST_DIR#"${ROOT}/"}/${dist_name}"
    fi
done

if [[ "${DO_DIST}" == 1 ]] && [[ ${#COPIED[@]} -gt 0 ]]; then
    sums="${DIST_DIR}/SHA256SUMS-${VERSION}.txt"
    : > "${sums}"
    for f in "${COPIED[@]}"; do
        if command -v shasum > /dev/null; then
            shasum -a 256 "${f}" >> "${sums}"
        else
            sha256sum "${f}" >> "${sums}"
        fi
    done
    info "校验和: ${sums#"${ROOT}/"}"
fi

if [[ "${DO_INSTALL}" == 1 ]]; then
    command -v adb > /dev/null || die "找不到 adb，无法 --install"
    INSTALL_LIST=("${PRODUCED[@]}")
    if [[ ${#COPIED[@]} -gt 0 ]]; then
        INSTALL_LIST=("${COPIED[@]}")
    fi
    for apk in "${INSTALL_LIST[@]}"; do
        info "安装 $(basename "${apk}")"
        if ! adb install -r "${apk}"; then
            warn "覆盖安装失败，通常是签名不同：adb uninstall com.netradio.app 后重试"
        fi
    done
fi

info "完成，共 ${#PRODUCED[@]} 个 APK"
