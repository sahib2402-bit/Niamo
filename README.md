# N Manager — GitHub Auto Build System (Owner: Mr TK)

**N Manager** is a native Android dual-pane file manager, APK engineering suite, **N APK Editor** (with lossless icon preservation & pixel-match verification), **Sign APK & Signature Verification Manager**, **N Builder**, **N Converter**, **N Sleep**, **Show FPS**, **Performance Diagnostics**, **Offline OCR**, **Web Preview Studio**, **N Cleaner**, **N Threat Scanner**, **N Protection Engine**, **10 offline N Games**, **N Music**, and **About & Owner Dialog** (`com.niamo.nmanager`, v1.0.0), prepared with a zero-manual-configuration **Mr TK GitHub Actions Auto Build System**.

## Detected Project Compatibility

| Component | Detected Version |
| :--- | :--- |
| Application Module | `:app` |
| Application ID | `com.niamo.nmanager` |
| Namespace | `com.example` |
| Version Name / Code | `1.0.0` (`versionCode = 1`) |
| `minSdk` / `targetSdk` / `compileSdk` | `24` / `37` / `37` |
| JDK | `21` (Eclipse Temurin LTS) |
| Gradle Wrapper | `9.3.1` (`gradlew` + `gradlew.bat`) |
| Android Gradle Plugin (AGP) | `9.1.1` |
| Kotlin / Compose Plugin | `2.4.21` |
| KSP | `2.3.14` |
| Compose BOM | `2026.06.01` |

---

## Quick Start: Upload to GitHub & Build APK

1. Extract the repaired project ZIP (or push directly from AI Studio / local Git).
2. Create a new repository on GitHub.
3. Push the project to the `main` or `master` branch:
   ```bash
   git init
   git add .
   git commit -m "Initial N Manager build-ready upload"
   git branch -M main
   git remote add origin https://github.com/<your-username>/<your-repo>.git
   git push -u origin main
   ```
4. Open your repository on GitHub -> **Actions** tab.
5. Wait for **Android Auto Build (Mr TK)** to finish.
6. Download your APKs under **Artifacts**:
   - `N-Manager-debug-v1.0.0-b1`
   - `N-Manager-release-auto-v1.0.0-b1`

---

## Signing System (V1 / V2 / V3) — Mr TK

This project uses `scripts/mr-tk-ci.init.gradle` during GitHub Actions builds so `app/build.gradle.kts` stays untouched and no private keys are ever committed to Git.

### 1. Automatic Temporary CI Signing (Default)
- Generates a fresh, ephemeral keystore in CI memory/runner storage (`ci-signing/mr-tk-temp-release.jks`).
- Alias: `mr-tk-auto-build`
- Certificate DN: `CN=Mr TK, OU=Auto Build System, O=Mr TK, L=Global, C=US`
- Enabled schemes: **V1 (JAR)**, **V2**, and **V3** (automatically verified against detected `minSdk` using `apksigner` inside `scripts/ci-verify-apk.sh`).
- Deleted automatically at the end of every GitHub Actions job.
- **Important:** A temporary CI signing key is **not** your permanent release identity. An APK signed with one key cannot be directly updated on a device using an APK signed with a different key (users must uninstall first or you must sign all releases with the same personal key).

### 2. Personal Release Signing (Optional GitHub Secrets)
Add these secrets in **GitHub Repository -> Settings -> Secrets and variables -> Actions**:
- `KEYSTORE_BASE64`: Base64 string of your `.jks` / `.keystore` file (`base64 -w 0 my-key.jks`)
- `STORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Your key alias
- `KEY_PASSWORD`: Your key password (defaults to `STORE_PASSWORD` if omitted)

Then run the workflow manually with `signing_mode = personal` (or push to `main` — if secrets exist, it uses them automatically).

### 3. Unsigned Release APK (For Local Personal Signing)
1. Go to **Actions -> Android Auto Build (Mr TK) -> Run workflow**.
2. Choose `build_variant = release` and `signing_mode = unsigned`.
3. Download the unsigned APK artifact and sign it locally using Android SDK `apksigner`:
   ```bash
   zipalign -p -f 4 app-release-unsigned.apk app-aligned.apk
   apksigner sign --ks my-personal-key.jks --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out N-Manager-signed.apk app-aligned.apk
   apksigner verify --verbose N-Manager-signed.apk
   ```

---

## Troubleshooting

| Issue | Fix |
| :--- | :--- |
| `SDK platform android-37 not found` | Check GitHub Actions logs for `sdkmanager` output; ensure the latest Android SDK build-tools/preview platforms are available in `setup-android`. |
| `Permission denied: ./gradlew` | Run `git update-index --chmod=+x gradlew` and push. |
| `Keystore file not found` locally | Use Android Studio or pass `-I scripts/mr-tk-ci.init.gradle` after running `bash scripts/ci-prepare-signing.sh auto`. |
| APK won't install over old version | Temporary CI keys change per build. Uninstall the previous build or configure permanent GitHub Secrets (`KEYSTORE_BASE64`). |

---

## Local Build & Test

```bash
# Run unit & Robolectric tests
./gradlew testDebugUnitTest

# Build with temporary Mr TK CI signing locally (exports env vars cleanly)
ENV_FILE="$(mktemp)"
GITHUB_ENV="$ENV_FILE" bash scripts/ci-prepare-signing.sh auto
set -a && . "$ENV_FILE" && set +a
./gradlew --no-daemon --init-script scripts/mr-tk-ci.init.gradle :app:assembleDebug :app:assembleRelease
rm -rf ci-signing "$ENV_FILE"
```

---

## Export & Validation Status
- **Local Gradle build & unit tests:** Run `./gradlew :app:testDebugUnitTest :app:assembleDebug`.
- **GitHub Actions workflow:** Configured at `.github/workflows/android-build.yml` (`push` on `main`/`master` + manual `workflow_dispatch`). Requires pushing to GitHub to execute remotely.
- **Security:** Private keystores, `.env`, `google-services.json`, and `local.properties` are excluded via `.gitignore`. Never commit personal release keys to the repository.
