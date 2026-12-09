# Privacy checklist

- [x] No account; all user data stored on device (Room + DataStore)
- [x] Onboarding states the privacy promise
- [x] In-app privacy summary (Settings → Privacy policy)
- [x] Privacy policy page per app: `documentation/privacy-policies/build.py`
- [ ] Host those pages and set `portfolio.privacyPolicyBaseUrl` / `portfolio.contactEmail`
- [x] Delete all my data in Settings
- [x] Analytics opt-out toggle; events contain tool ids only, never user input
- [x] Firebase is inactive without `google-services.json`
- [x] No ads and no advertising SDK in any app; the advertising ID is not used (AD_ID and Ad Services permissions are stripped from the merged manifest)
- [x] Permissions requested only when the feature is used, with rationale first (notifications done; camera/mic/location/files/usage access per tool later)
- [x] Apps without reminders strip POST_NOTIFICATIONS from the merged manifest (Calculator Hub)
- [x] Backups use Android's own encrypted backup only
- [ ] Data safety form per app (draft in play-store-release.md once each app is finished)

## Data safety (Calculator Hub, draft)

Collected by third-party SDKs: app interactions + crash logs (Firebase, if enabled; analytics, diagnostics). Not collected by the app itself: no personal info, financial info, files or location. The Currency Converter downloads public rates from api.frankfurter.dev; no user data is sent, but the service sees the device's IP address like any web request (disclose in the privacy policy). Data encrypted in transit (SDKs). Users can request deletion: yes, in-app.

## Life Organizer permissions

| Permission | Why | When asked |
|---|---|---|
| POST_NOTIFICATIONS | Reminders | After saving a reminder (the reminder is saved either way) |
| RECORD_AUDIO | Voice Notes | First tap on Record, after an explanation |
| INTERNET, ACCESS_NETWORK_STATE | Downloading the scanner modules | Install time (normal permissions) |

No CAMERA or storage permission: scanning uses Google Play services' own scanner screens, and files are saved through the system save dialog or kept in app-private storage.

## Time Tools permissions

| Permission | Why | Notes |
|---|---|---|
| POST_NOTIFICATIONS | Alarms, timers, birthday/event reminders | Without it alarms can't ring; every alarm/timer screen shows a fix-it banner |
| SCHEDULE_EXACT_ALARM | Alarms and timers on the exact minute | Off by default on Android 14+; user grants it in system settings; inexact fallback with a warning |
| USE_FULL_SCREEN_INTENT | Ringing alarm over the lock screen | **Play Console declaration required** (alarm app) |
| RECEIVE_BOOT_COMPLETED | Re-arm alarms and timers after restart | |
| VIBRATE | Alarm vibration | |

## Phone Toolkit permissions

Every permission is asked for inside the tool that needs it, after an explanation; nothing is asked at start-up.

| Permission | Tool | Notes |
|---|---|---|
| INTERNET, ACCESS_NETWORK_STATE | Speed test | Speed test talks only to Cloudflare's speed-test endpoints (they see the IP address, like any request) |
| ACCESS_WIFI_STATE, CHANGE_WIFI_STATE | Wi-Fi Analyzer | Read and refresh nearby networks |
| NEARBY_WIFI_DEVICES (`neverForLocation`) | Wi-Fi Analyzer, Android 13+ | Lists networks without location |
| ACCESS_FINE_LOCATION / COARSE | Wi-Fi Analyzer | Android 12 and older (required to list Wi-Fi); on 13+ only if the user taps “Show network name”. Location itself is never read or stored |
| PACKAGE_USAGE_STATS (usage access) | Data usage, Screen time, Storage categories | Special access the user grants in Settings; read on device only |
| CAMERA | Magnifier, Colour picker | Live preview only; nothing is recorded or saved |
| RECORD_AUDIO | Sound meter | Levels computed live; audio is never stored or sent |
| VIBRATE | Vibration tester | |

No storage permission: the colour picker opens photos through the system photo picker. App labels for Screen Time/Storage come from a `<queries>` filter for launcher apps only (no QUERY_ALL_PACKAGES).

## Home & Daily Assistant permissions

Nothing is asked at start-up; each permission is requested when the user turns on the feature that needs it, after an explanation.

| Permission | Tool | Notes |
|---|---|---|
| POST_NOTIFICATIONS | Water, Medicine, Plants, Laundry, Parking, Warranty, Returns | Asked when a reminder is switched on; each reminder tool shows a card if notifications are blocked |
| SCHEDULE_EXACT_ALARM | Laundry Timer | User-grantable on Android 12+; without it timers fall back to inexact alarms and the screen says so |
| RECEIVE_BOOT_COMPLETED | Laundry Timer | Re-arms running timers after a restart |
| ACCESS_FINE_LOCATION / COARSE | Parking Reminder | Only when the user taps "Use my current location"; one fix, no background or continuous tracking. Stored only on the phone. Manual place entry works without it |

No CAMERA permission: receipt photos go through the system camera app (`ACTION_IMAGE_CAPTURE`). No storage permission: receipts are picked with the system file picker and copied into app-private storage; they leave the app only when the user taps Open or Share.
"Open in maps" asks for confirmation before handing the location to the maps app.
Medicine Reminder stores only what the user types (name, dose text, times); it never suggests medicines or doses.

## File Master permissions

| Permission | Tool | Notes |
|---|---|---|
| RECORD_AUDIO | Speech to Text | Asked when the user first taps "Start speaking". Audio goes to the phone's speech service (may be online unless "Prefer offline"); File Master never stores audio |
| INTERNET, ACCESS_NETWORK_STATE | ML Kit model download via Play services | No file content is uploaded by File Master |

No storage permissions and no `MANAGE_EXTERNAL_STORAGE`: files come from the system pickers (Storage Access Framework). File Manager and Duplicate Finder only see folders the user adds; access can be removed in the app (and "Delete all my data" releases it).
No CAMERA permission: OCR photos are taken with the system camera app. Results are written to the app cache and leave the app only through Save (system "Save as"/folder picker) or Share.
Deleting files (File Manager, Duplicate Finder) always needs a confirmation; duplicates are never deleted automatically and one copy of each group is always kept.
Metadata Viewer reads everything on the device and offers a copy without GPS tags; nothing is uploaded.
