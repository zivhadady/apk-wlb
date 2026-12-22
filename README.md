<img src="assets/icon.svg" width="64" height="64" alt="">

# Balance: work-life balance tracker for Android

Track your working time and see whether your work and life stay in balance.

## Features

- **Hours** (first screen): a full-month spreadsheet with *Day*, *In*, *Out*, *Break*, and *Hours*, distinct colors for non-work days, and today's + the month's totals against your auto-calculated monthly target (*work days × daily hours*). Tap *In*/*Out* to edit times (*Out* can be left blank), or *Break*/*Hours* to edit breaks or delete.
- **Start / Stop**: floating action button with live elapsed clock and quick break controls.
- **English and Hebrew**, with a right-to-left layout in Hebrew. Follows the phone language; on Android 13+ it can also be chosen under Settings.
- **Live notification**: shows a running timer with Break, Resume and Stop buttons, so you can track time without opening the app.
- **Nudges**: reminds you to take a break after a set amount of focused time, and tells you when you reach your daily goal.
- **Insights**: monthly balance score (0–100), full-month daily hours chart (work days, non-work days, overtime), total break time, average per active day, and concise tips.
- **Summary**: all-time balance (`+Xh` / `−Xh`) comparing total time put in vs time expected across *only* the days you actually logged (never counting unlogged days from the start of a month or year), plus days off.
- **Settings**: hours per work day, work days (automatically calculates weekly & monthly targets), default break length, break reminder interval, and notifications.
- All data stays on the device in a single JSON file. It needs no account and no internet connection.

## Install

Copy `release/Balance-1.1.0.apk` to an Android 8.0+ phone and open it. An update installs over the old app and keeps your hours, as long as both were signed with the same key. You may need to allow "Install unknown apps". It is signed with a debug key, so use your own keystore before publishing to the Play Store.

## Build

Requires JDK 17–21 and the Android SDK (platform 37).

```bash
./gradlew testDebugUnitTest   # balance-score unit tests
./gradlew lintDebug           # Android lint checks
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

## CI/CD & Releases

- **CI** ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)): on every push and pull request to `main`, runs in parallel: unit tests + Android lint (security checks fail the build) + debug APK, the R8 release APK, a gitleaks secret scan, and Gradle wrapper validation. Uses the Gradle build and configuration cache. Dependabot keeps Gradle dependencies and Actions up to date.
- **Release** ([`.github/workflows/release.yml`](.github/workflows/release.yml)): triggered by pushing a version tag (`git tag v1.0.0 && git push origin v1.0.0`) or manually via **Actions → Release → Run workflow**. Runs unit tests, builds a versioned APK (`Balance-<version>.apk`), SHA-256 checksum, and AAB (`Balance-<version>.aab`), and publishes a GitHub Release with auto-generated release notes.
- **Branch releases** ([`.github/workflows/branch-release.yml`](.github/workflows/branch-release.yml)): every push to a branch other than `main` publishes a pre-release named *Test build: <branch>* with an APK to try on a phone. It installs over the normal app and is removed when the branch is deleted.
- **Release signing (optional)**: by default, release builds fall back to the debug key so APKs install directly. To sign releases with your own keystore, add these GitHub repository secrets:
  - `KEYSTORE_BASE64`: base64-encoded `.jks` / `.keystore` file (`base64 -w0 release.jks`)
  - `KEYSTORE_PASSWORD`: keystore password
  - `KEY_ALIAS`: key alias
  - `KEY_PASSWORD`: key password

Stack: Kotlin 2.4, Jetpack Compose (Material 3), minSdk 26, targetSdk 35, compileSdk 37.
