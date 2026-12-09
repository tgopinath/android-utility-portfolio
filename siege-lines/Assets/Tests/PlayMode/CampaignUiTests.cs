using System.Collections;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using SiegeLines.UI;
using UnityEngine;
using UnityEngine.TestTools;
using UnityEngine.UI;

namespace SiegeLines.Tests
{
    /// <summary>Phase 5: campaign, level select, stars, daily challenge, quick battle.</summary>
    public class CampaignUiTests
    {
        GameFlow flow;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && GameFlow.Instance == null; i++) yield return null;
            flow = GameFlow.Instance;
            Time.timeScale = 1f;
            Settings.ResetAll();
            Settings.TutorialDone = true;
            flow.ResultDelay = 0.2f;
            flow.ShowMenu();
            yield return Settle();
        }

        [TearDown] public void After() { Time.timeScale = 1f; }

        static IEnumerator Settle()
        {
            float until = Time.realtimeSinceStartup + UiScreen.FadeTime + 0.15f;
            while (Time.realtimeSinceStartup < until) yield return null;
        }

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

        static void Tap(Component screen, string name)
        {
            var t = Find(screen.transform, name);
            Assert.IsNotNull(t, $"'{name}' exists on {screen.name}");
            var b = t.GetComponent<Button>();
            Assert.IsTrue(b != null && b.IsInteractable() && b.gameObject.activeInHierarchy, $"'{name}' can be tapped");
            b.onClick.Invoke();
        }

        IEnumerator WinFast()
        {
            var m = flow.Matches.Match;
            Time.timeScale = 4f;
            float until = Time.realtimeSinceStartup + 6f;
            while (!m.Ended && Time.realtimeSinceStartup < until)
            {
                foreach (var b in m.Buildings) if (b.Owner >= 2) b.Owner = Owners.Player;
                yield return null;
            }
            Time.timeScale = 1f;
            Assert.IsTrue(m.PlayerWon);
            yield return Wait(() => flow.State == FlowState.Result, 3f);
            flow.Result.Finish();
        }

        [UnityTest]
        public IEnumerator LevelSelect_ShowsAllHundredLevels_LockedOnesExplainThemselves()
        {
            Tap(flow.Menu, "Levels");
            yield return Settle();
            Assert.AreEqual(FlowState.Levels, flow.State);
            Assert.AreEqual(100, flow.Levels.TileCount);
            Assert.IsTrue(Find(flow.Levels.transform, "Level 2").Find("Lock").gameObject.activeSelf, "level 2 starts locked");
            Tap(flow.Levels, "Level 2");
            yield return null;
            StringAssert.Contains("Beat level 1", flow.Toast.Current);
            Assert.AreEqual(FlowState.Levels, flow.State);
            Tap(flow.Levels, "Level 1");
            yield return Settle();
            Assert.AreEqual(FlowState.Playing, flow.State);
            Assert.AreEqual(1, flow.CurrentLevel.campaign);
        }

        [UnityTest]
        public IEnumerator LevelSelect_BackReturnsToMenu()
        {
            Tap(flow.Menu, "Levels");
            yield return Settle();
            Tap(flow.Levels, "Back");
            yield return Settle();
            Assert.AreEqual(FlowState.Menu, flow.State);
            flow.ShowLevels();
            yield return Settle();
            flow.Back();
            Assert.AreEqual(FlowState.Menu, flow.State, "Android back too");
        }

        [UnityTest]
        public IEnumerator WinningALevel_SavesStars_UnlocksTheNext_AndTheMenuMovesOn()
        {
            Tap(flow.Menu, "Play");
            yield return Settle();
            Assert.IsTrue(flow.Hud.IntroVisible, "the level intro shows its star goals");
            yield return WinFast();
            Assert.AreEqual(3, flow.LastStars, "won fast without losing anything");
            Assert.IsTrue(flow.LastStarsImproved);
            Assert.AreEqual(3, Progress.StarsFor(1));
            Assert.AreEqual(3, flow.Result.StarsShown);
            Assert.IsTrue(Progress.IsUnlocked(2));
            Assert.IsTrue(Find(flow.Result.transform, "NewBest").gameObject.activeSelf);

            flow.ShowMenu();
            yield return Settle();
            StringAssert.Contains("Level 2", Find(flow.Menu.transform, "PlaySub").GetComponent<Text>().text);
            flow.ShowLevels();
            yield return Settle();
            Assert.IsFalse(Find(flow.Levels.transform, "Level 2").Find("Lock").gameObject.activeSelf, "level 2 is open");
            var star0 = Find(flow.Levels.transform, "Level 1").Find("Star0").GetComponent<Image>();
            Assert.AreEqual(Theme.Gold, star0.color);
        }

        [UnityTest]
        public IEnumerator Stars_KeepTheBestResult()
        {
            Progress.Record(1, 3);
            flow.PlayCampaign(1);
            yield return Settle();
            Assert.AreEqual(SendResult.Ok, flow.Matches.Match.Send(Owners.Player, 0, 1, 0.1f)); // anything
            // lose a building on purpose, then win: at most 2 stars this time
            var m = flow.Matches.Match;
            Building mine = null;
            foreach (var b in m.Buildings) if (b.Owner == Owners.Neutral) { mine = b; break; }
            mine.Owner = Owners.Player;
            m.Resolve(mine, 2, 999);
            yield return WinFast();
            Assert.LessOrEqual(flow.LastStars, 2);
            Assert.IsFalse(flow.LastStarsImproved);
            Assert.AreEqual(3, Progress.StarsFor(1), "the best result stays");
        }

        [UnityTest]
        public IEnumerator Defeat_GivesNoStars_AndOffersTheLevelList()
        {
            flow.PlayCampaign(1);
            yield return Settle();
            foreach (var b in flow.Matches.Match.Buildings) if (b.Owner == Owners.Player) b.Owner = 2;
            yield return Wait(() => flow.State == FlowState.Result, 3f);
            Assert.AreEqual(0, Progress.StarsFor(1));
            Assert.AreEqual(0, flow.Result.StarsShown);
            Tap(flow.Result, "Secondary");
            yield return Settle();
            Assert.AreEqual(FlowState.Levels, flow.State);
        }

        [UnityTest]
        public IEnumerator Daily_PlaysTodaysChallenge_AndCountsTheStreak()
        {
            Tap(flow.Menu, "Daily");
            yield return Settle();
            Assert.IsTrue(flow.CurrentLevel.IsDaily);
            Assert.AreEqual(System.DateTime.Now.ToString("d MMMM yyyy"), flow.CurrentLevel.subtitle);
            yield return WinFast();
            Assert.IsTrue(Progress.DailyDone(System.DateTime.Now));
            Assert.AreEqual("Back to menu", flow.Result.PrimaryLabel);
            Tap(flow.Result, "Primary");
            yield return Settle();
            Assert.AreEqual(FlowState.Menu, flow.State);
            StringAssert.Contains("day 1", Find(flow.Menu.transform, "Daily").Find("Content/Label").GetComponent<Text>().text);
        }

        [UnityTest]
        public IEnumerator LastLevel_ResultGoesToTheLevelList()
        {
            Progress.UnlockThrough(100);
            flow.PlayCampaign(100);
            yield return Settle();
            Assert.AreEqual(3, flow.CurrentLevel.ai.Count, "the finale has three enemies");
            yield return WinFast();
            Assert.AreEqual("All levels", flow.Result.PrimaryLabel);
            Assert.IsTrue(Progress.CampaignComplete);
        }

        [UnityTest]
        public IEnumerator Screens_CaptureForReview()
        {
            Progress.UnlockThrough(23);
            Progress.Record(3, 3); Progress.Record(7, 2);
            flow.ShowLevels();
            yield return Wait(() => false, 0.6f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "ui-7-levels.png", null);
            flow.PlayCampaign(23);
            yield return Wait(() => false, 1.0f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "ui-8-level-intro.png", null);
            yield return WinFast();
            yield return Wait(() => false, 1.6f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "ui-9-stars.png", null);
        }
    }
}
