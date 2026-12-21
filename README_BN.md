# N Manager — গিটহাব অটো বিল্ড সিস্টেম (Owner: Mr TK)

**N Manager** একটি সম্পূর্ণ নেটিভ অ্যান্ড্রয়েড ডুয়াল-পেইন ফাইল ম্যানেজার, APK ইঞ্জিনিয়ারিং টুলকিট, **N APK Editor** (লসলেস আইকন সংরক্ষণ ও পিক্সেল-ম্যাচ ভেরিফিকেশনসহ), **Sign APK ও Signature Verification Manager**, **N Builder**, **N Converter**, **N Sleep**, **Show FPS**, **Performance Diagnostics**, **Offline OCR**, **Web Preview Studio**, **N Cleaner**, **N Threat Scanner**, **N Protection Engine**, **১০টি অফলাইন N Games**, **N Music** এবং **About & Owner Dialog** (`com.niamo.nmanager`, ভার্সন `1.0.0`)। এই প্রজেক্টে কোনো ম্যানুয়াল কোড ছাড়াই **Mr TK GitHub Actions Auto Build System** যুক্ত করা হয়েছে।

## শনাক্তকৃত প্রজেক্ট কম্প্যাটিবিলিটি

| উপাদান | ভার্সন / তথ্য |
| :--- | :--- |
| অ্যাপ্লিকেশন মডিউল | `:app` |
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

## GitHub-এ আপলোড ও APK ডাউনলোডের নিয়ম

1. প্রস্তুত করা ZIP ফাইলটি এক্সট্র্যাক্ট করুন (অথবা সরাসরি GitHub-এ পুশ করুন)।
2. GitHub-এ একটি নতুন রিপোজিটরি তৈরি করুন।
3. প্রজেক্টটি `main` অথবা `master` ব্রাঞ্চে পুশ করুন:
   ```bash
   git init
   git add .
   git commit -m "Initial N Manager build-ready upload"
   git branch -M main
   git remote add origin https://github.com/<your-username>/<your-repo>.git
   git push -u origin main
   ```
4. GitHub রিপোজিটরিতে **Actions** ট্যাবে যান।
5. **Android Auto Build (Mr TK)** বিল্ড সম্পন্ন হওয়া পর্যন্ত অপেক্ষা করুন।
6. নিচের **Artifacts** সেকশন থেকে APK ডাউনলোড করুন:
   - `N-Manager-debug-v1.0.0-b1`
   - `N-Manager-release-auto-v1.0.0-b1`

---

## সাইনিং সিস্টেম (V1 / V2 / V3) — Mr TK

এই সিস্টেমটি `scripts/mr-tk-ci.init.gradle` ব্যবহার করে, তাই আপনার মূল `app/build.gradle.kts` ফাইল অপরিবর্তিত থাকে এবং কোনো প্রাইভেট কী Git-এ সেভ হয় না।

### ১. অটোমেটিক টেম্পোরারি CI সাইনিং (ডিফল্ট)
- বিল্ডের সময় অস্থায়ীভাবে একটি কীস্টোর তৈরি হয় (`ci-signing/mr-tk-temp-release.jks`)।
- Alias: `mr-tk-auto-build`
- Certificate DN: `CN=Mr TK, OU=Auto Build System, O=Mr TK, L=Global, C=US`
- সক্রিয় স্কিম: **V1 (JAR)**, **V2**, এবং **V3** (`scripts/ci-verify-apk.sh` প্রজেক্টের শনাক্তকৃত `minSdk` অনুযায়ী `apksigner` দিয়ে স্বয়ংক্রিয়ভাবে যাচাই করে)।
- বিল্ড শেষে কীস্টোরটি স্বয়ংক্রিয়ভাবে ডিলিট হয়ে যায়।
- **জরুরি সতর্কতা:** টেম্পোরারি CI কী আপনার স্থায়ী রিলিজ কী নয়। ভিন্ন কী দিয়ে সাইন করা APK পুরনো APK-এর ওপর সরাসরি আপডেট হবে না (আগেরটি আনইনস্টল করতে হবে অথবা একই পার্সোনাল কী ব্যবহার করতে হবে)।

### ২. পার্সোনাল রিলিজ সাইনিং (ঐচ্ছিক GitHub Secrets)
**GitHub Repository -> Settings -> Secrets and variables -> Actions**-এ নিচের সিক্রেটগুলো যোগ করুন:
- `KEYSTORE_BASE64`: আপনার `.jks` / `.keystore` ফাইলের Base64 টেক্সট (`base64 -w 0 my-key.jks`)
- `STORE_PASSWORD`: কীস্টোর পাসওয়ার্ড
- `KEY_ALIAS`: আপনার কী অ্যালিয়াস
- `KEY_PASSWORD`: কী পাসওয়ার্ড (না দিলে `STORE_PASSWORD` ব্যবহৃত হবে)

এরপর ম্যানুয়ালি ওয়ার্কফ্লো রান করে `signing_mode = personal` সিলেক্ট করুন (অথবা `main` ব্রাঞ্চে পুশ করলে সিক্রেট পেলে নিজে থেকেই ব্যবহার করবে)।

### ৩. আনসাইনড (Unsigned) Release APK তৈরি
1. **Actions -> Android Auto Build (Mr TK) -> Run workflow**-এ ক্লিক করুন।
2. `build_variant = release` এবং `signing_mode = unsigned` নির্বাচন করুন।
3. ডাউনলোড করা আনসাইনড APK নিজের কম্পিউটারে `apksigner` দিয়ে সাইন করুন:
   ```bash
   zipalign -p -f 4 app-release-unsigned.apk app-aligned.apk
   apksigner sign --ks my-personal-key.jks --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out N-Manager-signed.apk app-aligned.apk
   apksigner verify --verbose N-Manager-signed.apk
   ```

---

## সাধারণ সমস্যার সমাধান (Troubleshooting)

| সমস্যা | সমাধান |
| :--- | :--- |
| `Permission denied: ./gradlew` | `git update-index --chmod=+x gradlew` চালিয়ে আবার পুশ করুন। |
| পুরনো অ্যাপের ওপর ইনস্টল হচ্ছে না | টেম্পোরারি CI কী প্রতি বিল্ডে পরিবর্তন হয়। আগের অ্যাপটি আনইনস্টল করুন অথবা পার্সোনাল GitHub Secrets ব্যবহার করুন। |
| `SDK platform android-37 not found` | GitHub Actions লগে `sdkmanager` আউটপুট চেক করুন; লেটেস্ট SDK প্ল্যাটফর্ম সাপোর্ট নিশ্চিত করুন। |

---

## লোকাল বিল্ড ও টেস্ট

```bash
# ইউনিট ও Robolectric টেস্ট চালান
./gradlew testDebugUnitTest

# অস্থায়ী Mr TK CI সাইনিং দিয়ে লোকালি বিল্ড করুন
ENV_FILE="$(mktemp)"
GITHUB_ENV="$ENV_FILE" bash scripts/ci-prepare-signing.sh auto
set -a && . "$ENV_FILE" && set +a
./gradlew --no-daemon --init-script scripts/mr-tk-ci.init.gradle :app:assembleDebug :app:assembleRelease
rm -rf ci-signing "$ENV_FILE"
```

---

## এক্সপোর্ট ও ভ্যালিডেশন নোট
- **GitHub Actions ওয়ার্কফ্লো:** `.github/workflows/android-build.yml` (`main`/`master` পুশ এবং ম্যানুয়াল `workflow_dispatch`)। এটি রিমোটভাবে চালাতে প্রজেক্টটি GitHub-এ পুশ করতে হবে।
- **নিরাপত্তা:** কোনো প্রাইভেট কীস্টোর, `.env`, `google-services.json` বা `local.properties` Git-এ রাখা হয় না (`.gitignore` দ্বারা সুরক্ষিত)।
