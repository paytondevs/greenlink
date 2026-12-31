# Android CI/CD & Google Play Publishing

Every push to `main` (ignoring doc-only edits) builds a signed release bundle in GitHub Actions and uploads it to Google Play (the **internal** testing track by default). Testers on the internal track get it as an update from the Play Store within minutes, without review.

The workflow is [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml), modeled on `paytondevs/moneyspace`'s Android Play pipeline. Each run:

- Cross-compiles [`paytondevs/BetterBlueKit`](https://github.com/paytondevs/BetterBlueKit) for `arm64-v8a` and `x86_64` with Swift 6.4.4 + Android NDK `30.0.16248370` (16 KB page-aligned `.so`s), and caches the prebuilt `jniLibs` by `BetterBlueKit` commit SHA so Android-only pushes skip Swift compilation
- Runs `./gradlew testDebugUnitTest lintDebug` before building the release bundle
- Is versioned `<versionName> (<versionCode>)`: `versionName` comes from [`app/build.gradle.kts`](app/build.gradle.kts), and `versionCode` is the workflow's run number plus `ANDROID_VERSION_CODE_OFFSET` (see [Version codes](#version-codes))
- Uses the pushed commits' subjects as its "What's new" notes on Play (capped to Play's 500-byte limit)
- Sends the R8 `mapping.txt` to Play so crashes in Play Console's Android vitals show readable stack traces
- Keeps both `Greenlink-release.aab` and `mapping.txt` on the workflow run for 7 days in case a build needs uploading by hand

## One-time setup

### 1. Upload signing key

With Play App Signing, Google holds the key that signs the app people install. Yours is only the *upload key*: it proves an upload comes from you, and Play rejects bundles signed with any other key. Store it outside the repo and back up both the file and its password in your password manager.

```sh
keytool -genkeypair -v -keystore ~/.android/greenlink-upload.jks -storetype PKCS12 \
  -alias upload -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Greenlink"
```

Because it is a PKCS12 keystore, the key shares the keystore's password. If you already uploaded a bundle manually, check that `keytool -list -v -keystore ~/.android/greenlink-upload.jks -alias upload`'s `SHA256:` matches **Upload key certificate** in Play Console → **Test and release → App integrity → Play app signing (Settings)**.

### 2. Google Play Console

The app must exist in Play Console as `dev.payton.greenlink` with at least one signed bundle uploaded by hand: Play's API cannot create an app or accept its very first upload.

Then set up internal testing under **Test and release → Testing → Internal testing**:

1. On the **Testers** tab, create an email list with the Google accounts that should get builds (up to 100) and save.
2. Copy the **Join on the web** link and opt in on your device (step 5).

### 3. Service account

You can reuse the same Google Cloud service account used by `paytondevs/moneyspace`, or create a new one:

1. In [Google Cloud Console](https://console.cloud.google.com), pick a project and [enable the Google Play Android Developer API](https://console.cloud.google.com/apis/library/androidpublisher.googleapis.com).
2. Under [IAM & Admin → Service accounts](https://console.cloud.google.com/iam-admin/serviceaccounts), create a service account (it needs no Cloud roles) and add a JSON key under its **Keys** tab.
3. In [Play Console](https://play.google.com/console) → **Users and permissions**, invite the service account email (`…@….iam.gserviceaccount.com`). Under **App permissions**, add **Greenlink** with **Release apps to testing tracks** (and **Release to production** if you later target `production`), then save.

### 4. GitHub Secrets & Variables

In `paytondevs/greenlink` → **Settings → Secrets and variables → Actions** (same secret names as `paytondevs/moneyspace`):

| Secrets (required) | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded keystore: `base64 -w0 < ~/.android/greenlink-upload.jks` (or `base64 < ~/.android/greenlink-upload.jks \| pbcopy` on macOS) |
| `ANDROID_KEYSTORE_PASSWORD` | The keystore's password |
| `PLAY_SERVICE_ACCOUNT_JSON` | Full contents of the service account JSON key from step 3 |

| Secrets (optional) | Value |
| --- | --- |
| `ANDROID_KEY_PASSWORD` | Only needed if the key password differs from `ANDROID_KEYSTORE_PASSWORD` |
| `ANDROID_KEY_ALIAS` | Only needed if the key alias isn't `upload` (can be a Variable instead) |

| Variables (optional) | Value |
| --- | --- |
| `ANDROID_KEY_ALIAS` | Key alias (defaults to `upload`) |
| `ANDROID_VERSION_CODE_OFFSET` | Whole number added to every `GITHUB_RUN_NUMBER` (see [Version codes](#version-codes)) |
| `PLAY_TRACK` | Target Play track (`internal`, `alpha`, `beta`, or `production`; defaults to `internal`) |
| `PLAY_RELEASE_STATUS` | Play release status (`completed` by default; set to `draft` only while the Play Console app is still a draft) |
| `BETTERBLUEKIT_REF` | Branch/tag/SHA of `paytondevs/BetterBlueKit` to compile (defaults to `feat/platform-agnostic`; switch to `main` after merging) |

If any required secret is missing, the workflow stops at its first step and names it.

### 5. Your device

1. Uninstall any locally sideloaded debug/release APK first—Play signs installed builds with Google's app signing key, so Android won't update over a differently signed build.
2. Open the **Join on the web** link from step 2 while signed in with a tester account, accept, and install Greenlink from the Play Store.

After that, each push to `main` arrives as a Play Store update automatically.

## Version codes

Play accepts each version code only once across all tracks, and testers only receive builds whose code is higher than what they have. CI sets `versionCode` to `GITHUB_RUN_NUMBER + ANDROID_VERSION_CODE_OFFSET`:

- **Re-running a run** keeps its run number. If that run already reached Play, re-running fails at upload because its code is already taken; trigger **Run workflow** (which allocates a new run number) or push a new commit instead. Re-running a run that failed before upload is fine.
- **If Play already has a higher version code** (for example, from a bundle uploaded by hand with `app/build.gradle.kts`'s default `versionCode`), set the `ANDROID_VERSION_CODE_OFFSET` repository variable to at least that highest code so the next run rises above it. Only ever raise the offset.
- **Don't rename `.github/workflows/android-release.yml`.** Run numbers belong to the workflow filename, so renaming it resets `GITHUB_RUN_NUMBER` to `1`.

## Troubleshooting

The upload step's errors come from Google Play:

| Error | Fix |
| --- | --- |
| `Package not found` | The app has no upload yet. Upload a signed `.aab` by hand first (step 2). |
| `Version code … has already been used` | See [Version codes](#version-codes) — raise `ANDROID_VERSION_CODE_OFFSET` or trigger a new run. |
| `The caller does not have permission` | The service account isn't granted access to Greenlink in Play Console (step 3). Right after granting it, propagation can take a while; re-run the failed job later. |
| `The Android App Bundle was signed with the wrong key` | `ANDROID_KEYSTORE_BASE64` doesn't match the upload key Play has on file (step 1). |
| `Only releases with status draft may be created on draft app` | Nothing has been rolled out on any track yet. Roll out your hand-uploaded release first (or temporarily set variable `PLAY_RELEASE_STATUS=draft`). |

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
