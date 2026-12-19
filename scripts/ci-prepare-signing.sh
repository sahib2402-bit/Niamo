#!/usr/bin/env bash
set -euo pipefail

# Universal Mr TK Signing Keystore Preparation Script
# - Never commits keystores to Git
# - Never prints passwords or secrets to logs
# - Distinguishes ephemeral temporary CI signing (CN=Mr TK, alias mr-tk-auto-build)
#   from personal release signing supplied via GitHub Actions Secrets.

MODE_INPUT="${1:-auto}"
OUT_DIR="${PWD}/ci-signing"
mkdir -p "${OUT_DIR}"
chmod 700 "${OUT_DIR}"

mask_secret() {
  if [[ -n "${GITHUB_ACTIONS:-}" && -n "${1:-}" ]]; then
    echo "::add-mask::${1}"
  fi
}

export_env() {
  local key="$1"
  local val="$2"
  if [[ -n "${GITHUB_ENV:-}" ]]; then
    echo "${key}=${val}" >> "${GITHUB_ENV}"
  fi
}

# 1. Temporary debug keystore (required on clean checkouts when debug.keystore is gitignored)
DEBUG_KS="${OUT_DIR}/debug.keystore"
if [[ -f "${PWD}/debug.keystore" ]]; then
  DEBUG_KS="${PWD}/debug.keystore"
elif [[ ! -f "${DEBUG_KS}" ]]; then
  keytool -genkeypair \
    -keystore "${DEBUG_KS}" \
    -storetype JKS \
    -alias androiddebugkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 365 \
    -storepass android \
    -keypass android \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
  echo "[Mr TK CI] Generated ephemeral debug keystore for CI build."
fi
export_env "MR_TK_DEBUG_KEYSTORE_PATH" "${DEBUG_KS}"
export_env "MR_TK_DEBUG_KEYSTORE_PASSWORD" "android"
export_env "MR_TK_DEBUG_KEY_ALIAS" "androiddebugkey"
export_env "MR_TK_DEBUG_KEY_PASSWORD" "android"

# 2. Release signing mode resolution
if [[ "${MODE_INPUT}" == "unsigned" ]]; then
  export_env "MR_TK_SIGNING_MODE" "unsigned"
  echo "[Mr TK CI] Signing mode: UNSIGNED release APK (for manual personal signing later)."
  exit 0
fi

if [[ "${MODE_INPUT}" == "personal" ]]; then
  if [[ -z "${KEYSTORE_BASE64:-}" || -z "${STORE_PASSWORD:-}" || -z "${KEY_ALIAS:-}" ]]; then
    echo "ERROR: signing_mode='personal' requires GitHub Secrets: KEYSTORE_BASE64, STORE_PASSWORD, and KEY_ALIAS." >&2
    exit 1
  fi
fi

if [[ -n "${KEYSTORE_BASE64:-}" && -n "${STORE_PASSWORD:-}" && -n "${KEY_ALIAS:-}" ]]; then
  PERSONAL_KS="${OUT_DIR}/personal-release.jks"
  mask_secret "${STORE_PASSWORD}"
  mask_secret "${KEY_PASSWORD:-$STORE_PASSWORD}"
  echo "${KEYSTORE_BASE64}" | tr -d ' \t\r\n' | base64 --decode > "${PERSONAL_KS}"
  if [[ ! -s "${PERSONAL_KS}" ]]; then
    echo "ERROR: Decoded personal keystore is empty. Check KEYSTORE_BASE64 secret." >&2
    exit 1
  fi
  chmod 600 "${PERSONAL_KS}"
  if ! keytool -list -keystore "${PERSONAL_KS}" -storepass "${STORE_PASSWORD}" -alias "${KEY_ALIAS}" >/dev/null 2>&1; then
    echo "ERROR: Failed to verify KEY_ALIAS '${KEY_ALIAS}' in personal keystore. Verify STORE_PASSWORD and KEY_ALIAS." >&2
    exit 1
  fi

  export_env "MR_TK_SIGNING_MODE" "personal"
  export_env "MR_TK_RELEASE_KEYSTORE_PATH" "${PERSONAL_KS}"
  export_env "MR_TK_RELEASE_STORE_PASSWORD" "${STORE_PASSWORD}"
  export_env "MR_TK_RELEASE_KEY_ALIAS" "${KEY_ALIAS}"
  export_env "MR_TK_RELEASE_KEY_PASSWORD" "${KEY_PASSWORD:-$STORE_PASSWORD}"
  export_env "KEYSTORE_PATH" "${PERSONAL_KS}"
  echo "[Mr TK CI] Signing mode: PERSONAL release keystore verified and loaded from GitHub Secrets."
  exit 0
fi

# 3. Default: Generate ephemeral Mr TK Auto-Build temporary release keystore
TEMP_PASS="$(openssl rand -base64 24 | tr -d '\n')"
mask_secret "${TEMP_PASS}"
TEMP_KS="${OUT_DIR}/mr-tk-temp-release.jks"
rm -f "${TEMP_KS}"

keytool -genkeypair \
  -keystore "${TEMP_KS}" \
  -storetype JKS \
  -alias mr-tk-auto-build \
  -keyalg RSA \
  -keysize 2048 \
  -validity 365 \
  -storepass "${TEMP_PASS}" \
  -keypass "${TEMP_PASS}" \
  -dname "CN=Mr TK, OU=Auto Build System, O=Mr TK, L=Global, C=US" >/dev/null 2>&1
chmod 600 "${TEMP_KS}"

export_env "MR_TK_SIGNING_MODE" "auto"
export_env "MR_TK_RELEASE_KEYSTORE_PATH" "${TEMP_KS}"
export_env "MR_TK_RELEASE_STORE_PASSWORD" "${TEMP_PASS}"
export_env "MR_TK_RELEASE_KEY_ALIAS" "mr-tk-auto-build"
export_env "MR_TK_RELEASE_KEY_PASSWORD" "${TEMP_PASS}"
export_env "KEYSTORE_PATH" "${TEMP_KS}"

echo "[Mr TK CI] Signing mode: TEMPORARY AUTO-BUILD keystore (alias=mr-tk-auto-build, DN='CN=Mr TK')."
echo "[Mr TK CI] NOTICE: Temporary CI signing is NOT a permanent personal release key. Updates signed with a different key cannot directly overwrite it on device."
