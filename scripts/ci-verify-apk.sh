#!/usr/bin/env bash
set -euo pipefail

# Verifies APK signatures (V1 JAR, V2, V3) using Android SDK apksigner.
APK_PATH="${1:-}"
if [[ -z "${APK_PATH}" || ! -f "${APK_PATH}" ]]; then
  echo "ERROR: APK file not found: ${APK_PATH}" >&2
  exit 1
fi

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
APKSIGNER=""
if [[ -n "${SDK_ROOT}" && -d "${SDK_ROOT}/build-tools" ]]; then
  APKSIGNER="$(find "${SDK_ROOT}/build-tools" -maxdepth 2 -name apksigner | sort -V | tail -n 1 || true)"
fi

if [[ -z "${APKSIGNER}" ]]; then
  echo "[Mr TK CI] WARN: apksigner not found in ANDROID_SDK_ROOT; skipping deep signature scheme check for $(basename "${APK_PATH}")."
  exit 0
fi

echo "------------------------------------------------------------"
echo "[Mr TK CI] Verifying APK: ${APK_PATH}"
"${APKSIGNER}" verify --verbose --print-certs "${APK_PATH}" || {
  echo "[Mr TK CI] Notice: APK is unsigned or failed signature verification."
  exit 1
}
echo "------------------------------------------------------------"
