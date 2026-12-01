# Data

## Core database (`core.db`, every app) — version 1

| Table | Columns | Purpose |
|---|---|---|
| favorite_tools | toolId PK, addedAt | Starred tools |
| recent_tools | toolId PK, lastUsedAt, useCount | Recently used row on the dashboard |
| history_entries | id PK, toolId (idx), summary, detail, payload (JSON), createdAt (idx) | Saved results; same toolId+payload is de-duplicated |

Schemas are exported to `shared/database/schemas/` for migration tests.
**Rule:** every schema change bumps the version and adds a `Migration` to `CoreDatabase.MIGRATIONS`. Destructive migration is never used.

## Preferences (DataStore `user_preferences`)

themeMode, onboardingCompleted, notificationsEnabled, analyticsEnabled, use24HourClock, premiumPurchased, adFreeUntil, languageTag.
A corrupt file falls back to defaults instead of crashing.

## Feature databases

Each app adds its own Room database for tool records.

### Calculator Hub (`calculator_hub.db`) — version 1

| Table | Columns | Notes |
|---|---|---|
| age_profiles | id, name, dob (ISO), createdAt | unique (name, dob) |
| bmi_records | id, measuredAt (idx), heightCm, weightKg, bmi | |
| tariff_profiles | id, name (unique), slabs ("upTo:rate;…;-:rate"), fixedCharge, dutyPercent, updatedAt | save by name = update |
| currency_rates | code PK, name, perBase | replaced in one transaction |
| currency_meta | id=0, provider, base, rateDate, fetchedAt | |

## Deletion

Settings → Delete all my data: cancels reminders, clears history/favourites/recents, calls the app's `AppDataEraser`, resets preferences.

### Life Organizer (`life_organizer.db`) — version 1

notes · sticky_notes · tasks · habits + habit_checks (cascade) · planner_blocks · planner_goals · planner_categories ·
reminders · shopping_lists + shopping_items (cascade) · grocery_items · grocery_staples · grocery_categories ·
clips (unique text) · scans · voice_notes · documents. Audio and PDFs live in app-private `files/voice` and `files/documents`;
the tables hold file names only. "Delete all my data" clears every table, deletes those folders and refreshes the widget.

### Time Tools (`time_tools.db`) — version 1

world_clocks · timers (endsAtWall while running) · alarms (day bit mask, snoozedUntil) · pomodoro_sessions · birthdays (year optional) ·
anniversaries · countdowns · events · milestones · streak_activities + streak_checks (cascade) · stopwatch (single row).
The current Pomodoro run is in private SharedPreferences so the alarm receiver can update it without the UI.
Alarms/timers use AlarmManager and are re-armed by `RescheduleReceiver`; birthday/anniversary/event reminders use the shared WorkManager scheduler.

### Phone Toolkit (`phone_toolkit.db`) — version 1

speed_results (down/up Mbps, ping, jitter, network type, server code, bytes used) · sound_sessions (avg/max/min dB, duration) ·
saved_colors (ARGB) · ruler_measurements (mm).
Calibration (level offsets, sound-meter offset, ruler factor) lives in DataStore `calibration`. "Delete all my data" clears both.
Data usage, screen time and storage figures are read live from Android and never copied into the database.

### Home & Daily Assistant (`home.db`) — version 1

water_logs (ml, date) · medicines (name, user-typed dose, times, weekdays, start/end) · dose_logs (Taken/Skipped per medicine, date, time; missed doses are simply unmarked) ·
recipes · recipe_ingredients · inventory_items · plants · plant_waterings · laundry_timers · parking (optional lat/lng, floor, slot, meter end) ·
warranties (receipt file name) · returns (deadline, status).
Child tables (dose_logs, recipe_ingredients, plant_waterings) cascade on delete. Water goal and reminder settings live in DataStore `water`;
receipts live in app-private `files/receipts`. "Delete all my data" cancels every reminder and laundry alarm, then clears the database, the DataStore and the receipts.
Reminders use the shared WorkManager scheduler (keys `water-HHmm`, `med-<id>-HHmm`, `plant-<id>`, `warranty-<id>`, `return-<id>`, `park-<id>`); laundry timers use AlarmManager and are re-armed by `LaundryRescheduleReceiver`.

### File Master (`file_master.db`) — version 1

saved_texts (kind ocr|speech, title, text, language) · folders (tree URI the user granted, name).
Working copies and results live in `cache/output` (and `cache/camera` for OCR photos). "Delete all my data" releases folder access, clears both tables and empties the cache.
