# Greenlink

**Greenlink** is a Material 3 Expressive Android companion app for Hyundai, Kia, and Genesis connected vehicles—powered natively by the real Swift [`BetterBlueKit`](https://github.com/paytondevs/BetterBlueKit/tree/feat/platform-agnostic) library running on Android (`arm64-v8a` and `x86_64`) via C-ABI and JNI.

## Features

- **Native Swift `BetterBlueKit` Engine**: Runs the original Swift library directly on Android (not a Kotlin port), including Android system CA trust loading, multi-account sessions, MFA (Email/SMS), token rotation, and live HTTP/Swift diagnostics.
- **Frameless Hero Cockpit**:
  - Model-matched studio renders or your own custom vehicle photo with an interactive **Select → Crop → On-Device ML Kit Background Removal → Draw-to-Erase & Restore Brush** editor.
  - Tap the vehicle title to cycle through smoothly morphing variable `Google Sans Flex` styles.
  - Tappable `% / mi` priority swap and a Material 3 Expressive wavy charging progress bar with charge-limit marker.
  - Interactive **Charging Status & Bidirectional Estimator** sheet (drag to target `%` or pick a future date & time).
- **Optimistic Controls & Biometric Confirmation**:
  - Spring-animated Lock/Unlock sliding tiles, responsive Climate Control sheet, and Start/Stop Charge with optimistic updates and cloud-sync settling reconciliation.
  - Optional **Biometric to Confirm** setting replacing confirmation dialogs with Android `BiometricPrompt`.
- **EV Trip History**:
  - Dedicated Trips tab with aggregate efficiency and energy breakdown.
  - Tap any trip card for a fullscreen **Trip Detail** view with Material 3 Shared Bounds Container Transform, motion blur, and live-scrubbed predictive back gesture.
- **Location & 360° Surround View**:
  - Tappable map card opening directly in your navigation app, plus optional per-VIN 360° Surround View gallery.
- **Adaptive & Predictive Back Ready**:
  - Responsive phone, foldable tabletop, tablet, and desktop layouts (`NavigationBar` / `NavigationRail`, split panes, keyboard shortcuts) with Android predictive back across sheets, dialogs, and full-screen transitions.

## Architecture

- `app/` — Jetpack Compose UI, ViewModel, DataStore/Keystore persistence, ML Kit Subject Segmentation & photo editor, and unit/Compose Robolectric tests.
- `betterbluekit-android/` — Android library module bridging Kotlin ↔ C++ JNI (`CMakeLists.txt`) ↔ Swift `BetterBlueKitC` (`betterbluekit_c.h`).
- `scripts/build-swift-android.sh` — Cross-compiles `BetterBlueKitC` for `arm64-v8a` and `x86_64` using the Swift Android SDK and bundles 16 KB-aligned Swift runtime `.so` libraries into `betterbluekit-android/src/main/jniLibs/`.

## Building

### 1. Build the Swift Android binaries

Clone the platform-agnostic fork of `BetterBlueKit` alongside this repo:

```bash
git clone -b feat/platform-agnostic https://github.com/paytondevs/BetterBlueKit.git ../BetterBlueKit
```

Then cross-compile `libBetterBlueKitC.so` and bundle the Swift runtime `.so` dependencies (requires Swift 6.4+ with the Swift Android SDK and Android NDK):

```bash
./scripts/build-swift-android.sh
```

### 2. Build & test the Android app

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is output to `app/build/outputs/apk/debug/Greenlink-debug.apk`.
