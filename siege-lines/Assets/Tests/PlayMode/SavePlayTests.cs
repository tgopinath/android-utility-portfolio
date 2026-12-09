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
    /// <summary>Phase 7: a battle survives the app being closed, and is offered back on the next launch.</summary>
    public class SavePlayTests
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
            yield return Wait(() => false, 0.35f);
        }

        [TearDown] public void After() { Time.timeScale = 1f; }

        static IEnumerator Wait(System.Func<bool> cond, float seconds)
        {
            float until = Time.realtimeSinceStartup + seconds;
            while (!cond() && Time.realtimeSinceStartup < until) yield return null;
        }

        static void Tap(Component screen, string name)
        {
            Transform Find(Transform r) { if (r.name == name) return r; foreach (Transform c in r) { var f = Find(c); if (f != null) return f; } return null; }
            var t = Find(screen.transform);
            Assert.IsNotNull(t, name);
            t.GetComponent<Button>().onClick.Invoke();
        }

        IEnumerator PlayABit()
        {
            Progress.UnlockThrough(4);
            flow.PlayCampaign(4);
            yield return null;
            var m = flow.Matches.Match;
            m.Send(Owners.Player, 0, 3, 1f);
            Time.timeScale = 4f;
            yield return Wait(() => m.Elapsed > 4f, 5f);
            Time.timeScale = 1f;
        }

        [UnityTest]
        public IEnumerator ClosingTheAppMidBattle_ThenRelaunching_OffersToResume()
        {
            yield return PlayABit();
            var m = flow.Matches.Match;
            float elapsed = m.Elapsed;
            int mine = m.TotalTroops(Owners.Player), buildings = m.BuildingCount(Owners.Player);
            int sent = flow.Matches.Stats.TroopsSent;

            SaveRunner.Suspend();                         // what Android does when the app goes to the background
            Assert.IsFalse(string.IsNullOrEmpty(SaveSystem.Data.snapshot));
            Progress.ReloadForTests();                    // read back from disk, as a fresh process would
            Assert.IsNotNull(flow.SavedBattle, "the battle is in the save file");

            flow.SimulateRelaunch();
            yield return Wait(() => flow.Confirm.IsShown, 1f);
            Assert.IsTrue(flow.Confirm.IsShown, "the menu asks to continue");
            Assert.AreEqual("Discard", flow.Confirm.transform.Find("Safe/Panel/No/Content/Label").GetComponent<Text>().text);
            Tap(flow.Confirm, "Yes");
            yield return Wait(() => false, 0.3f);

            Assert.AreEqual(FlowState.Paused, flow.State, "resumes paused so you can get your bearings");
            var r = flow.Matches.Match;
            Assert.AreNotSame(m, r);
            Assert.AreEqual(elapsed, r.Elapsed, 0.1f, "the clock picks up where it was");
            Assert.AreEqual(mine, r.TotalTroops(Owners.Player), "every troop, marching ones included");
            Assert.AreEqual(buildings, r.BuildingCount(Owners.Player));
            Assert.AreEqual(sent, flow.Matches.Stats.TroopsSent, "stats carry over (stars stay fair)");
            Assert.AreEqual(4, flow.CurrentLevel.campaign);
            flow.Resume();
            yield return Wait(() => false, 0.5f);
            Assert.Greater(r.Elapsed, elapsed, "and it plays on");
        }

        [UnityTest]
        public IEnumerator DiscardingTheSavedBattle_ClearsIt()
        {
            yield return PlayABit();
            SaveRunner.Suspend();
            flow.SimulateRelaunch();
            yield return Wait(() => flow.Confirm.IsShown, 1f);
            Tap(flow.Confirm, "No");
            yield return null;
            Assert.IsNull(flow.SavedBattle);
            Assert.AreEqual(FlowState.Menu, flow.State);
            flow.SimulateRelaunch();
            yield return Wait(() => false, 0.3f);
            Assert.IsFalse(flow.Confirm.IsShown, "nothing to offer any more");
        }

        [UnityTest]
        public IEnumerator FinishedOrAbandonedBattles_AreNotOffered()
        {
            yield return PlayABit();
            flow.SnapshotNow();
            Assert.IsNotNull(flow.SavedBattle);
            flow.LeaveBattle();
            yield return Wait(() => flow.Confirm.IsShown, 1f);
            Tap(flow.Confirm, "Yes");
            yield return null;
            Assert.IsNull(flow.SavedBattle, "leaving a battle throws it away");

            yield return PlayABit();
            flow.SnapshotNow();
            var m = flow.Matches.Match;
            Time.timeScale = 4f;
            float until = Time.realtimeSinceStartup + 6f;
            while (!m.Ended && Time.realtimeSinceStartup < until) { foreach (var b in m.Buildings) if (b.Owner >= 2) b.Owner = Owners.Player; yield return null; }
            Time.timeScale = 1f;
            Assert.IsNull(flow.SavedBattle, "a finished battle is not offered back");
            Assert.AreEqual(1, Progress.Lifetime.wins, "and it counts in the lifetime record");
        }

        [UnityTest]
        public IEnumerator TutorialBattles_AreNotSaved()
        {
            Settings.TutorialDone = false;
            flow.PlayNext();
            yield return null;
            Assert.IsTrue(flow.TutorialActive);
            SaveRunner.Suspend();
            Assert.IsNull(flow.SavedBattle);
        }

        [UnityTest]
        public IEnumerator BattleIsSavedPeriodically_InCaseTheAppIsKilled()
        {
            yield return PlayABit();
            SaveSystem.Data.snapshot = "";
            yield return Wait(() => !string.IsNullOrEmpty(SaveSystem.Data.snapshot), GameFlow.SnapshotEvery + 2f);
            Assert.IsNotNull(flow.SavedBattle);
        }
    }
}
