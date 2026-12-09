# Siege Lines

An original low-poly, real-time territory-conquest strategy game for Android, built in Unity 6 (C#).
You send troops from your bases along routes to capture neutral and enemy buildings. You win when every enemy base is yours.

## Status
| Phase | Scope | State |
|---|---|---|
| 1 | Project setup and architecture | Done: compiles on Unity 6000.6.12f1, tests pass |
| 2 | Core gameplay | Done: simulation, AI, touch controls; 26 edit-mode + 10 play-mode tests pass |
| 3 | Physics and interactions | Done: routes around buildings, mid-route clashes, debris/shockwave/shake; 38 edit-mode + 15 play-mode tests pass |
| 4 | UI/UX | Done: splash, menu over a live AI battle, HUD, pause, results, settings, tutorial; 38 edit-mode + 35 play-mode tests pass |
| 5 | Levels and progression | Done: 100-level campaign (5 hand-made, 95 generated and checked for fairness), stars, level select, daily challenge, quick battle; 49 edit-mode + 43 play-mode tests pass |
| 6 | Audio and visual effects | Done: synthesised SFX and music, vibration, themed scenery and weather, upgrade sparkle, confetti; 55 edit-mode + 50 play-mode tests pass |
| 7 | Save/load and offline | Done: one checksummed save file with backup and atomic writes, PlayerPrefs migration, battle resume after the app closes, lifetime stats; no network use; 64 edit-mode + 55 play-mode tests pass |
| 8 | Monetization | Done: coins, 7-day login reward, 16 trophies, cosmetics shop. **v1.0 ships without ads or purchases**; opt-in rewarded-ad spots are ready for a later version |
| 9 | Performance | Done: campaign baked at build time, daily built in the background, zero garbage in the battle loop (sim and AI), routes prebuilt per level, adaptive quality tiers, 60/30 fps policy |
| 10 | Testing and APK | Release-ready except the build: v1.0.0, app icon, 64-bit, store screenshots, release guide (`Docs/RELEASE.md`); 77 edit-mode + 66 play-mode tests pass. **The APK needs Unity's Android Build Support module** |

## Modes
- **Campaign:** 100 levels in six worlds (Green Vale, Sunscorch Dunes, Frostpeak, Deepwood, Iron Works, Ember Rift). Levels 1–5 are hand-made in `Assets/Resources/Levels/*.json` and each teaches one idea. Levels 6–100 are generated from the level number, with more neutrals, more towers, and stronger and more numerous enemies (up to three). Every generated layout is simulated with a Hard AI playing your side, and kept only if it wins within 5 minutes; if no layout passes, the generator gives you a bigger head start. Levels unlock in order.
- **Stars:** 1 for winning, 2 for winning within par (the reference run's time plus 30%), 3 for that without losing a building. The best result is kept.
- **Daily challenge:** one shared map per calendar day, with a streak counter.
- **Quick battle:** a fresh generated map at the difficulty set in Settings.

## Screens
- **Menu:** Play (the first time, a short training battle; after that, the campaign from your next level), Levels, Quick battle, Daily, How to play, Settings. An AI-vs-AI battle plays behind it.
- **Levels:** world sections with level tiles showing stars, padlocks on locked levels (tapping one says what opens it), and the next level pulsing.
- **In battle:** pause, a strength bar (each side's share of all troops), the battle clock, the troops-per-send picker (25/50/75/100 %), and a hint when a send fails.
- **Pause:** resume, restart, settings, leave. **Result:** stats, next battle or try again, replay, home.
- **Settings:** difficulty, troops per send, send-range ring on/off, replay tutorial, reset everything.

## How to play
- Drag from one of your buildings to another building to send half its troops. Sweep across more of your buildings on the way to add them to the attack.
- Release on one of your own buildings to reinforce it.
- Double-tap one of your buildings to upgrade it (costs 10 troops, then 20).
- While you hold a building, a ring shows how far it can send. The aimed line shows the exact path, which bends around buildings in the way.
- Columns from rival sides that meet on the field fight on the spot: both lose the smaller column's size.
- Attackers beat defenders one for one, divided by the building's defence (towers 1.5×, HQ 1.3×). Towers and HQs shoot passing enemy troops. You win when the enemy has no buildings and no troops left.

## Requirements
- Unity 6 LTS (6000.x) from Unity Hub, with the **Android Build Support** module (OpenJDK, Android SDK and NDK).
- A free Unity account to activate the Personal licence.

## Running
- **In the editor:** open the folder in Unity Hub. On first load the `Siege Lines → Apply Project Setup` step runs by itself. It creates `Assets/Scenes/Main.unity` and sets the Android settings. Then press Play. The scene can stay empty because the game builds itself at runtime (`GameRoot`).
- **From the command line:**
  - `Tools/unity.sh test`: compile and run the edit-mode tests. Results go to `Logs/tests.xml`.
  - `Tools/unity.sh playtest`: boot the real game and drive it in play mode. Results go to `Logs/playtests.xml`, and rendered frames go to `Logs/phase2-gameplay.png`, `Logs/phase3-physics.png` and `Logs/ui-*.png` (one per screen).
  - `Tools/unity.sh apk`: build `Builds/Android/SiegeLines-<version>.apk`.

## Release signing
A build without signing settings uses the debug key. That's fine for installing on your own device, but Google Play won't accept it. For a Play build, set these environment variables (never commit them):
`SIEGE_KEYSTORE`, `SIEGE_KEYSTORE_PASS`, `SIEGE_KEY_ALIAS`, `SIEGE_KEY_PASS`.
Build an AAB with `-executeMethod SiegeLines.EditorTools.BuildScript.BuildAndroidBundle`.

## Folder structure
```
Assets/
  Editor/            project setup and command-line build (editor only)
  Resources/Shaders/ custom shaders (LowPoly, Line, UnlitFx); in Resources so builds include them
  Resources/Levels/  campaign level JSON (Phase 5)
  Scripts/Core/      bootstrap, config, events, pooling, procedural mesh/art, materials
  Scripts/Gameplay/  buildings, troops, match rules (Phase 2+)
  Scripts/AI/        enemy AI (Phase 2+)
  Scripts/UI/        screens built from code with uGUI (Phase 4)
  Scripts/Services/  ads, store, haptics, audio (Phases 6–8)
  Tests/EditMode/    NUnit tests
Tools/               command-line helpers
Docs/                design notes
```

## Architecture
- **Code-built content.** Buildings, soldiers, terrain and props are original meshes. `MeshBuilder` and `ArtFactory` generate them at runtime, so nothing needs importing. All art uses one flat-shaded shader. Vertex alpha marks the parts that take the owner's team colour, which goes in through a `MaterialPropertyBlock`.
- **Soldiers** are drawn with GPU instancing, using one material per owner.
- **Pooling.** `Pool<T>` handles plain objects (squads, orders); `GameObjectPool` handles effects and lines.
- **Simulation first.** `Match` is plain C# with fixed 1/30 s steps, so whole games run in edit-mode tests. `MatchView` only draws it and `InputController` only issues commands to it.
- **Movement physics (gameplay).** Routes bend around buildings and are shared by both directions, so columns heading at each other meet. Opposing squads within 0.32 units fight, found with a uniform grid rebuilt each tick without allocating. All of this is inside the deterministic sim.
- **Visual physics (no gameplay effect).** `EffectsView` runs pooled debris with gravity, ground bounce, friction and spin, drawn GPU instanced, plus capture shockwaves. `CameraShake` is trauma-based and always settles back to its rest pose.
- **AI.** `AiController` defends, upgrades, stages troops forward and attacks the best target for its cost. Difficulty sets how often it thinks, the margin it wants and how many buildings it combines. It is seeded, so games replay the same way.
- **UI.** Every screen is built in code with uGUI on its own camera, so camera shake never moves it. All sprites and icons are drawn at runtime from signed-distance shapes. `GameFlow` is the screen state machine (splash → menu → battle → pause/result), and also handles the Android back button and safe areas. Each button is made through `Ui.Button`, which needs a real action; a test checks that no button is a placeholder.
- **Audio.** Every sound effect and both music loops are synthesised in code (`Services/Synth.cs`) from oscillators, noise, envelopes and a low-pass filter, so there are no audio files. Music renders on a worker thread at startup. `AudioService` plays only what involves the player, throttles repeats, varies pitch, ducks the music while paused, and keeps the menu's background battle silent. `Haptics` uses Android's VibrationEffect.
- **Scenery and weather.** `Scenery` places seeded props for each world, clear of buildings and routes, merged into one mesh (one draw call). `Weather` adds a particle system per world: snow, embers, sand or leaves.
- **Saving.** `SaveSystem` writes one JSON file (`siegelines.save` in the app's private storage) with a SHA-256 checksum. Each write goes to a temp file that is then swapped in, and the previous good file becomes `siegelines.save.bak`. A damaged or edited main file falls back to the backup; if both are damaged, the game starts fresh without crashing. Saves happen shortly after any change and always when the app goes to the background or quits.
- **Resume.** When the app closes mid-battle, the whole battle is saved: buildings, marching squads, half-sent orders, the clock, and the stats that decide stars. It is also saved every 10 seconds in case the app is killed. The next launch asks "Continue your battle?" and restores it paused. Tutorial battles aren't saved, and finished or abandoned battles are discarded.
- **Offline.** The game makes no network calls. The unused Unity Analytics package was removed, so nothing is collected.
- **Economy.** Coins come from playing: wins (more for stars and first clears), the daily challenge, the 7-day login calendar and trophies. They're spent only on looks: team colours and helmets. Nothing for sale changes how a battle plays.
- **Ads.** v1.0 has none. The opt-in rewarded spots (double coins, double login reward) talk to `IRewardedAds`, whose default `NoRewardedAds` is never ready, so no ad button appears anywhere. Tests plug in `SimulatedRewardedAds` to exercise the flow. Unity Purchasing and Services were removed too.
- **Performance.** All 100 campaign levels are baked at build time (`Tools/unity.sh bake`, also run by every build) into `Resources/Levels/campaign_baked.json`, so opening a level costs ~3 ms instead of running fairness simulations on the phone. A test fails if the bake goes stale. Today's daily challenge is built on a worker thread while you're on the menu. The battle loop allocates nothing: pooled squads and orders, cached routes, a reused sort comparer, and HUD text that only changes when its numbers do. `PerformanceGovernor` runs battles at 60 fps and menus at 30 fps to save battery. If a battle can't hold ~45 fps it steps down: hard shadows, then no shadows and lighter weather, then 75% resolution. The tier is remembered per device.
- **Decoupling.** `GameEvents` lets gameplay, UI, audio and achievements react without referencing each other.

## Dependencies and licences
| Dependency | Source | Licence |
|---|---|---|
| Unity 6 engine, uGUI | Unity Technologies | Unity Personal / Unity Companion License |
| 3D models, textures, icons | Generated in code by this project | Original, owned by the project |
| Fonts | Unity's built-in LegacyRuntime font | Shipped with Unity |
| Sound effects, music | Synthesised in code by this project | Original, owned by the project |

If later phases add free assets (for example from Kenney or Poly Pizza), each one is listed here with its licence (CC0 / CC-BY and the attribution text).
