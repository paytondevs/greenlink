# Greenlink — Antigravity Project Instructions

## Overview
- **App Name**: Greenlink (`applicationId = "dev.payton.greenlink"` — **keep this unchanged** so Play Store and APK installs update in-place without clearing saved accounts or custom vehicle photos).
- **Architecture**: Jetpack Compose Android app (`app/`) backed by the real native Swift [`BetterBlueKit`](https://github.com/paytondevs/BetterBlueKit/tree/feat/platform-agnostic) library (`../BetterBlueKit`) compiled for `arm64-v8a` and `x86_64` via C-ABI + JNI (`betterbluekit-android/`).
- **Repo**: `https://github.com/paytondevs/greenlink` (`main`).

## Build & Verification Commands
Always redirect Gradle caches to VM local `ext4` when running inside `/storage/emulated/10`:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug \
  --no-watch-fs \
  --project-cache-dir="$HOME/.cache/projects/$(basename "$PWD")-$(pwd -P | sha1sum | cut -c1-8)/gradle"
```

To rebuild Swift native binaries (`libBetterBlueKitC.so` + 16 KB-aligned Swift runtime `.so`s) after modifying `../BetterBlueKit`:

```bash
./scripts/build-swift-android.sh
```

Output debug APK: `app/build/outputs/apk/debug/Greenlink-debug.apk`.

## Design & Engineering Guardrails
- **Material 3 Expressive**: Use bundled `Google Sans` app-wide, `Google Sans Rounded` for primary battery/range/efficiency numerals, variable `Google Sans Flex` for the tap-to-morph vehicle title easter egg, and `ExpressiveMotion` spring tokens.
- **Predictive Back**: Keep `android:enableOnBackInvokedCallback="true"` in `AndroidManifest.xml`, `ModalBottomSheetProperties(shouldDismissOnBackPress = true)` on compact sheets, `PredictiveBackHandler` in `AdaptiveDialog`, and live-scrubbed `SeekableTransitionState` on fullscreen Trip Detail.
- **Optimistic State & Settling**: Commands update optimistically (no `"[command] accepted"` banners) and use a per-domain settling window reconciled against `syncDateMs` (not wall-clock `lastUpdatedMs`) so stale OEM cloud polls don't snap controls back.
- **Confirmations & Biometrics**: Lock, Unlock, Start/Stop Charge, and Start Climate require confirmation; when **Biometric to Confirm** is enabled in Settings, invoke `BiometricPrompt` directly without traditional confirmation dialogs.
- **Adaptive Tier 1 (`Made for Desktop`)**: Maintain `>=48dp` interactive targets, `Esc` dismissal on dialogs/overlays, `pointerHoverIcon(PointerIcon.Hand)`, zero hardcoded light/dark surface hex values, and `tabular()` (`tnum`) numerals.
- **No main-page scrollbar**: Keep `VehicleCockpitPane` and `VehicleDetailsPane` scrollable without a visible `VerticalScrollStateBar`.
- **Verification Gate**: Always run the full unfiltered `testDebugUnitTest lintDebug assembleDebug` suite before presenting an updated APK via `show_apk_file_in_explorer`.
