# Architecture

## Modules and dependencies

```
apps/<app>  ─▶ shared/common-ui ─▶ design-system ─▶ core
                     ├─▶ preferences, database, notifications, ads, analytics
```

- **core** has no Android UI dependencies beyond Compose types for icons. `ToolDefinition`, `AppInfo`, `ToolSearch`, `NumberFormats`, `Validate`.
- **common-ui** is the whole app shell. An app provides three Hilt bindings — `AppInfo`, `ToolContentProvider`, `AdsConfig` — plus optionally `AppDataEraser` (for its own feature database) and its tool screens.
- Each app is a normal `com.android.application` module with its own `applicationId`, version, icon, manifest and signing. Apps never depend on each other.

## Layers inside an app

- `domain/` — pure Kotlin calculation engines (BigDecimal, no Android). All maths is unit-tested here.
- `tools/` — Compose screens. Simple calculators hold form input in `rememberSaveable` (survives rotation and process death) and call the engine; tools with stored records will get a `@HiltViewModel` + repository + Room DAO.
- `di/` — Hilt module.

## Shared behaviour

- **Tool registry**: only finished tools are registered, so the dashboard never shows a dead entry.
- **Search**: offline, ranks title > keyword/alias > description; every word must match (`ToolSearch`).
- **History**: `ToolHost.saveToHistory(summary, detail, payload)`. The payload is JSON of the form inputs; reopening a history item refills the form. Same inputs are de-duplicated.
- **Navigation**: Navigation Compose, routes `home`, `favorites`, `history`, `settings`, `premium`, `privacy`, `tool/{toolId}?historyId=`. Top-level tabs save/restore state.
- **Shared logic**: streak maths (`shared/core/time/StreakMath`) and `MonthCalendar` (design system) are used by Habit Tracker and Daily Streak Counter.
- **Reminders**: `ReminderScheduler` → one unique WorkManager job per reminder key (REPLACE = no duplicates). Times are local wall-clock; `TimeChangeReceiver` reschedules on time-zone/clock change through the app's `ReminderGate`. WorkManager survives reboot. Exact alarms (Alarm Manager tool) will use `AlarmManager` in Time Tools.

## Toolchain (verified 2026-11-26)

Gradle 9.4.1 · AGP 9.2.1 (built-in Kotlin) · Kotlin 2.4.21 · KSP 2.3.14 · Hilt 2.60.1 · Room 2.8.5 ·
Compose BOM 2026.09.00 · compileSdk 37 · targetSdk 36 · minSdk 26 · JDK 25 (Android Studio JBR).

Compose BOM 2026.11.01 needs SDK Platform **37.1**; install it in Android Studio's SDK Manager, then bump `composeBom`.
