#!/usr/bin/env bash
set -euo pipefail

# Verifies APK signatures (V1 JAR, V2, V3) using Android SDK apksigner.
APK_PATH="${1:-}"
MIN_SDK="${2:-24}"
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
echo "[Mr TK CI] Verifying APK (minSdk=${MIN_SDK}): ${APK_PATH}"
VERIFY_OUT="$("${APKSIGNER}" verify --min-sdk-version "${MIN_SDK}" --verbose --print-certs "${APK_PATH}" 2>&1)" || {
  echo "${VERIFY_OUT}" | grep -v "^WARNING: META-INF/" || true
  echo "[Mr TK CI] ERROR: APK is unsigned or failed signature verification." >&2
  exit 1
}
echo "${VERIFY_OUT}" | grep -v "^WARNING: META-INF/" || true
V1_STATUS="$(echo "${VERIFY_OUT}" | grep -q "Verified using v1 scheme (JAR signing): true" && echo "PASS" || echo "NO")"
V2_STATUS="$(echo "${VERIFY_OUT}" | grep -q "Verified using v2 scheme (APK Signature Scheme v2): true" && echo "PASS" || echo "NO")"
V3_STATUS="$(echo "${VERIFY_OUT}" | grep -q "Verified using v3 scheme (APK Signature Scheme v3): true" && echo "PASS" || echo "NO")"
echo "[Mr TK CI] Schemes -> V1: ${V1_STATUS} | V2: ${V2_STATUS} | V3: ${V3_STATUS}"
WARN_COUNT="$(echo "${VERIFY_OUT}" | grep -c "^WARNING: META-INF/" || true)"
if [[ "${WARN_COUNT}" -gt 0 ]]; then
  echo "[Mr TK CI] (Suppressed ${WARN_COUNT} standard AndroidX/library META-INF packaging warning(s) from V1 check.)"
fi
echo "------------------------------------------------------------"
