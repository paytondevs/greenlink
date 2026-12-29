# Android CI/CD & Google Play Publishing

Every push to `main` (ignoring doc-only edits) cross-compiles Swift `BetterBlueKit` for Android (`arm64-v8a` and `x86_64`), runs all unit/Robolectric tests and Android Lint, builds a signed & R8-minified release `.aab`, and uploads it to Google Play (the **internal** testing track by default).

The workflow lives in [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml). Each run:

- Cross-compiles [`paytondevs/BetterBlueKit`](https://github.com/paytondevs/BetterBlueKit) with Swift 6.4.4 + Android NDK `30.0.16248370` (16 KB page-aligned `.so`s)
- Runs `./gradlew testDebugUnitTest lintDebug` before building the release bundle
- Versions the release as `<versionName> (<versionCode>)`, where `versionCode` is `GITHUB_RUN_NUMBER + ANDROID_VERSION_CODE_OFFSET`
- Generates "What's new" notes from the pushed commits (capped to Google Play's 500-byte limit)
- Uploads the R8 `mapping.txt` alongside the `.aab` so Android Vitals stack traces are readable
- Saves both `Greenlink-release.aab` and `mapping.txt` as workflow artifacts for 7 days

## One-time setup

### 1. Upload signing key

With Play App Signing, Google holds the final app signing key and you sign `.aab` uploads with your **upload key**:

```sh
keytool -genkeypair -v -keystore ~/.android/greenlink-upload.jks -storetype PKCS12 \
  -alias upload -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Greenlink"
```

Keep the `.jks` file and password outside the repo in your password manager. Because it is PKCS12, the key password matches the keystore password.

### 2. Google Play Console

Google Play's API cannot create an app or accept its very first upload—create the app in Play Console with application ID `dev.payton.betterblue` and upload your first signed `.aab` manually to the **Internal testing** track.

### 3. Service account

You can reuse the same Google Cloud service account used by `moneyspace`, or create a new one:

1. In [Google Cloud Console](https://console.cloud.google.com), enable the **Google Play Android Developer API** (`androidpublisher.googleapis.com`).
2. Under **IAM & Admin → Service accounts**, create a service account (no Cloud roles needed) and generate a JSON key.
3. In [Play Console](https://play.google.com/console) → **Users and permissions**, invite the service account email and grant **App permissions** for Greenlink with **Release apps to testing tracks** (and **Release to production** if you later target `production`).

### 4. GitHub Secrets & Variables

In `paytondevs/greenlink` → **Settings → Secrets and variables → Actions**:

| Secrets (required) | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded keystore: `base64 -w0 < ~/.android/greenlink-upload.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | The keystore's password |
| `PLAY_SERVICE_ACCOUNT_JSON` | Full JSON contents of the Play service account key |

| Secrets (optional) | Value |
| --- | --- |
| `ANDROID_KEY_PASSWORD` | Only needed if the key password differs from `ANDROID_KEYSTORE_PASSWORD` |
| `ANDROID_KEY_ALIAS` | Only needed if the key alias isn't `upload` (can be a Variable instead) |

| Variables (optional) | Value |
| --- | --- |
| `ANDROID_KEY_ALIAS` | Key alias (defaults to `upload`) |
| `ANDROID_VERSION_CODE_OFFSET` | Non-negative integer added to `GITHUB_RUN_NUMBER` (e.g. set to `10` if you uploaded build `3` by hand) |
| `PLAY_TRACK` | Target Play track (`internal`, `alpha`, `beta`, or `production`; defaults to `internal`) |
| `BETTERBLUEKIT_REF` | Branch/tag/SHA of `paytondevs/BetterBlueKit` to compile (defaults to `feat/platform-agnostic`; switch to `main` after merging PR #1) |

## Building a signed release locally

Create an untracked `keystore.properties` at the repo root:

```properties
storeFile=/path/to/greenlink-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Then run:

```sh
./gradlew :app:bundleRelease
```

The signed bundle is written to `app/build/outputs/bundle/release/Greenlink-release.aab` and its R8 mapping to `app/build/outputs/mapping/release/mapping.txt`.
