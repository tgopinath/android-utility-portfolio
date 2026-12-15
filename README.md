# Android Utility Portfolio

Six independent Android apps (109 tools; the 15 Money Tools are not built yet) on one shared foundation.
Kotlin · Jetpack Compose · MVVM + clean layering · Hilt · Room · DataStore · WorkManager · Firebase.

No ads in any app.

## Status (2026-12-15)

| Area | State |
|---|---|
| Shared foundation (7 modules) | Built, tested |
| Calculator Hub | 34 tools (15 + 19 added: scientific, graph plotter, SIP, FD, RD and more); quick calculator widget; debug build, unit-tested |
| Life Organizer | All 15 tools done; encrypted notes backup added; debug build |
| Time Tools | All 15 tools done; quick timer widget added; debug build; not yet run on a device |
| Money Tools | Skipped for now |
| Phone Toolkit | 17 tools (metal detector and protractor added); debug build; not yet run on a device |
| Home & Daily Assistant | All 10 tools done; water goal from weight and activity added; debug build; not yet run on a device |
| File Master | 18 tools (Sign PDF, Junk Cleaner, Share Files Nearby added); debug build; not yet run on a device |

Per-tool status: [documentation/feature-status.md](documentation/feature-status.md).

## Feature check (Play Store comparison, 2026-12-15)

Y = done, P = partly, N = not done.

| Feature | Now | Notes |
|---|---|---|
| Scientific and graphing calculator | Y | Scientific Calculator (trig, inverse trig, logs, powers, roots, factorial, nCr/nPr, memory, Deg/Rad, own parser) and Graph Plotter (two functions, pan, pinch-zoom, trace) |
| 50+ calculators, 135+ currencies | P | Currencies Y: 160+ from Frankfurter v2 (keyless). Calculators: 34 in Calculator Hub, under 50 |
| Notes with cloud sync | P | No backend, so no sync. Encrypted backup file (AES-256-GCM, password) to save anywhere and restore |
| Home-screen widgets | Y | Four: Sticky Notes, Countdowns, Quick calculator (new), Quick timer (new) |
| Metal detector, camera measuring | P | Metal detector Y (magnetometer, threshold beep). Measuring is on-screen only (Screen Ruler, Protractor, Level), not camera/AR |
| Office to PDF, sign and annotate | P | Sign PDF Y (drawn signature stamped on a page, text kept). Photo to PDF already there. Office to PDF N: no on-device converter |
| Junk cleaner, offline file sharing | P | Junk Cleaner Y (folders you pick, review before delete). Sharing hands files to Quick Share or Bluetooth via the system share sheet |
| Water goal from weight, Fit sync | P | Goal from weight, exercise and heat Y. No Health Connect / Fit sync |

## Build

Requirements: Android Studio 2026.1+ (its bundled JDK), Android SDK Platform 37.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug                          # all six APKs
./gradlew :apps:calculator-hub:assembleDebug     # one APK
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
shared/analytics        Firebase Analytics/Crashlytics (no-op without config)
shared/common-ui        app shell: onboarding, dashboard, search, favourites, history, settings
apps/calculator-hub     App 01
apps/life-organizer     App 02
apps/time-tools         App 04
apps/phone-toolkit      App 05
apps/file-master        App 06
apps/home-assistant     App 07
documentation/          architecture, design system, data, privacy, release
```

## Before publishing

Package names are `com.gopinath.<app>` (`portfolio.appIdPrefix`); they can't change after the first Play upload.
Add the upload keystore, privacy-policy URL, contact email and Firebase values as described in
`documentation/play-store-release.md`. Release builds stop and list anything still missing.
