# Play Store release

## Signing (only after you provide a keystore)

```properties
# ~/.gradle/gradle.properties — never commit
release.storeFile=/absolute/path/to/upload-keystore.jks
release.storePassword=…
release.keyAlias=upload
release.keyPassword=…
```

Use Play App Signing; the keystore above is the upload key.

## Store values (same file, never committed)

```properties
portfolio.privacyPolicyBaseUrl=https://…   # each app's policy is <base>/<module name>, e.g. …/calculator-hub
portfolio.contactEmail=…                   # shown as "Contact us" in Settings
```

Build the policy pages with `python3 documentation/privacy-policies/build.py "<publisher>" "<email>"` and host the
`site/` folder at that base URL.

`bundleRelease` / `assembleRelease` now stop with a list of anything missing above (`checkPlayReleaseReady`).
For a local test build without them, add `-Pportfolio.allowIncompleteRelease=true`.

## Per app before upload

1. `google-services.json` (package prefix is `com.gopinath`; privacy URL and email come from the store values above).
2. `versionCode` / `versionName` in the app's `build.gradle.kts`.
3. `./gradlew :apps:<app>:bundleRelease`
4. Store listing, screenshots, feature graphic, data safety, content rating (expected: Everyone), target audience 13+ (not designed for children), ads declaration: No (the apps contain no ads).

Store listing copy per app is written when the app is finished.

## Permission declarations (Play Console)

- **Time Tools**: `USE_FULL_SCREEN_INTENT` (core function: alarm clock) and `SCHEDULE_EXACT_ALARM` (alarms/timers). Prepare the alarm-clock justification and a short video of an alarm ringing.
- **Phone Toolkit**:
  - `PACKAGE_USAGE_STATS` (usage access) for Data Usage, Screen Time and Storage categories. It's granted by the user in system settings; explain it in the listing and data safety form (on-device only). Expect Play review questions; screen-time and data-usage trackers are an accepted use.
  - Location (`ACCESS_FINE_LOCATION`): only for listing Wi-Fi on Android ≤12 and, optionally, the connected network's name. Declare in data safety as "not collected" (never stored or sent), and keep the in-app explanation.
  - `CAMERA`, `RECORD_AUDIO`: live use only (magnifier/colour picker, sound meter); nothing is recorded.
  - Speed test sends traffic to Cloudflare — mention it in the privacy policy (they see the IP address).
- **File Master**:
  - No `MANAGE_EXTERNAL_STORAGE` (so no All-files-access declaration needed); everything uses the system pickers.
  - `RECORD_AUDIO` for Speech to Text: user-initiated; data safety should say audio is processed by the device's speech service and not stored by the app.
  - OCR uses ML Kit on-device; list Google Play services / ML Kit in the privacy policy.
  - Include open-source licences (PdfBox-Android, zip4j, ZXing, BouncyCastle) in the app.
- **Home & Daily Assistant**:
  - Location (`ACCESS_FINE_LOCATION`/`COARSE`): Parking Reminder only, a single fix when the user taps the button, stored on the device. Data safety: location "collected" only if you count on-device storage — it is never sent anywhere; keep the in-app explanation.
  - `SCHEDULE_EXACT_ALARM` for laundry timers: user-grantable, not the auto-granted `USE_EXACT_ALARM`, so no special declaration is needed.
  - Medicine Reminder: the listing should say it is a reminder tool, not medical advice. Health-related apps can get extra review; the app states this in the tool.
- **Life Organizer**: `RECORD_AUDIO` is user-initiated (Voice Notes) — describe it in the data safety form (audio stays on device).
