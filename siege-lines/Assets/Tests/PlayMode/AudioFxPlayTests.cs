using System.Collections;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using SiegeLines.Services;
using SiegeLines.UI;
using UnityEngine;
using UnityEngine.TestTools;
using UnityEngine.UI;

namespace SiegeLines.Tests
{
    /// <summary>Phase 6: sounds fire on the right moments, settings mute them, music follows the screens, FX appear.</summary>
    public class AudioFxPlayTests
    {
        GameFlow flow;
        AudioService audio;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && GameFlow.Instance == null; i++) yield return null;
            flow = GameFlow.Instance;
            audio = AudioService.Instance;
            Assert.IsNotNull(audio, "GameRoot starts the audio service");
            Time.timeScale = 1f;
            Settings.ResetAll();
            Settings.TutorialDone = true;
            flow.ResultDelay = 0.2f;
            flow.ShowMenu();
            yield return Wait(() => false, 0.35f);
        }

        [TearDown] public void After() { Time.timeScale = 1f; }

        static IEnumerator Wait(System.Func<bool> cond, float seconds)
        {
            float until = Time.realtimeSinceStartup + seconds;
            while (!cond() && Time.realtimeSinceStartup < until) yield return null;
        }

        static Transform Find(Transform root, string name)
        {
            if (root.name == name) return root;
            foreach (Transform c in root) { var f = Find(c, name); if (f != null) return f; }
            return null;
        }

        IEnumerator Win()
        {
            var m = flow.Matches.Match;
            Time.timeScale = 4f;
            float until = Time.realtimeSinceStartup + 6f;
            while (!m.Ended && Time.realtimeSinceStartup < until) { foreach (var b in m.Buildings) if (b.Owner >= 2) b.Owner = Owners.Player; yield return null; }
            Time.timeScale = 1f;
            yield return Wait(() => flow.State == FlowState.Result, 3f);
        }

        Building Hq() => flow.Matches.Match.Buildings.Find(b => b.Owner == Owners.Player);

        Building NearNeutral(Building from)
        {
            Building best = null; float d = float.MaxValue;
            foreach (var b in flow.Matches.Match.Buildings)
                if (b.Owner == Owners.Neutral && Match.InRange(from, b)) { float x = (b.Position - from.Position).sqrMagnitude; if (x < d) { d = x; best = b; } }
            return best;
        }

        [UnityTest]
        public IEnumerator Music_IsRenderedInTheBackground_AndFollowsTheScreens()
        {
            yield return Wait(() => audio.MusicReady, 15f);
            Assert.IsTrue(audio.MusicReady, "both loops finish rendering");
            flow.ShowMenu();
            yield return null;
            Assert.AreEqual(MusicBank.Track.Menu, audio.CurrentTrack);
            flow.PlayCampaign(1);
            yield return null;
            Assert.AreEqual(MusicBank.Track.Battle, audio.CurrentTrack);
            yield return Wait(() => false, 1.2f);
            float full = audio.MusicLevel;
            Assert.Greater(full, 0.2f, "battle music fades in");
            flow.PauseGame();
            yield return Wait(() => false, 1.2f);
            Assert.Less(audio.MusicLevel, full * 0.6f, "pausing lowers the music");
            flow.Resume();
            yield return Win();
            Assert.IsNull(audio.CurrentTrack, "music gives way to the victory sting");
        }

        [UnityTest]
        public IEnumerator Effects_PlayOnTheMomentsThatMatter()
        {
            flow.PlayCampaign(1);
            yield return null;
            int send = audio.Played(Sfx.Send), cap = audio.Played(Sfx.Capture), click = audio.Played(Sfx.Click), up = audio.Played(Sfx.Upgrade);
            int pulses = Haptics.Pulses;
            var hq = Hq(); hq.Troops = 60f;
            var t = NearNeutral(hq);
            var c = flow.Matches.Controls;
            c.PointerDown(hq.Position, Time.unscaledTime); c.PointerMove(t.Position); c.PointerUp(t.Position, Time.unscaledTime);
            Assert.AreEqual(send + 1, audio.Played(Sfx.Send));
            yield return Wait(() => t.Owner == Owners.Player, 8f);
            yield return null;
            Assert.AreEqual(cap + 1, audio.Played(Sfx.Capture), "capture fanfare");
            Assert.Greater(Haptics.Pulses, pulses, "and a buzz");

            hq.Troops = 30f;
            float now = Time.unscaledTime;
            c.PointerDown(hq.Position, now); c.PointerUp(hq.Position, now + 0.05f);
            c.PointerDown(hq.Position, now + 0.15f); c.PointerUp(hq.Position, now + 0.2f);
            Assert.AreEqual(up + 1, audio.Played(Sfx.Upgrade));
            yield return null;
            Assert.Greater(flow.Matches.Effects.SparklesSpawned, 0, "upgrade sparkle");

            Find(flow.Hud.transform, "Pause").GetComponent<Button>().onClick.Invoke();
            Assert.AreEqual(click + 1, audio.Played(Sfx.Click), "buttons click");
        }

        [UnityTest]
        public IEnumerator SoundAndVibrationSettings_Silence_Everything()
        {
            Settings.Sound = false;
            Settings.Vibration = false;
            flow.PlayCampaign(1);
            yield return null;
            int total = 0;
            foreach (Sfx s in System.Enum.GetValues(typeof(Sfx))) total += audio.Played(s);
            int pulses = Haptics.Pulses;
            var hq = Hq(); hq.Troops = 60f;
            var t = NearNeutral(hq);
            var c = flow.Matches.Controls;
            c.PointerDown(hq.Position, Time.unscaledTime); c.PointerMove(t.Position); c.PointerUp(t.Position, Time.unscaledTime);
            yield return Wait(() => t.Owner == Owners.Player, 8f);
            int after = 0;
            foreach (Sfx s in System.Enum.GetValues(typeof(Sfx))) after += audio.Played(s);
            Assert.AreEqual(total, after, "no sound with Sound off");
            Assert.AreEqual(pulses, Haptics.Pulses, "no vibration with Vibration off");
        }

        [UnityTest]
        public IEnumerator SettingsToggles_FlipAndRemember()
        {
            flow.OpenSettings();
            yield return Wait(() => false, 0.35f);
            Find(flow.SettingsPanel.transform, "Music").GetComponent<Button>().onClick.Invoke();
            Assert.IsFalse(Settings.Music);
            StringAssert.EndsWith("off", Find(flow.SettingsPanel.transform, "Music").Find("Content/Label").GetComponent<Text>().text);
            Assert.IsNull(audio.CurrentTrack, "music stops at once");
            Find(flow.SettingsPanel.transform, "Music").GetComponent<Button>().onClick.Invoke();
            Assert.IsTrue(Settings.Music);
            Find(flow.SettingsPanel.transform, "Sound").GetComponent<Button>().onClick.Invoke();
            Assert.IsFalse(Settings.Sound);
        }

        [UnityTest]
        public IEnumerator AttractBattle_BehindTheMenu_IsSilent()
        {
            flow.ShowMenu();
            int before = 0;
            foreach (Sfx s in System.Enum.GetValues(typeof(Sfx))) if (s != Sfx.Click && s != Sfx.Toast) before += audio.Played(s);
            Time.timeScale = 6f;
            yield return Wait(() => false, 2f);
            Time.timeScale = 1f;
            int after = 0;
            foreach (Sfx s in System.Enum.GetValues(typeof(Sfx))) if (s != Sfx.Click && s != Sfx.Toast) after += audio.Played(s);
            Assert.AreEqual(before, after);
        }

        [UnityTest]
        public IEnumerator Worlds_HaveSceneryAndWeather_VictoryHasConfetti()
        {
            Progress.UnlockThrough(100);
            flow.PlayCampaign(40); // Frostpeak
            yield return null;
            Assert.IsNotNull(GameObject.Find("Scenery"));
            var weather = GameObject.Find("Weather");
            Assert.IsNotNull(weather, "snow falls in Frostpeak");
            yield return Wait(() => false, 0.3f);
            Assert.Greater(weather.GetComponent<ParticleSystem>().particleCount, 10);
            flow.PlayCampaign(10); // Green Vale: clear skies
            yield return null;
            Assert.IsNull(GameObject.Find("Weather"));
            yield return Win();
            Assert.IsTrue(flow.Result.ConfettiFalling);
        }

        [UnityTest]
        public IEnumerator Screens_CaptureWorldsForReview()
        {
            Progress.UnlockThrough(100);
            int[] levels = { 25, 45, 62, 75, 92 };
            string[] names = { "fx-1-desert.png", "fx-2-snow.png", "fx-3-forest.png", "fx-4-industrial.png", "fx-5-volcanic.png" };
            for (int i = 0; i < levels.Length; i++)
            {
                flow.PlayCampaign(levels[i]);
                Time.timeScale = 3f;
                yield return Wait(() => false, 1.8f);
                Time.timeScale = 1f;
                yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, names[i], null);
            }
            flow.PlayCampaign(3);
            yield return null;
            yield return Win();
            yield return Wait(() => false, 0.9f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "fx-6-confetti.png", null);
        }
    }
}
