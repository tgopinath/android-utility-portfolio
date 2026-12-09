# Releasing Siege Lines

Version **1.0.0** (Android versionCode **1**), package `com.baniantreee.siegelines`, portrait, ARM64, IL2CPP, minimum Android 8.0 (API 26). **v1.0 ships with no ads and no in-app purchases.**

## 1. One-time setup
1. In Unity Hub, open **Installs → ⚙ on 6000.6.12f1 → Add modules → Android Build Support**, and tick **OpenJDK** and **Android SDK & NDK Tools**.
2. To make a build Google Play accepts, create an upload keystore once and keep it safe (if you lose it, you can't update the app):
   ```bash
   keytool -genkeypair -v -keystore ~/siegelines-upload.keystore -alias siegelines -keyalg RSA -keysize 2048 -validity 10000
   ```

## 2. Build
Every build first applies the project settings, bakes the 100 campaign levels and bakes the app icon.

- **APK to install on your own phone (debug-signed):**
  ```bash
  Tools/unity.sh apk
  ```
  Output: `Builds/Android/SiegeLines-1.0.0.apk`. Install it with `adb install -r Builds/Android/SiegeLines-1.0.0.apk`.
- **AAB for Google Play (release-signed):** set these variables in your shell (never commit them), then run the bundle build:
  ```bash
  export SIEGE_KEYSTORE=~/siegelines-upload.keystore SIEGE_KEYSTORE_PASS=… SIEGE_KEY_ALIAS=siegelines SIEGE_KEY_PASS=…
  /Applications/Unity/Hub/Editor/6000.6.12f1/Unity.app/Contents/MacOS/Unity -batchmode -quit -projectPath . -buildTarget Android -executeMethod SiegeLines.EditorTools.BuildScript.BuildAndroidBundle -logFile Logs/build.log
  ```

For every later upload, raise `GameConfig.Version` and `GameConfig.VersionCode` in `Assets/Scripts/Core/GameConfig.cs`.

## 3. Before each release
```bash
Tools/unity.sh test       # 77 edit-mode tests: rules, AI, all 100 levels winnable, saves, economy, performance budgets
Tools/unity.sh playtest   # 65 play-mode tests: the real game driven like a player, screens, audio, resume, layout on 3 screen shapes
```
Both must pass. If `BakedCampaign_LoadsInstantly_AndMatchesTheGenerator` fails, run `Tools/unity.sh bake`. If you changed the level generator on purpose, bump `Campaign.GeneratorVersion`.

### On a real phone
- [ ] First launch: splash → menu → daily reward pops up → Play starts the training battle.
- [ ] Drag, sweep and double-tap feel right with a finger; the send-range ring and path preview show.
- [ ] Sound, music and vibration work, and each can be turned off in Settings.
- [ ] Press Home mid-battle, swipe the app away, reopen it: "Continue your battle?" restores it.
- [ ] Android back button: pauses in battle, closes panels, asks before quitting on the menu.
- [ ] Notch or punch-hole phones: nothing sits under the cutout.
- [ ] A 10-minute session holds a smooth frame rate, and the phone doesn't get hot.

## 4. Google Play listing
Assets are in `Docs/store/`: `icon-512.png` (Play icon), `icon-1024.png`, and five 1080×1920 screenshots (`store-1-menu` … `store-5-shop`). Play also asks for a 1024×500 feature graphic, which isn't made yet.

**Short description (≤80 chars):** Drag to send troops, capture towers and conquer 100 hand-tuned battlefields.

**Full description:**
Command your army in fast, satisfying real-time sieges. Drag from your castle to send troops, sweep across several buildings to launch a combined attack, and double-tap to upgrade. Towers shoot passing enemies, columns clash mid-field, and every building you take grows your army.

• 100 campaign levels across six worlds, from Green Vale to Ember Rift
• Earn up to three stars per level, plus a new daily challenge every day
• Quick battles against Easy, Medium or Hard commanders
• Up to three rival armies, who also fight each other
• Trophies, a daily login reward, and cosmetic team colours and helmets
• Plays fully offline. Your progress saves automatically, even mid-battle

**Category:** Strategy. **Content rating:** answer the questionnaire as cartoon fantasy violence with no blood (soldiers turn into small blocks); expected rating Everyone / PEGI 7.

### Data safety form (v1.0)
- **Data collected:** none. **Data shared:** none. **Contains ads:** no. **In-app purchases:** no.
- The game makes no network requests. There's no analytics (Unity Analytics was removed), no ad SDK and no Unity Purchasing/Services. The only permission is vibration.
- Progress is stored only on the device, in the app's private storage.
- If you add ads in a later version, an ad SDK collects device identifiers and ad interactions. You would then need to update this form, add a privacy policy URL, and show the SDK's consent prompt.

## 5. Adding rewarded ads in a later version (optional)
v1.0 has none: the default provider is `NoRewardedAds`, so no ad button ever appears, in the editor too. The opt-in spots are already wired: double coins on the result screen and double login reward. They talk to `IRewardedAds` in `Assets/Scripts/Services/Ads.cs`. To add a network later:
1. Choose a network and create the app there, so you have an app ID and a rewarded ad-unit ID.
2. Add the network's Unity package. Write a small `IRewardedAds` provider class that wraps it, and set `Ads.Provider` at startup.
3. The buttons appear automatically once `IsReady` is true. There are no forced ads.
