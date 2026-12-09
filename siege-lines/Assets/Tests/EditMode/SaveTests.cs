using System.IO;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.TestTools;

namespace SiegeLines.Tests
{
    public class SaveTests
    {
        string dir;

        [SetUp]
        public void Setup()
        {
            dir = Path.Combine(Path.GetTempPath(), "siegelines-save-test-" + System.Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(dir);
            SaveSystem.UseDirectory(dir);
            GameEvents.ResetAll();
        }

        [TearDown]
        public void Teardown()
        {
            SaveSystem.UseDirectory(null);
            try { Directory.Delete(dir, true); } catch { }
            GameEvents.ResetAll();
        }

        static void Reload() { SaveSystem.UseDirectory(SaveSystem.Directory); _ = SaveSystem.Data; } // loads lazily: force it

        [Test]
        public void SettingsAndProgress_SurviveARestart()
        {
            Settings.Difficulty = Difficulty.Hard;
            Settings.Music = false;
            Progress.Record(1, 3);
            Progress.Record(2, 1);
            Progress.RecordBattle(true, 95f, 40, 3, 20, 1);
            SaveSystem.Flush();
            Reload();
            Assert.AreEqual(Difficulty.Hard, Settings.Difficulty);
            Assert.IsFalse(Settings.Music);
            Assert.AreEqual(3, Progress.StarsFor(1));
            Assert.AreEqual(1, Progress.StarsFor(2));
            Assert.AreEqual(1, Progress.Lifetime.wins);
            Assert.AreEqual(95f, Progress.Lifetime.fastestWin);
            Assert.AreEqual("main", SaveSystem.LastLoadSource);
        }

        [Test]
        public void Writes_AreAtomic_AndKeepABackup()
        {
            Settings.Difficulty = Difficulty.Easy;
            SaveSystem.Flush();
            Assert.IsTrue(File.Exists(SaveSystem.MainPath));
            Assert.IsFalse(File.Exists(Path.Combine(dir, "siegelines.save.tmp")), "no temp file left behind");
            Settings.Difficulty = Difficulty.Hard;
            SaveSystem.Flush();
            Assert.IsTrue(File.Exists(SaveSystem.BackupPath), "the previous save becomes the backup");
            StringAssert.Contains("\\\"difficulty\\\":0", File.ReadAllText(SaveSystem.BackupPath));
        }

        [Test]
        public void DamagedSave_FallsBackToTheBackup()
        {
            Progress.Record(1, 2);
            SaveSystem.Flush();
            Progress.Record(2, 3);
            SaveSystem.Flush();                          // backup has level 1 only, main has both
            File.WriteAllText(SaveSystem.MainPath, "{\"format\":1,\"sha2");   // torn write
            LogAssert.Expect(LogType.Warning, new System.Text.RegularExpressions.Regex("restored the backup"));
            Reload();
            Assert.AreEqual(2, Progress.StarsFor(1), "the backup is used");
            Assert.AreEqual("backup", SaveSystem.LastLoadSource);
        }

        [Test]
        public void TamperedSave_IsRejectedByTheChecksum()
        {
            Progress.Record(1, 1);
            SaveSystem.Flush();
            SaveSystem.Flush();
            var text = File.ReadAllText(SaveSystem.MainPath).Replace("\\\"stars\\\":\\\"1", "\\\"stars\\\":\\\"3");
            File.WriteAllText(SaveSystem.MainPath, text);
            LogAssert.Expect(LogType.Warning, new System.Text.RegularExpressions.Regex("restored the backup"));
            Reload();
            Assert.AreEqual(1, Progress.StarsFor(1), "an edited file fails its SHA-256 and the backup wins");
        }

        [Test]
        public void BothFilesDamaged_StartsFreshWithoutCrashing()
        {
            File.WriteAllText(SaveSystem.MainPath, "garbage");
            File.WriteAllText(SaveSystem.BackupPath, "also garbage");
            LogAssert.Expect(LogType.Warning, new System.Text.RegularExpressions.Regex("unreadable"));
            Reload();
            Assert.AreEqual(0, Progress.TotalStars);
            Assert.AreEqual("new", SaveSystem.LastLoadSource);
            Assert.AreEqual(Difficulty.Medium, Settings.Difficulty);
        }

        [Test]
        public void OldPlayerPrefsProgress_IsImportedOnce()
        {
            SaveSystem.WriteLegacyPrefsForTests((int)Difficulty.Easy, "3210", true);
            Reload();
            Assert.AreEqual("migrated", SaveSystem.LastLoadSource);
            Assert.AreEqual(Difficulty.Easy, Settings.Difficulty);
            Assert.AreEqual(3, Progress.StarsFor(1));
            Assert.AreEqual(1, Progress.StarsFor(3));
            Assert.IsTrue(Settings.TutorialDone);
            Assert.IsFalse(PlayerPrefs.HasKey("sl.stars"), "old keys are removed after import");
            SaveSystem.Flush();
            Reload();
            Assert.AreEqual("main", SaveSystem.LastLoadSource);
        }

        [Test]
        public void ResetEverything_WipesTheFile()
        {
            Progress.Record(1, 3);
            Settings.Sound = false;
            Settings.ResetAll();
            Reload();
            Assert.AreEqual(0, Progress.TotalStars);
            Assert.IsTrue(Settings.Sound);
        }

        // ───────────────────────────── battle snapshot ─────────────────────────────

        static void Run(Match m, float seconds) { for (int i = 0; i < Mathf.CeilToInt(seconds / Match.Step); i++) m.Tick(Match.Step); }

        static string State(Match m)
        {
            var sb = new System.Text.StringBuilder();
            sb.Append(m.Elapsed.ToString("0.00")).Append('|');
            foreach (var b in m.Buildings) sb.Append(b.Owner).Append(':').Append(b.Troops.ToString("0.00")).Append(':').Append(b.Level).Append(' ');
            sb.Append('|').Append(m.Squads.Count).Append('|').Append(m.TotalTroops(1)).Append('/').Append(m.TotalTroops(2));
            return sb.ToString();
        }

        [Test]
        public void Snapshot_RestoresABattleMidFlight_Exactly()
        {
            var level = Campaign.Level(4);                   // two rivals, a tower
            var a = new Match(level);
            Run(a, 3f);
            a.Send(1, 0, 3, 1f);                             // a column leaves...
            a.Send(2, 1, 6, 0.5f);
            Run(a, 0.25f);                                   // ...and is still emitting when we save
            var snap = a.Capture();
            Assert.Greater(snap.squads.Count, 0);
            Assert.Greater(snap.orders.Count, 0, "half-sent orders are saved too");

            var b = Match.Restore(JsonUtility.FromJson<MatchSnapshot>(JsonUtility.ToJson(snap)));
            Assert.AreEqual(State(a), State(b), "identical right after restoring");
            Run(a, 12f); Run(b, 12f);
            Assert.AreEqual(State(a), State(b), "and they play out identically afterwards");
        }

        [Test]
        public void Snapshot_RejectsAMismatchedLevel()
        {
            var snap = new Match(Campaign.Level(2)).Capture();
            snap.buildings.RemoveAt(0);
            Assert.Throws<System.ArgumentException>(() => Match.Restore(snap));
        }
    }
}
