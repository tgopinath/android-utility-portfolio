using System.Text;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;

namespace SiegeLines.Tests
{
    public class CampaignTests
    {
        [SetUp] public void Setup() => GameEvents.ResetAll();
        [TearDown] public void Teardown() => GameEvents.ResetAll();

        [Test]
        public void HandMadeLevels_LoadFromJson()
        {
            for (int n = 1; n <= Campaign.HandMade; n++)
            {
                var d = Campaign.Level(n);
                Assert.AreEqual(n, d.campaign);
                StringAssert.StartsWith($"Level {n} · ", d.name, "hand-made levels keep their title");
                Assert.IsFalse(string.IsNullOrEmpty(d.subtitle), "and teach something");
                Assert.Greater(d.buildings.Count, 5);
            }
            Assert.AreEqual(2, Campaign.Level(4).ai.Count, "level 4 introduces two rivals");
        }

        [Test]
        public void AllLevels_AreValidMaps()
        {
            for (int n = 1; n <= Campaign.Count; n++)
            {
                var d = Campaign.Level(n);
                Assert.IsTrue(LevelGenerator.IsConnected(d), $"level {n} is not connected");
                int player = 0;
                var owners = new System.Collections.Generic.HashSet<int>();
                for (int i = 0; i < d.buildings.Count; i++)
                {
                    var a = d.buildings[i];
                    Assert.LessOrEqual(Mathf.Abs(a.x), GameConfig.MapHalfWidth, $"level {n} x out of map");
                    Assert.LessOrEqual(Mathf.Abs(a.z), GameConfig.MapHalfDepth, $"level {n} z out of map");
                    if (a.owner == Owners.Player) player++;
                    if (a.owner >= 2) owners.Add(a.owner);
                    for (int j = i + 1; j < d.buildings.Count; j++)
                    {
                        var b = d.buildings[j];
                        Assert.GreaterOrEqual(new Vector2(a.x - b.x, a.z - b.z).magnitude, LevelGenerator.MinSpacing - 0.05f, $"level {n}: buildings {i} and {j} overlap");
                    }
                }
                Assert.GreaterOrEqual(player, 1, $"level {n} has a player base");
                foreach (var ai in d.ai) Assert.IsTrue(owners.Contains(ai.owner), $"level {n}: AI {ai.owner} owns nothing");
                Assert.AreEqual(owners.Count, d.ai.Count, $"level {n}: every enemy has a commander");
                Assert.AreEqual(Campaign.ThemeOf(n), d.theme);
            }
        }

        [Test]
        public void Levels_AreDeterministic_AndReturnedAsCopies()
        {
            var a = Campaign.Level(37); var b = Campaign.Level(37);
            Assert.AreNotSame(a, b);
            Assert.AreEqual(JsonUtility.ToJson(a), JsonUtility.ToJson(b));
            a.buildings.Clear();
            Assert.Greater(Campaign.Level(37).buildings.Count, 0, "editing a copy doesn't touch the campaign");
            Assert.AreEqual(JsonUtility.ToJson(Campaign.Generate(37)), JsonUtility.ToJson(Campaign.Generate(37)));
        }

        [Test]
        public void DifficultyCurve_RisesThroughTheCampaign()
        {
            Assert.AreEqual(Difficulty.Easy, Campaign.DifficultyFor(1));
            Assert.AreEqual(Difficulty.Hard, Campaign.DifficultyFor(100));
            int prevEnemies = 0, prevBuildings = 0;
            for (int n = 6; n <= 100; n += 10)
            {
                var d = Campaign.Level(n);
                int enemies = d.ai.Count;
                Assert.GreaterOrEqual(enemies + 1, prevEnemies, "enemy count never drops sharply");
                Assert.GreaterOrEqual(d.buildings.Count + 2, prevBuildings, "maps grow");
                prevEnemies = enemies; prevBuildings = d.buildings.Count;
            }
            Assert.AreEqual(3, Campaign.Level(100).ai.Count, "the finale has three enemies");
        }

        [Test]
        public void EveryLevel_IsWinnable_WithAFairPar()
        {
            // The real promise of the campaign: a strong AI on your side beats every level in time.
            var report = new StringBuilder();
            int failures = 0;
            float slowest = 0f; int slowestLevel = 0;
            for (int n = 1; n <= Campaign.Count; n++)
            {
                var d = Campaign.Level(n);
                float t = Campaign.SimulateReference(d, out bool won, 900f);
                if (!won) { failures++; report.AppendLine($"level {n} ({d.ai.Count} enemies, {d.ai[0].difficulty}) not won after {t:0}s"); }
                if (t > slowest) { slowest = t; slowestLevel = n; }
                Assert.GreaterOrEqual(d.par, Campaign.ParMinimum);
                if (won) Assert.LessOrEqual(t, d.par, $"level {n}: the reference run must itself beat par");
            }
            TestContext.WriteLine($"slowest reference win: level {slowestLevel} in {slowest:0}s");
            Assert.AreEqual(0, failures, report.ToString());
            Assert.LessOrEqual(slowest, Campaign.MaxReferenceSeconds, "every battle fits a short session");
        }

        [Test]
        public void Stars_FollowTheThreeGoals()
        {
            Assert.AreEqual(0, Campaign.Stars(false, 10f, 100f, 0));
            Assert.AreEqual(1, Campaign.Stars(true, 150f, 100f, 0), "won, but slower than par");
            Assert.AreEqual(2, Campaign.Stars(true, 90f, 100f, 2), "beat par, lost buildings");
            Assert.AreEqual(3, Campaign.Stars(true, 90f, 100f, 0));
            Assert.AreEqual(1, Campaign.Stars(true, 101f, 100f, 0), "a second over par loses both bonus stars");
            var goals = Campaign.StarGoals(Campaign.Level(3));
            Assert.AreEqual(3, goals.Length);
            StringAssert.Contains(":", goals[1]);
        }

        [Test]
        public void Daily_IsOnePerDay_AndStable()
        {
            var d1 = Campaign.Daily(new System.DateTime(2026, 12, 9));
            var d2 = Campaign.Daily(new System.DateTime(2026, 12, 9));
            var d3 = Campaign.Daily(new System.DateTime(2026, 12, 10));
            Assert.AreEqual(JsonUtility.ToJson(d1), JsonUtility.ToJson(d2));
            Assert.AreNotEqual(JsonUtility.ToJson(d1), JsonUtility.ToJson(d3));
            Assert.IsTrue(d1.IsDaily);
            Assert.IsTrue(LevelGenerator.IsConnected(d1));
            Campaign.SimulateReference(d1, out bool won);
            Assert.IsTrue(won, "today's challenge can be won");
        }
    }
}
