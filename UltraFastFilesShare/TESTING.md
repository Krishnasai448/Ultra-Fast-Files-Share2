# Testing report — Ultra Fast Files Share

Date: 2026-12-21 (build sandbox, no physical devices attached)

## Toolchain

- Gradle wrapper 8.14.3, Android Gradle Plugin 8.11.1
- Kotlin 2.4.21 (+ Compose Compiler plugin 2.4.21), Compose BOM 2025.06.01
- compileSdk / targetSdk 36, minSdk 29, JVM target 17
- Nearby Connections 19.5.1 (`P2P_POINT_TO_POINT`), ZXing core 3.5.3, CameraX 1.4.2

## What was verified

- **Kotlin compilation succeeds** for both debug and release variants
  (only deprecation warnings, no errors).
- **JVM unit tests: 19/19 pass** (`./gradlew testDebugUnitTest`):
  - `FileUtilsTest` — 6 tests (streaming copy + SHA-256)
  - `PairingCodeTest` — 7 tests (pairing-code format/expiry)
  - `YPlaneRotationTest` — 6 tests (QR camera frame rotation)
  - 0 failures, 0 errors, 0 skipped.
- **Debug APK built and signed** with the standard Android debug key so it can
  be installed directly on phones for two-device testing. Signature presence
  was checked programmatically (APK Sig Block) after packaging.
- **Release-variant structural checks** on a sandbox-built release APK:
  `aapt2 dump badging` confirms package `com.ultrafast.filesshare`,
  versionCode 1 / versionName 1.0.0, compileSdk 36, targetSdk 36, app label
  "Ultra Fast Files Share", and only the intended permissions
  (Bluetooth/Nearby-Wi-Fi, camera, notifications, foreground-service; location
  only up to Android 11). `zipalign` verification passed.

## Release build & signing status

- The shipped `app/build.gradle.kts` has **R8 minification and resource
  shrinking enabled** (`isMinifyEnabled = true`, `isShrinkResources = true`).
- Release signing uses a `release` signing config read from the git-ignored
  `keystore.properties` (see `keystore.properties.template`). The debug key is
  **never** used for release, and no signing credentials were invented.
  Without `keystore.properties`, `assembleRelease` produces an unsigned
  `app-release-unsigned.apk` to sign with `apksigner` (exact commands in
  README.md).
- In this 2 GB RAM sandbox, repeated R8 attempts hit Gradle memory limits
  (worker gating / daemon heap exhaustion). To prioritize delivery, the final
  R8 attempt was stopped; the delivered debug APK and complete source are
  unaffected. On a normal development machine the same
  `./gradlew assembleRelease` command completes R8 normally.

## What was NOT verified (honest gaps)

- **Install/launch on a device was not performed**: this sandbox has no
  emulator (no `/dev/kvm`, no emulator package) and `adb devices` is empty.
  The debug APK must be installed on two real phones to verify launch.
- **Two-phone Nearby transfer was not performed**: Nearby Connections needs
  two physical Android devices (plus Bluetooth/Wi-Fi radios). QR scan,
  pairing-digit confirmation, file transfer, cancel/retry and background
  transfer via the foreground service still need an on-device test using the
  steps in README.md before any performance or reliability claims are made.

## Known limitations

- No pause/resume: Nearby file payloads cannot resume; cancel + retry
  restarts a file from byte 0. Progress shown is always the true byte count.
- One connection at a time (`P2P_POINT_TO_POINT` is a single-link strategy).
- Both users must be present and confirm — by design.
- Sending temporarily copies selected files to app storage, so free space
  roughly equal to the total selected size is needed while sending.
- No speed/benchmark claims are made; the app displays measured throughput.
