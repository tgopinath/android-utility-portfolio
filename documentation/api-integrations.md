# External services

| Service | Used by | Status | Needs from you |
|---|---|---|---|
| Google AdMob | all apps | Integrated, test IDs | AdMob account, app IDs + unit IDs per app |
| Google UMP (consent) | all apps | Integrated | Configure GDPR/US-state messages in AdMob → Privacy & messaging |
| Firebase Analytics + Crashlytics | all apps | Integrated, inactive | Firebase project, one `google-services.json` per app |
| Exchange rates | Currency Converter | Integrated: Frankfurter (ECB), verified live 2026-11-26 | Nothing (keyless). Swap provider via `ExchangeRateProvider` |
| Internet speed test | Phone Toolkit | Integrated: Cloudflare speed-test endpoints (`speed.cloudflare.com/__down`, `/__up`), verified reachable 2026-11-27 | Confirm Cloudflare's terms suit a commercial app, or pick another provider (`SpeedTestProvider`) |
| Google Play Billing | Premium | Not started | Play Console products |
| QR/barcode scan, document scanner | Life Organizer | Integrated: Google code scanner, ML Kit barcode + document scanner (on-device, via Play services) | Nothing. Devices without Google Play services get a clear error |
| OCR | File Master | Integrated: ML Kit text recognition via Play services (Latin bundled on install; Devanagari, Chinese, Japanese, Korean download on first use) | Nothing. On-device; images are not uploaded |
| Speech-to-text / text-to-speech | File Master | Integrated: Android `SpeechRecognizer` and `TextToSpeech` | Nothing. The phone's speech service may process audio online unless "Prefer offline" is used; the app says so |

## Rules

- No endpoints or keys are invented. Every network provider sits behind an interface (e.g. `ExchangeRateProvider`) and shows clear offline / last-updated states.
- On-device processing first (ML Kit, Android TTS/STT).

## Open decisions

- **Exchange rates**: defaulted to Frankfurter (`https://api.frankfurter.dev/v1`, keyless, ECB reference rates, ~30 currencies incl. INR, no AED/SAR, updated each working day). Rates are cached in Room with their publication date; a failed refresh keeps the old table and says so. To use a keyed provider with more currencies, implement `ExchangeRateProvider` and change one `@Binds` in `AppModule`.
- **Speed test**: defaulted to Cloudflare's public endpoints — the ones speed.cloudflare.com uses, documented in Cloudflare's open-source `@cloudflare/speedtest` library. Keyless, no account. Ping = median of 12 empty requests minus the server's reported processing time; download/upload = parallel streams for a fixed time, ignoring the first 1.5 s ramp-up; a data cap per direction (Light ≈ 120 MB, Full ≈ 1 GB) protects mobile plans. Any failure shows an error; no result is ever estimated. **Before release, confirm Cloudflare's terms allow use from a commercial app.** Alternative: M-Lab NDT7 (open, but publishes test data including IP addresses as open data). Swap by implementing `SpeedTestProvider` and changing one `@Provides` in `AppModule`.

## Third-party libraries added for File Master

| Library | Licence | Why |
|---|---|---|
| PdfBox-Android 2.0.27.0 (`com.tom-roush:pdfbox-android`) | Apache 2.0 | Real page-level PDF editing (merge, split, rotate, reorder, extract, unlock) without rasterising |
| BouncyCastle (transitive, via PdfBox-Android) | MIT-style | Opening encrypted PDFs. Lint flags empty TLS trust managers inside it; File Master never uses BouncyCastle for networking |
| zip4j 2.11.6 | Apache 2.0 | ZIP listing and extraction, including ZipCrypto and AES passwords |
| ZXing core 3.5.4 | Apache 2.0 | Barcode generation (already used by Life Organizer) |
| ML Kit text recognition (Play services) | Google APIs terms | On-device OCR |
| AndroidX ExifInterface, DocumentFile | Apache 2.0 | Photo metadata, folder access |

Release builds: PdfBox-Android ships its own R8 rules; `apps/file-master/proguard-rules.pro` only adds `-dontwarn com.gemalto.jp2.**` for its optional, unbundled JPEG 2000 codec. Add these libraries to the in-app open-source licences screen before release.
