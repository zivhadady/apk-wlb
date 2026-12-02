<img src="assets/icon.svg" width="64" height="64" alt="">

# Balance: work-life balance tracker for Android

Track your working time and see whether your work and life stay in balance.

## Features

- **Today**: one-tap *Start work*, *Take a break*, *Resume* and *Stop*. A live ring shows hours worked against your daily goal and turns amber once you go over.
- **Live notification**: shows a running timer with Break, Resume and Stop buttons, so you can track time without opening the app.
- **Nudges**: reminds you to take a break after a set amount of focused time, and tells you when you reach your daily goal.
- **Energy check-in**: when you stop, rate your energy from 1 to 5.
- **Insights**: a balance score from 0 to 100 (Balanced, Watch out, Strained or Burnout risk), a 7-day hours chart, weekly total against your limit, late-evening work, days off you worked, and tips.
- **History**: every session, with delete.
- **Settings**: daily goal, weekly limit, break interval, the hour your evening starts, which days are work days, and notifications on or off.
- All data stays on the device in a single JSON file. It needs no account and no internet connection.

## Install

Copy `release/Balance-1.0.1.apk` to an Android 8.0+ phone and open it. You may need to allow "Install unknown apps". It is signed with a debug key, so use your own keystore before publishing to the Play Store.

## Build

Requires JDK 17–21 and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest   # balance-score unit tests
./gradlew lintDebug           # Android lint checks
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

## CI/CD & Releases

- **CI** ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)): on every push and pull request to `main`, runs in parallel: unit tests + Android lint (security checks fail the build) + debug APK, the R8 release APK, a gitleaks secret scan, and Gradle wrapper validation. Uses the Gradle build and configuration cache. Dependabot keeps Gradle dependencies and Actions up to date.
- **Release** ([`.github/workflows/release.yml`](.github/workflows/release.yml)): triggered by pushing a version tag (`git tag v1.0.0 && git push origin v1.0.0`) or manually via **Actions → Release → Run workflow**. Runs unit tests, builds a versioned APK (`Balance-<version>.apk`), SHA-256 checksum, and AAB (`Balance-<version>.aab`), and publishes a GitHub Release with auto-generated release notes.
- **Release signing (optional)**: by default, release builds fall back to the debug key so APKs install directly. To sign releases with your own keystore, add these GitHub repository secrets:
  - `KEYSTORE_BASE64`: base64-encoded `.jks` / `.keystore` file (`base64 -w0 release.jks`)
  - `KEYSTORE_PASSWORD`: keystore password
  - `KEY_ALIAS`: key alias
  - `KEY_PASSWORD`: key password

Stack: Kotlin 2.2, Jetpack Compose (Material 3), minSdk 26, targetSdk 35.
