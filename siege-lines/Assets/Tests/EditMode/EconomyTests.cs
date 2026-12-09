using System;
using System.IO;
using NUnit.Framework;
using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Tests
{
    public class EconomyTests
    {
        string dir;

        [SetUp]
        public void Setup()
        {
            dir = Path.Combine(Path.GetTempPath(), "siegelines-econ-" + Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(dir);
            SaveSystem.UseDirectory(dir);
            GameEvents.ResetAll();
        }

        [TearDown]
        public void Teardown()
        {
            Cosmetics.BuyOrEquip("blue");
            SaveSystem.UseDirectory(null);
            try { Directory.Delete(dir, true); } catch { }
            GameEvents.ResetAll();
        }

        [Test]
        public void Wallet_AddsSpendsAndRefusesOverspending()
        {
            Assert.AreEqual(0, Wallet.Coins);
            Wallet.Add(120);
            Assert.IsTrue(Wallet.Spend(100));
            Assert.AreEqual(20, Wallet.Coins);
            Assert.IsFalse(Wallet.Spend(21), "can't go below zero");
            Assert.AreEqual(20, Wallet.Coins);
            Assert.AreEqual(120, Wallet.EarnedTotal);
        }

        [Test]
        public void BattleRewards_FavourStarsAndFirstClears()
        {
            Assert.AreEqual(3, Wallet.RewardFor(false, 0, true, false, false), "losing still pays a little");
            Assert.AreEqual(25, Wallet.RewardFor(true, 3, true, false, false));
            Assert.AreEqual(35, Wallet.RewardFor(true, 3, true, false, true), "first clear bonus");
            Assert.AreEqual(40, Wallet.RewardFor(true, 2, false, true, false), "daily challenge");
            Assert.AreEqual(15, Wallet.RewardFor(true, 0, false, false, false), "quick battle");
        }

        [Test]
        public void DailyReward_ClimbsTheCalendar_AndResetsAfterAMissedDay()
        {
            var d = new DateTime(2026, 12, 1);
            Assert.IsTrue(DailyReward.CanClaim(d));
            Assert.AreEqual(20, DailyReward.Claim(d, false));
            Assert.AreEqual(0, DailyReward.Claim(d, false), "once a day");
            Assert.AreEqual(60, DailyReward.Claim(d.AddDays(1), true), "day 2 doubled by an ad");
            for (int i = 2; i < 7; i++) DailyReward.Claim(d.AddDays(i), false);
            Assert.AreEqual(150, DailyReward.Calendar[DailyReward.TodayIndex(d.AddDays(6))] , "day 7 is the big chest");
            Assert.AreEqual(20, DailyReward.AmountToday(d.AddDays(7)), "after day 7 it starts over");
            Assert.AreEqual(0, DailyReward.TodayIndex(d.AddDays(10)), "a missed day resets the calendar");
            Assert.AreEqual(20 + 60 + 40 + 50 + 60 + 80 + 150, Wallet.Coins);
        }

        [Test]
        public void Achievements_UnlockFromTheRecord_AndPayOnce()
        {
            int unlockedEvents = 0;
            Achievements.Unlocked += i => unlockedEvents++;
            Assert.AreEqual(0, Achievements.Evaluate());
            Progress.RecordBattle(true, 45f, 30, 3, 10, 0, flawless: true);
            int fresh = Achievements.Evaluate();
            Assert.AreEqual(3, fresh, "First Blood, Flawless and Blitz");
            Assert.AreEqual(3, unlockedEvents);
            Assert.AreEqual(0, Achievements.Evaluate(), "only once");
            int first = Achievements.All.FindIndex(a => a.Title == "First Blood");
            Assert.AreEqual(25, Achievements.Claim(first));
            Assert.AreEqual(0, Achievements.Claim(first), "rewards pay once");
            Assert.AreEqual(25, Wallet.Coins);
            Assert.AreEqual(2, Achievements.Claimable);
        }

        [Test]
        public void Cosmetics_BuyEquipAndRecolourTheTeam()
        {
            Assert.IsTrue(Cosmetics.OwnsColor("blue"));
            Assert.IsFalse(Cosmetics.BuyOrEquip("teal"), "can't afford it yet");
            Wallet.Add(300);
            Assert.IsTrue(Cosmetics.BuyOrEquip("teal"));
            Assert.AreEqual(0, Wallet.Coins);
            Assert.AreEqual("teal", Cosmetics.EquippedColor);
            Assert.AreEqual(Cosmetics.Colors[1].Color, Owners.ColorOf(Owners.Player), "the team colour changes in battle");
            Assert.IsTrue(Cosmetics.BuyOrEquip("blue"), "owned items swap back for free");
            Assert.IsTrue(Cosmetics.BuyOrEquip("teal"));
            Assert.AreEqual(0, Wallet.Coins, "not charged twice");
            Wallet.Add(1200);
            Assert.IsTrue(Cosmetics.BuyOrEquip("crown"));
            Assert.AreEqual(3, Cosmetics.HelmetSkin);
        }

        [Test]
        public void PlayerColours_StayDistinctFromEnemies()
        {
            foreach (var c in Cosmetics.Colors)
                for (int o = 2; o < Owners.Max; o++)
                {
                    var e = Owners.ColorOf(o);
                    float d = Mathf.Abs(c.Color.r - e.r) + Mathf.Abs(c.Color.g - e.g) + Mathf.Abs(c.Color.b - e.b);
                    Assert.Greater(d, 0.6f, $"{c.Name} is too close to enemy {o}");
                }
        }

        [Test]
        public void HelmetSkins_AreDifferentMeshes()
        {
            var seen = new System.Collections.Generic.HashSet<int>();
            for (int s = 0; s < ArtFactory.HelmetStyles; s++) seen.Add(ArtFactory.Soldier(s).vertexCount);
            Assert.GreaterOrEqual(seen.Count, 3);
        }

        [Test]
        public void OldVersion1Save_GetsCoinsForItsStars()
        {
            var v1 = new SaveData { version = 1, stars = "3321" };
            v1.coins = 0;
            SaveSystem.WriteRawForTests(JsonUtility.ToJson(v1));
            Assert.AreEqual(2, SaveSystem.Data.version);
            Assert.AreEqual(9 * 5, Wallet.Coins, "5 coins per star already earned");
            Assert.AreEqual(3, Progress.StarsFor(1));
            Assert.AreEqual("blue", Cosmetics.EquippedColor);
        }
    }
}
