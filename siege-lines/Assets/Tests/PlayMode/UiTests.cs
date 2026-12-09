using System.Collections;
using System.Collections.Generic;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using SiegeLines.UI;
using UnityEngine;
using UnityEngine.TestTools;
using UnityEngine.UI;

namespace SiegeLines.Tests
{
    /// <summary>Drives the real screens the way a player taps them.</summary>
    public class UiTests
    {
        GameFlow flow;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && GameFlow.Instance == null; i++) yield return null;
            flow = GameFlow.Instance;
            Assert.IsNotNull(flow, "GameRoot boots the screen flow");
            Time.timeScale = 1f;
            Settings.ResetAll();
            flow.ShowMenu();
            yield return Settle();
        }

        [TearDown]
        public void After() { Time.timeScale = 1f; }

        static IEnumerator Settle()
        {
            float until = Time.realtimeSinceStartup + UiScreen.FadeTime + 0.15f;
            while (Time.realtimeSinceStartup < until) yield return null;
        }

        static Transform Find(Transform root, string name)
        {
            if (root.name == name) return root;
            foreach (Transform c in root) { var f = Find(c, name); if (f != null) return f; }
            return null;
        }

        /// <summary>Taps a button by its object name inside a screen (fails if missing or not tappable).</summary>
        static void Tap(Component screen, string name)
        {
            var t = Find(screen.transform, name);
            Assert.IsNotNull(t, $"button '{name}' exists on {screen.name}");
            var b = t.GetComponent<Button>();
            Assert.IsNotNull(b, $"'{name}' is a button");
            Assert.IsTrue(b.IsInteractable() && b.gameObject.activeInHierarchy, $"'{name}' can be tapped");
            b.onClick.Invoke();
        }

        static IEnumerator WaitFor(System.Func<bool> cond, float seconds = 5f)
        {
            float until = Time.realtimeSinceStartup + seconds;
            while (!cond() && Time.realtimeSinceStartup < until) yield return null;
        }

        void WinNow()
        {
            foreach (var b in flow.Matches.Match.Buildings) if (b.Owner != Owners.Player && b.Owner != Owners.Neutral) b.Owner = Owners.Player;
        }

        /// <summary>
        /// Hands the player every enemy building, then fast-forwards until the enemy's last marching
        /// columns are gone too (by the rules, troops on the move keep a side alive).
        /// </summary>
        IEnumerator WinAndWait()
        {
            var m = flow.Matches.Match;
            Time.timeScale = 4f;
            float until = Time.realtimeSinceStartup + 6f;
            while (!m.Ended && Time.realtimeSinceStartup < until)
            {
                WinNow();
                yield return null;
            }
            Time.timeScale = 1f;
            Assert.IsTrue(m.Ended && m.PlayerWon, "the battle was won");
        }

        void LoseNow()
        {
            foreach (var b in flow.Matches.Match.Buildings) if (b.Owner == Owners.Player) b.Owner = 2;
        }

        // ───────────────────────────── flow ─────────────────────────────

        [UnityTest]
        public IEnumerator Splash_PlaysThenOpensTheMenuOverALiveBattle()
        {
            flow.ShowSplash();
            yield return null;
            Assert.AreEqual(FlowState.Splash, flow.State);
            yield return WaitFor(() => flow.State == FlowState.Menu, SplashScreen.Duration + 1f);
            Assert.AreEqual(FlowState.Menu, flow.State);
            Assert.IsTrue(flow.Menu.IsShown);
            Assert.IsTrue(flow.Matches.IsAttract, "an AI battle plays behind the menu");
            float before = flow.Matches.Match.Elapsed;
            yield return WaitFor(() => false, 0.5f);
            Assert.Greater(flow.Matches.Match.Elapsed, before, "and it is running");
        }

        [UnityTest]
        public IEnumerator Splash_TapSkips()
        {
            flow.ShowSplash();
            yield return null;
            Tap(flow.Splash, "Background");
            yield return null;
            Assert.AreEqual(FlowState.Menu, flow.State);
        }

        [UnityTest]
        public IEnumerator Play_FirstTimeStartsTheTutorial_ThenTheCampaign()
        {
            Tap(flow.Menu, "Play");
            yield return Settle();
            Assert.AreEqual(FlowState.Playing, flow.State);
            Assert.IsTrue(flow.TutorialActive);
            Assert.IsTrue(flow.Hud.IsShown);
            Assert.AreEqual(TutorialOverlay.Step.Send, flow.Hud.Tutorial.Current);
            Assert.IsFalse(flow.Matches.IsAttract);

            Settings.TutorialDone = true;
            flow.ShowMenu();
            yield return Settle();
            Tap(flow.Menu, "Play");
            yield return Settle();
            Assert.IsFalse(flow.TutorialActive);
            Assert.AreEqual(1, flow.CurrentLevel.campaign, "Play continues the campaign");
            StringAssert.StartsWith("Level 1", flow.CurrentLevel.name);
            Assert.AreEqual(TutorialOverlay.Step.Off, flow.Hud.Tutorial.Current);

            // quick battles use the difficulty from Settings
            Settings.Difficulty = Difficulty.Hard;
            flow.ShowMenu();
            yield return Settle();
            Tap(flow.Menu, "QuickBattle");
            yield return Settle();
            Assert.AreEqual("Quick battle 1", flow.CurrentLevel.name);
            Assert.AreEqual(1, Settings.Battles);
            Assert.AreEqual(Difficulty.Hard, flow.CurrentLevel.ai[0].difficulty);
        }

        [UnityTest]
        public IEnumerator EveryButtonIsWiredToARealAction()
        {
            yield return null;
            var all = flow.Canvas.GetComponentsInChildren<Button>(includeInactive: true);
            Assert.Greater(all.Length, 25, "all screens are built");
            var names = new List<string>();
            foreach (var b in all)
            {
                var tag = b.GetComponent<UiAction>();
                Assert.IsNotNull(tag, $"button '{b.name}' was not made through Ui.Button");
                Assert.IsNotNull(tag.Action, $"button '{b.name}' has no action");
                names.Add(b.name);
            }
            TestContext.WriteLine("buttons: " + string.Join(", ", names));
        }

        [UnityTest]
        public IEnumerator Pause_FreezesTheBattle_AndResumeContinues()
        {
            Settings.TutorialDone = true;
            Tap(flow.Menu, "Play");
            yield return Settle();
            Tap(flow.Hud, "Pause");
            yield return Settle();
            Assert.AreEqual(FlowState.Paused, flow.State);
            Assert.AreEqual(0f, Time.timeScale);
            Assert.IsFalse(flow.Matches.Controls.enabled, "the map ignores touches while paused");
            float t0 = flow.Matches.Match.Elapsed;
            yield return WaitFor(() => false, 0.4f);
            Assert.AreEqual(t0, flow.Matches.Match.Elapsed, "nothing moves");
            Tap(flow.Pause, "Resume");
            yield return Settle();
            Assert.AreEqual(FlowState.Playing, flow.State);
            Assert.AreEqual(1f, Time.timeScale);
            Assert.Greater(flow.Matches.Match.Elapsed, t0);
        }

        [UnityTest]
        public IEnumerator BackButton_DoesTheExpectedThingEverywhere()
        {
            Settings.TutorialDone = true;
            flow.Back();                                   // menu: asks to quit
            yield return Settle();
            Assert.IsTrue(flow.Confirm.IsShown);
            flow.Back();                                   // closes the question
            yield return Settle();
            Assert.IsFalse(flow.Confirm.IsShown);
            Assert.AreEqual(FlowState.Menu, flow.State);

            Tap(flow.Menu, "Settings");
            yield return Settle();
            flow.Back();
            yield return Settle();
            Assert.IsFalse(flow.SettingsPanel.IsShown, "back closes settings");

            Tap(flow.Menu, "Play");
            yield return Settle();
            flow.Back();
            Assert.AreEqual(FlowState.Paused, flow.State, "back in a battle pauses");
            flow.Back();
            Assert.AreEqual(FlowState.Playing, flow.State, "back again resumes");
        }

        [UnityTest]
        public IEnumerator Victory_ShowsResultWithStats_NextStartsANewBattle()
        {
            Settings.TutorialDone = true;
            flow.ResultDelay = 0.2f;
            Tap(flow.Menu, "Play");
            yield return Settle();
            var first = flow.Matches.Match;
            // do something worth counting, then win
            var hq = first.Buildings.Find(b => b.Owner == Owners.Player);
            hq.Troops = 40f;
            Building target = null;
            foreach (var b in first.Buildings) if (b.Owner == Owners.Neutral && Match.InRange(hq, b)) { target = b; break; }
            first.Send(Owners.Player, hq.Id, target.Id, 1f);
            yield return WaitFor(() => target.Owner == Owners.Player, 8f);
            yield return WinAndWait();
            yield return WaitFor(() => flow.State == FlowState.Result, 3f);
            Assert.AreEqual(FlowState.Result, flow.State);
            Assert.IsTrue(flow.Result.Won);
            Assert.AreEqual("Level 2", flow.Result.PrimaryLabel);
            Assert.GreaterOrEqual(Progress.StarsFor(1), 1, "the win is saved");
            Assert.AreEqual(Progress.StarsFor(1), flow.Result.StarsShown);
            flow.Result.Finish();
            var takenText = Find(flow.Result.transform, "Stat Buildings taken").Find("Value").GetComponent<Text>().text;
            Assert.AreEqual(flow.Matches.Stats.Captured.ToString(), takenText);
            Assert.GreaterOrEqual(flow.Matches.Stats.Captured, 1);
            Assert.GreaterOrEqual(flow.Matches.Stats.TroopsSent, 40);

            Tap(flow.Result, "Primary");
            yield return Settle();
            Assert.AreEqual(FlowState.Playing, flow.State);
            Assert.AreNotSame(first, flow.Matches.Match);
            Assert.AreEqual(2, flow.CurrentLevel.campaign, "next goes to the next level");
        }

        [UnityTest]
        public IEnumerator Defeat_TryAgainReplaysTheSameMap()
        {
            Settings.TutorialDone = true;
            flow.ResultDelay = 0.2f;
            Tap(flow.Menu, "Play");
            yield return Settle();
            var level = flow.CurrentLevel;
            LoseNow();
            yield return WaitFor(() => flow.State == FlowState.Result, 3f);
            Assert.IsFalse(flow.Result.Won);
            Assert.AreEqual("Try again", flow.Result.PrimaryLabel);
            Tap(flow.Result, "Primary");
            yield return Settle();
            Assert.AreSame(level, flow.CurrentLevel);
            Assert.AreEqual(FlowState.Playing, flow.State);
            Assert.IsFalse(flow.Matches.Match.Ended);
        }

        [UnityTest]
        public IEnumerator Result_HomeGoesBackToTheMenu()
        {
            Settings.TutorialDone = true;
            flow.ResultDelay = 0.2f;
            Tap(flow.Menu, "Play");
            yield return Settle();
            yield return WinAndWait();
            yield return WaitFor(() => flow.State == FlowState.Result, 3f);
            Tap(flow.Result, "Home");
            yield return Settle();
            Assert.AreEqual(FlowState.Menu, flow.State);
            Assert.IsTrue(flow.Matches.IsAttract);
        }

        [UnityTest]
        public IEnumerator LeaveBattle_AsksFirst_ThenReturnsToMenu()
        {
            Settings.TutorialDone = true;
            Tap(flow.Menu, "Play");
            yield return Settle();
            Tap(flow.Hud, "Pause");
            yield return Settle();
            Tap(flow.Pause, "Leave");
            yield return Settle();
            Assert.IsTrue(flow.Confirm.IsShown);
            Tap(flow.Confirm, "No");
            yield return Settle();
            Assert.AreEqual(FlowState.Paused, flow.State, "cancel keeps you in the battle");
            Tap(flow.Pause, "Leave");
            yield return Settle();
            Tap(flow.Confirm, "Yes");
            yield return Settle();
            Assert.AreEqual(FlowState.Menu, flow.State);
            Assert.AreEqual(1f, Time.timeScale, "time runs again in the menu");
        }

        [UnityTest]
        public IEnumerator Restart_FromPauseReplaysTheMap()
        {
            Settings.TutorialDone = true;
            Tap(flow.Menu, "Play");
            yield return Settle();
            var first = flow.Matches.Match;
            Tap(flow.Hud, "Pause");
            yield return Settle();
            Tap(flow.Pause, "Restart");
            yield return Settle();
            Tap(flow.Confirm, "Yes");
            yield return Settle();
            Assert.AreEqual(FlowState.Playing, flow.State);
            Assert.AreNotSame(first, flow.Matches.Match);
            Assert.AreEqual(0f, flow.Matches.Match.Elapsed, 0.5f);
        }

        // ───────────────────────────── HUD ─────────────────────────────

        [UnityTest]
        public IEnumerator SendPicker_ChangesTroopsPerDrag_AndIsRemembered()
        {
            Settings.TutorialDone = true;
            Tap(flow.Menu, "Play");
            yield return Settle();
            Tap(flow.Hud, "Send.100%");
            Assert.AreEqual(1f, flow.Matches.Controls.SendFraction);
            Assert.AreEqual(3, Settings.SendIndex);
            var hq = flow.Matches.Match.Buildings.Find(b => b.Owner == Owners.Player);
            Building target = null;
            foreach (var b in flow.Matches.Match.Buildings) if (b.Owner == Owners.Neutral && Match.InRange(hq, b)) { target = b; break; }
            int before = hq.TroopCount;
            var c = flow.Matches.Controls;
            c.PointerDown(hq.Position, Time.unscaledTime);
            c.PointerMove(target.Position);
            c.PointerUp(target.Position, Time.unscaledTime);
            Assert.AreEqual(0, hq.TroopCount, $"100% sends all {before}");

            // next battle starts with the same choice
            flow.Restart();
            yield return Settle();
            Assert.AreEqual(1f, flow.Matches.Controls.SendFraction);
        }

        [UnityTest]
        public IEnumerator FailedSend_ExplainsWhyWithAToast()
        {
            var d = new LevelData { name = "far" };
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -7f, Owners.Player, 20));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 7f, 2, 20)); // 14 apart: out of range
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 3f, 0f, Owners.Neutral, 5));
            flow.Play(d, tutorial: false);
            yield return Settle();
            var c = flow.Matches.Controls;
            c.PointerDown(new Vector2(0f, -7f), Time.unscaledTime);
            c.PointerMove(new Vector2(0f, 0f));
            c.PointerMove(new Vector2(0f, 7f));
            c.PointerUp(new Vector2(0f, 7f), Time.unscaledTime);
            yield return null;
            StringAssert.Contains("Too far", flow.Toast.Current);
        }

        [UnityTest]
        public IEnumerator StrengthBar_AndClock_FollowTheMatch()
        {
            Settings.TutorialDone = true;
            Tap(flow.Menu, "Play");
            yield return Settle();
            yield return WaitFor(() => flow.Matches.Match.Elapsed > 1.2f, 3f);
            var time = Find(flow.Hud.transform, "Time").GetComponent<Text>().text;
            Assert.AreEqual("0:01", time);
            var you = Find(flow.Hud.transform, "Owner1").GetComponent<RectTransform>();
            float share = you.anchorMax.x - you.anchorMin.x;
            var m = flow.Matches.Match;
            float expected = m.TotalTroops(1) / (float)(m.TotalTroops(1) + m.TotalTroops(2));
            Assert.AreEqual(expected, share, 0.08f);
        }

        // ───────────────────────────── settings ─────────────────────────────

        [UnityTest]
        public IEnumerator Settings_ChangesAreAppliedAndSaved()
        {
            Tap(flow.Menu, "Settings");
            yield return Settle();
            Tap(flow.SettingsPanel, "Difficulty.Easy");
            Tap(flow.SettingsPanel, "SendAmount.75%");
            Tap(flow.SettingsPanel, "ShowRange.Off");
            Assert.AreEqual(Difficulty.Easy, Settings.Difficulty);
            Assert.AreEqual(2, Settings.SendIndex);
            Assert.IsFalse(Settings.ShowRange);
            Tap(flow.SettingsPanel, "Close");
            yield return Settle();
            StringAssert.Contains("training", Find(flow.Menu.transform, "PlaySub").GetComponent<Text>().text);

            Settings.TutorialDone = true;
            Tap(flow.Menu, "Play");
            yield return Settle();
            Assert.IsFalse(flow.Matches.Controls.ShowRange);
            Assert.AreEqual(0.75f, flow.Matches.Controls.SendFraction);
        }

        [UnityTest]
        public IEnumerator Settings_ResetAsksFirst()
        {
            Settings.TutorialDone = true;
            Settings.Battles = 7;
            Tap(flow.Menu, "Settings");
            yield return Settle();
            Tap(flow.SettingsPanel, "ResetAll");
            yield return Settle();
            Tap(flow.Confirm, "No");
            Assert.AreEqual(7, Settings.Battles);
            Tap(flow.SettingsPanel, "ResetAll");
            yield return Settle();
            Tap(flow.Confirm, "Yes");
            Assert.AreEqual(0, Settings.Battles);
            Assert.IsFalse(Settings.TutorialDone);
        }

        [UnityTest]
        public IEnumerator Settings_ReplayTutorial()
        {
            Settings.TutorialDone = true;
            Tap(flow.Menu, "Settings");
            yield return Settle();
            Tap(flow.SettingsPanel, "ReplayTutorial");
            Assert.IsFalse(Settings.TutorialDone);
            Tap(flow.SettingsPanel, "Close");
            yield return Settle();
            Tap(flow.Menu, "Play");
            yield return Settle();
            Assert.IsTrue(flow.TutorialActive);
        }

        // ───────────────────────────── tutorial ─────────────────────────────

        [UnityTest]
        public IEnumerator Tutorial_AdvancesOnlyWhenThePlayerActs_AndCompletesOnVictory()
        {
            flow.ResultDelay = 0.2f;
            Tap(flow.Menu, "Play");
            yield return Settle();
            var tut = flow.Hud.Tutorial;
            var m = flow.Matches.Match;
            var c = flow.Matches.Controls;
            Assert.AreEqual(TutorialOverlay.Step.Send, tut.Current);
            yield return WaitFor(() => false, 0.5f);
            Assert.AreEqual(TutorialOverlay.Step.Send, tut.Current, "waits for the player");
            Assert.IsTrue(Find(tut.transform, "Finger").gameObject.activeSelf, "a finger shows the drag");

            var hq = m.Buildings.Find(b => b.Owner == Owners.Player && b.Type == BuildingType.Headquarters);
            hq.Troops = 60f;
            Building target = null; float best = float.MaxValue;
            foreach (var b in m.Buildings)
                if (b.Owner == Owners.Neutral && Match.InRange(hq, b)) { float d = (b.Position - hq.Position).sqrMagnitude; if (d < best) { best = d; target = b; } }
            c.PointerDown(hq.Position, Time.unscaledTime);
            c.PointerMove(target.Position);
            c.PointerUp(target.Position, Time.unscaledTime);
            Assert.AreEqual(TutorialOverlay.Step.Capture, tut.Current);

            yield return WaitFor(() => tut.Current == TutorialOverlay.Step.Upgrade, 8f);
            Assert.AreEqual(TutorialOverlay.Step.Upgrade, tut.Current, "capturing moves on");

            hq.Troops = 30f;
            float now = Time.unscaledTime;
            c.PointerDown(hq.Position, now); c.PointerUp(hq.Position, now + 0.05f);
            c.PointerDown(hq.Position, now + 0.15f); c.PointerUp(hq.Position, now + 0.2f);
            Assert.AreEqual(TutorialOverlay.Step.Win, tut.Current);

            Assert.IsFalse(Settings.TutorialDone, "not done until the battle is won");
            yield return WinAndWait();
            yield return WaitFor(() => flow.State == FlowState.Result, 3f);
            Assert.IsTrue(Settings.TutorialDone);
            Assert.AreEqual("Start the campaign", flow.Result.PrimaryLabel);
        }

        [UnityTest]
        public IEnumerator Tutorial_SkipEndsItAndRemembers()
        {
            Tap(flow.Menu, "Play");
            yield return Settle();
            Tap(flow.Hud, "SkipTutorial");
            Assert.AreEqual(TutorialOverlay.Step.Off, flow.Hud.Tutorial.Current);
            Assert.IsTrue(Settings.TutorialDone);
            StringAssert.Contains("skipped", flow.Toast.Current);
        }

        // ───────────────────────────── layout ─────────────────────────────

        /// <summary>Every visible graphic of a screen must sit inside the screen.</summary>
        IEnumerator AssertFits(UiScreen screen, int w, int h)
        {
            var rt = new RenderTexture(w, h, 24);
            flow.UiCamera.targetTexture = rt;
            yield return null;
            yield return null;
            Canvas.ForceUpdateCanvases();
            var canvasRect = flow.CanvasRect;
            var corners = new Vector3[4];
            var bounds = new Rect(canvasRect.rect.xMin - 1f, canvasRect.rect.yMin - 1f, canvasRect.rect.width + 2f, canvasRect.rect.height + 2f);
            int checkedCount = 0;
            foreach (var g in screen.GetComponentsInChildren<Graphic>())
            {
                if (!g.gameObject.activeInHierarchy || g.name == "Scrim" || g.name == "Glow" || g.name.EndsWith("Shade") || g.name == "Background" || g.name == "Bit") continue; // decorations may start off-screen (confetti falls in)
                var mask = g.GetComponentInParent<RectMask2D>();
                if (mask != null && mask.gameObject != g.gameObject) continue; // scrolled content is clipped by its viewport
                g.rectTransform.GetWorldCorners(corners);
                foreach (var cWorld in corners)
                {
                    Vector3 local = canvasRect.InverseTransformPoint(cWorld);
                    Assert.IsTrue(bounds.Contains(new Vector2(local.x, local.y)),
                        $"{screen.name}/{g.name} sticks out of a {w}x{h} screen at {local}");
                }
                checkedCount++;
            }
            Assert.Greater(checkedCount, 3);
            flow.UiCamera.targetTexture = null;
            rt.Release();
            Object.Destroy(rt);
        }

        [UnityTest]
        public IEnumerator Layout_FitsATallPhoneAndATablet()
        {
            Settings.TutorialDone = true;
            foreach (var size in new[] { new Vector2Int(1080, 2400), new Vector2Int(1080, 1920), new Vector2Int(1536, 2048) })
            {
                flow.ShowMenu();
                yield return Settle();
                yield return AssertFits(flow.Menu, size.x, size.y);
                flow.ShowLevels();
                yield return Settle();
                yield return AssertFits(flow.Levels, size.x, size.y);
                flow.ShowMenu();
                yield return Settle();
                Tap(flow.Menu, "Settings");
                yield return Settle();
                yield return AssertFits(flow.SettingsPanel, size.x, size.y);
                flow.SettingsPanel.Hide();
                Tap(flow.Menu, "Play");
                yield return Settle();
                yield return AssertFits(flow.Hud, size.x, size.y);
                Tap(flow.Hud, "Pause");
                yield return Settle();
                yield return AssertFits(flow.Pause, size.x, size.y);
                flow.Resume();
                flow.ResultDelay = 0.1f;
                yield return WinAndWait();
                yield return WaitFor(() => flow.State == FlowState.Result, 3f);
                yield return Settle();
                yield return AssertFits(flow.Result, size.x, size.y);
            }
        }

        // ───────────────────────────── screenshots for review ─────────────────────────────

        IEnumerator Shot(string file)
        {
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, file, null);
        }

        [UnityTest]
        public IEnumerator Screens_CaptureForReview()
        {
            flow.ShowSplash();
            yield return WaitFor(() => false, 1.3f);
            yield return Shot("ui-1-splash.png");
            flow.ShowMenu();
            yield return WaitFor(() => false, 1.5f);
            yield return Shot("ui-2-menu.png");
            Tap(flow.Menu, "Settings");
            yield return Settle();
            yield return Shot("ui-3-settings.png");
            flow.SettingsPanel.Hide();
            Tap(flow.Menu, "Play"); // tutorial battle
            yield return WaitFor(() => false, 1.0f);
            yield return Shot("ui-4-hud-tutorial.png");
            flow.PauseGame();
            yield return Settle();
            yield return Shot("ui-5-pause.png");
            flow.Resume();
            flow.ResultDelay = 0.1f;
            var m = flow.Matches.Match;
            var hq = m.Buildings.Find(b => b.Owner == Owners.Player);
            hq.Troops = 60f;
            foreach (var b in m.Buildings) if (b.Owner == Owners.Neutral && Match.InRange(hq, b)) { m.Send(Owners.Player, hq.Id, b.Id, 0.3f); break; }
            yield return WaitFor(() => false, 3f);
            yield return WinAndWait();
            yield return WaitFor(() => flow.State == FlowState.Result, 3f);
            yield return WaitFor(() => false, 1.2f);
            yield return Shot("ui-6-victory.png");
            Assert.Pass("screenshots written to Logs/ui-*.png");
        }
    }
}
