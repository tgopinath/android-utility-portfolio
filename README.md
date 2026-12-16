# Android Utility Portfolio

Six independent Android apps (131 tools; the 15 Money Tools are not built yet) on one shared foundation.
Kotlin · Jetpack Compose · MVVM + clean layering · Hilt · Room · DataStore · WorkManager · Firebase.

No ads in any app.

## Status (2026-12-16)

| Area | State |
|---|---|
| Shared foundation (7 modules) | Built, tested |
| Calculator Hub | 52 tools (15 + 37 added: scientific, graph plotter, SIP, FD, RD, PPF, SWP, fractions, geometry and more); quick calculator widget; debug build, unit-tested |
| Life Organizer | All 15 tools done; encrypted notes backup and end-to-end encrypted notes sync added; debug build |
| Time Tools | All 15 tools done; quick timer widget added; debug build; not yet run on a device |
| Money Tools | Skipped for now |
| Phone Toolkit | 18 tools (metal detector, protractor and Camera Measure with ARCore added); debug build; not yet run on a device |
| Home & Daily Assistant | All 10 tools done; water goal from weight and activity, Health Connect hydration added; debug build; not yet run on a device |
| File Master | 20 tools (Sign PDF, Annotate PDF, Office to PDF, Junk Cleaner, Share Files Nearby added); debug build; not yet run on a device |

Per-tool status: [documentation/feature-status.md](documentation/feature-status.md).

## Feature check (Play Store comparison, 2026-12-16)

Y = done, P = partly, N = not done.

| Feature | Now | Notes |
|---|---|---|
| Scientific and graphing calculator | Y | Scientific Calculator (trig, inverse trig, logs, powers, roots, factorial, nCr/nPr, memory, Deg/Rad, own parser) and Graph Plotter (two functions, pan, pinch-zoom, trace) |
| 50+ calculators, 135+ currencies | Y | 52 calculators, each tested against worked examples. 161 currencies from Frankfurter v2 (keyless) |
| Notes with cloud sync | Y | End-to-end encrypted sync between phones with a sync code, no account (Firebase Realtime Database over REST; rules in `firebase/`, need deploying). Encrypted backup file too |
| Home-screen widgets | Y | Four: Sticky Notes, Countdowns, Quick calculator (new), Quick timer (new) |
| Metal detector, camera measuring | Y | Metal detector (magnetometer). Camera Measure: ARCore points, lengths and areas; camera + tilt height/distance where AR isn't supported |
| Office to PDF, sign and annotate | Y | Office to PDF on the phone (.docx/.xlsx/.pptx; simplified layout, no legacy .doc/.xls/.ppt). Sign PDF. Annotate PDF: pen, highlighter, text notes |
| Junk cleaner, offline file sharing | Y | Junk Cleaner (folders you pick, review before delete). Share Files Nearby sends phone to phone with Nearby Connections (Bluetooth + direct Wi-Fi, no internet) |
| Water goal from weight, Fit sync | Y | Goal from weight, exercise and heat. Drinks saved to Health Connect as hydration (write only), which Google Fit and others read |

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
