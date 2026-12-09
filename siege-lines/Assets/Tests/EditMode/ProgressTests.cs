using System;
using NUnit.Framework;
using SiegeLines.Core;

namespace SiegeLines.Tests
{
    public class ProgressTests
    {
        [SetUp] public void Setup() => Progress.ResetAll();
        [TearDown] public void Teardown() => Progress.ResetAll();

        [Test]
        public void Levels_UnlockInOrder_AndKeepTheBestStars()
        {
            Assert.AreEqual(1, Progress.HighestUnlocked);
            Assert.IsFalse(Progress.IsUnlocked(2));
            Assert.IsTrue(Progress.Record(1, 1));
            Assert.IsTrue(Progress.IsUnlocked(2));
            Assert.IsTrue(Progress.Record(1, 3));
            Assert.IsFalse(Progress.Record(1, 2), "a worse result is not saved");
            Assert.AreEqual(3, Progress.StarsFor(1));
            Assert.AreEqual(3, Progress.TotalStars);
            Assert.IsFalse(Progress.Record(2, 0), "a loss records nothing");
            Assert.AreEqual(2, Progress.NextLevel);
        }

        [Test]
        public void Stars_SurviveAReload()
        {
            Progress.Record(1, 2);
            Progress.Record(2, 3);
            Progress.ReloadForTests();
            Assert.AreEqual(2, Progress.StarsFor(1));
            Assert.AreEqual(3, Progress.StarsFor(2));
        }

        [Test]
        public void DailyStreak_GrowsOnConsecutiveDays_AndResetsAfterAGap()
        {
            var d = new DateTime(2026, 12, 1);
            Progress.RecordDaily(d);
            Progress.RecordDaily(d);                       // twice in a day counts once
            Assert.AreEqual(1, Progress.DailyStreak);
            Progress.RecordDaily(d.AddDays(1));
            Progress.RecordDaily(d.AddDays(2));
            Assert.AreEqual(3, Progress.DailyStreak);
            Assert.AreEqual(3, Progress.CurrentStreak(d.AddDays(3)), "still alive the next day");
            Assert.AreEqual(0, Progress.CurrentStreak(d.AddDays(4)), "broken after a missed day");
            Progress.RecordDaily(d.AddDays(5));
            Assert.AreEqual(1, Progress.DailyStreak);
            Assert.AreEqual(3, Progress.DailyBestStreak, "best streak is remembered");
            Assert.IsTrue(Progress.DailyDone(d.AddDays(5)));
            Assert.IsFalse(Progress.DailyDone(d.AddDays(6)));
        }

        [Test]
        public void Settings_ResetEverything_AlsoClearsProgress()
        {
            Progress.Record(1, 3);
            Settings.ResetAll();
            Assert.AreEqual(0, Progress.TotalStars);
        }
    }
}
