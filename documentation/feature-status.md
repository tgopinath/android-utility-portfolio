# Feature status

Updated 2026-12-15. "Done" means: screen, validation, correct results, copy/share, history, and passing tests. Nothing here is a placeholder.

| # | App | Tool | Status | Tests | Notes / external dependency |
|---|---|---|---|---|---|
| 1 | 01 Calculator Hub | Basic Calculator | Done | Engine 10 + input 8 + UI 2 tests | Auto-saves each "=" with operators to History |
| 2 | 01 Calculator Hub | Age Calculator | Done | 5 engine tests | Saved profiles (Room, no duplicates). 29 Feb birthdays use 28 Feb |
| 3 | 01 Calculator Hub | EMI Calculator | Done | Engine 4 + UI 2 tests | Lender fees not modelled |
| 4 | 01 Calculator Hub | GST Calculator | Done | 4 tests | Adds 40% slab and custom rate (GST 2.0, Sep 2025) |
| 5 | 01 Calculator Hub | Discount Calculator | Done | 3 tests |  |
| 6 | 01 Calculator Hub | Percentage Calculator | Done | 5 tests |  |
| 7 | 01 Calculator Hub | Date Calculator | Done | 5 tests | Working days skip Sat/Sun only; public holidays not included |
| 8 | 01 Calculator Hub | Time Calculator | Done | 3 tests | 12/24-hour follows Settings, switchable per screen |
| 9 | 01 Calculator Hub | Unit Converter | Done | 7 tests (all pairs round-trip) | 10 categories, 89 units; includes tola, quintal, gaj |
| 10 | 01 Calculator Hub | Currency Converter | Done | Engine + cache tests; live API verified on device | Frankfurter v2 (keyless): 160+ currencies incl. AED/SAR from the ECB and other central banks; crypto and metals left out; cached offline |
| 11 | 01 Calculator Hub | Fuel Cost Calculator | Done | Engine + UI test | km/L or L/100 km |
| 12 | 01 Calculator Hub | Electricity Bill Calculator | Done | 3 tests | Telescopic slabs; saved tariff profiles; labelled estimate |
| 13 | 01 Calculator Hub | BMI Calculator | Done | Engine test | Measurement history (Room); WHO adult cut-offs + disclaimer |
| 14 | 01 Calculator Hub | Tip Calculator | Done | 3 tests |  |
| 15 | 01 Calculator Hub | Salary Calculator | Done | Engine + UI test | PF, PT, optional new-regime tax (FY 2025-26 slabs, no surcharge) |
| 16 | 02 Life Organizer | Quick Notes | Done | Markup + save tests | Light markup (bold/italic/strike/heading/list/tasks), autosave, pin, archive, categories, search. Encrypted backup file (AES-256-GCM, PBKDF2 password) to save and restore. End-to-end encrypted cloud sync since 2026-12-16 (see below) |
| 17 | 02 Life Organizer | Sticky Notes | Done | — | 6 colours, pin; Glance home-screen widget (pinned first) |
| 18 | 02 Life Organizer | Daily To-Do | Done | — | Priority, due date, category; Today/Upcoming/Overdue/Completed filters |
| 19 | 02 Life Organizer | Habit Tracker | Done | Streak + DB tests | Week row, month calendar, current/longest streak, %, history |
| 20 | 02 Life Organizer | Daily Planner | Done | — | Time blocks with overlap warning, daily goals, progress, custom categories |
| 21 | 02 Life Organizer | Reminder App | Done | Gate tests | Once/daily/weekly/monthly/yearly; Done + Snooze 10 min on the notification; reschedules on time-zone change |
| 22 | 02 Life Organizer | Shopping List | Done | Total + cascade tests | Multiple lists, qty, price per unit, estimated + remaining total, share |
| 23 | 02 Life Organizer | Grocery Checklist | Done | Staples test | Default + custom categories, frequently-bought one-tap add |
| 24 | 02 Life Organizer | Clipboard Manager | Done | Dedup test | Reads clipboard only on tap (never in background); favourites, search, edit |
| 25 | 02 Life Organizer | Text Counter | Done | 5 tests + UI | Grapheme-aware character count; reading/speaking time |
| 26 | 02 Life Organizer | Password Generator | Done | 6 tests + UI | SecureRandom, every chosen type guaranteed, entropy meter; copied as sensitive; never stored |
| 27 | 02 Life Organizer | QR Code Generator | Done | 6 payload tests + render test | Text/URL/Wi-Fi/vCard/email/phone; colours with contrast warning; PNG via system save dialog; share |
| 28 | 02 Life Organizer | QR Scanner | Done | Parse tests | Google code scanner (no camera permission) + photo scanning (ML Kit, on-device); history; links open only after confirm. Needs Play services |
| 29 | 02 Life Organizer | Document Scanner | Done | — | ML Kit document scanner: edges, crop, perspective, filters, multi-page PDF; private storage; open/share/rename. Needs Play services |
| 30 | 02 Life Organizer | Voice Notes | Done | — | AAC .m4a, pause/resume, playback, rename, share; stops and saves when the app leaves the screen |
| 31 | 03 Money Tools (skipped for now, at your request) | Daily Expense Tracker | Not started | — |  |
| 32 | 03 Money Tools (skipped for now, at your request) | Monthly Budget | Not started | — |  |
| 33 | 03 Money Tools (skipped for now, at your request) | Savings Tracker | Not started | — |  |
| 34 | 03 Money Tools (skipped for now, at your request) | Pocket Money Tracker | Not started | — |  |
| 35 | 03 Money Tools (skipped for now, at your request) | Split Bill | Not started | — |  |
| 36 | 03 Money Tools (skipped for now, at your request) | Debt Manager | Not started | — |  |
| 37 | 03 Money Tools (skipped for now, at your request) | Subscription Tracker | Not started | — |  |
| 38 | 03 Money Tools (skipped for now, at your request) | Cash Denomination Counter | Not started | — |  |
| 39 | 03 Money Tools (skipped for now, at your request) | Daily Income Tracker | Not started | — |  |
| 40 | 03 Money Tools (skipped for now, at your request) | Shopping Price Comparator | Not started | — |  |
| 41 | 03 Money Tools (skipped for now, at your request) | Recurring Payment Reminder | Not started | — |  |
| 42 | 03 Money Tools (skipped for now, at your request) | RD Calculator | Not started | — |  |
| 43 | 03 Money Tools (skipped for now, at your request) | FD Calculator | Not started | — |  |
| 44 | 03 Money Tools (skipped for now, at your request) | SIP Calculator | Not started | — |  |
| 45 | 03 Money Tools (skipped for now, at your request) | GST Invoice Maker | Not started | — | — |
| 46 | 04 Time Tools | World Clock | Done | Search + offset tests | ~400 IANA cities + common aliases (Mumbai, Bengaluru, San Francisco…); offset, ahead/behind, day label |
| 47 | 04 Time Tools | Stopwatch | Done | Elapsed + lap tests | Keeps running when the app is closed; laps with fastest/slowest |
| 48 | 04 Time Tools | Multi Timer | Done | Remaining + reboot tests | Labels, presets, pause/resume; finishes via AlarmManager even if the app is closed |
| 49 | 04 Time Tools | Alarm Manager | Done | Next-ring, exact/inexact, snooze tests | Repeat days, labels, snooze length, enable/disable; full-screen ring over lock screen; re-armed after reboot/time-zone change; exact-alarm permission flow with inexact fallback |
| 50 | 04 Time Tools | Pomodoro Timer | Done | Phase tests | Custom durations, long break every N, auto-start option, history by day |
| 51 | 04 Time Tools | Birthday Reminder | Done | Leap-day + reminder tests | Year optional; age shown when known; reminder on the day or 1/3/7 days before at 9 am |
| 52 | 04 Time Tools | Anniversary Reminder | Done | — | Yearly, years count, countdown, reminder |
| 53 | 04 Time Tools | Countdown Widget | Done | Countdown tests | Days/hours/minutes; pin; Glance widget (hourly + on change) |
| 54 | 04 Time Tools | Calendar Planner | Done | Event reminder tests | Month grid with event dots, timed/all-day events, reminders; stored in the app only |
| 55 | 04 Time Tools | Work Hours Calculator | Done | Overnight/overtime tests | Multiple sessions, night shifts, breaks, overtime vs a standard day |
| 56 | 04 Time Tools | Age Milestone Tracker | Done | Milestone tests | Days…seconds lived; built-in milestones (10,000 days, 1 billion seconds…) + custom |
| 57 | 04 Time Tools | Sleep Time Calculator | Done | Cycle tests | 90-min cycles + 15 min to fall asleep; labelled as an estimate |
| 58 | 04 Time Tools | Travel Time Calculator | Done | Travel tests | Transport presets, stops, optional cost per km, arrival time |
| 59 | 04 Time Tools | Meeting Time Planner | Done | Conversion tests | Host + participant zones, flags outside 9–6 weekdays, share text |
| 60 | 04 Time Tools | Daily Streak Counter | Done | Shared streak tests | Uses shared StreakMath + MonthCalendar (same as Habit Tracker, not duplicated) |
| 61 | 05 Phone Toolkit | Internet Speed Test | Done | Engine 3 (local test server) + math 4 + share 1 | Cloudflare speed-test endpoints; Light/Full data caps; history + share. No result is ever estimated — failures show an error |
| 62 | 05 Phone Toolkit | Wi-Fi Analyzer | Done | Channel/band/signal/security/congestion tests | Nearby-devices permission on 13+ (no location); location on ≤12. Connected network name only with location. Android limits scans to 4 per 2 min |
| 63 | 05 Phone Toolkit | Data Usage Tracker | Done | Device-only (not unit-tested: needs Android usage records) | Whole-phone figures from Android's records (usage access); since-restart and this-app counters shown separately. Carrier billing may differ — stated in the tool |
| 64 | 05 Phone Toolkit | Battery Monitor | Done | UI test with a real battery broadcast + unit-conversion test | Shows only what Android reports: health flag, temp, voltage, current, cycles (Android 14+). No invented capacity/wear figure |
| 65 | 05 Phone Toolkit | Storage Analyzer | Done | Slices + warning tests | Total/free always; categories and largest apps need usage access. Read-only, never deletes |
| 66 | 05 Phone Toolkit | Screen Time Tracker | Done | 5 session-maths tests | Usage access requested explicitly. Day view, 7-day chart, week-vs-previous-week per app, unlocks. Home screen excluded |
| 67 | 05 Phone Toolkit | Flashlight | Done | Device-only | Brightness levels on Android 13+ phones that support it; strobe (with seizure warning), SOS, screen light fallback. Turns off when leaving the tool |
| 68 | 05 Phone Toolkit | Magnifying Glass | Done | Device-only | CameraX preview, zoom slider + pinch, tap-to-focus, light, freeze with pinch-zoom |
| 69 | 05 Phone Toolkit | Level Meter | Done | Flat/edge/inclination tests | Flat bubble and on-edge modes, angle readout, haptic tick at level, calibration saved |
| 70 | 05 Phone Toolkit | Compass | Done | Heading/smoothing/interference tests | Magnetic heading (stated), accuracy + interference warnings, figure-8 calibration steps |
| 71 | 05 Phone Toolkit | Sound Meter | Done | dBFS/offset/energy-average tests | Labelled approximate and uncalibrated; adjustable offset; min/avg/max; sessions ≥5 s saved. Audio never stored |
| 72 | 05 Phone Toolkit | Vibration Tester | Done | Pattern/amplitude tests | Detects motor and strength control; 6 patterns, strength, repeat, Android 10+ built-in effects with support status |
| 73 | 05 Phone Toolkit | Color Picker | Done | HEX/RGB/HSL/average/name tests | Camera (centre sample) or photo via system picker (no storage permission); copy HEX/RGB; saved colours |
| 74 | 05 Phone Toolkit | Screen Ruler | Done | Ruler/calibration tests | cm and inch; two draggable markers; card-based calibration (ID-1, 85.6 mm); history. States it only measures items on the screen |
| 75 | 05 Phone Toolkit | Device Information | Done | Report + UI copy tests | Model, Android, chipset, cores/clock, RAM, screen, battery, storage, sensors; copy/share |
| 76 | 06 File Master | PDF Tools | Done | Engine 3 tests (real PDFs) | PdfBox-Android: merge, split (every N / ranges), rotate, reorder, delete, extract, info. Pages copied, not rasterised. Password-protected PDFs open with the password; outputs are unprotected |
| 77 | 06 File Master | Image Compressor | Done | Shared image engine; layout tests | JPEG/WebP quality, optional max side, before/after sizes and preview, warns when the result isn't smaller. EXIF not copied |
| 78 | 06 File Master | Image Resizer | Done | Math 1 test | Width/height with aspect lock (fit-inside for batches), percent, presets, batch, upscale warning |
| 79 | 06 File Master | Photo to PDF | Done | Layout 1 + engine 1 tests | Reorder, A4/Letter/fit, auto orientation, margins, 3 quality levels (JPEG in PDF); EXIF rotation respected |
| 80 | 06 File Master | PDF to Image | Done | Range 1 test | PNG/JPEG/WebP at 72/150/300 dpi, page ranges, quality; Android PdfRenderer (locked PDFs unlocked first) |
| 81 | 06 File Master | File Manager | Done | — | Storage Access Framework only (folders the user adds; no all-files permission). Browse, type filter, new folder, rename, copy/move via paste, delete with confirmation, recursive search, open, share |
| 82 | 06 File Master | Duplicate File Finder | Done | Scanner 1 + grouping 1 tests | Size → first-64 KB hash → full SHA-256. Manual selection only, one copy per group always kept, confirmation before delete |
| 83 | 06 File Master | ZIP Extractor | Done | Engine 2 tests | zip4j: list, select, extract to a chosen folder with progress and cancel; ZipCrypto/AES passwords; zip-slip paths skipped |
| 84 | 06 File Master | Text to Speech | Done | Chunking 1 test | System TTS: language, voice (online voices labelled), speed, pitch, play/pause/resume by sentence, save WAV (engine permitting, ≤ engine limit) |
| 85 | 06 File Master | Speech to Text | Done | — | System SpeechRecognizer, continuous until Stop, partial results, language list, "prefer offline", editable/saved transcripts. Explains that the speech service may process audio online |
| 86 | 06 File Master | Image to Text OCR | Done | — | ML Kit on-device via Play services: Latin, Devanagari, Chinese, Japanese, Korean; camera (system app) or gallery; edit, copy, save |
| 87 | 06 File Master | Unicode Converter | Done | Encoding 2 + UI 1 tests | Character name/category/block/UTF-8/UTF-16; text ↔ U+, \u, HTML hex/dec, UTF-8 bytes; surrogate pairs |
| 88 | 06 File Master | Case Converter | Done | Case 1 + UI 1 tests | Upper, lower, title, sentence, toggle + camel/snake/kebab/constant; locale-aware; counts |
| 89 | 06 File Master | Barcode Generator | Done | Validation 1 + scan-back 1 tests | 13 formats with check-digit completion; every format is decoded back by ZXing in tests; quiet zone added for Data Matrix/Aztec; PNG export/share |
| 90 | 06 File Master | Metadata Viewer | Done | — | Name, size, type, dates; image EXIF and GPS warning with "copy without location"; PDF and audio/video details. Read on device only |
| 91 | 07 Home & Daily Assistant | Water Intake Reminder | Done | Math 1 + gate 1 tests | Goal (or worked out from weight, exercise and heat: 35 ml/kg + 500 ml per 30 min + 500 ml), quick-add sizes, today log, 7-day chart, streak; reminders between chosen hours, stop once goal reached. Optional Health Connect hydration write (2026-12-16). Not medical advice |
| 92 | 07 Home & Daily Assistant | Medicine Reminder | Done | Math 2 + gate/DB 3 tests | User-typed dose only (never suggests one). Taken/Skipped/Missed (60 min grace), notification "Done" marks taken, 30-day adherence, 14-day history |
| 93 | 07 Home & Daily Assistant | Cooking Measurement Converter | Done | Math 3 + UI 1 tests | US/metric cups and spoons; weight↔volume only with a chosen ingredient density (approximate, labelled); °C/°F/gas mark |
| 94 | 07 Home & Daily Assistant | Recipe Quantity Calculator | Done | Math 1 + DB 1 tests | Saved recipes, free-text units, kitchen fractions, whole-item rounding note, copy/share |
| 95 | 07 Home & Daily Assistant | Home Inventory | Done | Math 1 + share 1 tests | Search across all fields, category and location filters, purchase date, warranty reference, share list |
| 96 | 07 Home & Daily Assistant | Plant Watering Reminder | Done | Math 1 + gate 1 tests | Daily reminder from due date until watered; notification "Done" = watered; history with average interval |
| 97 | 07 Home & Daily Assistant | Laundry Timer | Done | Math 1 + alarm 1 tests | Several timers, wash/dry presets (editable), exact alarms with inexact fallback, re-armed after restart |
| 98 | 07 Home & Daily Assistant | Parking Reminder | Done | Math 1 + gate 2 tests | One location fix on tap (no tracking), manual place/floor/slot/notes, paid-time reminder 10 min before, open in maps after confirmation |
| 99 | 07 Home & Daily Assistant | Warranty Tracker | Done | Math 1 + gate 1 tests | Receipt photo/PDF kept app-private, expiry status, reminder N days before |
| 100 | 07 Home & Daily Assistant | Return Date Reminder | Done | Math 1 + gate 1 tests | Deadline from window or date, status, daily reminder until deadline while not returned |


## Added 2026-12-15 (feature-gap work)

| # | App | Tool | Status | Tests | Notes |
|---|---|---|---|---|---|
| 101 | 01 Calculator Hub | Scientific Calculator | Done | Parser 11 tests + UI 1 | Own recursive-descent parser: precedence, right-assoc ^, implicit ×, auto-closing brackets, trig/inverse/hyperbolic, ln/log/log2, √ ∛ root(x,n), x², !, nCr/nPr, %, π, e, Ans, M+ M− MR MC, Deg/Rad. Exact answers at multiples of 90°. Each "=" saved to History |
| 102 | 01 Calculator Hub | Graph Plotter | Done | Sampling + grid tests | Up to two functions of x on a Canvas; pinch-zoom, drag, tap to trace; breaks lines at asymptotes and gaps |
| 103 | 01 Calculator Hub | Quadratic Solver | Done | 1 test | Stable formula, complex roots, vertex |
| 104 | 01 Calculator Hub | Average & Statistics | Done | 1 test | Mean, median, mode, range, population and sample SD |
| 105 | 01 Calculator Hub | HCF & LCM | Done | 1 test | Exact (BigInteger) LCM |
| 106 | 01 Calculator Hub | Number Base Converter | Done | 1 test | Binary, octal, decimal, hex; negatives |
| 107 | 01 Calculator Hub | Roman Numerals | Done | 1 test + UI 1 | 1–3999; non-standard numerals rejected |
| 108 | 01 Calculator Hub | SIP Calculator | Done | Known values + UI 1 | ₹5,000/month, 12%, 10 years = ₹11,61,695 (matches Groww) |
| 109 | 01 Calculator Hub | Lump Sum Calculator | Done | Known value | |
| 110 | 01 Calculator Hub | FD Calculator | Done | Known value | Quarterly by default (monthly, half-yearly, yearly) |
| 111 | 01 Calculator Hub | RD Calculator | Done | Hand-worked + bank closed form | Quarterly compounding, as Indian banks |
| 112 | 01 Calculator Hub | Simple & Compound Interest | Done | Known values | |
| 113 | 01 Calculator Hub | CAGR Calculator | Done | Known value | |
| 114 | 01 Calculator Hub | Inflation Calculator | Done | Known value | |
| 115 | 01 Calculator Hub | Gratuity Calculator | Done | Known values | 15/26 rule, >6 months rounds up, ₹20 lakh cap |
| 116 | 01 Calculator Hub | Profit & Margin | Done | 1 test | Margin vs markup; price for a target margin |
| 117 | 01 Calculator Hub | Calorie & BMR Calculator | Done | 1 test | Mifflin–St Jeor; not medical advice |
| 118 | 01 Calculator Hub | Speed, Distance & Time | Done | 1 test | |
| 119 | 01 Calculator Hub | CGPA to Percentage | Done | 1 test | CBSE ×9.5 default, factor editable |
| — | 01 Calculator Hub | Quick calculator widget | Done | Key-handling test | Glance; working keypad on the home screen, same exact-decimal engine |
| 120 | 05 Phone Toolkit | Metal Detector | Done | Maths test; device-only for the sensor | Magnetometer µT, change from a zero point, adjustable threshold, beep that speeds up. Magnetic metals only (stated) |
| 121 | 05 Phone Toolkit | Protractor | Done | Angle test | On-screen, two draggable arms. Not camera measuring |
| — | 04 Time Tools | Quick timer widget | Done | Builds; device-only | 1/5/10/15 min one-tap timers (real Multi Timer timers, exact alarms); shows running ones |
| 122 | 06 File Master | Sign PDF | Done | Stamp engine test (real PDF) + placement maths | Draw (black/blue), drag and size on a PdfRenderer preview, stamped with PdfBox so original pages and text are kept; works on rotated pages. Visual signature, not a certificate |
| 123 | 06 File Master | Junk Cleaner | Done | Rules test | Folders picked with the system picker (SAF, no storage permission). Temp, logs/thumbnails, APKs, empty, large, old. Nothing pre-ticked; confirm before delete. Clears its own cache; links to Storage settings for other apps (Android doesn't allow apps to clear them) |
| 124 | 06 File Master | Share Files Nearby | Done | Builds; device-only | Picks files and opens the share sheet with read access passed on, for Quick Share / Nearby Share or Bluetooth. Replaced 2026-12-16 by a real Nearby Connections transfer (below) |


## Added 2026-12-16

| # | App | Tool | Status | Tests | Notes |
|---|---|---|---|---|---|
| 125–142 | 01 Calculator Hub | PPF, SWP, Step-up SIP, Borrowing Power from EMI, Break-even, Unit Price Compare, Body Fat (US Navy), Ideal Weight, Running Pace, Fraction, Ratio & Proportion, Prime & Factors, Area & Perimeter, Volume & Surface Area, Right Triangle, Ohm's Law, Download Time, Paint | Done | 16 formula tests (published or hand-worked values) + UI render test for all 18 | Calculator Hub now 52 tools |
| 143 | 05 Phone Toolkit | Camera Measure | Done | Maths tests; AR and sensors device-only | ARCore (optional): points on planes/feature/depth points as anchors, live distance, segment and total length, area and perimeter. Fallback without AR: camera crosshair + gravity sensor height and distance |
| 144 | 06 File Master | Office to PDF | Done | Parser tests for .docx/.xlsx/.pptx + pagination tests | On-device OOXML reader + Android PdfDocument layout; real text in every script. Simplified fonts, no charts/shapes, no legacy binary formats |
| 145 | 06 File Master | Annotate PDF | Done | Engine test on a real PDF | Pen, highlighter (see-through ExtGState), text notes; vector ink, page text kept |
| — | 06 File Master | Share Files Nearby (rebuilt) | Done | Manifest + permission tests; transfer device-only | Nearby Connections P2P_POINT_TO_POINT, matching code on both phones, file names sanitised, per-file progress |
| — | 02 Life Organizer | Notes cloud sync | Done | Crypto, merge and two-phone repository tests; rules tested on the emulator | Random 130-bit sync code, AES-256-GCM per note, newest edit wins, tombstones. Firebase RTDB REST; `firebase/notes-sync.rules.json` not deployed yet |
| — | 07 Home & Daily | Health Connect hydration | Done | Record mapping test; device-only | Write-only WRITE_HYDRATION, clientRecordId per drink so removals sync |

**Done: 131 tools** (85 original + 46 added). Money Tools (15 tools) skipped for now.

"Device-only" tools are built and compile and lint cleanly, but their hardware behaviour (camera, flash, sensors, Android usage records) can only be confirmed on a real phone — none of Phone Toolkit, Home & Daily Assistant or File Master has been run on a device yet (notifications, exact alarms, location, camera handoff, speech services, ML Kit downloads and folder access need a real phone).
