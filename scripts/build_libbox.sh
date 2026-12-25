#!/usr/bin/env bash
set -euo pipefail

# Builds libbox.aar (sing-box with native WireGuard + embedded wireproxy-awg for AmneziaWG,
# Hysteria2, VLESS+Reality, Shadowsocks, uTLS, QUIC) from VPN4TV/sing-box-xhttp (branch bridge-udp)
# for Android arm64-v8a & armeabi-v7a.
#
# Requirements:
#   - Go 1.26+
#   - Android SDK + NDK (ANDROID_HOME & ANDROID_NDK_HOME)
#   - OpenJDK 17

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${ROOT_DIR}/.build-libbox"
SHA_FILE="${ROOT_DIR}/scripts/sing-box-xhttp.sha"
REPO_URL="https://github.com/VPN4TV/sing-box-xhttp.git"
TAGS="with_gvisor,with_quic,with_wireguard,with_utls,with_clash_api,badlinkname,tfogo_checklinkname0"

if [ ! -f "${SHA_FILE}" ]; then
    echo "[ParanoidTV][ERROR] Missing pinned SHA file: ${SHA_FILE}" >&2
    exit 1
fi
SING_BOX_XHTTP_SHA="$(tr -d '[:space:]' < "${SHA_FILE}")"
if [[ ! "${SING_BOX_XHTTP_SHA}" =~ ^[0-9a-f]{40}$ ]]; then
    echo "[ParanoidTV][ERROR] Invalid sing-box-xhttp SHA in ${SHA_FILE}: '${SING_BOX_XHTTP_SHA}'" >&2
    exit 1
fi

echo "[ParanoidTV] Preparing VPN4TV/sing-box-xhttp at pinned commit ${SING_BOX_XHTTP_SHA}..."
mkdir -p "${WORK_DIR}"
REPO_DIR="${WORK_DIR}/sing-box-xhttp"
if [ ! -d "${REPO_DIR}/.git" ]; then
    rm -rf "${REPO_DIR}"
    git init "${REPO_DIR}"
    git -C "${REPO_DIR}" remote add origin "${REPO_URL}"
fi
git -C "${REPO_DIR}" fetch --depth 1 origin "${SING_BOX_XHTTP_SHA}"
git -C "${REPO_DIR}" checkout --force --detach "${SING_BOX_XHTTP_SHA}"
ACTUAL_SHA="$(git -C "${REPO_DIR}" rev-parse HEAD)"
if [ "${ACTUAL_SHA}" != "${SING_BOX_XHTTP_SHA}" ]; then
    echo "[ParanoidTV][ERROR] Checked-out SHA mismatch: expected ${SING_BOX_XHTTP_SHA}, got ${ACTUAL_SHA}" >&2
    exit 1
fi
echo "[ParanoidTV] Verified sing-box-xhttp HEAD == ${ACTUAL_SHA}"

echo "[ParanoidTV] Installing sagernet gomobile/gobind v0.1.13..."
go install -v github.com/sagernet/gomobile/cmd/gomobile@v0.1.13
go install -v github.com/sagernet/gomobile/cmd/gobind@v0.1.13
export PATH="$(go env GOPATH)/bin:${PATH}"
gomobile init

cd "${WORK_DIR}/sing-box-xhttp"
CORE_VERSION="$(git describe --tags --always 2>/dev/null || echo paranoidtv)"
LDFLAGS="-X github.com/sagernet/sing-box/constant.Version=${CORE_VERSION} -X runtime.godebugDefault=multipathtcp=0,tlssha1=1,tlsunsafeekm=1 -checklinkname=0 -s -w -buildid="
echo "[ParanoidTV] Building libbox.aar (version: ${CORE_VERSION}, tags: ${TAGS})..."
gomobile bind \
    -v \
    -o libbox.aar \
    -target android/arm,android/arm64 \
    -androidapi 26 \
    -javapkg=io.nekohasekai \
    -libname=box \
    -trimpath \
    -buildvcs=false \
    -ldflags="${LDFLAGS}" \
    -tags "${TAGS}" \
    ./experimental/libbox

mkdir -p "${ROOT_DIR}/app/libs"
cp -f libbox.aar "${ROOT_DIR}/app/libs/libbox.aar"
echo "[ParanoidTV] Done! Installed to app/libs/libbox.aar ($(du -h "${ROOT_DIR}/app/libs/libbox.aar" | cut -f1))"
