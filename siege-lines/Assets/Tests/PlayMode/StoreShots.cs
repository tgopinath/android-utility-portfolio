using System.Collections;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using SiegeLines.UI;
using UnityEngine;
using UnityEngine.TestTools;

namespace SiegeLines.Tests
{
    /// <summary>Phase 10: Google Play screenshots (1080×1920) taken from the running game.</summary>
    public class StoreShots
    {
        static IEnumerator Wait(float s) { float u = Time.realtimeSinceStartup + s; while (Time.realtimeSinceStartup < u) yield return null; }
        static IEnumerator Shot(string name) => GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 1080, 1920, "store-" + name + ".png", null);

        [UnityTest]
        public IEnumerator Capture()
        {
            for (int i = 0; i < 120 && GameFlow.Instance == null; i++) yield return null;
            var flow = GameFlow.Instance;
            Settings.ResetAll();
            Settings.TutorialDone = true;
            Progress.UnlockThrough(31);
            for (int n = 1; n <= 30; n++) Progress.Record(n, n % 5 == 0 ? 2 : 3);
            Wallet.Add(1850);
            Cosmetics.Apply();

            flow.ShowMenu();
            yield return Wait(2f);
            yield return Shot("1-menu");

            // a lively battle: columns from both sides crossing the middle
            flow.PlayCampaign(31);
            var m = flow.Matches.Match;
            var me = new SiegeLines.AI.AiController(m, Owners.Player, Difficulty.Hard, 3);
            Time.timeScale = 2f;
            float until = Time.realtimeSinceStartup + 6f;
            while (Time.realtimeSinceStartup < until && m.Squads.Count < 18) { me.Tick(Time.deltaTime); yield return null; }
            Time.timeScale = 0.2f;
            yield return Wait(0.3f);
            yield return Shot("2-battle");
            Time.timeScale = 1f;

            flow.ShowLevels();
            yield return Wait(0.8f);
            yield return Shot("3-campaign");

            flow.PlayCampaign(31);
            yield return null;
            var m2 = flow.Matches.Match;
            Time.timeScale = 4f;
            until = Time.realtimeSinceStartup + 6f;
            while (!m2.Ended && Time.realtimeSinceStartup < until) { foreach (var b in m2.Buildings) if (b.Owner >= 2) b.Owner = Owners.Player; yield return null; }
            Time.timeScale = 1f;
            yield return Wait(flow.ResultDelay + 1.8f);
            yield return Shot("4-victory");

            flow.ShowShop();
            yield return Wait(0.6f);
            yield return Shot("5-shop");
            Assert.Pass("store screenshots written to Logs/store-*.png");
        }
    }
}
