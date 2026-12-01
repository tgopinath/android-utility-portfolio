# Android Utility Portfolio

Seven independent Android apps (100 utilities) on one shared foundation.
Kotlin · Jetpack Compose · MVVM + clean layering · Hilt · Room · DataStore · WorkManager · AdMob · Firebase.

## Status (2026-11-30)

| Area | State |
|---|---|
| Shared foundation (8 modules) | Built, tested |
| Calculator Hub | All 15 tools done; debug + release builds; checked on emulator |
| Life Organizer | All 15 tools done; debug build; dashboard checked on emulator |
| Time Tools | All 15 tools done; debug + release builds; not yet run on a device |
| Money Tools | Skipped for now |
| Phone Toolkit | All 15 tools done; debug + release builds, lint clean; not yet run on a device |
| Home & Daily Assistant | All 10 tools done; debug + release builds, lint clean; not yet run on a device |
| File Master | All 15 tools done; debug + release builds, lint clean; not yet run on a device |

Per-tool status: [documentation/feature-status.md](documentation/feature-status.md).

## Build

Requirements: Android Studio 2026.1+ (its bundled JDK), Android SDK Platform 37.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :apps:calculator-hub:assembleDebug     # APK
./gradlew testDebugUnitTest                      # all unit + Robolectric UI tests
./gradlew :apps:calculator-hub:bundleRelease     # AAB (unsigned until signing is configured)
```

Network note: on the development network `repo.maven.apache.org` returns 404, so
`settings.gradle.kts` lists Google's Maven Central mirror first. Harmless elsewhere.

## Layout

```
build-logic/            convention plugins (portfolio.android.application/library/compose, hilt, room)
shared/core             tool model, search, number formatting, validation
shared/design-system    tokens, theme, reusable components
shared/preferences      DataStore user preferences
shared/database         Room: favourites, recents, history
shared/notifications    reminder scheduling (WorkManager), channels, permission flow
shared/ads              AdMob + UMP consent, banner/native/interstitial/rewarded
shared/analytics        Firebase Analytics/Crashlytics (no-op without config)
shared/common-ui        app shell: onboarding, dashboard, search, favourites, history, settings
apps/calculator-hub     App 01
apps/life-organizer     App 02
apps/time-tools         App 04
apps/phone-toolkit      App 05
apps/file-master        App 06
apps/home-assistant     App 07
documentation/          architecture, design system, data, ads, privacy, release
```

## Before publishing

Package names are `com.gopinath.<app>` (`portfolio.appIdPrefix`); they can't change after the first Play upload.
Add the upload keystore, privacy-policy URL, contact email, AdMob and Firebase values as described in
`documentation/play-store-release.md`. Release builds stop and list anything still missing.
